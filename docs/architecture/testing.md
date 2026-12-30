# Testing strategy and rules

Single source of truth for writing and reviewing tests in `Projekt-grupowy-2026/backend`.

Guiding rule: a test must be able to fail because a decision in our code changed. If it cannot, do not write it.

Tests sit in the same package as the class under test. Shared test helpers belong in `pl.projektgrupowy.logistics.testsupport` and are added with the first test that needs them, not in advance.

## 1. Layers and naming

| What | Layer | Class name | Status |
|---|---|---|---|
| Spring Modulith boundaries and allowed dependencies | `ModularityTest` (`ApplicationModules.verify()`) | `ModularityTest` | exists |
| Default-deny `@RestController` security policy (`@PreAuthorize("denyAll()")` + per-handler `@PreAuthorize`) | plain architectural unit test (no Spring) | `ControllerSecurityPolicyTest` | exists |
| Domain logic, ETA calculations, delay rules, status transitions, service-level access decisions | plain unit test (no Spring) | `<Class>Test` | exists |
| Routing, status codes, `@Valid` binding, Problem Details, `401`/`403`, role policies, OpenAPI exposure (`OpenApiExposureTest`) | web slice (`@WebMvcTest` / `@WebSliceTest`) | `<Controller>Test` | exists |
| Custom JPQL / native PostGIS SQL (`ST_Distance`), locks, DB constraints | repository integration test (PostGIS Testcontainers) | `<Repository>IntegrationTest` | exists |
| `driver` trip/route ownership, `client` isolation (post-MVP for `client` delivery endpoints), HTTP E2E flows, concurrency, idempotency | application integration test (`@SpringBootTest` + PostGIS Testcontainers) | `<Subject>IntegrationTest`, `<Scope>IsolationIntegrationTest`, `<Flow>FlowIntegrationTest` | exists |
| Cross-module event publication (`planning` → `tracking` → `eta`, e.g. `TripCreated`, `VehiclePositionRecorded`) | `@ApplicationIntegrationTest` + `Awaitility` (or `@ApplicationModuleTest` + `Scenario`) | `<Module>ModuleIntegrationTest` | exists (`EtaModuleIntegrationTest`) |

Never use H2 to test PostGIS queries (`docs/adr/0001-stack-technologiczny.md`): H2 does not implement PostGIS spatial types or functions. A test touching PostgreSQL/PostGIS uses Testcontainers and ends in `IntegrationTest`; never configure an ad-hoc datasource or bare `@SpringBootTest` without a shared container setup.

Gradle splits tests into fast Docker-free unit/slice tests (`./gradlew test`, excluding `@Tag("integration")`) and PostGIS Testcontainers integration tests (`./gradlew integrationTest`, including `@Tag("integration")` and running with `-Duser.timezone=UTC`, wired into `./gradlew check`).

## 2. Unit tests

