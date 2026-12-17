# Writing tests

Before writing or changing any test, read `docs/architecture/testing.md` — it is the single source of truth for test layers, naming, determinism, assertions, shared `testsupport`, and the "Do not test" list.

- Fast unit, web-slice (`@WebSliceTest`), and `ModularityTest` tests: `./gradlew test --no-daemon` (excludes `@Tag("integration")`, no Docker required).
- PostGIS Testcontainers integration tests (`@RepositoryIntegrationTest`, `@ApplicationIntegrationTest`, or `@Tag("integration")`): `./gradlew integrationTest --no-daemon` (runs with `-Duser.timezone=UTC`, wired into `./gradlew check --no-daemon`).
- Shared test helpers live in `pl.projektgrupowy.logistics.testsupport` (`PostgisTestcontainersConfig`, `@WebSliceTest`, `@RepositoryIntegrationTest`, `@ApplicationIntegrationTest`, `DatabaseCleaner`).
