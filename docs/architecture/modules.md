# Backend modules

Modular monolith built with Spring Modulith ([ADR 0001](../adr/0001-stack-technologiczny.md)). Base package: `pl.projektgrupowy.logistics`.

This is a living document: update it whenever a module's public API, events, or owned tables change. Planned responsibilities are marked as such.

## Rules

- Each module is a direct top-level package (`pl.projektgrupowy.logistics.<module>`). Types at the module root form its public API; sub-packages (`internal`, `web`, `persistence`) are private.
- Modules reference another module's entities by identifier only, never through cross-module JPA associations.
- Queries call the owning module's public API. Cross-module reactions to state changes use application events (`@ApplicationModuleListener`) persisted by the Spring Modulith JPA event publication registry.
- Dependencies are strictly one-way (no cycles), declared via `@ApplicationModule(allowedDependencies = ...)` in each module's `package-info.java` and verified by `ModularityTest`.
- Business logic lives in domain types and services; controllers only translate HTTP ↔ service calls.

## Enforced dependency graph

```mermaid
graph LR
  planning --> access
  tracking --> access
  tracking --> planning
  eta --> access
  eta --> planning
  eta --> tracking
```

## Modules

### `access`

- **Allowed dependencies:** none (`{}`).
- **Current public API:** `ParticipantId`, `ParticipantRole`, `ParticipantSummary`, `ParticipantDirectory` (read-only driver listing via `findAllDrivers()`, driver existence check via `existsDriverById(...)`, batch `findByIds(...)`, and subject lookup), `AuthenticatedParticipant` (Keycloak `sub`, resolved `displayName` from `name` → `preferred_username` → `sub`, and application roles), `CurrentParticipant` (resolves the participant of the current request), `ParticipantResolver` (resolves or provisions a persisted `participant` row with its display name and last-seen application role for a Keycloak `sub`).
- **Implemented (#8, #9, #10, #11):** OAuth2 Resource Server JWT validation against Keycloak (`logistics` realm: issuer, audience `logistics-backend`, signature), mapping the realm roles `dispatcher`, `driver`, `client` to `ROLE_DISPATCHER`, `ROLE_DRIVER`, `ROLE_CLIENT` (other Keycloak roles are ignored), automatic idempotent `participant` provisioning from authenticated JWTs (`ParticipantProvisioningFilter`), configurable CORS (`logistics.cors.allowed-origins`; empty by default, `localhost:3000`/`5173` in `local`), RFC 9457 `ProblemDetail` (`application/problem+json`) responses for `401` and `403`, default-deny (`anyRequest().authenticated()`; only `GET /actuator/health`, `/actuator/health/liveness` and `/actuator/health/readiness` are public), the smoke endpoint `GET /api/v1/me` (#9), dispatcher-only `GET /api/v1/drivers` (#11), stateless sessions, method security (`@PreAuthorize`), and participant lookup via `ParticipantDirectory`.
- **Planned responsibilities (post-MVP):** client delivery read-scope resolution once client endpoints are added (in MVP the `client` role exists in Keycloak and is rejected on dispatcher and driver endpoints).

### `planning`

- **Allowed dependencies:** `access`.
- **Current public API:** `RouteId`, `RouteAssigned` (application event published on driver assignment), `RouteAssignmentSummary`, `RouteAssignmentDirectory` (read-only lookup of assignments by single ID or batch IDs), `RoutePlanSummary`, `RoutePointSummary`, `RouteStepSummary`, `RoutePlanDirectory` (read-only lookup of route plans with ordered points and ordered route steps via `findStepsByRouteId(...)` / `findStepsByRouteIds(...)` by single ID or batch IDs), `AssignedTripSummary` (`tripId`, `status`), `AssignedTripLookup` (SPI implemented by `tracking` exposing `findTripIdByAssignmentId(...)` and batch `findTripsByAssignmentIds(...)` without reversing the dependency graph).
- **Implemented (#10, #11, #12, #13, #16, #65, #66):** Dispatcher-only (`ROLE_DISPATCHER`) CRUD for route plans (`GET`/`POST /api/v1/routes`, `GET`/`PUT`/`DELETE /api/v1/routes/{routeId}`) backed by `route_plan`, `route_step`, `route_segment` (`geography(LineString, 4326)`), and `route_stop` (`geography(Point, 4326)`), with configurable default segment speed (`RoutePlanningProperties` / `PlanningConfiguration`, `route-planning.default-average-speed-kmh`, default `50.0`), domain validation (`422` ProblemDetail), conflict protection for assigned plans (`409` on `PUT`/`DELETE` once `ASSIGNED`), pessimistic write locking on mutations, dispatcher-only driver assignment (`POST /api/v1/routes/{routeId}/assignments`, transitioning `DRAFT` → `ASSIGNED` under `route_assignment` and publishing `RouteAssigned`), driver-scoped assigned routes query (`GET /api/v1/driver/routes`, `ROLE_DRIVER`) returning populated `tripId` and nullable `tripStatus` values via `AssignedTripLookup.findTripsByAssignmentIds(...)`, read-only route plan / route step / batch assignment lookup APIs for downstream modules, PII-safe `WARN` logging (`event=domain_error`) in `PlanningExceptionHandler`, and idempotent `@Profile("demo")` `DemoDataSeeder` aligned with deterministic Keycloak dev user UUIDs (`dispatcher1`, `driver1`, `driver2`). Route plan responses carry the actively assigned `driver` and a `plannedArrivalAt` per point.

### `tracking`

- **Allowed dependencies:** `access`, `planning`.
- **Current public API:** `TripId`, `TripCreated`, `TripStarted`, `TripCompleted`, `TripStepStarted`, `TripStepCompleted`, `VehiclePositionRecorded`, `VehiclePositionSnapshot`, `TripStepTrackingSnapshot`, `TripTrackingSnapshot`, `TripTrackingDirectory` (read-only trip state and latest position lookup for downstream modules), `TripStepEtaSummary`, `TripEtaLookup` (SPI implemented by `eta` to expose persisted ETA results without reversing the dependency graph).
- **Implemented (#12, #13, #14, #15, #16, #17, #64, #67):** Trip execution persistence (`trip_execution` via `V5__tracking_initial_schema.sql`, `trip_step_execution` via `V7__tracking_trip_step_execution.sql`), synchronous `PLANNED` trip and step execution creation on `planning.RouteAssigned` (`Propagation.MANDATORY`) publishing `TripCreated`, `AssignedTripLookup` and `TripTrackingDirectory` implementations, driver-only lifecycle transition endpoints (`POST /api/v1/trips/{tripId}/start`, `POST /api/v1/trips/{tripId}/finish`) and step execution endpoints (`POST /api/v1/trips/{tripId}/steps/{stepId}/start`, `POST /api/v1/trips/{tripId}/steps/{stepId}/finish`) enforcing `PLANNED → IN_PROGRESS → COMPLETED` sequential step progression, single active step invariant, completion guard requiring all steps to be `COMPLETED` before finishing a trip, pessimistic write locking, driver ownership checks (`403` for other drivers), revoked-assignment start rejection (`409`), `Clock`-based timestamps, Spring Modulith event publication (`TripCreated`, `TripStarted`, `TripCompleted`, `TripStepStarted`, `TripStepCompleted`, `VehiclePositionRecorded`), dispatcher trip list endpoint (`GET /api/v1/trips` with optional `status` filter and batch-loaded assignment, `driver`, `route` summary, latest `lastPosition`, and next non-completed step `eta` via `TripEtaLookup`), dispatcher/driver trip details endpoint (`GET /api/v1/trips/{tripId}` returning trip execution, route plan, ordered step execution details, and per-step `eta` via `TripEtaLookup`, scoped to assigned driver when called as `ROLE_DRIVER`), driver-scoped GPS/speed ingestion (`POST /api/v1/trips/{tripId}/locations` validating `recordedAt` against `TrackingProperties` / `TrackingConfiguration` `tracking.future-timestamp-tolerance` [default `5s`] and rejecting future timestamps via `InvalidLocationException` → `400 VALIDATION_ERROR`, persisting `vehicle_position` via `V6__tracking_vehicle_position.sql` with `sharing_state`, and publishing `VehiclePositionRecorded` for `IN_PROGRESS` trips owned by the authenticated driver), dispatcher-only latest vehicle position query (`GET /api/v1/trips/{tripId}/locations/latest` returning the latest `LocationSample` ordered by `recorded_at DESC, received_at DESC, id DESC`), and PII-safe `WARN` logging (`event=domain_error`) in `TrackingExceptionHandler`. Application-wide web configuration additionally enforces strict Jackson unknown-property rejection (`spring.jackson.deserialization.fail-on-unknown-properties: true` → `400 MALFORMED_REQUEST`), PII-safe `WARN` fallback logging in `GlobalExceptionHandler`, and `@Profile("local")` OpenAPI/Swagger exposure via `OpenApiConfiguration` (`Logistics Backend API` `1.6.0`).

### `eta`

- **Allowed dependencies:** `access`, `planning`, `tracking`.
- **Current public API:** none (`JpaTripEtaLookup` implements `tracking.TripEtaLookup`).
- **Implemented (#17, #67):** `trip_step_eta` schema (`V8__eta_initial_schema.sql` with consistency check constraint and `idx_trip_step_eta_route_step_id`), PostGIS-backed `PostgisDistanceCalculator` (`ST_ClosestPoint` + `ST_Distance` on WGS 84 geography), pure `EtaCalculator` implementing ADR 0003 and `docs/architecture/eta.md` (`ON_TIME`, `DELAYED`, `UNKNOWN`, `NOT_APPLICABLE`, GPS freshness/speed/`sharingState`/`eta.future-timestamp-tolerance` checks linked to `${tracking.future-timestamp-tolerance}`, stop arrival radius, remaining stop duration, delay tolerance, whole-second rounding), `@ApplicationModuleListener` hooks (`TrackingEventListener`) for `TripCreated` (initializing ordered `UNKNOWN` step ETAs on newly created `PLANNED` trips), `VehiclePositionRecorded`, `TripStarted`, `TripCompleted`, `TripStepStarted`, and `TripStepCompleted`, periodic active-trip recalculation (`EtaRecalculationScheduler` guarded by `eta.scheduling-enabled`), `TripEtaLookup` SPI implementation (`JpaTripEtaLookup`), dispatcher-only `GET /api/v1/trips/{tripId}/eta` returning `TripEtaCollection` ordered by route step sequence, and PII-safe `WARN` logging in `EtaExceptionHandler` (`404 TRIP_NOT_FOUND`, `400 INVALID_PARAMETER`).
- **Planned responsibilities (post-MVP):** client read-scope exposure once client delivery ownership is implemented (out of MVP scope).
