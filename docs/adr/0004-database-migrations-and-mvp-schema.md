# ADR 0004: Migracje bazy danych i początkowy model MVP

- **Status:** Accepted
- **Data:** 2026-12-10

## Kontekst

ADR 0001 wybiera PostgreSQL 18, PostGIS 3.7, Hibernate Spatial oraz modularny monolit Spring Modulith z modułami `access`, `planning`, `tracking` i `eta`. Schemat musi obsługiwać uczestników, plany tras, punkty trasy, przypisania kierowców, realizacje przejazdów, historię GPS i wyniki ETA dla poszczególnych kroków.

Pełna lista tabel, kolumn, indeksów i ograniczeń jest dokumentacją rozwijaną niezależnie od decyzji architektonicznych i znajduje się w `docs/architecture/database.md`. Niniejszy ADR zapisuje decyzje, które powinny być stabilne dla MVP.

## Decyzja

### 1. Migracje i zarządzanie schematem

- Stosujemy **Flyway z wersjonowanymi migracjami SQL**.
- Migracje aplikacyjne są przechowywane w `src/main/resources/db/migration/`, z prefiksem modułu w nazwie pliku.
- Migracje są dopisywane, a nie edytowane po wdrożeniu do współdzielonego środowiska.
- Hibernate działa z `ddl-auto: validate`; nie tworzy ani nie aktualizuje schematu.
- Rozszerzenie PostGIS musi być dostępne przed uruchomieniem migracji. Obecny bootstrap Dockera już je włącza.
- Tabela Spring Modulith `event_publication` otrzymuje jawną migrację Flyway. Nie polegamy na automatycznym tworzeniu schematu przez starter przy `ddl-auto: validate`. DDL odpowiada wersji `spring-modulith-starter-jpa` używanej w projekcie (`2.2.0`, zgodnie z [ADR 0005](0005-aktualizacja-spring-boot-4-2.md)); test integracyjny potwierdza start aplikacji oraz zapis i oznaczanie publikacji zdarzeń.

### 2. Podział migracji między moduły

Dla MVP pozostaje jeden katalog migracji Flyway i jedna historia migracji. Migracje są oznaczane prefiksem właściciela modułu (`access`, `planning`, `tracking`, `eta`). Odrębne katalogi i niezależne harmonogramy migracji per moduł nie są wprowadzane.

Spring Modulith może dokumentować i weryfikować granice modułów, ale nie zastępuje centralnej kolejności migracji bazy. Jeden katalog upraszcza uruchamianie, rollback operacyjny i odtwarzanie środowisk w pojedynczej bazie PostgreSQL.

### 3. Model domenowy i integralność

- `route_plan` przechowuje status planu (`DRAFT`, `ASSIGNED`) oraz planowany czas rozpoczęcia. Model planu zawiera również nazwę i czas punktu początkowego oraz końcowego.
- `participant` przechowuje `display_name`, aby API nie musiało pobierać nazwy wyświetlanej z dostawcy tożsamości przy każdym odczycie.
- `trip_execution` wskazuje `route_assignment` kluczem obcym. Nie duplikuje identyfikatora kierowcy; kierowca jest ustalany przez przypisanie.
- Dla jednego przypisania może istnieć najwyżej jedna aktywna realizacja przejazdu. Unikalność jest egzekwowana indeksem częściowym dla realizacji, których status nie jest `COMPLETED`.
- Odwołanie przypisania blokuje utworzenie nowej realizacji, ale nie anuluje automatycznie realizacji już rozpoczętej. Aktywny przejazd może zostać zakończony przez dotychczas przypisanego kierowcę; odwołanie nie zmienia historii.
- Spójność typu kroku jest egzekwowana w bazie przez klucz obcy złożony: `route_segment` może wskazywać wyłącznie `route_step` typu `SEGMENT`, a `route_stop` wyłącznie krok typu `STOP`.
- ETA jest przechowywane per krok, z kluczem obejmującym `trip_execution_id` i `route_step_id`; nie używamy pojedynczego rekordu `trip_eta` na cały przejazd.

### 4. Tabela publikacji zdarzeń

`event_publication` jest tabelą infrastrukturalną Spring Modulith. Jej migracja jest utrzymywana w centralnym katalogu Flyway, ale schemat i semantyka tabeli muszą odpowiadać wersji biblioteki. Nie wolno traktować jej jako tabeli domenowej ani modyfikować jej w kodzie modułów biznesowych.

## Rozważane warianty

- **Flyway i SQL — wybrane.** Pozwala jawnie kontrolować typy PostGIS, indeksy i ograniczenia.
- **Liquibase — odrzucony dla MVP.** Nie daje istotnej przewagi przy SQL-first schemacie PostgreSQL.
- **Generowanie schematu przez Hibernate — odrzucone.** Nie jest źródłem prawdy dla ręcznie przeglądanych migracji PostGIS.
- **Osobne migracje uruchamiane niezależnie przez każdy moduł — odrzucone dla MVP.** Zwiększają złożoność kolejności i diagnostyki bez korzyści w pojedynczym wdrożeniu i jednej bazie.

## Konsekwencje

- Szczegółowy model tabel, kolumn, kluczy obcych, indeksów i typów SQL jest utrzymywany w `docs/architecture/database.md`.
- Pierwsze migracje tworzą tabele w kolejności zależności: `access`, `planning`, `tracking`, `eta`, a także tabelę `event_publication` zgodną z używaną wersją Spring Modulith.
- Testy integracyjne bazy korzystają z obrazu PostgreSQL z PostGIS, a nie z H2.
- Test uruchomieniowy musi weryfikować, że Flyway tworzy kompletny schemat przed walidacją Hibernate.