- Use `@ExtendWith(MockitoExtension.class)` with no Spring context and strict stubbing.
- Mock injected collaborators (repositories, other modules' public APIs, external clients); never mock entities, DTOs, records, or value objects.
- Use `verify(...)` only for observable side effects that are the behavior itself (e.g. event published), never as the sole assertion.

## 3. Web slice tests and controller security

- Every production `@RestController` must declare `@PreAuthorize("denyAll()")` at the class level and an explicit `@PreAuthorize(...)` policy on every request-mapping handler method (`@RequestMapping`, `@GetMapping`, `@PostMapping`, `@PutMapping`, `@PatchMapping`, `@DeleteMapping`). `ControllerSecurityPolicyTest` enforces this convention and verifies `@EnableMethodSecurity` is enabled.
- Load the real security configuration so `401`/`403` and role policies (`dispatcher`, `driver`, `client`) are tested through Spring Security, not bypassed.
- Assert HTTP responses with `MockMvcTester` and authenticate with `jwt()` from `spring-security-test`.
- Never produce a `403` by stubbing a service to throw `AccessDeniedException` — that checks nothing.
- Variants that differ only in role or invalid input belong in one `@ParameterizedTest`. Expect one concrete HTTP status per case.

## 4. Integration tests

- Cover `client` read-scope isolation (a client cannot access dispatcher/driver endpoints or read another client's delivery or trip status) and `driver` trip/route ownership (a driver only sees their own assigned routes and can only submit GPS/events for their assigned trip) through the full HTTP API + PostGIS in dedicated `*IsolationIntegrationTest` suites (for example `PlanningAccessIsolationIntegrationTest`).
- Do not test Spring Data derived query methods in isolation; write repository integration tests for custom JPQL, native PostGIS SQL, locks, and DB constraints.
- Never wrap integration tests in `@Transactional` (it hides lazy-loading failures under `open-in-view=false`, defers DB constraints and `@Version` checks, and prevents after-commit Spring Modulith listeners from firing) and avoid `@DirtiesContext`.
- Arrange data via repositories or `JdbcClient`, never `TestEntityManager`. Clean state before each integration test rather than after so an aborted test never leaks state.
- Share one PostGIS container per cached Spring context and avoid unnecessary `@MockitoBean` variations that fragment Spring's test context cache.
- Authenticate integration tests with signed test JWTs; use a real Keycloak container only where Keycloak-specific behavior is under test.

## 5. Determinism

- Pass `Clock.fixed(...)` to domain code under test; never rely on zero-argument `Instant.now()` / `LocalDateTime.now()`.
- Use IDs returned by persistence rather than asserting generated ID values.
- No `Thread.sleep`, no `@TestMethodOrder`, no shared mutable static state. For async Modulith events use `Scenario` or `Awaitility` (as in `EtaModuleIntegrationTest`).
- A flaky test is a bug: fix it or mark `@Disabled("flaky: #<issue>")` linked to a GitHub issue. Never add CI retries to hide flakiness.

## 6. Style and assertions

- Method names: `should<Result>_when<Condition>`, English, no `@DisplayName`. One behavior per test; group related methods with `@Nested`.
- Structure tests with `// given`, `// when`, `// then` (or `// when & then` for exception assertions).
- Use `@ParameterizedTest(name = "{0}")` with a short case description first when cases differ only in data.
- Write JSON payloads as formatted `"""` text blocks and compare JSON responses leniently where order or extra metadata is not under test.
- Prefer AssertJ (`assertThat(...)`). For collections, assert deterministic ordering (`ORDER BY`) or use `containsExactlyInAnyOrder`.
- Use Spring Boot 4's `@MockitoBean` / `@MockitoSpyBean`, never `@MockBean` / `@SpyBean`.

## 7. Do not test (and no coverage threshold)

Do not test getters, setters, record accessors, `equals`/`hashCode`, derived query methods in isolation, framework mechanics (`@Transactional`, `@PreAuthorize` wiring itself), trivial 1:1 mappers, plain DTO Jackson serialization, isolated `@Configuration` classes, or tests whose only assertion is `verify(repository).save(any())`.

No numeric coverage threshold is enforced because it rewards low-value tests; quality is judged by whether domain rules, PostGIS queries, Modulith events, and `client`/`driver` isolation are covered at the right layer.

## 8. Shared test support (`pl.projektgrupowy.logistics.testsupport`)

| Element | Status | Purpose |
|---|---|---|
| `PostgisTestcontainersConfig` | ready | Shared PostGIS (`postgis/postgis:18-3.7`) container as a `@ServiceConnection` bean per Spring context |
| `@WebSliceTest` | ready | `@WebMvcTest` + production security configuration (`SecurityConfiguration`, `SecurityContextCurrentParticipant`, fallback `JwtDecoder`) |
| `@RepositoryIntegrationTest` | ready | `@DataJpaTest` + PostGIS container + `@Tag("integration")` + `@Transactional(propagation = NOT_SUPPORTED)` + `@AutoConfigureTestDatabase(replace = NONE)` + automatic `DatabaseCleaner` |
| `@ApplicationIntegrationTest` | ready | `@SpringBootTest(RANDOM_PORT)` + PostGIS container + `@Tag("integration")` + automatic `DatabaseCleaner` |
| `DatabaseCleaner` | ready | Truncates application and event tables in `public` before each integration test (skips empty schema, `spatial_ref_sys`, and `flyway_schema_history`) |
| `<Entity>TestData` factories | not yet | Valid defaults for domain entities/records; override only fields relevant to the test |

## 9. Review checklist

- The test can fail if a decision in our code changes.
- Placed in the lowest layer that genuinely verifies the behavior; no stubbed `403`.
- Naming (`should<Result>_when<Condition>`), `// given`, `// when`, `// then`, AssertJ assertions.
- Parameterized tests for data-only variants; formatted JSON text blocks.
- No zero-argument `now()`, no `Thread.sleep`, no `@Transactional` on integration tests, no `@DirtiesContext`, no `@MockBean`.
- Every `@RestController` declares `@PreAuthorize("denyAll()")` at the class level and an explicit `@PreAuthorize(...)` on every handler method (`ControllerSecurityPolicyTest` passes).
- New `client`- or `driver`-scoped endpoints verify cross-user isolation in a `*IsolationIntegrationTest`.
