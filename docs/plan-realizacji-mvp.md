# Plan realizacji MVP — 8 etapów

**Harmonogram:** od 19.11.2026 do 14.01.2027. Każdy etap rozpoczyna się w czwartek o 18:00, a kończy przeglądem i odbiorem na kolejnym czwartkowym spotkaniu. Spotkanie zamykające etap jest jednocześnie rozpoczęciem kolejnego etapu.

**Uwaga organizacyjna:** odbiory **24.12.2026** (Wigilia) i **31.12.2026** (Sylwester) oraz rozpoczęcia kolejnych etapów przypadają w okresie świątecznym. Terminy te wymagają potwierdzenia przez zespół. Jeśli spotkania się nie odbędą, można zrobić odbiór asynchronicznie w GitHubie lub ustalić zastępczy termin — bez zmiany zakresu zadań.

### Etap 1 — Uzgodnienie podstaw i prototypy techniczne (19.11.2026–26.11.2026)

**Rozpoczęcie:** czwartek 19.11.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 26.11.2026, godz. 18:00

**Front-end**
- Rozrysować widoki: lista tras, formularz tworzenia trasy, przydzielenie kierowcy, mapa monitorowania.
- Wybrać bibliotekę map i sprawdzić wyświetlenie punktów A–B–C oraz znacznika pojazdu na przykładowych danych.
- Uzgodnić z back-endem pola danych potrzebne do formularzy i widoków.

**Back-end**
- Zdefiniować minimalny model: użytkownik z rolą, plan trasy, punkt/odcinek/postój, przydział, realizacja przejazdu, ostatnia lokalizacja.
- Uzgodnić z pozostałymi zespołami kontrakt API: tworzenie/pobieranie tras, przydział, start/koniec przejazdu, postój, przesłanie/pobranie lokalizacji, odczyt ETA.
- Przygotować przykładowe odpowiedzi API i zasady statusów (`zaplanowany`, `w_trakcie`, `zakończony`).

**Mobile**
- Uruchomić techniczny prototyp odczytu GPS i prędkości na rzeczywistym telefonie.
- Sprawdzić obsługę uprawnienia do lokalizacji i możliwość zatrzymania odczytu.
- Naszkicować widoki: lista tras, szczegóły, aktywny przejazd, kontrola udostępniania.

**Rezultat etapu:** zatwierdzony zakres MVP, kontrakt API, model danych, działający prototyp mapy i odczytu GPS.  
**Warunek przejścia:** wszystkie trzy zespoły znają format danych i mają potwierdzoną wykonalność kluczowych integracji.

### Etap 2 — Szkielety trzech aplikacji i pierwsza komunikacja (26.11.2026–03.12.2026)

**Rozpoczęcie:** czwartek 26.11.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 03.12.2026, godz. 18:00

**Front-end**
- Utworzyć projekt webowy, nawigację i podstawowy układ panelu dyspozytora.
- Przygotować prosty ekran logowania oraz komunikację z testowym endpointem serwera.
- Wyświetlić listę tras lub dane przykładowe zwracane przez API.

**Back-end**
- Uruchomić serwer, bazę danych i podstawową konfigurację środowiska.
- Wprowadzić minimalne konta testowe dyspozytora i kierowcy oraz podstawowe uwierzytelnianie i autoryzację.
- Udostępnić endpoint kontrolny i pierwszy endpoint danych wraz z instrukcją uruchomienia dla zespołów.

**Mobile**
- Utworzyć projekt aplikacji mobilnej oraz nawigację między listą tras i szczegółami.
- Połączyć aplikację z testowym API i obsłużyć podstawowe komunikaty błędów połączenia.
- Przygotować ekran statusu udostępniania lokalizacji (na razie bez wysyłania danych).

**Rezultat etapu:** trzy aplikacje uruchamiają się, a web i mobile wykonują rzeczywiste żądania do API.  
**Warunek przejścia:** testowe żądania kończą się sukcesem i dostęp do endpointów jest kontrolowany przez rolę.

