# ADR 0002: Protokół przesyłania lokalizacji i konwencje API

- **Status:** Accepted
- **Data:** 2026-12-10

## Kontekst

Backend jest źródłem prawdy dla planów tras, realizacji przejazdów, pozycji pojazdów i ETA. Aplikacja mobilna okresowo wysyła pozycję GPS i prędkość, a aplikacja dyspozytora odczytuje pozycje do monitorowania tras. Stos technologiczny opisano w [ADR 0001](0001-stack-technologiczny.md).

MVP wymaga prostego, bezstanowego kanału przesyłania lokalizacji oraz odczytu danych przez polling. Zdarzenie domenowe `VehiclePositionRecorded` musi identyfikować konkretną realizację przejazdu, a nie tylko plan trasy: jedna trasa może być realizowana wielokrotnie.

## Decyzja

### Transport i przesyłanie lokalizacji

Dla MVP stosujemy **HTTP REST z JSON przez HTTPS**.

- Aplikacja mobilna wysyła próbkę przez `POST /api/v1/trips/{tripId}/locations`.
- Aplikacja dyspozytora pobiera ostatnią próbkę przez `GET /api/v1/trips/{tripId}/locations/latest` i odświeża widok przez polling.
- Backend ustala uczestnika na podstawie tokenu JWT z Keycloak. Klient nie może przekazywać identyfikatora kierowcy jako danych autoryzacyjnych.
- Backend sprawdza, czy uwierzytelniony kierowca jest przypisany do wskazanej realizacji przejazdu.
- Zdarzenie `VehiclePositionRecorded` zawiera `tripId` zamiast `routeId`, a także identyfikator kierowcy, czas pomiaru, współrzędne i prędkość. Jest to konieczne, ponieważ jedna trasa może być realizowana wielokrotnie. Zdarzenie jest publikowane dopiero po zapisaniu pozycji.
- Częstotliwość wysyłania GPS musi być krótsza niż próg uznania pozycji za nieaktualną. Wartości są konfigurowalne; wartości domyślne i klucze konfiguracji opisano w `docs/architecture/eta.md`.
- Próbka lokalizacji zawiera stan udostępniania (`sharingState`), który backend zapisuje i zwraca razem z pozycją. W MVP nie wprowadzamy osobnego endpointu do zmiany tego stanu.

WebSocket i Server-Sent Events nie są wykorzystywane w MVP. Polling jest wystarczający dla założeń projektu i ogranicza złożoność połączeń, ponawiania transmisji oraz autoryzacji.

### Konwencje API

- **Wersjonowanie:** wszystkie endpointy aplikacji używają prefiksu `/api/v1`. Zmiana niekompatybilna wymaga nowej wersji ścieżki.
- **Zasoby:** nazwy zasobów są małymi literami i w liczbie mnogiej, a identyfikatory występują w segmentach ścieżki.
- **Identyfikatory:** identyfikatory zasobów mają format UUID.
- **JSON:** nazwy pól zapisujemy w `camelCase`, wartości enum wielkimi literami; nieznane pola w żądaniach są odrzucane (`fail-on-unknown-properties: true`, odpowiedź `400 MALFORMED_REQUEST`).
- **Czas:** znaczniki czasu są przesyłane jako ISO 8601 / RFC 3339 z jawnym przesunięciem strefy; preferowany jest UTC z `Z`. W bazie używamy `TIMESTAMPTZ`. Próbki lokalizacji z `recordedAt` wykraczającym w przyszłość ponad `tracking.future-timestamp-tolerance` (domyślnie `5s`) są odrzucane (`400 VALIDATION_ERROR`).
- **Współrzędne:** wejściowy punkt może być przekazany jako `latitude` i `longitude` w układzie WGS 84. W bazie jest mapowany na PostGIS `geography(Point, 4326)`.
- **Uwierzytelnianie:** chronione endpointy wymagają tokenu Bearer JWT z Keycloak, z walidacją wystawcy i audience `logistics-backend`. Role `dispatcher`, `driver` i `client` pochodzą z Keycloak. Kontrola roli nie zastępuje sprawdzenia właściciela zasobu.
- **Status planu trasy:** plan ma status `DRAFT` albo `ASSIGNED`. Szczegółowy cykl życia realizacji przejazdu i kroków (`PLANNED → IN_PROGRESS → COMPLETED`), w tym warunek zakończenia przejazdu, opisuje dokument domenowy `docs/architecture/domain.md`; nie jest on częścią tego ADR.
- **Odpowiedzi:** błędy są zwracane jako `application/problem+json` zgodnie z RFC 9457. Odpowiedź tworząca zasób używa `201 Created`, a poprawne usunięcie bez treści odpowiedzi — `204 No Content`.

### Kody błędów

| Kod | Znaczenie |
|---|---|
| `400` | Niepoprawny format żądania lub wartość pola |
| `401` | Brak, niepoprawność lub wygaśnięcie tokenu |
| `403` | Brak wymaganej roli albo dostępu do zasobu |
| `404` | Zasób nie istnieje lub nie jest widoczny dla wywołującego |
| `409` | Operacja jest sprzeczna z aktualnym stanem zasobu |
| `422` | Żądanie jest poprawne składniowo, ale narusza regułę domenową |
| `500` | Nieoczekiwany błąd serwera; bez ujawniania stosu wywołań i sekretów |

## Rozważane warianty

- **REST — wybrany.** Pasuje do okresowych wysyłek z aplikacji mobilnej i odczytów pollingowych.
- **WebSocket — odrzucony dla MVP.** Wprowadza obsługę cyklu życia połączeń, reconnect i odświeżania autoryzacji.
- **Server-Sent Events — odrzucony dla MVP.** Nie rozwiązuje problemu wysyłania GPS z urządzenia mobilnego, a polling jest wystarczający.

## Konsekwencje

- Zespół mobilny i frontendowy implementuje komunikację na podstawie jednego kontraktu OpenAPI w `docs/api/openapi.yaml`.
- Zdarzenie `VehiclePositionRecorded` oraz jego konsumenci muszą używać `tripId`; nie wolno wyprowadzać identyfikatora realizacji wyłącznie z `routeId`.
- Backend musi weryfikować przypisanie kierowcy do realizacji przejazdu przy zapisie GPS.
- Konfiguracja klienta i backendu musi zachowywać relację: interwał wysyłania GPS < próg świeżości pozycji.
- Ewentualne przejście na kanał push wymaga osobnej decyzji ADR.
