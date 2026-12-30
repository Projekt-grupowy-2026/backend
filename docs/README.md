# Backend – rola w projekcie

## 1. Kontekst

Projekt to aplikacja logistyczna wspomagająca planowanie i realizację transportu. System monitoruje lokalizację pojazdów i na bieżąco aktualizuje przewidywany czas dotarcia (ETA) do kolejnych punktów trasy.

System składa się z trzech elementów:

| Element | Repozytorium | Użytkownicy |
|---|---|---|
| Back-end / serwer | **backend** (to repo) | – |
| Aplikacja webowa | [frontend](https://github.com/Projekt-grupowy-2026/frontend) | dyspozytor (w MVP), klient (post-MVP) |
| Aplikacja mobilna | [mobile-app](https://github.com/Projekt-grupowy-2026/mobile-app) | kierowca |

Backend jest jedynym źródłem prawdy o stanie systemu – obie aplikacje klienckie komunikują się wyłącznie z nim.

## 2. Odpowiedzialności

### 2.1. Przechowywanie danych

- Plany tras – uporządkowana sekwencja **odcinków** i **postojów**.
- Odcinek: punkt początkowy i końcowy, przebieg na mapie (w MVP linia prosta wyznaczana przez backend), dystans [km], planowany czas przejazdu, przewidywana godzina przyjazdu, status realizacji.
- Postój: lokalizacja, planowana godzina rozpoczęcia, planowany czas trwania, rodzaj (w MVP: `UNLOADING`, `LOADING`, `DRIVER_BREAK`, `OTHER`; dedykowane typy postojów jak przystanek autobusowy `BUS_STOP` są **post-MVP (pełna aplikacja)**), status realizacji.
- Użytkownicy i role: `dispatcher`, `driver`, `client` (w MVP realizowane są przepływy dyspozytora i kierowcy; rola `client` istnieje już w Keycloak i jest blokowana na endpointach dyspozytora i kierowcy).
- Przypisania tras do kierowców (cofanie przypisania kierowcy / `revoke` jest **post-MVP (pełna aplikacja)**).
- Historia lokalizacji i prędkości pojazdów (w MVP backend zapisuje próbki i udostępnia ostatnią znaną pozycję przez `GET /api/v1/trips/{tripId}/locations/latest`; endpoint historii lokalizacji GPS `GET /trips/{id}/locations` jest **post-MVP (pełna aplikacja)**).

### 2.2. Odbieranie danych z urządzeń mobilnych

- Przyjmowanie lokalizacji GPS, aktualnej prędkości oraz stanu udostępniania (`sharingState`) z aplikacji kierowcy (`recordedAt`). Obsługa krótkotrwałej utraty połączenia wraz z czasem zdarzenia `occurredAt` dla synchronizacji offline jest **post-MVP (pełna aplikacja)**.
- Przyjmowanie zdarzeń: rozpoczęcie/zakończenie przejazdu oraz rozpoczęcie/zakończenie kolejnego kroku (odcinka lub postoju).

### 2.3. Aktualizacja statusów

- Wyznaczanie aktualnego etapu przejazdu (który odcinek / postój jest w trakcie).
- Zmiana statusów odcinków i postojów na podstawie zdarzeń od kierowcy i pozycji pojazdu.

### 2.4. Obliczanie ETA

- Wyliczanie przewidywanej godziny przyjazdu do każdego kolejnego punktu trasy.
- Ponowne przeliczanie ETA przy każdej aktualizacji pozycji / prędkości.
- Wykrywanie opóźnień względem planu i udostępnianie tej informacji dyspozytorom i klientom.

### 2.5. Udostępnianie danych (API)

Dla **dyspozytora** (via frontend):

- CRUD planów tras, odcinków i postojów.
- Przydzielanie tras kierowcom.
- Lista pojazdów z aktualną pozycją (mapa).
- Statusy przejazdów, ETA i opóźnienia.

Dla **kierowcy** (via mobile-app):

- Pobranie przydzielonego planu trasy.
- Wysyłanie lokalizacji i prędkości.
- Zgłaszanie zdarzeń realizacji (start/koniec trasy, start/koniec postoju).

Dla **klienta / odbiorcy** (via frontend) — **post-MVP (pełna aplikacja)**:

- Panel klienta / dedykowane endpointy dostaw dla roli `client` (status dostawy, ETA, informacja o opóźnieniu).
- W MVP rola `client` istnieje już w Keycloak i jest blokowana (`403 Forbidden`) na endpointach dyspozytora i kierowcy.

### 2.6. Bezpieczeństwo i dostęp

- Uwierzytelnianie użytkowników (Keycloak JWT) i rozróżnianie ról (`dispatcher`, `driver`, `client`).
- Podgląd pozycji kierowcy i szczegółów przejazdu dostępny tylko dla uprawnionych użytkowników (kierowca widzi wyłącznie swoje przypisane trasy i przejazdy).
- Ograniczenie widoczności klienta wyłącznie do własnych dostaw wraz z dedykowanymi endpointami należy do zakresu **post-MVP (pełna aplikacja)**.

## 3. Scenariusze, które backend obsługuje

### A. Transport ciężarowy

Kontener z portu (A) do dwóch magazynów (B, C) i powrót do A. Postoje w B (30 min, rozładunek) i C (20 min, rozładunek). W trakcie przejazdu backend aktualizuje ETA do magazynów; w MVP dyspozytor monitoruje postęp i ETA przez panel webowy, natomiast osobny widok dla pracowników magazynów w roli `client` należy do **post-MVP (pełna aplikacja)**.

### B. Transport autobusowy

Kurs z sekwencją przystanków i godzin odjazdów. Backend monitoruje pozycję autobusu i przy opóźnieniu przelicza ETA dla kolejnych przystanków; dyspozytor śledzi realizację kursu. W MVP postoje używają typu `OTHER`, a dedykowane typy postojów takie jak przystanek autobusowy (`BUS_STOP`) są **post-MVP (pełna aplikacja)**.

### Zakres MVP vs pełna aplikacja (post-MVP)

Celem MVP jest domknięcie jednego kompletnego procesu transportowego (od utworzenia planu trasy przez dyspozytora po zakończenie przejazdu przez kierowcę, z bieżącą pozycją GPS i orientacyjnym ETA). Poniższe funkcje pozostają poza zakresem MVP jako **post-MVP (pełna aplikacja)**:

- panel klienta / endpointy dostaw dla roli `client` (rola `client` istnieje już w Keycloak i jest blokowana na endpointach dyspozytora/kierowcy),
- historia lokalizacji GPS (`GET /trips/{id}/locations`),
- czas zdarzenia `occurredAt` dla synchronizacji offline,
- cofanie przypisania kierowcy (`revoke`),
- dedykowane typy postojów jak przystanek autobusowy (`BUS_STOP`),
- routing po sieci drogowej, dane o natężeniu ruchu, powiadomienia o opóźnieniach i automatyczna optymalizacja tras.

Dokumenty bazowe: [zakres-systemu.md](zakres-systemu.md) (zakres MVP i pełnej aplikacji) oraz [plan-realizacji-mvp.md](plan-realizacji-mvp.md) (8-etapowy plan realizacji MVP).

## 4. Poza zakresem tego repozytorium

- Interfejs użytkownika (webowy → `frontend`, mobilny → `mobile-app`).
- Pobieranie danych z sensorów telefonu (GPS) – odpowiada za to `mobile-app`.

## 5. Do ustalenia

Decyzje bazowe dla MVP zostały już podjęte i opisane w zaakceptowanych ADR-ach oraz kontrakcie OpenAPI:

- Stack technologiczny — ustalony w [ADR 0001](adr/0001-stack-technologiczny.md) i zaktualizowany w [ADR 0005](adr/0005-aktualizacja-spring-boot-4-2.md).
- Protokół przesyłania lokalizacji, format oraz wersjonowanie API — ustalone w [ADR 0002](adr/0002-protocol-and-api-conventions.md) i specyfikacji [`docs/api/openapi.yaml`](api/openapi.yaml).
- Algorytm obliczania ETA dla MVP — ustalony w [ADR 0003](adr/0003-mvp-eta-algorithm.md) i opisany w [`docs/architecture/eta.md`](architecture/eta.md).
- Migracje bazy danych i początkowy schemat MVP — ustalone w [ADR 0004](adr/0004-database-migrations-and-mvp-schema.md) i opisane w [`docs/architecture/database.md`](architecture/database.md).
- Rozszerzenia **post-MVP (pełna aplikacja)** (m.in. endpointy roli `client`, `GET /trips/{id}/locations`, `occurredAt`, `revoke`, `BUS_STOP`, routing drogowy i źródło danych o ruchu) — do osobnych decyzji po domknięciu MVP.
