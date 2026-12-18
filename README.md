# backend

Serwer aplikacji logistycznej – centralny element systemu wspomagającego planowanie i monitorowanie transportu.

## Za co odpowiada

- Przechowywanie planów tras (odcinki i postoje) oraz danych transportowych.
- Odbieranie lokalizacji GPS i prędkości z aplikacji mobilnej kierowcy.
- Aktualizowanie statusów realizacji tras, odcinków i postojów.
- Obliczanie przewidywanego czasu przyjazdu (ETA) do kolejnych punktów trasy.
- Udostępnianie danych aplikacji webowej (dyspozytor, klient) i mobilnej (kierowca) poprzez API.
- Kontrola dostępu – klient widzi wyłącznie informacje o swoim przejeździe.

## Powiązane repozytoria

- [frontend](https://github.com/Projekt-grupowy-2026/frontend) – aplikacja webowa dla dyspozytora i klienta.
- [mobile-app](https://github.com/Projekt-grupowy-2026/mobile-app) – aplikacja mobilna dla kierowcy.

## Dokumentacja

Szczegółowy opis roli repozytorium w projekcie znajduje się w katalogu [`docs/`](docs/).

## Stack technologiczny

[ADR 0001](docs/adr/0001-stack-technologiczny.md), [ADR 0005](docs/adr/0005-aktualizacja-spring-boot-4-2.md): Gradle, Java 25, Spring Boot 4.2.x, PostgreSQL 18 z PostGIS, Keycloak, Spring Modulith 2.2.x.

## Uruchomienie lokalne (runbook)

### Wymagania

- JDK 25 (Gradle sam wybierze toolchain; `java -version` powinno pokazać 25).
- Docker z Docker Compose v2.
- `curl` i `jq` (do pobrania tokenu przez `docker/keycloak/token.sh`).

### 1. Infrastruktura

```bash
docker compose up -d --build --wait
```

Startuje PostgreSQL 18 + PostGIS na `127.0.0.1:5432` (bazy `logistics` i `keycloak`) oraz Keycloak 26.8 na `http://localhost:8280` (realm `logistics`, konsola admina: `admin` / `admin`).

### 2. Aplikacja

```bash
./gradlew bootRun
```

Aplikacja nasłuchuje na `http://localhost:8080`. `spring-boot-docker-compose` podłącza ją do bazy z `compose.yaml`, migracje Flyway (`V1`–`V5`) uruchamiają się automatycznie przy starcie, Hibernate waliduje schemat (`ddl-auto: validate`), a JWT są weryfikowane względem `http://localhost:8280/realms/logistics` (inny adres: zmienna `KEYCLOAK_ISSUER_URI`).

Dla lokalnego frontendu (CORS dla `http://localhost:3000` i `http://localhost:5173`) oraz Swagger UI uruchom aplikację z profilem `local`:

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun
```

### 3. Healthcheck (bez tokenu)

```bash
curl -s http://localhost:8080/actuator/health
curl -s http://localhost:8080/actuator/health/liveness
curl -s http://localhost:8080/actuator/health/readiness
```

Oczekiwana odpowiedź: `{"status":"UP"}`. To jedyne endpointy dostępne bez tokenu; pozostałe zwracają `401`.

### 4. Chroniony endpoint (smoke test)

```bash
TOKEN=$(./docker/keycloak/token.sh dispatcher1)
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/me
```

Oczekiwana odpowiedź: `{"subject":"…","roles":["DISPATCHER"]}`. Bez nagłówka `Authorization` serwer zwraca `401`.

Użytkownicy testowi (hasło = nazwa użytkownika): `dispatcher1`, `driver1`, `driver2`, `client1`, `client2`. Dla aplikacji mobilnej: `./docker/keycloak/token.sh driver1 mobile-app`.

### 5. Testy i formatowanie

```bash
./gradlew check --no-daemon
```

### 6. Sprzątanie

```bash
docker compose down -v
```

Usuwa kontenery i wolumeny; przy następnym `up` baza i realm Keycloaka zostaną zaimportowane od nowa.

### Najczęstsze problemy

| Objaw | Przyczyna i rozwiązanie |
|---|---|
| `401` mimo tokenu | Token wygasł (pobierz nowy) albo `iss` w tokenie nie zgadza się z `KEYCLOAK_ISSUER_URI`. Token musi być pobrany przez `http://localhost:8280`. |
| `403` | Użytkownik nie ma wymaganej roli realmu (`dispatcher`, `driver`, `client`). |
| Port `5432` lub `8280` zajęty | Ustaw `POSTGRES_PORT` lub `KEYCLOAK_PORT` przed `docker compose up`. |
| Błąd walidacji schematu przy starcie | Nieaktualny wolumen lokalnej bazy — wykonaj `docker compose down -v` i uruchom ponownie `docker compose up -d --build --wait`. |
