# Backend modules

Modular monolith built with Spring Modulith ([ADR 0001](../adr/0001-stack-technologiczny.md)). Base package: `pl.projektgrupowy.logistics`.

This is a living document: update it whenever a module's public API, events, or owned tables change. Only the module skeleton exists today; planned responsibilities are marked as such.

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
- **Current public API:** `ParticipantId`, `ParticipantRole`, `AuthenticatedParticipant` (Keycloak `sub` + application roles), `CurrentParticipant` (resolves the participant of the current request).
- **Implemented (#8):** OAuth2 Resource Server JWT validation against Keycloak (`logistics` realm: issuer, audience `logistics-backend`, signature), mapping the realm roles `dispatcher`, `driver`, `client` to `ROLE_DISPATCHER`, `ROLE_DRIVER`, `ROLE_CLIENT` (other Keycloak roles are ignored), default-deny (`anyRequest().authenticated()`; only `GET /actuator/health`, `/actuator/health/liveness` and `/actuator/health/readiness` are public), the smoke endpoint `GET /api/v1/me` (#9), stateless sessions, method security (`@PreAuthorize`).
- **Planned responsibilities:** mapping Keycloak `sub` to rows of the `participant` table (after Flyway migrations land) and read-scope resolution so clients only see their own deliveries.

### `planning`

- **Allowed dependencies:** `access`.
- **Current public API:** `RouteId`, `RouteAssignment`.
- **Planned responsibilities (#10, #11):** CRUD for route plans, ordered segments (with `geography(LineString, 4326)` geometry) and stops (with `geography(Point, 4326)` location), driver assignments, and driver route list queries.

### `tracking`

- **Allowed dependencies:** `access`, `planning`.
- **Current public API:** `VehiclePositionRecorded`.
- **Planned responsibilities (#12–#16):** Trip execution lifecycle (`PLANNED`, `IN_PROGRESS`, `COMPLETED`), driver-scoped GPS and speed ingestion, location sharing toggle, location history, stop start/end events, and publishing application events after persisting position or trip events.

### `eta`

- **Allowed dependencies:** `access`, `planning`, `tracking`.
- **Current public API:** `RouteEta`.
- **Current internal skeleton:** `TrackingEventListener`.
- **Planned responsibilities (#3, #17):** Listening to `tracking` events to recalculate estimated arrival times to upcoming waypoints using PostGIS distances and exposing delay indicators to dispatchers and clients.