### Etap 3 — Tworzenie, zapisywanie i przydzielanie trasy (03.12.2026–10.12.2026)

**Rozpoczęcie:** czwartek 03.12.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 10.12.2026, godz. 18:00

**Front-end**
- Utworzyć prosty formularz: nazwa trasy, uporządkowane punkty, planowane czasy, postoje.
- Dodać zapis trasy przez API i listę utworzonych planów.
- Dodać wybór kierowcy i przypisanie mu planu trasy.

**Back-end**
- Zaimplementować zapis, walidację i odczyt planu trasy z punktami, odcinkami i postojami.
- Zaimplementować przypisanie planu do kierowcy i pobieranie jego przydzielonych tras.
- Zadbać o zachowanie kolejności etapów i podstawową kontrolę uprawnień.

**Mobile**
- Pobrać listę przydzielonych tras dla zalogowanego kierowcy.
- Wyświetlić szczegóły: kolejność punktów, odcinki, postoje i planowane czasy.
- Obsłużyć brak przydzielonych tras.

**Rezultat etapu:** kompletny przepływ planu od aplikacji webowej przez serwer do telefonu.  
**Warunek przejścia:** trasa utworzona w webie jest trwale zapisana i widoczna na właściwym koncie kierowcy.

### Etap 4 — Rozpoczęcie i zakończenie przejazdu (10.12.2026–17.12.2026)

**Rozpoczęcie:** czwartek 10.12.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 17.12.2026, godz. 18:00

**Front-end**
- Przygotować listę przydzielonych/realizowanych przejazdów z informacją o statusie.
- Pokazywać aktualizacje statusu pobierane z API oraz szczegóły wybranego przejazdu.

**Back-end**
- Zaimplementować utworzenie realizacji przejazdu na podstawie przydziału i zmianę statusu przy starcie oraz zakończeniu.
- Zapisywać moment rozpoczęcia i zakończenia; blokować nieprawidłowe przejścia statusów.
- Udostępnić bieżący status przejazdu dla aplikacji webowej i mobilnej.

**Mobile**
- Dodać przyciski „Rozpocznij przejazd” i „Zakończ przejazd”.
- Pokazać aktualny status i potwierdzenie operacji; zabezpieczyć przed przypadkowym wielokrotnym wysłaniem.

**Rezultat etapu:** przejazd może przejść od planu do statusu „w trakcie” i „zakończony”.  
**Warunek przejścia:** zmiana w telefonie pojawia się w panelu dyspozytora.

### Etap 5 — GPS, prędkość i mapa monitoringu (17.12.2026–24.12.2026)

**Rozpoczęcie:** czwartek 17.12.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 24.12.2026, godz. 18:00

**Front-end**
- Dodać mapę wybranego przejazdu z markerem ostatniej otrzymanej lokalizacji.
- Wyświetlić prędkość, czas aktualizacji i jednoznaczny stan „udostępnianie wyłączone / brak aktualnych danych”.
- Odświeżać dane automatycznie przez proste odpytywanie API.

**Back-end**
- Przyjmować współrzędne, prędkość i znacznik czasu wyłącznie od właściwego kierowcy.
- Przechowywać co najmniej ostatnią lokalizację aktywnego przejazdu; udostępniać ją tylko uprawnionemu dyspozytorowi.
- Obsłużyć sygnał wyłączenia udostępniania, aby panel nie prezentował starej pozycji jako bieżącej.

**Mobile**
- Włączyć pobieranie lokalizacji podczas aktywnego przejazdu za wyraźną decyzją kierowcy.
- Cyklicznie wysyłać GPS i prędkość do API (częstotliwość ustalona z zespołem).
- Dodać wyraźny przełącznik wyłączający przesyłanie danych w dowolnym momencie i widoczny wskaźnik aktywności.

**Rezultat etapu:** pozycja z telefonu pojawia się na mapie dyspozytora.  
**Warunek przejścia:** po wyłączeniu udostępniania nowe lokalizacje nie są wysyłane, a widok webowy wskazuje brak aktualnego śledzenia.

