# backend

Serwer aplikacji logistycznej – centralny element systemu wspomagającego planowanie i monitorowanie transportu.

## Za co odpowiada

W zakresie **MVP**:
- Przechowywanie planów tras (odcinki i postoje) oraz danych transportowych.
- Przypisanie trasy do kierowcy oraz zarządzanie cyklem życia przejazdu i kolejnych kroków (`PLANNED` → `IN_PROGRESS` → `COMPLETED`).
- Odbieranie próbek lokalizacji GPS, prędkości i stanu udostępniania (`sharingState`) z aplikacji mobilnej kierowcy (`POST /api/v1/trips/{tripId}/locations`).
- Udostępnianie ostatniej znanej lokalizacji (`GET /api/v1/trips/{tripId}/locations/latest`) oraz monitorowanie przejazdów przez dyspozytora.
- Obliczanie przewidywanego czasu przyjazdu (ETA) dla każdego kroku trasy (z inicjalizacją wpisów `UNKNOWN` przez zdarzenie `TripCreated` po utworzeniu przejazdu `PLANNED`).
- Uwierzytelnianie Keycloak JWT i kontrola ról (`dispatcher`, `driver`, `client` — w MVP rola `client` istnieje w Keycloak i jest odrzucana `403 Forbidden` na endpointach dyspozytora i kierowcy).

W zakresie **post-MVP (pełna aplikacja)**:
- Dedykowany panel i endpointy klienta (`client` widzi wyłącznie własne dostawy).
- Historia lokalizacji GPS (`GET /trips/{id}/locations`).
- Czas zdarzenia `occurredAt` do synchronizacji po krótkotrwałej utraty połączenia (offline).
- Cofanie przypisania kierowcy (`revoke`).
- Dedykowane typy postojów (np. przystanek autobusowy `BUS_STOP`) oraz routing po sieci drogowej.

Pełny podział zakresu projektu opisuje [docs/zakres-systemu.md](docs/zakres-systemu.md), a harmonogram wdrożenia — [docs/plan-realizacji-mvp.md](docs/plan-realizacji-mvp.md).

## Powiązane repozytoria

