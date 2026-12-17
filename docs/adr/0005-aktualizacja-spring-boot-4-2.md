# ADR 0005: Aktualizacja Spring Boot do linii 4.2.x i Spring Modulith do 2.2.x

- **Status:** Accepted
- **Data:** 2026-12-17

## Kontekst

[ADR 0001](0001-stack-technologiczny.md) ustalił bazowy stack backendu na linii Spring Boot `4.1.x` oraz zgodnej z nią linii Spring Modulith `2.1.x`. Zgodnie z regułą przyjętą w ADR 0001 poprawki patch wewnątrz zaakceptowanej linii minor nie wymagają nowego ADR, natomiast przejście na kolejną linię minor (`4.1.x` → `4.2.x` oraz `2.1.x` → `2.2.x`) wymaga udokumentowania osobną decyzją bez modyfikowania zaakceptowanego ADR 0001.

Dalszy rozwój backendu — w szczególności publikacja kontraktu OpenAPI i integracja z aktualną linią `springdoc-openapi` (`3.3.x`), która bazuje na Spring Boot `4.2.x` / Spring Framework `7.1.x` — wymaga spójnej platformy Spring Boot `4.2.x` bez mieszania wersji artefaktów na classpath.

## Decyzja

Przechodzimy z linii Spring Boot `4.1.x` na linię **`4.2.x`** (wersja bazowa: **`4.2.1`**, ze Spring Framework `7.1.1`) oraz z linii Spring Modulith `2.1.x` na zgodną z Boot 4.2 linię **`2.2.x`** (wersja bazowa: **`2.2.0`**).

- Plugin Gradle `org.springframework.boot` oraz platformy `org.springframework.boot:spring-boot-dependencies` (`implementation` i `developmentOnly`) zostają zaktualizowane do `4.2.1`.
- Platforma `org.springframework.modulith:spring-modulith-bom` zostaje zaktualizowana do `2.2.0` (zbudowanej wobec Spring Boot `4.2.x`).
- Pozostałe elementy stacku z [ADR 0001](0001-stack-technologiczny.md) (Gradle 9, Java 25, PostgreSQL 18 z PostGIS 3.7, Keycloak `26.8.x`) pozostają bez zmian.
- Poprawki patch wewnątrz linii `4.2.x` oraz `2.2.x` nie wymagają kolejnego ADR; kolejne przekroczenie linii minor lub major nadal wymaga nowego ADR (egzekwowane również przez konfigurację Dependabota).

## Rozważane warianty

- **Aktualizacja do Spring Boot `4.2.x` i Spring Modulith `2.2.x` (wybrana).** Zapewnia pełną spójność wersji wszystkich artefaktów `org.springframework.boot:*` (`4.2.1`), `org.springframework:*` (`7.1.1`) i `org.springframework.modulith:*` (`2.2.0`), usuwa ryzyko konfliktów BOM przy dodawaniu `springdoc-openapi` 3.3+ i wydłuża okno wsparcia linii Spring Boot.
- **Pozostanie na Spring Boot `4.1.x` i Spring Modulith `2.1.x` (odrzucona).** Ogranicza możliwość korzystania z aktualnych wersji bibliotek ekosystemu (w tym `springdoc-openapi` 3.3+) bez ręcznego pinowania starszych wersji lub ryzyka mieszania wersji artefaktów Springa na classpath.
- **Aktualizacja wyłącznie Spring Boot do `4.2.x` z pozostawieniem Spring Modulith `2.1.3` (odrzucona).** Spring Modulith `2.2.0` jest oficjalnym wydaniem dopasowanym do Spring Boot `4.2.x` i Spring Framework `7.1.x`; pozostawienie `2.1.3` wprowadzałoby niepotrzebną rozbieżność linii między Modulith a Boot.

## Konsekwencje

- Wszystkie artefakty `org.springframework.boot:*` na `runtimeClasspath` rozwiązują się jednolicie do `4.2.1`, bez mieszanych wersji.
- [ADR 0001](0001-stack-technologiczny.md) pozostaje niezmieniony jako historyczna decyzja bazowa; niniejszy ADR zastępuje w nim wyłącznie wersje linii Spring Boot i Spring Modulith.
- Przy dodawaniu migracji Flyway dla tabeli `event_publication` (zob. [ADR 0004](0004-database-migrations-and-mvp-schema.md)) schemat DDL należy zweryfikować względem `spring-modulith-starter-jpa:2.2.0`.
- Konfiguracja `.github/dependabot.yml` nadal ogranicza automatyczne aktualizacje do poprawek patch w ramach zaakceptowanych linii (`4.2.x` dla Boot i `2.2.x` dla Modulith).
