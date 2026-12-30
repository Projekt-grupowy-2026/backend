# Obliczanie ETA — szczegóły algorytmu MVP

Ten dokument zawiera szczegóły implementacyjne algorytmu wybranego w [ADR 0003](../adr/0003-mvp-eta-algorithm.md). Progi i wzory znajdują się tutaj, a nie w ADR, aby można je było zmieniać bez przepisywania decyzji architektonicznej.

## Konfiguracja

| Właściwość | Wartość domyślna | Znaczenie |
|---|---:|---|
| `tracking.location-upload-interval` | `10s` | Zalecany interwał wysyłania próbek przez aplikację mobilną; konfiguracja klienta musi być krótsza od progu świeżości |
| `tracking.future-timestamp-tolerance` | `5s` | Maksymalne wyprzedzenie `recordedAt` względem czasu serwera akceptowane przy zapisie próbki GPS (przekroczenie zwraca `400 VALIDATION_ERROR`) |
| `eta.gps-freshness-threshold` | `30s` | Maksymalny wiek próbki, dla którego można użyć zmierzonej prędkości |
| `eta.minimum-measured-speed-kmh` | `5.0` | Prędkość musi być większa od tej wartości, aby użyć jej w obliczeniu |
| `eta.delay-tolerance` | `5m` | Dopuszczalne opóźnienie względem planowanego czasu |
| `eta.stop-arrival-radius-meters` | `100.0` | Maksymalna odległość (w metrach) od punktu postoju, przy której uznajemy, że pojazd do niego dotarł |
| `eta.recalculation-interval` | `30s` | Częstotliwość cyklicznego przeliczania ETA, także przy braku nowych GPS |
| `eta.future-timestamp-tolerance` | `${tracking.future-timestamp-tolerance}` (`5s`) | Dopuszczalna tolerancja przyszłego czasu `recordedAt` względem chwili obliczenia |
| `eta.scheduling-enabled` | `true` | Flaga włączająca harmonogram cyklicznego przeliczania ETA |
| `route-planning.default-average-speed-kmh` | `50.0` | Prędkość używana przez backend do wyznaczenia planowanego czasu odcinka na podstawie jego długości |

Warunek konfiguracyjny: `tracking.location-upload-interval < eta.gps-freshness-threshold`. Domyślnie `eta.future-timestamp-tolerance` wskazuje `${tracking.future-timestamp-tolerance}`, aby akceptacja próbek przy zapisie i ocena świeżości w module `eta` pozostawały spójne. Wartości są domyślne dla MVP i mogą zostać zmienione bez zmiany kodu algorytmu.

## Dane planu

Przy tworzeniu planu klient przekazuje uporządkowaną listę punktów, opcjonalny `plannedStartAt` oraz dla każdego postoju `plannedDurationSeconds`. Klient nie przesyła geometrii, odległości ani czasu odcinka. Backend wyznacza geometrię (odcinek prosty) i odległość z współrzędnych, a `planned_duration_seconds` odcinka oblicza jako odległość podzieloną przez `route-planning.default-average-speed-kmh`. `planned_end_at` planu wynika z `planned_start_at`, czasów odcinków i postojów.

## Odległość

MVP używa odcinka prostego między kolejnymi punktami. Odległość pozostała do celu jest mierzona od ostatniej znanej pozycji GPS, jeśli taka istnieje. Nieaktualna pozycja nadal określa punkt początkowy obliczenia odległości, ale nie jest używana do wyznaczania bieżącej prędkości.

Jeżeli nie ma żadnej pozycji GPS dla przejazdu, jako pozostałą odległość przyjmujemy pełną długość odcinka. Jeżeli ostatnia pozycja znajduje się poza odcinkiem, do MVP przyjmujemy odległość od rzutu tej pozycji na odcinek do jego końca; wykrywanie zjazdu z trasy i ponowne wyznaczanie trasy są poza zakresem.

## Prędkość

Próbka jest świeża, jeżeli ma stan udostępniania `ENABLED`, spełnia warunek:

`calculationInstant - recordedAt <= gpsFreshnessThreshold`

oraz jej czas nie wykracza poza dopuszczalną tolerancję przyszłego czasu. Dla świeżej próbki z prędkością większą niż `minimumMeasuredSpeedKmh` używamy prędkości zmierzonej. W przeciwnym razie używamy średniej prędkości planowanej:

