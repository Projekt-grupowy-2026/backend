# Testing strategy

Concrete rules for writing tests live in [`src/test/AGENTS.md`](../../src/test/AGENTS.md) (single source of truth). This document records *why* those choices were made and tracks shared test infrastructure as it is introduced.

Guiding rule: a test must be able to fail because a decision in our code changed. If it cannot, do not write it.

## 1. Rationale

- **PostGIS Testcontainers over H2:** H2 does not implement PostGIS spatial types or functions (`ST_Distance` on `geography(Point, 4326)` / `geography(LineString, 4326)`), so database behavior must be verified against PostgreSQL 18 + PostGIS 3 ([ADR 0001](../adr/0001-stack-technologiczny.md)).
- **Planned fast vs integration split (#31):** Once database tests exist, keeping fast unit/slice tests Docker-free (`./gradlew test`) preserves tight local feedback loops while `./gradlew integrationTest` (with `-Duser.timezone=UTC`, wired into `./gradlew check`) prevents timezone-dependent passes.
- **Real security in web slices, signed test JWTs in integration tests:** Testing `401`/`403` through the real security configuration catches misconfigured route matchers and role mappings; a stubbed `AccessDeniedException` checks nothing. A full Keycloak container is reserved for Keycloak-specific behavior because of startup cost.
- **No wrapping `@Transactional` on integration tests:** A test-level transaction hides lazy-loading failures under `open-in-view=false`, defers DB constraints and `@Version` checks, and prevents after-commit Spring Modulith listeners from firing. Cleaning tables before each test ensures an aborted test never leaks state.
- **Shared container per cached Spring context:** Reusing one PostGIS container per context avoids container churn and keeps CI fast, which is why unnecessary `@MockitoBean` variations are discouraged.
- **No coverage threshold:** Numeric thresholds reward low-value tests (getters, 1:1 mappers). Quality is judged by whether domain rules, PostGIS queries, Modulith events, and `client`/`driver` isolation are covered at the right layer.

## 2. Shared test support (`pl.projektgrupowy.logistics.testsupport`)

Add each helper with the first test that needs it, not ahead of time:

| Element | Status | Purpose |
|---|---|---|
| `PostgisTestcontainersConfig` | not yet | Shared PostGIS container as a `@ServiceConnection` bean per Spring context |
| `@WebSliceTest` | not yet | `@WebMvcTest` + production security configuration |
| `@RepositoryIntegrationTest` | not yet | `@DataJpaTest` + PostGIS container + `@Tag("integration")` + `@Transactional(propagation = NOT_SUPPORTED)` |
| `@ApplicationIntegrationTest` | not yet | `@SpringBootTest(RANDOM_PORT)` + PostGIS container + `@Tag("integration")` |
| `DatabaseCleaner` | not yet | Truncates application tables before each integration test |
| `<Entity>TestData` factories | not yet | Valid defaults for domain entities/records; override only fields relevant to the test |

## 3. Review checklist

- The test can fail if a decision in our code changes.
- Placed in the lowest layer that genuinely verifies the behavior; no stubbed `403`.
- Follows `src/test/AGENTS.md` naming, structure, determinism, and assertion rules.
- New `client`- or `driver`-scoped endpoints verify cross-user isolation.
