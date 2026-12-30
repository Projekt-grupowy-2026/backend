# Model domenowy i cykl życia

## Plan trasy

Plan trasy (`route_plan`) opisuje trasę przygotowaną przez dyspozytora. Ma jeden z dwóch statusów:

- `DRAFT` — plan jest w trakcie przygotowania i może być edytowany;
- `ASSIGNED` — plan został przypisany kierowcy i nie jest już traktowany jako szkic.

Zmiana `DRAFT` na `ASSIGNED` następuje w ramach operacji przypisania kierowcy. Szczegóły realizacji są przechowywane oddzielnie od definicji planu.

## Realizacja przejazdu i kroków

Realizacja przejazdu (`trip_execution`) oraz wykonanie kroku (`trip_step_execution`) używają cyklu:

`PLANNED → IN_PROGRESS → COMPLETED`

Przypisanie kierowcy automatycznie tworzy realizację przejazdu i wszystkie jego kroki w stanie `PLANNED` oraz publikuje zdarzenie `TripCreated`, które inicjalizuje wpisy ETA o statusie `UNKNOWN`. Przejścia wstecz i ponowne otwieranie zakończonych elementów są niedozwolone. Kroki są wykonywane według `sequence_no`. Można rozpocząć wyłącznie pierwszy krok o statusie `PLANNED`, jeżeli jest pierwszym krokiem trasy albo poprzedni krok ma status `COMPLETED`. W danej chwili najwyżej jeden krok może mieć status `IN_PROGRESS`. Rozpocząć krok można wyłącznie wtedy, gdy przejazd ma status `IN_PROGRESS`. Zakończyć można wyłącznie krok o statusie `IN_PROGRESS`.

Przejazdu nie można oznaczyć jako `COMPLETED`, jeżeli istnieje choć jeden krok trasy, którego status nie jest `COMPLETED`. W MVP nie ma mechanizmu pomijania kroków ani ręcznego zamykania niezrealizowanych punktów. Jeżeli taki przypadek będzie wymagany, należy zaprojektować go osobno (np. przez jawny status anulowania/pominięcia), zamiast niejawnie uznawać krok za wykonany.

## Przypisanie kierowcy

Realizacja przejazdu wskazuje przypisanie (`route_assignment`), a przypisanie wskazuje kierowcę. Odwołanie przypisania uniemożliwia rozpoczęcie nowej realizacji, ale nie anuluje automatycznie przejazdu, który już trwa. Taki przejazd może zostać dokończony przez dotychczas przypisanego kierowcę.
