---
name: github-issue
description: Create a GitHub issue in Projekt-grupowy-2026/backend using the repo task template and add it to GitHub Project #2 (backend). Use when the user asks to add, create, or file a task, issue, ticket, bug, or ADR decision for the backend repository.
---

# Create a GitHub issue for Projekt-grupowy-2026/backend

Always write the issue in **English**, even when the conversation is in Polish.
Use domain terminology from `docs/README.md` and `docs/adr/0001-stack-technologiczny.md` (e.g. `route plan`, `segment`, `stop`, `trip execution`, `dispatcher`, `driver`, `client`).
Before creating, search for a duplicate: `gh issue list -R Projekt-grupowy-2026/backend --search "<keywords>" --state all`.

## 1. Verify before you write

Do not file a claim you have not checked. Cite a source for every factual statement in **Context**:
code as `src/main/java/pl/projektgrupowy/logistics/.../File.java:123`, decisions as `docs/adr/NNNN-*.md`,
and system responsibilities as `docs/README.md` (§n).
If you cannot verify something, say so in the issue instead of asserting it.

## 2. Fill the template

Same shape as `.github/ISSUE_TEMPLATE/task.md` — keep the three headings and their order:

```markdown
### Summary

<One sentence: what needs to happen and why>

### Context

<Background — what's true today, why it's a problem, relevant references>

### Acceptance Criteria

- [ ] <Concrete, verifiable condition>
- [ ] <...>
```

Rules for the body:
- **Summary** — one sentence, imperative, no restating the title.
- **Context** — what exists today with references, why it matters, and any dependency
  on another issue (`Depends on #12`; another repo as `Projekt-grupowy-2026/frontend#12`).
  Mention the estimate and risk when known (`Estimate: 1-2 days. Risk: low.`).
- **Acceptance Criteria** — checkboxes only, each one independently verifiable by
  someone who did not write the issue. No "consider …", no "investigate …".
  For a `decision` issue the criterion is the ADR reaching `Accepted` status.
- Title: imperative, sentence case, no trailing period, no `[BUG]`-style prefixes.
- No AI attribution or generated-by markers anywhere in the issue.

## 3. Create it and add to Project #2

```bash
url=$(gh issue create -R Projekt-grupowy-2026/backend \
  --title "<imperative title>" \
  --body-file <file with the filled template> \
  --label "<area>,<type>[,security]" \
  [--milestone "<milestone>"])
item=$(gh project item-add 2 --owner Projekt-grupowy-2026 --url "$url" --format json -q .id)
```

Then set `Status` (`Ready` for current-stage unblocked work, `Backlog` for future/blocked work),
`Priority`, and `Size` on the project item. Look up current IDs with:
- `gh project view 2 --owner Projekt-grupowy-2026 --format json -q .id`
- `gh project field-list 2 --owner Projekt-grupowy-2026 --format json`

Edit each field with:

```bash
gh project item-edit --project-id <project id> --id "$item" \
  --field-id <field id> --single-select-option-id <option id>
```

Fixed vocabulary — do not invent new labels.

Area labels (one per issue):

| Area label | Scope |
|------------|-------|
| `module:access` | Keycloak `sub` mapping, roles, and read-scope enforcement (`access` module) |
| `module:planning` | Route plans, segments, stops, and driver assignments (`planning` module) |
| `module:tracking` | Trip lifecycle, GPS/speed ingestion, history, stop events (`tracking` module) |
| `module:eta` | ETA calculation and delay indicators (`eta` module) |
| `infra` | Build, Gradle, CI, Docker Compose, migrations, cross-cutting configuration |
| `documentation` | Docs, ADR housekeeping, OpenAPI contracts, README, agent instructions |

Type labels (one per issue, plus `security` when relevant):

| Type label | Use for |
|------------|---------|
| `bug` | Broken or wrong behaviour that exists today |
| `improvement` | Working today, should be better |
| `feature` | Does not exist yet |
| `decision` | A choice to make and record as an ADR before dependent code |
| `security` | Add alongside another type for authz, data exposure, or access-scope enforcement |

Milestones follow the 8-week MVP plan (`Stage 1 — ...` through `Stage 8 — ...`).
List existing milestones with `gh api repos/Projekt-grupowy-2026/backend/milestones -q '.[].title'`,
pick an existing one, or omit it if post-MVP.

Project fields:
- **Status**: `Ready` (current stage, unblocked), `Backlog` (later stage or blocked), `In progress`, `In review`, `Done`.
- **Priority**: `Urgent` only for a live data/security exposure, `High` for work that blocks the current stage, `Medium` for planned MVP work, `Low` for work blocked behind larger stages.
- **Size**: `XS` (<0.5 day), `S` (0.5-1 day), `M` (1-2 days), `L` (2-3 days), `XL` (split if possible).

## 4. Report back

Return the issue number and URL. Do not paste the full body back into chat.
