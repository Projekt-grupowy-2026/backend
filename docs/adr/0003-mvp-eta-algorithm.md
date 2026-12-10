# ADR 0003: Algorytm szacowania czasu przyjazdu (ETA) dla MVP

- **Status:** Proposed
- **Data:** 2026-12-10

## Kontekst

MVP wymaga orientacyjnego czasu przyjazdu do kolejnego punktu na trasie. Nie obejmuje danych o ruchu drogowym, dynamicznego wyznaczania tras ani predykcyjnych modeli ruchu. Backend korzysta z PostgreSQL/PostGIS, a moduł `tracking` publikuje zdarzenia o pozycjach i zmianach realizacji przejazdu.

ETA musi być wyznaczane osobno dla kolejnych punktów realizacji trasy, uwzględniać nieaktualne lub brakujące GPS, aktywne postoje i planowany czas postoju. Wynik nie może udawać dokładności, której nie zapewniają dane wejściowe.

## Decyzja

### 1. Cel obliczenia i geometria MVP

- ETA jest obliczane dla **każdego kolejnego punktu** realizacji trasy, a nie jako pojedyncza wartość przypisana całemu przejazdowi.
- Dla MVP odcinek pomiędzy sąsiednimi punktami jest reprezentowany jako linia prosta. Backend wyznacza geometrię i odległość na podstawie punktów; klient nie przesyła geometrii, odległości ani czasu odcinka przy tworzeniu planu.
- Wyznaczanie przebiegu po drogach i korzystanie z zewnętrznych usług routingu pozostaje poza MVP i wymaga osobnego ADR.
- ETA uwzględnia pozostałą część aktualnego odcinka, a następnie odcinki i postoje potrzebne do dotarcia do wskazanego punktu.

### 2. Pozostała odległość

Jeśli istnieje ostatnia znana pozycja GPS na aktualnym odcinku, pozostałą odległość obliczamy od tej pozycji do końca odcinka, również wtedy, gdy próbka jest już nieaktualna. Nie zastępujemy jej pełną długością odcinka tylko dlatego, że upłynął próg świeżości. Jeżeli pozycja GPS nigdy nie została odebrana, przyjmujemy pełną długość odcinka.

Pozycja nieaktualna nie służy do wyznaczania bieżącej prędkości. W takim przypadku używana jest prędkość planowana.

### 3. Prędkość i świeżość GPS

- Próbka jest świeża, jeśli jej `recordedAt` nie jest starsze niż skonfigurowany próg świeżości i nie wykracza w przyszłość poza dopuszczalną tolerancję zegara.
- Zmierzoną prędkość stosujemy wyłącznie dla świeżej próbki i gdy prędkość jest większa od skonfigurowanego minimum.
- W pozostałych przypadkach stosujemy średnią prędkość planowaną odcinka: `plannedDistanceMeters / plannedDurationSeconds * 3.6`.
- Wartości progowe i wzory nie są częścią niniejszego ADR. Są opisane w `docs/architecture/eta.md` i udostępnione jako konfiguracja. Domyślne wartości MVP: świeżość GPS 30 sekund, minimalna prędkość GPS 5 km/h, tolerancja opóźnienia 5 minut.

### 4. Postoje

- Jeżeli kierowca jest już przy punkcie postoju o statusie `PLANNED`, do ETA doliczamy pełny planowany czas tego postoju.
- Jeżeli postój ma status `IN_PROGRESS`, doliczamy tylko pozostałą część jego planowanego czasu.
- Jeżeli pojazd nie dotarł jeszcze do postoju, jego czas nie jest doliczany do ETA wcześniejszego punktu.
- Rozpoznanie, że pojazd znajduje się przy punkcie, odbywa się na podstawie ostatniej znanej pozycji i konfigurowalnego promienia bliskości opisanego w `eta.md`.

### 5. Odświeżanie obliczeń

ETA jest przeliczane po zdarzeniach wpływających na wynik (nowa pozycja GPS, rozpoczęcie lub zakończenie kroku, zmiana stanu przejazdu) oraz cyklicznie przez zadanie harmonogramu. Zadanie cykliczne zapewnia odświeżenie wyniku także wtedy, gdy GPS przestaje napływać. Odczyt API zwraca ostatni zapisany wynik i nie jest jedynym mechanizmem odświeżania.

### 6. Stany i niedostępność ETA

Każdy wynik ETA jest przypisany do pary `tripExecutionId` i `routeStepId`. Status opóźnienia ma cztery wartości:

- `ON_TIME` — ETA mieści się w przyjętej tolerancji względem planu;
- `DELAYED` — ETA przekracza planowaną godzinę o więcej niż tolerancja;
- `UNKNOWN` — brak danych pozwalających wiarygodnie wyznaczyć opóźnienie;
- `NOT_APPLICABLE` — krok lub przejazd został zakończony i nie ma aktywnego ETA.

Jeżeli ETA jest niedostępne, `estimatedArrivalAt` ma wartość `null`, a status opóźnienia wynosi `UNKNOWN` albo `NOT_APPLICABLE`, zależnie od stanu realizacji. API udostępnia także `delayMinutes`, czyli liczbę minut opóźnienia względem planu; dla stanów innych niż `DELAYED` wartość wynosi `0` lub `null` zgodnie z kontraktem API.

## Rozważane warianty

- **Odcinki proste między punktami — wybrane dla MVP.** Nie wymagają zewnętrznego dostawcy ani danych drogowych. To przybliżenie, a nie nawigacja.
- **Routing po sieci drogowej — odłożony.** Zwiększa zakres, wymaga danych drogowych lub zewnętrznego dostawcy i osobnej decyzji.
- **Przeliczanie wyłącznie przy odczycie — odrzucone.** Nie zapewnia aktualizacji, gdy GPS przestaje napływać, i obciąża endpoint odczytowy.
- **Przeliczanie zdarzeniowe i cykliczne — wybrane.** Łączy szybkie reagowanie na nowe dane z aktualizacją przy braku kolejnych próbek.

## Konsekwencje

- Moduł `eta` zapisuje osobny wynik dla każdego kroku realizacji przejazdu.
- Moduł `tracking` publikuje zdarzenia po zatwierdzeniu transakcji.
- Należy dodać zadanie harmonogramu do ponownego przeliczania ETA, także przy braku nowych danych GPS.
- Testy jednostkowe korzystają z wstrzykniętego `Clock` i obejmują świeże/stare GPS, brak GPS, prędkość graniczną, pozycję przy postoju oraz zakończony krok.
- Szczegółowe wzory, progi, nazwy właściwości konfiguracyjnych i przykładowe wartości znajdują się w `docs/architecture/eta.md`.
