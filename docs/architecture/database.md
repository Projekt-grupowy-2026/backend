# Database conventions

PostgreSQL 18 + PostGIS 3 ([ADR 0001](../adr/0001-stack-technologiczny.md)).

This is a living document. Schema migration tooling and initial tables are still open in issue `#4` and will be recorded here once decided.

## Databases

One PostgreSQL 18 instance hosts two databases (`docker/postgres/init/20-init-databases.sh`):

- `logistics` — application data, with `CREATE EXTENSION IF NOT EXISTS postgis;` enabled.
- `keycloak` — Keycloak schema, without PostGIS.

## Migrations

- **Status:** Migration tool (e.g. Flyway vs Liquibase) and initial schema are pending decision in `#4`.
- Once adopted, schema changes will happen only through versioned migrations; merged migrations are never edited retroactively, and Hibernate runs with `ddl-auto=validate`.

## Naming

- `snake_case`, singular table names (e.g. `route_plan`, `route_segment`, `route_stop`, `trip_execution`).
- Never use PostgreSQL reserved words as table or column names.
- Primary key `id`; foreign keys `<referenced_table>_id` (or role-specific names when a table is referenced twice).
- Indexes named `<table>_<columns>_idx`.

## Types

- **Spatial columns (ADR 0001):** WGS 84 geography types mapped through Hibernate Spatial (JTS):
  - Vehicle positions and stop locations: `geography(Point, 4326)`.
  - Route segment geometry: `geography(LineString, 4326)`.
  - Distances are computed with PostGIS functions (`ST_Distance` and related) in meters. Do not store coordinates as separate `latitude`/`longitude` columns or JSON.
- **Timestamps:** `timestamp with time zone` (`timestamptz`). Record creation timestamps default in PostgreSQL (`DEFAULT CURRENT_TIMESTAMP`); domain timestamps (trip start/end, ETA, stop events) come from an injected `Clock`.
- **Text:** `text` with `CHECK` constraints where domain length limits apply.
- **Enumerations:** `text` with `CHECK (... IN (...))` constraints, mapped via `@Enumerated(EnumType.STRING)`.

## Ownership

- Each table belongs to a single Spring Modulith module (`docs/architecture/modules.md`). Cross-module foreign keys are permitted at the database level; cross-module JPA entity associations are not (reference by ID).
- Spring Modulith owns `event_publication` (`spring-modulith-starter-jpa`).
