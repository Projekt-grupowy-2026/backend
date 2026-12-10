# Model bazy danych MVP

Dokument opisuje szczegółowy model relacyjny wynikający z [ADR 0004](../adr/0004-database-migrations-and-mvp-schema.md). Wszystkie tabele MVP znajdują się w schemacie `public`; logiczny właściciel tabeli jest wskazany w nazwie sekcji. Typy przestrzenne są typu PostGIS `geography` w układzie WGS 84.

## Migracje

- Flyway: `src/main/resources/db/migration/`.
- Nazewnictwo: `V{version}__{module}_{description}.sql`.
- Kolejność zależności: `access`, `planning`, `tracking`, `eta`, a następnie elementy infrastrukturalne wymagane przez Spring Modulith.
- `spring.jpa.hibernate.ddl-auto=validate`.
- Migracje zastosowane we współdzielonym środowisku są niezmienne.
- Rozszerzenie PostGIS jest instalowane przez bootstrap bazy przed uruchomieniem Flyway.

## `access.participant`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `keycloak_subject` | `TEXT` | NOT NULL, UNIQUE; wartość `sub` z JWT |
| `display_name` | `TEXT` | NOT NULL; nazwa wyświetlana uczestnika |
| `created_at` | `TIMESTAMPTZ` | NOT NULL, domyślnie `CURRENT_TIMESTAMP` |

Role pozostają w Keycloak i nie są kopiowane do lokalnej tabeli.

## `planning.route_plan`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `name` | `TEXT` | NOT NULL |
| `status` | `TEXT` | NOT NULL, `DRAFT` lub `ASSIGNED` |
| `planned_start_at` | `TIMESTAMPTZ` | planowany początek; może być NULL do czasu zaplanowania |
| `start_point_name` | `TEXT` | NOT NULL |
| `start_point` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `start_at` | `TIMESTAMPTZ` | planowany/uzgodniony czas początku, NULL jeśli nieustalony |
| `end_point_name` | `TEXT` | NOT NULL |
| `end_point` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `end_at` | `TIMESTAMPTZ` | planowany/uzgodniony czas końca, NULL jeśli nieustalony |
| `created_by_participant_id` | `UUID` | NOT NULL, FK do `participant(id)` |
| `created_at` | `TIMESTAMPTZ` | NOT NULL |
| `updated_at` | `TIMESTAMPTZ` | NOT NULL |

Tworzenie planu przyjmuje listę punktów. Geometria odcinków, odległość i orientacyjny czas są wyznaczane po stronie backendu.

## `planning.route_step`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `route_plan_id` | `UUID` | NOT NULL, FK do `route_plan(id)` ON DELETE CASCADE |
| `sequence_no` | `INTEGER` | NOT NULL, CHECK > 0 |
| `step_type` | `TEXT` | NOT NULL, `SEGMENT` albo `STOP` |
| `(id, step_type)` | — | UNIQUE; cel dla złożonych FK z tabel szczegółowych |
| `(route_plan_id, sequence_no)` | — | UNIQUE |

## `planning.route_segment`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `step_id` | `UUID` | PK; część złożonego FK do `route_step(id, step_type)` |
| `step_type` | `TEXT` | CHECK `step_type = 'SEGMENT'`; część złożonego FK |
| `path` | `GEOGRAPHY(LINESTRING, 4326)` | NOT NULL; odcinek prosty w MVP |
| `planned_distance_m` | `NUMERIC` | NOT NULL, CHECK > 0; wyliczana przez backend |
| `planned_duration_seconds` | `INTEGER` | NOT NULL, CHECK > 0; szacowana przez backend |
| `planned_arrival_at` | `TIMESTAMPTZ` | planowany czas dotarcia, jeśli został wyznaczony |

## `planning.route_stop`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `step_id` | `UUID` | PK; część złożonego FK do `route_step(id, step_type)` |
| `step_type` | `TEXT` | CHECK `step_type = 'STOP'`; część złożonego FK |
| `name` | `TEXT` | NOT NULL |
| `location` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `stop_type` | `TEXT` | NOT NULL: `UNLOADING`, `LOADING`, `DRIVER_BREAK`, `OTHER` |
| `planned_start_at` | `TIMESTAMPTZ` | planowany początek postoju, jeśli ustalony |
| `planned_duration_seconds` | `INTEGER` | NOT NULL, CHECK >= 0 |

Złożone klucze obce muszą gwarantować, że rekord `route_segment` wskazuje krok typu `SEGMENT`, a `route_stop` krok typu `STOP`. Samo sprawdzenie w kodzie aplikacji nie wystarcza.

