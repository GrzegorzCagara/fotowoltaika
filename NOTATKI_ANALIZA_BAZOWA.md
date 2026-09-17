# Uwagi z analizy kodu — do weryfikacji/decyzji później

> Otwarte punkty z przeglądu kodu (backend + Android). Naprawione błędy (odwrócone
> etykiety ładowania, doradca ignorujący SOC, całkowanie eksportu, `net_power_w`,
> świeżość danych w hero-karcie, gradient hero, literalne temperatury w pogodzie,
> kolory statusów, literówki) są już w kodzie — tu tylko rzeczy wymagające decyzji
> lub testów na sprzęcie.

## 1. Taryfa G12w — okno 13:00–15:00
`backend/g12w_calculator.py` traktuje 13:00–15:00 w dni robocze jako T2. Takie okno
charakterystyczne jest dla taryf typu **G12v**, a nie **G12w** (weekendowej), gdzie
T2 to zwykle noce 22–6 + weekendy + święta.
- **Do zrobienia:** sprawdzić w PGE (lub w umowie) za co faktycznie płacimy i wyrzucić/zmienić okno.

## 2. Prognoza PV — brak przesunięcia czasowego dla stringu zachodniego
`backend/forecast.py` liczy PV2 (Zachód) tym samym promieniowaniem co PV1 (Południe),
mnożąc tylko przez współczynnik 0.80. Komentarz w kodzie mówi o „shiFcie w stronę
zachodu", ale nie ma go w implementacji → zawyża/jakościowo inny przebieg dla PV2.
- **Do zrobienia:** użyć `direct_radiation` vs `diffuse_radiation` i/lub przesunąć godzinowo krzywą zachodnią.

## 3. Odczyty temperatury z falownika — krucha heurystyka
`backend/collector.py` dzieli rejestr przez 10 tylko gdy `abs(val) > 100`, żeby zgadnąć
skalę (0.1°C vs 1°C). To zgadywanie może po cichu popsuć odczyty.
- **Do zrobienia:** ustalić prawdziwy scaling rejestru 586 (i 540) z dokumentacji Deye
  i zakodować go wprost.

## 4. Czas zasięgu baterii liczony ze zużycia domu, nie z mocy baterii
`backend/battery_range.py` przy rozładowaniu używa `load_rate = max(100, avg_load)`
zamiast realnej mocy rozładowania baterii. Przy aktywnym PV podczas pracy z baterii
oszacowanie będzie przeszacowane (bateria wydaje się trwać dłużej niż realnie).
- **Do rozważenia:** liczyć czas z `avg_batt` (średnia moc baterii) zamiast `avg_load`.

## 5. Próg eksportu w całkowaniu dziennym
`backend/main.py` `_pv_energy_by_day` używa progu gap `<= 600s`. Przy dłuższych
przerwach w telemetrii energia nie jest liczona (bezpieczne, ale zaniżone na dziurach).
- **Do rozważenia:** czy przy trybie offline falownika nie wstawiać interpolacji dla luk < ~30 min.

## 6. Dokładność modeli oszczędności
`backend/main.py` `self_consumed_pv = pv - grid_export` nie rozróżnia, czy eksport
poszedł z PV czy z baterii, a `today_savings` sumuje oszczędność PV + różnicę taryf.
Oszacowanie „ile zarabiamy dzięki PV" — przy akceptowalnej, ale nie księgowej
dokładności.
- **Do rozważenia:** doprecyzować definicję, jeśli mają być pokazywane liczbami w UI.

## 7. Estymacja SOH jest czysto szacunkowa
`backend/diagnostics.py` — wzór `100 - cykle*0.005` (floor 70%) nie ma
bazy w danych producenta.
- **Do rozważenia:** oznaczyć w UI jako „szacunek uproszczony" albo wymienić na
  pomiary napięciowe/coulomb-count z falownika, jeśli dostępne.