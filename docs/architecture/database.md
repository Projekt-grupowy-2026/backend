# Model bazy danych MVP

Dokument opisuje szczegółowy model relacyjny wynikający z [ADR 0004](../adr/0004-database-migrations-and-mvp-schema.md). Wszystkie tabele aplikacyjne MVP znajdują się w schemacie `public` bazy `logistics`; logiczny właściciel tabeli jest wskazany w nazwie sekcji. Typy przestrzenne są typu PostGIS `geography` w układzie WGS 84.

## Konwencje dotyczące bazy danych

### Bazy danych

- Aplikacja korzysta z PostgreSQL 18 i PostGIS 3.7, zgodnie z [ADR 0001](../adr/0001-stack-technologiczny.md).
- Instancja PostgreSQL udostępnia dwie oddzielne bazy: `logistics` dla danych aplikacji oraz `keycloak` dla Keycloak.
- Rozszerzenie PostGIS jest instalowane wyłącznie w bazie `logistics`. Baza `keycloak` nie przechowuje danych aplikacyjnych i nie wymaga PostGIS.
- Wszystkie tabele aplikacyjne opisane w tym dokumencie należą do schematu `public` bazy `logistics`.

### Migracje

- Jedynym źródłem prawdy o strukturze bazy są wersjonowane migracje SQL Flyway w `src/main/resources/db/migration/` (obecnie `V1`–`V8` obejmują `event_publication`, `participant`, `planning`, `tracking` oraz `eta`).
- Nazwy migracji mają format `V{version}__{module}_{description}.sql`, np. `V1__access_initial_schema.sql`.
- Migracje są dopisywane, a nie edytowane po zastosowaniu we współdzielonym środowisku.
- Hibernate używa `ddl-auto: validate`; nie tworzy ani nie aktualizuje schematu.
- Rozszerzenie PostGIS jest instalowane przez bootstrap bazy przed uruchomieniem Flyway, czyli przed migracjami tworzącymi kolumny przestrzenne.
- Migracja tabeli `event_publication` musi odpowiadać wersji Spring Modulith i wybranemu starterowi JPA.
- Kolejność zależności: `access`, `planning`, `tracking`, `eta`, a następnie elementy infrastrukturalne wymagane przez Spring Modulith.
- Migracje zastosowane we współdzielonym środowisku są niezmienne.
- Dla MVP stosujemy jeden katalog i jedną historię migracji Flyway.

### Nazewnictwo

- Nazwy tabel, kolumn, ograniczeń i indeksów zapisujemy małymi literami w `snake_case`.
- Nazwy tabel są w liczbie pojedynczej, np. `route_plan`, `trip_execution`, `vehicle_position`.
- Nie używamy słów zarezerwowanych przez PostgreSQL jako nazw tabel i kolumn.
- Klucze główne nazywamy `id`; klucze obce nazywamy od wskazywanego zasobu z sufiksem `_id`, np. `route_plan_id`.
- Ograniczenia nazywamy według wzorców `pk_{table}`, `fk_{table}_{target}`, `uq_{table}_{columns}`, `ck_{table}_{rule}`.
- Indeksy nazywamy według wzorców `idx_{table}_{columns}` lub `uq_{table}_{columns}` dla indeksów unikalnych. Indeksy częściowe mają nazwy opisujące warunek, np. `uq_trip_execution_active_assignment`.

### Typy i czas

- Identyfikatory są typu `UUID`.
- Czas zapisujemy jako `TIMESTAMPTZ`; API przekazuje znaczniki czasu w ISO 8601/RFC 3339.
- Współrzędne i geometrie przechowujemy jako PostGIS `GEOGRAPHY(POINT, 4326)` lub `GEOGRAPHY(LINESTRING, 4326)`, a odległości przestrzenne obliczamy w metrach, np. przez `ST_Distance`.
- Nie przechowujemy współrzędnych jako osobnych kolumn szerokości i długości geograficznej ani jako JSON.
- Kolumny `created_at` mogą mieć domyślną wartość `CURRENT_TIMESTAMP` po stronie bazy.
- Czas domenowy (np. moment rozpoczęcia lub zakończenia przejazdu) jest wyznaczany w aplikacji z użyciem wstrzykniętego `Clock`, a nie przez bezpośrednie wywołanie `Instant.now()` w logice domenowej.
- Wartości wyliczeniowe przechowujemy jako `TEXT` z ograniczeniem `CHECK`; w JPA mapujemy je jako `EnumType.STRING`.

### Własność tabel i granice modułów

- `access` jest właścicielem `participant`.
- `planning` jest właścicielem `route_plan`, `route_step`, `route_segment`, `route_stop` i `route_assignment`.
- `tracking` jest właścicielem `trip_execution`, `trip_step_execution` i `vehicle_position`.
- `eta` jest właścicielem `trip_step_eta`.
- `event_publication` jest tabelą infrastrukturalną Spring Modulith, a nie tabelą domenową.
- Klucze obce mogą łączyć tabele różnych modułów, ponieważ MVP korzysta z jednej bazy. Kod Java komunikuje się przez publiczne API modułów i identyfikatory; nie tworzy relacji JPA do encji z pakietów `internal` innych modułów. Właściciel modułu kontroluje zapis swoich tabel.