## `planning.route_assignment`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `route_plan_id` | `UUID` | NOT NULL, FK do `route_plan(id)` |
| `driver_participant_id` | `UUID` | NOT NULL, FK do `participant(id)` |
| `assigned_at` | `TIMESTAMPTZ` | NOT NULL |
| `revoked_at` | `TIMESTAMPTZ` | NULL oznacza aktywne przypisanie |

Indeks częściowy UNIQUE na `route_plan_id WHERE revoked_at IS NULL` ogranicza plan do jednego aktywnego przypisania w MVP. Indeks na `driver_participant_id` wspiera pobieranie tras kierowcy.

## `tracking.trip_execution`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `route_assignment_id` | `UUID` | NOT NULL, FK do `route_assignment(id)` |
| `status` | `TEXT` | NOT NULL: `PLANNED`, `IN_PROGRESS`, `COMPLETED` |
| `started_at` | `TIMESTAMPTZ` | NULL do rozpoczęcia |
| `completed_at` | `TIMESTAMPTZ` | NULL do zakończenia |
| `created_at` | `TIMESTAMPTZ` | NOT NULL |

Nie duplikujemy `driver_participant_id`; kierowca wynika z przypisania. Indeks częściowy UNIQUE na `route_assignment_id WHERE status <> 'COMPLETED'` dopuszcza najwyżej jedną aktywną realizację na przypisanie.

Odwołanie przypisania blokuje nowe realizacje. Nie anuluje automatycznie już rozpoczętej realizacji; ta może zostać dokończona przez dotychczasowego kierowcę.

## `tracking.trip_step_execution`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `trip_execution_id` | `UUID` | NOT NULL, FK do `trip_execution(id)` ON DELETE CASCADE |
| `route_step_id` | `UUID` | NOT NULL, FK do `route_step(id)` |
| `status` | `TEXT` | NOT NULL: `PLANNED`, `IN_PROGRESS`, `COMPLETED` |
| `started_at` | `TIMESTAMPTZ` | NULL do rozpoczęcia |
| `completed_at` | `TIMESTAMPTZ` | NULL do zakończenia |
| `(trip_execution_id, route_step_id)` | — | UNIQUE |

## `tracking.vehicle_position`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `trip_execution_id` | `UUID` | NOT NULL, FK do `trip_execution(id)` ON DELETE CASCADE |
| `position` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `speed_kmh` | `NUMERIC` | NOT NULL, CHECK >= 0 |
| `recorded_at` | `TIMESTAMPTZ` | NOT NULL; czas pomiaru urządzenia |
| `received_at` | `TIMESTAMPTZ` | NOT NULL, domyślnie `CURRENT_TIMESTAMP` |

Indeksy: GiST na `position`; B-tree na `(trip_execution_id, recorded_at DESC)`.

## `eta.trip_step_eta`

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `trip_execution_id` | `UUID` | NOT NULL, FK do `trip_execution(id)` ON DELETE CASCADE |
| `route_step_id` | `UUID` | NOT NULL, FK do `route_step(id)` |
| `estimated_arrival_at` | `TIMESTAMPTZ` | NULL, gdy ETA jest niedostępne lub krok zakończony |
| `delay_minutes` | `INTEGER` | opóźnienie w minutach; nieujemne |
| `delay_status` | `TEXT` | NOT NULL: `ON_TIME`, `DELAYED`, `UNKNOWN`, `NOT_APPLICABLE` |
| `calculated_at` | `TIMESTAMPTZ` | NOT NULL |
| `(trip_execution_id, route_step_id)` | — | PK lub UNIQUE; jeden aktualny wynik na krok przejazdu |

To tabela aktualnych wyników, nie historia wszystkich przeliczeń. Historia ETA jest poza zakresem MVP.

## `event_publication` (Spring Modulith)

Tabela infrastrukturalna Spring Modulith jest tworzona przez jawną migrację Flyway. Jej dokładne kolumny i typy muszą odpowiadać wersji Spring Modulith zdefiniowanej w katalogu zależności projektu. Migracja i test integracyjny powinny być aktualizowane razem z wersją biblioteki.

## Zasady granic modułów

Klucze obce mogą łączyć tabele należące do różnych modułów, ponieważ MVP korzysta z jednej bazy. Kod Java nadal komunikuje się przez publiczne API modułów i identyfikatory; nie tworzy relacji JPA do encji z pakietów `internal` innych modułów. Właściciel modułu kontroluje zapis swoich tabel.