```text
plannedAverageSpeedKmh = plannedDistanceMeters / plannedDurationSeconds * 3.6
```

Prędkość planowana musi być dodatnia. `plannedDistanceMeters` i `plannedDurationSeconds` pochodzą z wyliczonego przez backend odcinka (`route_segment`) i są zapisywane razem z planem. Jeżeli `plannedDurationSeconds` lub odległość nie pozwalają wyznaczyć dodatniej prędkości, ETA jest niedostępne — nie podstawiamy arbitralnej wartości.

## Postoje i ETA do kolejnych punktów

Dla punktu docelowego obliczamy sumę pozostałego czasu jazdy oraz czasu postojów, które należy jeszcze obsłużyć przed dotarciem do tego punktu.

- Dla postoju `PLANNED`, który jest pierwszym niezakończonym krokiem i istnieje już pozycja GPS: jeżeli odległość od ostatniej znanej pozycji do lokalizacji postoju jest nie większa niż `eta.stop-arrival-radius-meters`, uznajemy, że pojazd dotarł do postoju (`estimatedArrivalAt` ≈ bieżąca chwila) i doliczamy cały planowany czas postoju do kolejnych kroków. Jeżeli pojazd jest poza tym promieniem, nie doliczamy jeszcze czasu postoju do kolejnych kroków. Gdy nie ma jeszcze pozycji GPS lub postój jest kolejnym (późniejszym) niezakończonym krokiem, doliczamy cały planowany czas postoju po wyznaczeniu czasu dotarcia do postoju.
- Dla postoju `IN_PROGRESS` pojazd już dotarł do postoju i trwa jego obsługa: sam krok otrzymuje status `NOT_APPLICABLE` (`estimatedArrivalAt = null`, `delayMinutes = null`), a do czasu dotarcia do kolejnych kroków doliczamy wyłącznie pozostały czas postoju:

```text
remainingStopSeconds = max(0,
  plannedStopDurationSeconds - elapsedSecondsSinceStopStarted)
```

- Postoje, do których pojazd jeszcze nie dotarł, nie wpływają na ETA do wcześniejszego punktu.

## Wzór

```text
remainingDrivingSeconds = remainingDistanceMeters / (effectiveSpeedKmh / 3.6)
ETA = calculationInstant + remainingStopSeconds + remainingDrivingSeconds
```

Czas wynikowy zaokrąglamy do pełnej sekundy dopiero na końcu. Status `DELAYED` ustawiamy, gdy:

```text
estimatedArrivalAt > plannedArrivalAt + delayTolerance
```

`delayMinutes` jest liczbą pełnych minut opóźnienia względem `plannedArrivalAt` i ma jednoznaczne mapowanie:
- `DELAYED` — dodatnia liczba pełnych minut;
- `ON_TIME` — `0`;
- `UNKNOWN` — `null`;
- `NOT_APPLICABLE` — `null`.

Dla `UNKNOWN` i `NOT_APPLICABLE` pole `estimatedArrivalAt` ma wartość `null`. Dla `ON_TIME` i `DELAYED` pole `estimatedArrivalAt` zawiera wyliczony czas przyjazdu.

## Wyzwalacze przeliczenia

1. Przejazd został utworzony (`TripCreated` — inicjalizacja wpisów `UNKNOWN` dla przejazdu `PLANNED`).
2. Nowa próbka GPS została zapisana (`VehiclePositionRecorded`).
3. Krok przejazdu został rozpoczęty lub zakończony (`TripStepStarted`, `TripStepCompleted`).
4. Przejazd został rozpoczęty lub zakończony (`TripStarted`, `TripCompleted`).
5. Zadziałał harmonogram `eta.recalculation-interval`.

Odczyt API pobiera ostatni zapisany wynik. Nie wykonuje kosztownego obliczenia synchronicznie.

## Testy

Testy jednostkowe używają `Clock.fixed(...)`. Należy sprawdzić m.in. próbkę świeżą i przeterminowaną, brak GPS, prędkość dokładnie na progu, postój `PLANNED` przy pojeździe, postój `IN_PROGRESS`, granicę tolerancji opóźnienia i zakończony przejazd. Testy zapytań przestrzennych uruchamiają PostgreSQL z PostGIS przez Testcontainers.