## `participant` (moduł `access`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `keycloak_subject` | `TEXT` | NOT NULL, UNIQUE; wartość `sub` z JWT |
| `display_name` | `TEXT` | NOT NULL; nazwa wyświetlana uczestnika |
| `role` | `TEXT` | `NULL` albo `DISPATCHER`, `DRIVER`, `CLIENT`; ostatnio widziana rola aplikacyjna z Keycloak na potrzeby lokalnych zapytań katalogowych (np. `GET /api/v1/drivers`) |
| `created_at` | `TIMESTAMPTZ` | NOT NULL, domyślnie `CURRENT_TIMESTAMP` |

Jedynym źródłem prawdy dla autoryzacji pozostaje token JWT z Keycloak; kolumna `role` przechowuje jedynie ostatnio widzianą rolę aplikacyjną uczestnika, aby zapytania katalogowe nie musiały odpytywać Keycloak.

## `route_plan` (moduł `planning`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `name` | `TEXT` | NOT NULL |
| `status` | `TEXT` | NOT NULL, `DRAFT` lub `ASSIGNED` |
| `planned_start_at` | `TIMESTAMPTZ` | planowany początek; może być NULL do czasu zaplanowania |
| `start_point_name` | `TEXT` | NOT NULL |
| `start_point` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `planned_end_at` | `TIMESTAMPTZ` | planowany czas zakończenia trasy, NULL jeśli nieustalony |
| `end_point_name` | `TEXT` | NOT NULL |
| `end_point` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `created_by_participant_id` | `UUID` | NOT NULL, FK do `participant(id)` |
| `created_at` | `TIMESTAMPTZ` | NOT NULL |
| `updated_at` | `TIMESTAMPTZ` | NOT NULL |

Tworzenie planu przyjmuje listę punktów. Geometria odcinków, odległość i orientacyjny czas są wyznaczane po stronie backendu.

## `route_step` (moduł `planning`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `route_plan_id` | `UUID` | NOT NULL, FK do `route_plan(id)` ON DELETE CASCADE |
| `sequence_no` | `INTEGER` | NOT NULL, CHECK > 0 |
| `step_type` | `TEXT` | NOT NULL, `SEGMENT` albo `STOP` |
| `(id, step_type)` | — | UNIQUE; cel dla złożonych FK z tabel szczegółowych |
| `(route_plan_id, sequence_no)` | — | UNIQUE |

## `route_segment` (moduł `planning`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `step_id` | `UUID` | PK; część złożonego FK do `route_step(id, step_type)` |
| `step_type` | `TEXT` | CHECK `step_type = 'SEGMENT'`; część złożonego FK |
| `path` | `GEOGRAPHY(LINESTRING, 4326)` | NOT NULL; odcinek prosty w MVP |
| `planned_distance_m` | `NUMERIC(12, 2)` | NOT NULL, CHECK > 0; wyliczana przez backend |
| `planned_duration_seconds` | `INTEGER` | NOT NULL, CHECK > 0; szacowana przez backend |
| `planned_arrival_at` | `TIMESTAMPTZ` | planowany czas dotarcia, jeśli został wyznaczony |

## `route_stop` (moduł `planning`)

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

## `route_assignment` (moduł `planning`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `route_plan_id` | `UUID` | NOT NULL, FK do `route_plan(id)` |
| `driver_participant_id` | `UUID` | NOT NULL, FK do `participant(id)` |
| `assigned_at` | `TIMESTAMPTZ` | NOT NULL |
| `revoked_at` | `TIMESTAMPTZ` | NULL oznacza aktywne przypisanie |

Indeks częściowy UNIQUE na `route_plan_id WHERE revoked_at IS NULL` ogranicza plan do jednego aktywnego przypisania w MVP. Indeks na `driver_participant_id` wspiera pobieranie tras kierowcy.

## `trip_execution` (moduł `tracking`)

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

## `trip_step_execution` (moduł `tracking`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `trip_execution_id` | `UUID` | NOT NULL, FK do `trip_execution(id)` ON DELETE CASCADE |
| `route_step_id` | `UUID` | NOT NULL, FK do `route_step(id)` |
| `status` | `TEXT` | NOT NULL: `PLANNED`, `IN_PROGRESS`, `COMPLETED` |
| `started_at` | `TIMESTAMPTZ` | NULL do rozpoczęcia |
| `completed_at` | `TIMESTAMPTZ` | NULL do zakończenia |
| `(trip_execution_id, route_step_id)` | — | UNIQUE |

