# ADR 0003: Algorytm szacowania czasu przyjazdu (ETA) dla MVP

- **Status:** Accepted
- **Data:** 2026-12-10

## Kontekst

MVP wymaga orientacyjnego czasu przyjazdu do kolejnych punktów trasy. Nie obejmuje danych o ruchu drogowym, dynamicznego wyznaczania tras ani predykcyjnych modeli ruchu. Moduł `tracking` dostarcza pozycje GPS i informacje o realizacji przejazdu, a moduł `eta` wyznacza i zapisuje przewidywane czasy przyjazdu.

## Decyzja

1. **ETA wyznaczamy osobno dla każdego kolejnego punktu realizacji przejazdu**, a nie jako jedną wartość dla całej trasy.
2. **Geometria odcinka w MVP jest linią prostą** pomiędzy sąsiednimi punktami. Geometria, odległość i planowany czas odcinka (wyznaczany na podstawie konfigurowalnej domyślnej prędkości `route-planning.default-average-speed-kmh`, domyślnie `50.0` km/h) są wyznaczane po stronie backendu. Klient przekazuje wyłącznie listę punktów. Routing drogowy i zewnętrzne usługi nawigacyjne pozostają poza MVP i wymagają osobnego ADR.
3. **Pozostałą odległość wyznaczamy od ostatniej znanej pozycji GPS** do końca aktualnego odcinka, także gdy próbka jest już nieaktualna. Pełną długość odcinka przyjmujemy tylko wtedy, gdy nie odebrano jeszcze żadnej pozycji dla przejazdu. Nieaktualna próbka nie służy do wyznaczania bieżącej prędkości.
4. **Prędkość wyznaczamy z próbki GPS tylko wtedy, gdy udostępnianie jest włączone (`ENABLED`), próbka jest świeża (w granicach progu świeżości i tolerancji przyszłego czasu) i przekracza skonfigurowane minimum.** W pozostałych przypadkach korzystamy ze średniej prędkości planowanej odcinka. Jeżeli nie można jej wyznaczyć, ETA pozostaje niedostępne — nie podstawiamy arbitralnej prędkości.
5. **Uwzględniamy postoje**: dla postoju `PLANNED`, przy którym pojazd już się znajduje, doliczamy pełny planowany czas; dla postoju `IN_PROGRESS` doliczamy wyłącznie pozostały czas.
6. **Przeliczamy ETA zdarzeniowo i cyklicznie.** Zdarzenia obejmują utworzenie przejazdu (`TripCreated`, które inicjalizuje wpisy `UNKNOWN` dla przejazdu `PLANNED`), nową pozycję GPS oraz zmianę stanu przejazdu lub kroku. Harmonogram zapewnia aktualizację również wtedy, gdy GPS przestaje napływać. Odczyt API zwraca ostatni zapisany wynik i nie jest jedynym mechanizmem przeliczania.
7. **Wynik ETA jest przypisany do pary realizacja–krok** (`tripExecutionId`, `routeStepId`). `estimatedArrivalAt` jest nullable. Status opóźnienia ma cztery wartości: `ON_TIME`, `DELAYED`, `UNKNOWN`, `NOT_APPLICABLE`.
8. **Reguła `delayMinutes` jest jednoznaczna**:
   - `DELAYED` — dodatnia liczba pełnych minut opóźnienia;
   - `ON_TIME` — `0`;
   - `UNKNOWN` i `NOT_APPLICABLE` — `null`.
   Dla `UNKNOWN` i `NOT_APPLICABLE` `estimatedArrivalAt` ma wartość `null`.

Szczegółowe wzory, wartości progowe, konfiguracja i przypadki brzegowe są opisane w [`docs/architecture/eta.md`](../architecture/eta.md), a struktura przechowywania wyników — w [`docs/architecture/database.md`](../architecture/database.md).

## Rozważane warianty

- **Odcinki proste między punktami — wybrane dla MVP.** Nie wymagają zewnętrznego dostawcy ani danych drogowych.
- **Routing po sieci drogowej — odłożony.** Zwiększa zakres i wymaga danych drogowych lub zewnętrznego dostawcy oraz osobnej decyzji.
- **Przeliczanie wyłącznie przy odczycie — odrzucone.** Nie aktualizuje wyniku, gdy GPS przestaje napływać.
- **Przeliczanie zdarzeniowe i cykliczne — wybrane.** Łączy reakcję na nowe dane z aktualizacją przy braku kolejnych próbek.

## Konsekwencje

- Moduł `eta` przechowuje aktualny wynik osobno dla każdego kroku realizacji przejazdu.
- Model `TripEta` (zwracany w API w ramach `TripEtaCollection`) zawiera identyfikator przejazdu (`tripId`), identyfikator kroku (`routeStepId`), nullable `estimatedArrivalAt`, nullable `delayMinutes`, `delayStatus` z czterema stanami oraz `calculatedAt`.
- `delayMinutes` musi zachowywać mapowanie stanów opisane w decyzji; nie dopuszcza się alternatywnego znaczenia `0`/`null`.
- Moduł `tracking` publikuje zdarzenia po zatwierdzeniu transakcji.
- Należy zapewnić zadanie harmonogramu przeliczania ETA, także przy braku nowych danych GPS.
- Testy jednostkowe korzystają z wstrzykniętego `Clock` i obejmują świeże/stare GPS, brak GPS, prędkość graniczną, pozycję przy postoju i zakończony krok.
- Szczegółowe wzory, progi, nazwy właściwości konfiguracyjnych i przykładowe wartości znajdują się w `docs/architecture/eta.md`.