### Etap 6 — Postoje, aktywny etap i orientacyjne ETA (24.12.2026–31.12.2026)

**Rozpoczęcie:** czwartek 24.12.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 31.12.2026, godz. 18:00

**Front-end**
- Pokazać aktywny odcinek lub postój, status jego realizacji i orientacyjne ETA do kolejnego punktu.
- Aktualizować ekran po zgłoszeniu postoju lub zmianie ETA; wyraźnie oznaczyć szacunkowy charakter czasu.

**Back-end**
- Dodać zdarzenia rozpoczęcia i zakończenia postoju oraz zmianę aktualnego etapu.
- Zaimplementować prosty, wcześniej uzgodniony algorytm ETA do kolejnego punktu (bez danych o korkach i optymalizacji).
- Zwracać status, godzinę wyliczenia i aktualne ETA przez API.

**Mobile**
- Dodać potwierdzanie rozpoczęcia i zakończenia postoju.
- Wyświetlić bieżący etap oraz status po jego aktualizacji.

**Rezultat etapu:** system obsługuje postoje i pokazuje ETA do następnego punktu.  
**Warunek przejścia:** zdarzenie postoju zmienia status widocny w webie, a ETA jest obliczane bez błędów blokujących działanie.

### Etap 7 — Test pełnego scenariusza i naprawa błędów (31.12.2026–07.01.2027)

**Rozpoczęcie:** czwartek 31.12.2026, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 07.01.2027, godz. 18:00

**Front-end**
- Przetestować tworzenie, przydzielanie i monitoring trasy na prawdziwych danych API.
- Poprawić obsługę pustych list, błędów zapisu, braku lokalizacji i nieaktualnych danych.
- Sprawdzić, że kierowca nie ma dostępu do funkcji dyspozytora w interfejsie.

**Back-end**
- Przetestować uprawnienia, walidację danych, aktualizacje statusów, GPS i ETA.
- Usunąć błędy wykryte podczas integracji; przygotować stabilne dane demonstracyjne.
- Sprawdzić zachowanie po ponownym uruchomieniu serwera i trwałość danych.

**Mobile**
- Przetestować na fizycznym telefonie przebieg od rozpoczęcia do zakończenia trasy.
- Sprawdzić odmowę uprawnienia GPS, zatrzymanie udostępniania i powrót do aplikacji.
- Naprawić błędy blokujące demonstrację.

**Rezultat etapu:** pełny scenariusz MVP działa; błędy krytyczne są usunięte.  
**Warunek przejścia:** można powtórzyć demonstrację bez ręcznej poprawy danych w bazie podczas testu.

### Etap 8 — Stabilizacja, odbiór i demonstracja (07.01.2027–14.01.2027)

**Rozpoczęcie:** czwartek 07.01.2027, godz. 18:00  
**Przegląd i odbiór etapu:** czwartek 14.01.2027, godz. 18:00

**Front-end**
- Uporządkować formularze, komunikaty i widok monitorowania; usunąć ostatnie błędy krytyczne.
- Przygotować przebieg prezentacji w panelu dyspozytora.

**Back-end**
- Zapewnić stabilne uruchomienie serwera i bazy dla demonstracji.
- Dopracować instrukcję uruchomienia, konta demonstracyjne i podstawowe logowanie błędów.
- Zweryfikować API w kompletnym scenariuszu.

**Mobile**
- Przygotować działającą aplikację i telefon demonstracyjny.
- Powtórzyć test GPS, startu/końca przejazdu oraz postojów.
- Sprawdzić możliwość wyłączenia udostępniania także podczas aktywnej trasy.

**Rezultat etapu:** gotowe MVP oraz dokumentacja jego rzeczywistego stanu.  
**Warunek ukończenia:** pełna demonstracja przebiega od utworzenia planu do zakończenia przejazdu, obejmuje GPS, podstawowe postoje, ETA i kontrolę dostępu.