- [frontend](https://github.com/Projekt-grupowy-2026/frontend) – aplikacja webowa dla dyspozytora i klienta.
- [mobile-app](https://github.com/Projekt-grupowy-2026/mobile-app) – aplikacja mobilna dla kierowcy.

## Dokumentacja

Szczegółowy opis roli repozytorium w projekcie znajduje się w katalogu [`docs/`](docs/):

- [docs/zakres-systemu.md](docs/zakres-systemu.md) – bazowy zakres MVP oraz pełnej aplikacji.
- [docs/plan-realizacji-mvp.md](docs/plan-realizacji-mvp.md) – 8-etapowy plan i harmonogram realizacji MVP.

## Stack technologiczny

[ADR 0001](docs/adr/0001-stack-technologiczny.md), [ADR 0005](docs/adr/0005-aktualizacja-spring-boot-4-2.md): Gradle, Java 25, Spring Boot 4.2.x, PostgreSQL 18 z PostGIS, Keycloak 26.8.4-2, Spring Modulith 2.2.x.

## Uruchomienie lokalne (runbook)

### Wymagania

- JDK 25 (Gradle sam wybierze toolchain; `java -version` powinno pokazać 25).
- Docker z Docker Compose v2.
- `curl` i `jq` (do pobrania tokenu przez `docker/keycloak/token.sh`).

### 1. Infrastruktura

```bash
docker compose up -d --build --wait
```

Startuje PostgreSQL 18 + PostGIS na `127.0.0.1:5432` (bazy `logistics` i `keycloak`) oraz Keycloak `26.8.4-2` na `http://localhost:8280` (realm `logistics`, konsola admina: `admin` / `admin`).

### 2. Aplikacja

```bash
./gradlew bootRun
```

Aplikacja nasłuchuje na `http://localhost:8080`. `spring-boot-docker-compose` podłącza ją do bazy z `compose.yaml`, migracje Flyway (`V1`–`V8`) uruchamiają się automatycznie przy starcie, Hibernate waliduje schemat (`ddl-auto: validate`), a JWT są weryfikowane względem `http://localhost:8280/realms/logistics` (inny adres: zmienna `KEYCLOAK_ISSUER_URI`).

Dla lokalnego frontendu (CORS dla `http://localhost:3000` i `http://localhost:5173`) oraz Swagger UI uruchom aplikację z profilem `local`:

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun
```

> **Uwagi o walidacji i logowaniu:** Deserializacja JSON odrzuca nieznane pola (`spring.jackson.deserialization.fail-on-unknown-properties: true`, błąd `400 MALFORMED_REQUEST`), a próbki GPS z `recordedAt` wybiegającym w przyszłość ponad `tracking.future-timestamp-tolerance` (`5s`) zwracają `400 VALIDATION_ERROR`. Błędy domenowe i walidacyjne są logowane w ustrukturyzowanej postaci na poziomie `WARN` (`event=domain_error ...`) bez PII, współrzędnych GPS i tokenów JWT.

---

## Uruchomienie demonstracyjne (profil `local,demo`)

Profil `demo` służy do prezentacji i testów integracyjnych systemu. Automatycznie i idempotentnie zasila bazę danych danymi testowymi przy starcie aplikacji (Scenariusz A: Port Gdańsk A → Magazyn B → Magazyn C → Port Gdańsk A; Scenariusz B: linia autobusowa Gdańsk → Sopot → Gdynia). Dane są wstawiane w sposób bezpieczny przy wielokrotnym restarcie (brak duplikatów). Profil ten nie uruchamia się samoczynnie bez wyraźnego włączenia.

### Krok po kroku:

1. **Czysty start infrastruktury od zera:**
   *(Jeśli masz już lokalny wolumen Docker z wcześniejszego uruchomienia, wykonaj jednorazowo `docker compose down -v`, aby ponownie zaimportować realm Keycloak z deterministycznymi UUID użytkowników deweloperskich.)*
   ```bash
   docker compose up -d --build --wait
   ```

2. **Uruchomienie backendu z profilem demo, Swaggerem i CORS:**
   ```bash
   SPRING_PROFILES_ACTIVE=local,demo ./gradlew bootRun
   ```

3. **Demonstracja za pomocą `curl` (krok po kroku):**

   Pobierz tokeny dostępu dla dyspozytora i kierowcy:
   ```bash
   TOKEN_DISPATCHER=$(./docker/keycloak/token.sh dispatcher1 frontend-web)
   TOKEN_DRIVER=$(./docker/keycloak/token.sh driver1 mobile-app)
   ```

   1. **Pobranie listy kierowców oraz wstępnie zseedowanych tras demonstracyjnych:**
      `DemoDataSeeder` zasila bazę dokładnymi UUID użytkowników z realmu Keycloak (`driver1` — `Jan Nowak` przypisany do Scenariusza A, `driver2` — `Piotr Zielinski` przypisany do Scenariusza B), dzięki czemu `/api/v1/drivers` od razu zawiera obu kierowców bez wcześniejszego wywoływania `/api/v1/me`, a `driver1` widzi Scenariusz A (zaś `driver2` Scenariusz B) na `/api/v1/driver/routes`.
      ```bash
      curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/drivers | jq
      curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/routes | jq
      curl -s -H "Authorization: Bearer $TOKEN_DRIVER" http://localhost:8080/api/v1/driver/routes | jq
      DRIVER_ID=$(curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/drivers | jq -r '.[] | select(.displayName == "Jan Nowak") | .id')
      ```

   2. **Utworzenie nowej trasy oraz przypisanie kierowcy (`driver1`, automatycznie tworzy przejazd `PLANNED`):**
      ```bash
      ROUTE_ID=$(curl -s -X POST -H "Authorization: Bearer $TOKEN_DISPATCHER" -H "Content-Type: application/json" \
        -d '{
          "name": "Demo Route Express",
          "plannedStartAt": "2026-12-29T12:00:00Z",
          "points": [
            {"pointType": "START", "name": "Gdansk depot", "location": {"latitude": 54.352, "longitude": 18.6466}},
            {"pointType": "STOP", "name": "Sopot stop", "location": {"latitude": 54.4416, "longitude": 18.5601}, "stopType": "UNLOADING", "plannedDurationSeconds": 600},
            {"pointType": "END", "name": "Gdynia terminal", "location": {"latitude": 54.5189, "longitude": 18.5302}}
          ]
        }' \
        http://localhost:8080/api/v1/routes | jq -r '.id')

      TRIP_ID=$(curl -s -X POST -H "Authorization: Bearer $TOKEN_DISPATCHER" -H "Content-Type: application/json" \
        -d "{\"driverParticipantId\":\"$DRIVER_ID\"}" \
        http://localhost:8080/api/v1/routes/$ROUTE_ID/assignments | jq -r '.tripId')
      ```

   3. **Rozpoczęcie przejazdu:**
      ```bash
      curl -s -X POST -H "Authorization: Bearer $TOKEN_DRIVER" http://localhost:8080/api/v1/trips/$TRIP_ID/start | jq
      ```

   4. **Wysyłanie próbek GPS (włączenie oraz wyłączenie udostępniania pozycji) i sprawdzenie ostatniej lokalizacji:**
      *(Ścisły JSON zgodny z kontraktem OpenAPI — brak nieznanych pól i czas `recordedAt` w granicach `tracking.future-timestamp-tolerance`.)*
      ```bash
      NOW=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
      curl -s -X POST -H "Authorization: Bearer $TOKEN_DRIVER" -H "Content-Type: application/json" \
        -d "{\"recordedAt\":\"$NOW\",\"position\":{\"latitude\":54.400,\"longitude\":18.600},\"speedKmh\":50.0,\"sharingState\":\"ENABLED\"}" \
        http://localhost:8080/api/v1/trips/$TRIP_ID/locations | jq

      NOW=$(date -u +"%Y-%m-%dT%H:%M:%SZ")
      curl -s -X POST -H "Authorization: Bearer $TOKEN_DRIVER" -H "Content-Type: application/json" \
        -d "{\"recordedAt\":\"$NOW\",\"position\":{\"latitude\":54.410,\"longitude\":18.610},\"speedKmh\":0.0,\"sharingState\":\"DISABLED\"}" \
        http://localhost:8080/api/v1/trips/$TRIP_ID/locations | jq

      curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/trips/$TRIP_ID/locations/latest | jq
      curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/trips | jq
      ```

   5. **Rozpoczęcie i zakończenie wszystkich kroków/postojów trasy, sprawdzenie szczegółów oraz ETA:**
      ```bash
      for STEP_ID in $(curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/trips/$TRIP_ID | jq -r '.steps[].execution.stepId'); do
        curl -s -X POST -H "Authorization: Bearer $TOKEN_DRIVER" http://localhost:8080/api/v1/trips/$TRIP_ID/steps/$STEP_ID/start | jq
        curl -s -X POST -H "Authorization: Bearer $TOKEN_DRIVER" http://localhost:8080/api/v1/trips/$TRIP_ID/steps/$STEP_ID/finish | jq
      done

      curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/trips/$TRIP_ID | jq
      curl -s -H "Authorization: Bearer $TOKEN_DISPATCHER" http://localhost:8080/api/v1/trips/$TRIP_ID/eta | jq
      ```

   6. **Zakończenie przejazdu (po ukończeniu wszystkich kroków z `steps[]`):**
      ```bash
      curl -s -X POST -H "Authorization: Bearer $TOKEN_DRIVER" http://localhost:8080/api/v1/trips/$TRIP_ID/finish | jq
      ```

4. **Czysty reset środowiska po demonstracji:**
   ```bash
   docker compose down -v
   ```

---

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
