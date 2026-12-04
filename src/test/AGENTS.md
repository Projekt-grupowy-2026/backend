# Writing tests

Guiding rule: a test must be able to fail because a decision in our code changed. If it cannot, do not write it.

Tests sit in the same package as the class under test. Shared test helpers belong in `pl.projektgrupowy.logistics.testsupport` and are added with the first test that needs them, not in advance.

## Running tests

- `./gradlew check --no-daemon` — runs all tests (including `ModularityTest`) as executed in CI.
- `./gradlew test --tests 'pl.projektgrupowy.logistics.SomeTest'` — runs a single test class or method.

Integration test tag separation (e.g. `@Tag("integration")` with a dedicated Gradle task) and Testcontainers PostGIS configuration do not exist yet; add them with the first database/integration test rather than wiring unused infrastructure early.

## Test layers and naming

| What | Layer | Class name | Status |
|---|---|---|---|
| Spring Modulith boundaries | `ModularityTest` (`ApplicationModules.verify()`) | `ModularityTest` | exists |
| Domain logic, ETA calculations, status transitions, delay rules, access decisions inside a service | plain unit test (no Spring) | `<Class>Test` | ready |
| Routing, status codes, `@Valid`, Problem Details, `401`/`403`, role policies | web slice (`@WebMvcTest` or project `@WebSliceTest` meta-annotation) | `<Controller>Test` | add meta-annotation with first controller test |
| Custom JPQL/PostGIS SQL, spatial queries (`ST_Distance`), DB constraints | repository integration test against PostGIS Testcontainers | `<Repository>IntegrationTest` | add with first PostGIS query test |
| Client read-scope isolation, multi-step HTTP flows, concurrency, idempotency | application integration test (`@SpringBootTest` + PostGIS Testcontainers) | `<Subject>IntegrationTest`, `<Flow>FlowIntegrationTest` | add with first E2E flow test |
| Cross-module event publication (`tracking` → `eta`) | Spring Modulith `@ApplicationModuleTest` + `Scenario` | `<Module>ModuleIntegrationTest` | add with first event listener test |

Never use H2 to test PostGIS queries (`docs/adr/0001-stack-technologiczny.md`). A test that touches PostgreSQL/PostGIS uses Testcontainers and ends in `IntegrationTest`; never configure an ad-hoc datasource or bare `@SpringBootTest` without a shared container setup.

## Unit tests

- Use `@ExtendWith(MockitoExtension.class)` with no Spring context and strict stubbing.
- Mock injected collaborators (repositories, other modules' public APIs, external clients); never mock entities, DTOs, records, or value objects.
- Use `verify(...)` only for observable side effects that are the behavior itself (e.g. event published), never as the sole assertion.

## Web slice tests

- Load the real security configuration so `401`/`403` and role policies (`dispatcher`, `driver`, `client`) are tested through Spring Security, not bypassed.
- Assert HTTP responses with `MockMvcTester` and authenticate with `jwt()` from `spring-security-test`.
- Never produce a `403` by stubbing a service to throw `AccessDeniedException`.
- Variants that differ only in role or invalid input belong in one `@ParameterizedTest`. Expect one concrete HTTP status per case.

## Integration tests

- Enforce and test read-scope isolation for the `client` role (a client cannot read another client's delivery or trip status) and driver ownership (a driver can only submit GPS/events for their assigned trip).
- Do not test Spring Data derived query methods in isolation; write repository integration tests for custom JPQL, native PostGIS SQL, locks, and DB constraints.
- Do not wrap integration tests in `@Transactional` (it hides lazy-loading errors, constraint violations on commit, and after-commit Modulith event listeners) and avoid `@DirtiesContext`.
- Arrange data via repositories or `JdbcClient`, never `TestEntityManager`. Clean state before each integration test rather than after so an aborted test never leaks state.
- Avoid adding extra `@MockitoBean` combinations that fragment Spring's test context cache.
- Use a real Keycloak container only when testing Keycloak-specific behavior; otherwise authenticate integration tests with signed test JWTs.

## Determinism: time and identifiers

- Never call zero-argument `Instant.now()` or `LocalDateTime.now()` in tests; pass a fixed `Clock` (`Clock.fixed(...)`).
- Use IDs returned by persistence rather than asserting generated ID values.
- No `Thread.sleep`, no `@TestMethodOrder`, no shared mutable static state. For async Modulith events use `Scenario` or Awaitility (when added).
- A flaky test is a bug: fix it or mark `@Disabled("flaky: #<issue>")` linked to a GitHub issue. Never add CI retries to hide flakiness.

## Style and assertions

- Test method names: `should<Result>_when<Condition>`, English, no `@DisplayName`. One behavior per test; group related methods with `@Nested`.
- Structure tests with `// given`, `// when`, `// then` (or `// when & then` for exception assertions). No other comments except one short English sentence explaining a non-obvious *why*.
- Use `@ParameterizedTest(name = "{0}")` with a short case description first when cases differ only in data.
- Write JSON payloads as formatted `"""` text blocks and compare JSON responses leniently where order or extra metadata is not under test.
- Prefer AssertJ assertions (`assertThat(...)`). For collections, assert deterministic ordering (`ORDER BY`) or use `containsExactlyInAnyOrder`.
- Use Spring Boot 4's `@MockitoBean` / `@MockitoSpyBean`, never the removed `@MockBean` / `@SpyBean`.

## Do not test

Getters, setters, record accessors, `equals`/`hashCode`, derived query methods in isolation, framework mechanics (`@Transactional`, `@PreAuthorize` wiring itself), trivial 1:1 mappers, plain DTO Jackson serialization, isolated `@Configuration` classes, or tests whose only assertion is `verify(repository).save(any())`.
