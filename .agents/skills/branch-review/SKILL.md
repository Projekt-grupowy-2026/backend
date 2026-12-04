---
name: branch-review
description: Use when the user asks for a comprehensive review of the current branch, a PR, or a diff in Projekt-grupowy-2026/backend — optimality, regressions, database and PostGIS query efficiency, code standards, PII/location leaks, module boundaries, security and client/driver isolation, and test quality (e.g. "zrób kompleksowe review brancha", "review this PR before merge").
---

# Branch review

A review is a list of verified defects, each with evidence, plus an explicit statement of what was checked and found clean. The repository already encodes most rules in `AGENTS.md` and `docs/`; this skill says where to look and what to look for, not what the rules are.

## 1. Scope

1. `git fetch origin`. Current branch: diff `git diff $(git merge-base origin/main HEAD)` (commits and working tree); `git status` for untracked files. PR: `gh pr view <n> --json baseRefName,headRefName`, then inspect it in a separate worktree (never in the user's checkout) and diff against its base.
2. Intent: extract the issue number from the branch name (`<type>/<n>-…`) → `gh issue view <n> -R Projekt-grupowy-2026/backend`; no number → ask. A regression is behaviour that differs from `main` and was not requested by the issue.
3. Context: `AGENTS.md`, `docs/README.md`, `docs/adr/0001-stack-technologiczny.md`, every ADR and `docs/architecture/*.md` file the changed area touches, and `src/test/AGENTS.md` when tests changed.
4. Start `./gradlew check --no-daemon` in the background. Its result goes into the report; if it cannot run, say so.

Read each changed file in full, not only the hunks, and grep the callers of every changed public method yourself.

## 2. Triage and delegation

Classify the change before reviewing; the class decides whether to use subagents.

**Scale** — count only changed lines under `src/main` (`git diff --stat <base> -- src/main`). A module is a top-level package under `pl.projektgrupowy.logistics` (`access`, `planning`, `tracking`, `eta`); a migration counts toward the module that owns its table. **S** — one module and up to ~150 lines; **M** — up to two modules and up to ~800 lines; **L** — anything larger.

**Risk** is **high** when the diff touches any of: authentication or authorization (Keycloak JWT, roles), `client` read-scope or `driver` trip-ownership isolation, database migrations or PostGIS spatial queries, code that stores/returns/logs personal data or live GPS coordinates, a module's public API or events (`tracking` → `eta`), transactions, concurrency, or locking. Otherwise **low**.

| Class | Delegation |
|---|---|
| S, low | none — review inline |
| S, high | inline, plus one independent subagent on the high-risk area as a second look |
| M/L, low | one subagent per changed module |
| M/L, high | one subagent per high-risk area; one subagent per module for the rest of that module |

A subagent gets one concrete problem or one module, never the whole diff; when one module's share exceeds ~400 lines, split it by package or concern.

Each subagent prompt must include: the files or diff range, the dimensions from section 3 it covers, the docs to read (ADR and `docs/architecture/` paths), and the output contract — findings with severity, `file:line`, evidence, and fix, or "nothing found" with what it checked. Launch independent subagents in parallel. You keep the cross-module view, verification (section 4), and final verdict; a subagent's finding is a lead, not a verified result.

## 3. Dimensions

Go through all eight. For each, either report findings or list what you checked.

| Dimension | Look for |
|---|---|
| **Optimality** | a simpler or cheaper approach to the same issue; needless work, repeated PostGIS/ETA recalculation, poor algorithmic cost; over-engineering (speculative abstractions, unrequested configurability, code the task did not need per `AGENTS.md`) |
| **Correctness and regressions** | changed callers not updated; changed API contract (status, error format, JSON shape); code depending on an unaccepted/proposed ADR; new behaviour without a test; `ModularityTest` (`ApplicationModules.verify()`) still passes |
| **Database, PostGIS, and transactions** | `docs/architecture/database.md`: merged migration edited, entity mapping out of line with schema, coordinates stored as `latitude`/`longitude` or JSON instead of `geography(Point, 4326)` / `geography(LineString, 4326)`. Queries: repository call or lazy to-many access inside a loop/mapper (N+1); lazy access outside a transaction (`open-in-view=false`); whole entity loaded where `existsBy…`/projection suffices; unbounded list (e.g. GPS history) without pagination or limit; new `WHERE`/FK/`ORDER BY`/spatial column without an index (GiST for PostGIS); save in a loop instead of batch; missing lock or `@Version` for concurrent updates. Transactions: `@Transactional` in a controller or on a self-invoked method; external calls inside a transaction; listener logic assuming the publisher's transaction (`@ApplicationModuleListener` runs after commit in a new transaction) |
| **Standards** | `AGENTS.md` rules: injected `Clock` (no zero-arg `now()`), comment rules, canonical English domain names (`route plan`, `segment`, `stop`, `trip execution`, `dispatcher`, `driver`, `client`), no unused imports/code left behind, no AI attribution |
| **PII and location exposure** | entities, records, request bodies, JWTs, or driver GPS history leaked in logs (`toString()` of records included); user input echoed in error details; entity returned directly from a controller or DTO exposing more fields than the role needs; tokens in URLs; vehicle location or trip details exposed to an unauthorized `client` or another `driver` |
| **Module boundaries** | every rule in `docs/architecture/modules.md`: one-way DAG (`access` ← `planning` ← `tracking` ← `eta`), access only to another module's root-package API (never `internal`), reference other modules' entities by ID only (no cross-module JPA associations), reactions through `@ApplicationModuleListener` via the event publication registry, no cycles |
| **Security and compliance** | JWT issuer, `logistics-backend` audience, and signature validation not weakened; endpoints require authentication by default (public endpoints explicitly listed); controller role policies (`dispatcher`, `driver`, `client`) enforced without trusting client-supplied IDs; `client` read-scope enforced in backend queries (never role-only); `driver` can only submit GPS/events for their assigned trip; `@Valid` on request payloads; no string-built SQL; no secrets in code or config; safe CORS/actuator exposure; OWASP API Security Top 10 (BOLA first) |
| **Tests** | anything on the "Do not test" list in `src/test/AGENTS.md` (framework mechanics, derived queries, getters, 1:1 mappers); PostGIS tested against H2 instead of Testcontainers; same behaviour asserted redundantly at two layers; integration test where a unit test suffices; `@Transactional` or `@DirtiesContext` on integration tests; new `@MockitoBean` combinations fragmenting context cache; missing test for new behaviour or fixed bug |

## 4. Verify every finding

Before reporting a finding, confirm it against the code: open the cited line, check the case is not already handled elsewhere (a caller, a filter, a DB constraint, a test), and for a regression show the `main` behaviour (`git show <base>:<path>`). Anything you could not confirm goes under **Questions**, not findings.

## 5. Report

In the user's language, in this order:

1. **Verdict** — one line: `merge`, `merge after fixes`, or `do not merge`, and why.
2. **Scope** — scale, risk with the areas that made it high, subagents used.
3. **Build** — result of `./gradlew check --no-daemon` (or why it did not run).
4. **Findings** — table, most severe first: `#`, severity (`blocker` / `major` / `minor`), dimension, `file:line`, defect, evidence, fix.
5. **Questions** — unverified suspicions and intent ambiguities.
6. **Checked, clean** — one line per dimension with nothing found, naming what was checked.

No praise, no restated diff, no findings without a `file:line`.
