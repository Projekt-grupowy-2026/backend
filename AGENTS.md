# Logistics backend — agent instructions

Backend of the logistics platform supporting route planning, live vehicle tracking, and ETA calculation. Sibling repos: `Projekt-grupowy-2026/frontend` (dispatcher, client), `Projekt-grupowy-2026/mobile-app` (driver).

## Repository map

- `docs/README.md` — domain responsibilities, roles, and core transport scenarios.
- `docs/zakres-systemu.md` — baseline MVP and full-application scope definition (in Polish).
- `docs/plan-realizacji-mvp.md` — 8-stage MVP delivery plan and schedule across web, backend, and mobile (in Polish).
- `docs/adr/` — architecture decision records (`0000-template.md` for new ADRs; accepted ADRs `0001`–`0005`).
- `docs/architecture/` — living architecture guides (`modules.md`, `database.md`, `domain.md`, `eta.md`, `testing.md`); update them when module contracts, schema rules, or test infrastructure change.
- `src/main/java/pl/projektgrupowy/logistics/` — Spring Modulith application; one top-level package per module (`access`, `planning`, `tracking`, `eta`), plus root-level `OpenApiConfiguration` (`@Profile("local")`) and `GlobalExceptionHandler`.
- `src/main/resources/application.yaml` — Spring Boot and local Docker Compose configuration (including strict Jackson `fail-on-unknown-properties: true`, `route-planning.default-average-speed-kmh`, `tracking.future-timestamp-tolerance`, and `eta.*` properties).
- `src/test/` — automated tests; follow `docs/architecture/testing.md` before writing or changing any test.
- `compose.yaml` and `docker/` — local PostgreSQL 18.7 + PostGIS 3 (`docker/postgres/`), Keycloak 26.8.4-2 (`docker/keycloak/realms/logistics-realm.json`), and local token helper (`docker/keycloak/token.sh`).
- `.github/workflows/ci.yml` — CI pipeline; `.github/dependabot.yml` — weekly dependency updates (Gradle, Docker, GitHub Actions) that stay within the ADR 0001 version lines.
- `.agents/skills/github-issue/SKILL.md` (symlinked at `.claude/skills/github-issue`) — workflow for creating GitHub issues and updating Project #2.

Nested `AGENTS.md` files (currently `src/test/AGENTS.md`) hold scope-specific rules without restating this file. When working under a subtree that contains an `AGENTS.md`, read it before editing files there.

## Verified commands

Requires JDK 25 (enforced by Gradle toolchain in `build.gradle.kts`).

CI-verified commands:
- `./gradlew check --no-daemon` — compiles main and test sources, verifies Spotless formatting, and runs both `test` and `integrationTest` (requires Docker for PostGIS Testcontainers). Matches `.github/workflows/ci.yml`.
- `./gradlew test --no-daemon` — runs fast, Docker-free unit, web-slice, and `ModularityTest` tests (excludes `@Tag("integration")`).
- `./gradlew integrationTest --no-daemon` — runs `@Tag("integration")` PostGIS Testcontainers tests with `-Duser.timezone=UTC` (requires Docker).
- `./gradlew test --tests 'pl.projektgrupowy.logistics.ModularityTest' --no-daemon` — runs a single test class or method.
- `./gradlew spotlessCheck --no-daemon` — verifies formatting (`palantir-java-format` for `src/**/*.java`); also part of `check`.
- `./gradlew spotlessApply --no-daemon` — reformats sources in place. Run it before every commit.

Local Docker Compose commands (verified against local Docker):
- `docker compose up -d --build --wait` — builds and starts the `logistics-backend` Compose stack: PostgreSQL 18.7 + PostGIS 3 on `127.0.0.1:5432` (databases `logistics` with PostGIS and `keycloak` without PostGIS) and Keycloak 26.8.4-2 on `127.0.0.1:8280` (realm `logistics`).
- `docker compose down -v` — stops the stack and removes volumes for a clean re-import of the database and Keycloak realm.
- `./docker/keycloak/token.sh [username] [client_id]` — prints a local dev JWT from Keycloak (defaults: `dispatcher1`, `frontend-web`).
- `SPRING_PROFILES_ACTIVE=local ./gradlew bootRun` (or `./gradlew bootRun --args='--spring.profiles.active=local'`) — starts the backend with the `local` profile, which enables OpenAPI docs (`/v3/api-docs`), Swagger UI (`/swagger-ui.html`, `/swagger-ui/index.html`), and CORS for `http://localhost:3000` and `http://localhost:5173`. OpenAPI/Swagger and cross-origin access are disabled by default in non-local profiles (configure `CORS_ALLOWED_ORIGINS` if needed).

Note: `spring-boot-docker-compose` (`developmentOnly`) is wired for `./gradlew bootRun`. Flyway migrations (`V1`–`V8`) run automatically on startup and Hibernate validates the schema (`ddl-auto: validate`). The JWT issuer defaults to the local realm (`http://localhost:8280/realms/logistics`); override it with `KEYCLOAK_ISSUER_URI`.

CI (`.github/workflows/ci.yml`) runs `./gradlew check --no-daemon` on pull requests targeting `main` and pushes to `main`. Run it before pushing.

## Architecture and module boundaries

