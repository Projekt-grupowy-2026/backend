# Testing strategy

Rules for writing tests: [`src/test/AGENTS.md`](../../src/test/AGENTS.md). This document explains *why* those rules exist and tracks shared test infrastructure as it is introduced.

Guiding rule: a test must be able to fail because a decision in our code changed. If it cannot, do not write it.

## 1. Test layers

| What | Layer | Status |
|---|---|---|
| Spring Modulith module boundaries and allowed dependencies | `ModularityTest` (`ApplicationModules.verify()`) | exists |
| Domain rules, ETA calculations, delay thresholds, status transitions, service-level access rules | plain unit test (no Spring) | ready |
| Routing, status codes, `@Valid` binding, Problem Details, `401`/`403`, role policies | web slice (`@WebMvcTest` / `@WebSliceTest`) | add meta-annotation with first controller test |
| Custom JPQL / native PostGIS SQL (`ST_Distance`), locks, DB constraints | repository integration test (PostGIS Testcontainers) | add with first PostGIS query test |
| `client` read-scope isolation, `driver` trip ownership, HTTP E2E flows, concurrency | application integration test (`@SpringBootTest` + PostGIS Testcontainers) | add with first E2E test |
| Cross-module event publication (`tracking` → `eta`) | Spring Modulith `@ApplicationModuleTest` + `Scenario` | add with first event listener test |

Never test PostGIS queries against H2 (`docs/adr/0001-stack-technologiczny.md`).

When the first database integration test is added, split Gradle tests into fast unit/slice tests (`./gradlew test`, no Docker) and `@Tag("integration")` tests (`./gradlew integrationTest`, wired into `./gradlew check`, running with `-Duser.timezone=UTC`).

## 2. Authentication in tests

- Web slices authenticate with `jwt()` from `spring-security-test` while loading the real security configuration so `401`/`403` and role rules (`dispatcher`, `driver`, `client`) are genuinely exercised.
- Application integration tests send signed test JWTs so the Resource Server decoder and filters run as in production.
- A real Keycloak container is used only where Keycloak-specific behavior is under test.
- Never fake a `403` by stubbing a service to throw `AccessDeniedException`.

## 3. Determinism

- **Time:** Domain logic uses an injected `Clock`, never zero-argument `Instant.now()` or `LocalDateTime.now()`. Tests pass `Clock.fixed(...)`.
- **Identifiers:** Use IDs returned by persistence rather than asserting generated values.
- **No wrapping test transactions:** Integration tests must not run inside `@Transactional` (it hides lazy-loading failures under `open-in-view=false`, commit-time constraints, and after-commit Modulith event listeners). Arrange data via repositories or `JdbcClient` and clean state before each test so an aborted test never leaks state.
- **Containers and context cache:** Share a single PostGIS Testcontainer per cached Spring context and avoid unnecessary `@MockitoBean` variations that multiply contexts.
- **No flakiness:** No `Thread.sleep`, no `@TestMethodOrder`, no shared mutable static state. Flaky tests are bugs: fix or `@Disabled("flaky: #<issue>")` with a tracked issue; never add CI retries.

## 4. Shared test support (`pl.projektgrupowy.logistics.testsupport`)

Add each helper with the first test that needs it, not ahead of time:

| Element | Status | Purpose |
|---|---|---|
| `PostgisTestcontainersConfig` | not yet | Shared PostGIS container as a `@ServiceConnection` bean per Spring context |
| `@WebSliceTest` | not yet | `@WebMvcTest` + production security configuration |
| `@RepositoryIntegrationTest` | not yet | `@DataJpaTest` + PostGIS container + `@Transactional(propagation = NOT_SUPPORTED)` |
| `@ApplicationIntegrationTest` | not yet | `@SpringBootTest(RANDOM_PORT)` + PostGIS container + `@Tag("integration")` |
| `DatabaseCleaner` | not yet | Truncates application tables before each integration test |
| `<Entity>TestData` factories | not yet | Valid defaults for domain entities/records; override only fields relevant to the test |

## 5. Review checklist

- The test can fail if a decision in our code changes.
- Placed in the lowest layer that genuinely verifies the behavior; no stubbed `403`.
- Naming (`should<Result>_when<Condition>`), `// given`, `// when`, `// then`, AssertJ assertions.
- Parameterized tests for data-only variants; formatted JSON text blocks.
- No zero-argument `now()`, no `Thread.sleep`, no `@Transactional` on integration tests, no `@DirtiesContext`, no `@MockBean`.