Indeksy: B-tree `idx_trip_step_execution_route_step_id` na `(route_step_id)`; indeks częściowy UNIQUE `uq_trip_step_execution_active_step` na `(trip_execution_id) WHERE status = 'IN_PROGRESS'` dopuszcza najwyżej jeden aktywny krok na przejazd.

## `vehicle_position` (moduł `tracking`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `trip_execution_id` | `UUID` | NOT NULL, FK do `trip_execution(id)` ON DELETE CASCADE |
| `position` | `GEOGRAPHY(POINT, 4326)` | NOT NULL |
| `speed_kmh` | `NUMERIC(8, 2)` | NOT NULL, CHECK >= 0 |
| `sharing_state` | `TEXT` | NOT NULL, CHECK: `ENABLED` lub `DISABLED`; stan udostępniania lokalizacji przekazany przez klienta w próbce |
| `recorded_at` | `TIMESTAMPTZ` | NOT NULL; czas pomiaru urządzenia |
| `received_at` | `TIMESTAMPTZ` | NOT NULL, domyślnie `CURRENT_TIMESTAMP` |

Indeksy: GiST na `position`; B-tree na `(trip_execution_id, recorded_at DESC, received_at DESC, id DESC)`.

Stan udostępniania (`sharing_state`) jest zapisywany razem z każdą próbką i zwracany w obiekcie lokalizacji przez API; dyspozytor widzi stan z ostatniej próbki.

## `trip_step_eta` (moduł `eta`)

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `trip_execution_id` | `UUID` | NOT NULL, FK do `trip_execution(id)` ON DELETE CASCADE |
| `route_step_id` | `UUID` | NOT NULL, FK do `route_step(id)` ON DELETE CASCADE |
| `estimated_arrival_at` | `TIMESTAMPTZ` | NULL, gdy ETA jest niedostępne lub krok zakończony |
| `delay_minutes` | `INTEGER` | `DELAYED`: dodatnia liczba; `ON_TIME`: `0`; `UNKNOWN` i `NOT_APPLICABLE`: `NULL` |
| `delay_status` | `TEXT` | NOT NULL: `ON_TIME`, `DELAYED`, `UNKNOWN`, `NOT_APPLICABLE` |
| `calculated_at` | `TIMESTAMPTZ` | NOT NULL |
| `(trip_execution_id, route_step_id)` | — | PK (`pk_trip_step_eta`); jeden aktualny wynik na krok przejazdu |

Indeks: B-tree `idx_trip_step_eta_route_step_id` na `(route_step_id)`.

To tabela aktualnych wyników, nie historia wszystkich przeliczeń. Ograniczenie `ck_trip_step_eta_consistency` wymusza zgodność `delay_status`, `estimated_arrival_at` oraz `delay_minutes`: dla `DELAYED` wymagany jest niepusty `estimated_arrival_at` i `delay_minutes > 0`, dla `ON_TIME` niepusty `estimated_arrival_at` i `delay_minutes = 0`, a dla `UNKNOWN` i `NOT_APPLICABLE` oba pola muszą mieć wartość `NULL`. Historia ETA jest poza zakresem MVP.

## `event_publication` (Spring Modulith)

Tabela infrastrukturalna Spring Modulith jest tworzona przez jawną migrację Flyway (`V3__modulith_event_publication.sql`). Dla używanej linii Spring Modulith 2.2.x zawiera:

| Kolumna | Typ | Ograniczenia / znaczenie |
|---|---|---|
| `id` | `UUID` | PK |
| `completion_date` | `TIMESTAMPTZ` | NULL do czasu poprawnego zakończenia obsługi |
| `event_type` | `TEXT` | NOT NULL; typ opublikowanego zdarzenia |
| `listener_id` | `TEXT` | NOT NULL; identyfikator odbiorcy |
| `publication_date` | `TIMESTAMPTZ` | NOT NULL; czas publikacji |
| `serialized_event` | `TEXT` | NOT NULL; zserializowana treść zdarzenia |
| `status` | `TEXT` | NULL; stan publikacji/ponowienia w Spring Modulith 2.x |
| `completion_attempts` | `INTEGER` | NOT NULL, domyślnie `0`; liczba prób obsługi |
| `last_resubmission_date` | `TIMESTAMPTZ` | NULL; czas ostatniego ponowienia |

Tabela i indeksy są utrzymywane przez Flyway, a nie przez moduły domenowe. Przy aktualizacji Spring Modulith należy porównać migrację z DDL dla dokładnej wersji biblioteki i potwierdzić ją testem integracyjnym.

## Zasady granic modułów

Klucze obce mogą łączyć tabele należące do różnych modułów, ponieważ MVP korzysta z jednej bazy. Kod Java nadal komunikuje się przez publiczne API modułów i identyfikatory; nie tworzy relacji JPA do encji z pakietów `internal` innych modułów. Właściciel modułu kontroluje zapis swoich tabel.