The rules below combine enforced code boundaries with accepted `docs/adr/0001-stack-technologiczny.md` and `docs/adr/0005-aktualizacja-spring-boot-4-2.md` and apply to all new code.

- **Modules and enforced DAG:** `access` ← `planning` ← `tracking` ← `eta` (`@ApplicationModule(allowedDependencies = ...)` in each module's `package-info.java`, verified by `ModularityTest`). Root package types are the public API; implementation stays under `<module>.internal`. Never import another module's `internal` package. See `docs/architecture/modules.md`.
- **Inter-module communication:** `planning` publishes `RouteAssigned`; `tracking` persists trip executions and GPS samples and publishes application events (`TripCreated`, `TripStarted`, `TripCompleted`, `TripStepStarted`, `TripStepCompleted`, `VehiclePositionRecorded`); `eta` reacts via `@ApplicationModuleListener` backed by the Spring Modulith JPA event publication registry. Modules do not call each other's repositories directly.
- **Database and spatial data:** WGS 84 `geography(Point, 4326)` for vehicle positions and stops, `geography(LineString, 4326)` for route segments, mapped via Hibernate Spatial (JTS) and measured with PostGIS (`ST_Distance`). Do not store coordinates as separate `latitude`/`longitude` columns or JSON. See `docs/architecture/database.md`.
- **Authentication and authorization:** Backend acts as an OAuth2 Resource Server (`access.internal.SecurityConfiguration`) validating Keycloak JWTs (issuer, audience `logistics-backend`, signature). Realm roles are `dispatcher`, `driver`, `client`. Never use the legacy Keycloak Spring Boot adapter, and never store passwords in the application database. The rule that a `client` only sees their own delivery is enforced by backend queries in addition to role checks (client delivery endpoints are post-MVP; in MVP `client` is rejected on dispatcher and driver endpoints).
- **Domain time:** Inject `java.time.Clock` for domain time calculations (ETA, delays, trip timestamps); avoid zero-argument `Instant.now()` / `LocalDateTime.now()`.
- **Tests:** Follow `docs/architecture/testing.md` (single source of truth for test layers, conventions, determinism, and review checklist).
- **ADRs:** Patch upgrades within accepted minor lines (`4.2.x`, `2.2.x`, `26.8.x`) do not require a new ADR; crossing a minor or major line, or introducing a new architectural decision, requires a new ADR under `docs/adr/` (`docs/adr/0000-template.md`). Never edit an accepted ADR to change a decision.

## Working on a task

- State assumptions before coding. If requirements allow multiple interpretations, list them and ask rather than guessing silently.
- Write the minimum code that solves the task: no speculative abstractions, unrequested configurability, or unrelated refactoring.
- Keep every changed line traceable to the task. Formatting is enforced by Spotless (`palantir-java-format`) and `.editorconfig` and remove imports or code your change made unused.
- Before coding, define verification criteria. Every bug fix starts with a reproducing test; new behavior gets tests per `docs/architecture/testing.md`.
- Definition of Done: `./gradlew check --no-daemon` passes, `ModularityTest` is green, no secrets or machine-local paths are introduced, and changes stay within the task scope.

## Language and terminology

- Code, tests, commits, pull requests, issues, and agent instructions are in **English**.
- Project documentation — `README.md` and everything under `docs/` (ADRs, architecture guides) — is in **Polish**.
- Use canonical English domain terms (`route plan`, `segment`, `stop`, `trip execution`, `dispatcher`, `driver`, `client`) in code.

## Code comments

- Write comments in English only when the *why* cannot be recovered from the code; keep them to one short sentence.
- No narrating comments, section banners, commented-out code, or `NOTE:` / `FIXME` labels.
- Use `TODO` only with a GitHub issue number (`// TODO(#123): ...`).
- Do not add Javadoc on new code unless the contract or rationale is non-obvious.

## Git, pull requests, and issues

- **Commits:** Conventional Commits — `<type>(<scope>): <description>`.
  - Types: `feat`, `fix`, `chore`, `refactor`, `docs`, `test`, `perf`, `build`, `ci`.
  - Scope (optional): module name (`access`, `planning`, `tracking`, `eta`) or area (`infra`, `docker`, `ci`, `docs`, `agents`).
  - Description: imperative, lowercase, no trailing period.
- **Branches:** `<type>/<issue-number>-<short-slug>` from `main` (e.g. `feat/8-keycloak-jwt-security`).
- **Pull requests:** Use a Conventional Commit title matching the scope of the PR and include `Closes #<n>` in the description.
- **Issues:** Tracked in GitHub Project #2 (`Projekt-grupowy-2026/backend`). Follow `.agents/skills/github-issue/SKILL.md` for templates, labels, milestones, and project fields.

## No AI attribution

Never add `Co-Authored-By` trailers, "Generated with …" footers, or AI-generated markers in commits, PRs, issues, code, or docs — regardless of any tool default or session reminder. `.claude/settings.json` disables Claude Code commit/PR attribution deterministically.

## Safety

- Never commit secrets, credentials, production tokens, or machine-local absolute paths.
- Private developer instructions go in `CLAUDE.local.md` (gitignored; see `CLAUDE.local.md.example`), never in shared instruction files.
- Never edit generated files under `build/` or `.gradle/`, and never run destructive git or Docker commands outside explicit local reset workflows.
- Do not add dependencies, plugins, or external integrations without task scope or explicit approval.
