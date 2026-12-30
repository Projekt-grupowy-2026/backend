# Zakres systemu

## **1. Zakres MVP**

**Cel:** zrealizować jeden kompletny proces transportowy od utworzenia planu trasy do zakończenia przejazdu.

- Podstawowe konta i role: dyspozytor, kierowca.
- Tworzenie prostej trasy z punktów, odcinków i postojów.
- Przypisanie trasy do kierowcy.
- Lista przydzielonych tras i ich szczegóły w aplikacji mobilnej.
- Rozpoczęcie i zakończenie przejazdu, podstawowa obsługa postoju.
- Odczyt GPS i prędkości z telefonu.
- Świadome włączanie i wyłączanie przesyłania lokalizacji.
- Aktualna lub ostatnia znana lokalizacja kierowcy na mapie dyspozytora.
- Uproszczone, orientacyjne obliczanie czasu dotarcia do kolejnego punktu (ETA).
- Kontrola dostępu, brak nagrywania i pobierania dźwięku.

Na potrzeby MVP **nie budujemy osobnego panelu klienta**, rozbudowanego systemu zarządzania flotą ani automatycznej optymalizacji tras. Pozwala to skupić się na integracji trzech aplikacji.

## **2. Zakres pełnej aplikacji**

Pełna wersja rozwija funkcjonalności MVP o:

- Zaawansowane planowanie, edycję i ponowne wykorzystywanie tras.
- Określanie przebiegu przejazdu konkretnymi drogami.
- Zarządzanie kierowcami, przydziałami i zmianami planów.
- Obsługę różnych rodzajów transportu, m.in. ciężarowego i autobusowego.
- Pełną obsługę odcinków, postojów, statusów i historii przejazdów.
- Dokładniejsze ETA, z możliwością uwzględniania warunków drogowych.
- Panel klienta lub innego uprawnionego użytkownika, pokazujący jego przejazdy, lokalizację i ETA.
- Powiadomienia o opóźnieniach.
- Historię lokalizacji, raporty oraz filtrowanie przejazdów.
- Obsługę krótkotrwałej utraty połączenia z internetem i synchronizację danych.
- Zarządzanie użytkownikami i bardziej szczegółowymi uprawnieniami.

Rozbudowane funkcje, takie jak optymalizacja wielu pojazdów czy integracje z dodatkowymi sensorami, potraktowałbym jako **opcjonalne rozszerzenia**, wymagające osobnej decyzji.
