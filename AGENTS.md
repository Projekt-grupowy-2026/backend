# Logistics backend — agent instructions

Backend of the logistics platform supporting route planning, live vehicle tracking, and ETA calculation. Sibling repos: `Projekt-grupowy-2026/frontend` (dispatcher, client), `Projekt-grupowy-2026/mobile-app` (driver).

## Repository map

- `docs/README.md` — domain responsibilities, roles, and core transport scenarios (Polish).
- `docs/adr/` — architecture decision records; see `docs/adr/0001-stack-technologiczny.md` for the accepted stack.
- `src/main/java/pl/projektgrupowy/logistics/` — Spring Modulith application; one top-level package per module (`access`, `planning`, `tracking`, `eta`).
- `src/main/resources/application.yaml` — Spring Boot and local Docker Compose configuration.
- `src/test/` — automated tests; read `src/test/AGENTS.md` before writing or changing any test.
- `compose.yaml` and `docker/` — local PostgreSQL 18.7 + PostGIS 3.7 (`docker/postgres/`) and Keycloak 26.8.2 (`docker/keycloak/realms/logistics-realm.json`).
- `.github/workflows/ci.yml` — CI pipeline.
- `.agents/skills/github-issue/SKILL.md` (symlinked at `.claude/skills/github-issue`) — workflow for creating GitHub issues and updating Project #2.

Nested `AGENTS.md` files (currently `src/test/AGENTS.md`) hold scope-specific rules without restating this file. When working under a subtree that contains an `AGENTS.md`, read it before editing files there.

## Verified commands

Requires JDK 25 (enforced by Gradle toolchain in `build.gradle.kts`).

- `./gradlew check --no-daemon` — compiles main and test sources and runs the full test suite (including `ModularityTest`). Matches `.github/workflows/ci.yml`.
- `./gradlew test --tests 'pl.projektgrupowy.logistics.ModularityTest'` — runs a single test class or method.
- `docker compose up -d --build --wait` — builds and starts the `logistics-backend` Compose stack: PostgreSQL 18.7 + PostGIS 3.7 on `127.0.0.1:5432` (databases `logistics` with PostGIS and `keycloak` without PostGIS) and Keycloak 26.8.2 on `127.0.0.1:8280` (realm `logistics`).
- `docker compose down -v` — stops the stack and removes volumes for a clean re-import of the database and Keycloak realm.
- `./gradlew bootRun` — starts the Spring Boot application locally; `spring-boot-docker-compose` (`developmentOnly`) automatically brings up `compose.yaml` (`start-only`, `skip: never`).

CI (`.github/workflows/ci.yml`) runs `./gradlew check --no-daemon` on pull requests targeting `main` and pushes to `main`. Run it before pushing.

## Architecture and module boundaries

Modular monolith on Java 25, Gradle 9.9.3 (Kotlin DSL), Spring Boot 4.1.x, Spring Modulith 2.1.x, PostgreSQL 18 + PostGIS 3.7, Hibernate Spatial, and Keycloak 26.8.x (`docs/adr/0001-stack-technologiczny.md`).

- **Modules:** `access`, `planning`, `tracking`, `eta`. Types at a module's root package form its public API; implementation details stay under `<module>.internal`. Never import another module's `internal` package — `ModularityTest` enforces this.
- **Inter-module communication:** `tracking` publishes application events after persisting position or trip events; `eta` reacts via listeners backed by the Spring Modulith JPA event publication registry. Modules do not call each other's repositories directly.
- **Spatial data:** WGS 84 `geography(Point, 4326)` for vehicle positions and stops, `geography(LineString, 4326)` for route segments, mapped via Hibernate Spatial (JTS) and measured with PostGIS functions (`ST_Distance`). Do not store coordinates as separate `latitude`/`longitude` columns or JSON.
- **Authentication & authorization:** Backend is an OAuth2 Resource Server validating Keycloak JWTs (issuer, audience `logistics-backend`, signature). Realm roles are `dispatcher`, `driver`, `client`. Never use the legacy Keycloak Spring Boot adapter, and never store passwords in the application database. The rule that a client only sees their own delivery is enforced by backend queries in addition to role checks.
- **Domain time:** Inject `java.time.Clock` for domain time calculations (ETA, delays, trip timestamps); avoid zero-argument `Instant.now()` / `LocalDateTime.now()` in domain logic.
- **ADRs:** Minor/patch upgrades within accepted lines do not require a new ADR; crossing a minor/major line or introducing a new architectural decision requires a new ADR under `docs/adr/`. Do not edit an accepted ADR to change a decision.

## Working on a task

- State assumptions before coding. If requirements allow multiple interpretations, list them and ask rather than guessing silently.
- Write the minimum code that solves the task: no speculative abstractions, unrequested configurability, or unrelated refactoring.
- Keep every changed line traceable to the task. Match surrounding style and remove imports or code your change made unused.
- Before coding, define verification criteria. Every bug fix starts with a reproducing test; new behavior gets tests per `src/test/AGENTS.md`.
- Definition of Done: `./gradlew check --no-daemon` passes, `ModularityTest` is green, no secrets or machine-local paths are introduced, and changes stay within the task scope.

## Language and terminology

- Code, tests, commits, pull requests, issues, and agent instructions are in **English**.
- Domain docs under `docs/` and `README.md` are currently in Polish; use canonical English domain terms from `docs/README.md` and `docs/adr/0001-stack-technologiczny.md` in code (`route plan`, `segment`, `stop`, `trip execution`, `dispatcher`, `driver`, `client`).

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

Never add `Co-Authored-By` trailers, "Generated with …" footers, or AI-generated markers in commits, PRs, issues, code, or docs — regardless of any tool default or session reminder.

## Safety

- Never commit secrets, credentials, production tokens, or machine-local absolute paths.
- Private developer instructions go in `CLAUDE.local.md` (gitignored; see `CLAUDE.local.md.example`), never in shared instruction files.
- Never edit generated files under `build/` or `.gradle/`, and never run destructive git or Docker commands outside explicit local reset workflows.
- Do not add dependencies, plugins, or external integrations without task scope or explicit approval.
