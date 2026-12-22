# Lista bugów do poprawy

Status: `[ ]` do zrobienia, `[x]` zrobione.
Zasada: przed każdą poprawką robimy dokładniejszą analizę danego punktu.

---

## 1. Sprawność i straty magazynu — niespójne definicje  ✅ [x]
Pliki: `backend/energy_flow.py`, `backend/main.py`, `backend/report.py`
Analiza: regresja po segmentach ciągłej telemetrii dała pojemność ↔ SOC ≈ 16.0–17.2 kWh/100% (SOC obejmuje pełne 16 kWh, nie 13.6), więc korekta ΔSOC musi używać `BATTERY_CAPACITY_KWH = 16.0`. Dane z 2026-09-12 potwierdziły 1269.9% (licznik bez SOC) oraz 10.41 kWh „strat” na 09-13 przy energii nadal w baterii.
- [x] `main.py:514` – `/stats/daily` liczy `battery_efficiency_pct = bat_dch / bat_ch` (bez SOC i η). Na danych 2026-09-12 zwraca **1269.9%**.
- [x] `main.py:515,579,680` – `battery_losses_kwh = max(0, bat_ch - bat_dch)` ignoruje ΔSOC (zapas energii). Na 2026-09-13 pokazuje 10.41 kWh strat, choć energia jest nadal w baterii.
- [x] `main.py:70,215` – korekta SOC używa `USABLE_BATTERY_KWH = 13.6`, inne moduły używają 16.0 kWh. Brak jednej konwencji SOC→kWh.
- [x] `main.py:217` – clamp `min(100, max(0, eff))` ukrywa błędy; brak `soc_start` daje 42% zamiast oznaczenia braku danych.
- [x] `/api/v1/battery/efficiency` zwraca sprawność korygowaną SOC, ale straty bez korekty.
- [x] Okres < 7 dni w summary bierze sprawność z całego miesiąca, a `/stats/daily` w ogóle nie stosuje reguły min. 7 dni.
Fix: jedno źródło prawdy `battery_period_metrics()` w `energy_flow.py` (ΔSOC z 16 kWh, straty DC z ΔSOC, sprawność AC–AC bez clampowania), wspólny helper `_battery_metrics_for_range()` w `main.py` dla daily/summary/`/battery/efficiency` (reguła min. 7 dni + fallback miesiąca), fallback `soc_start` do pierwszej próbki w zakresie. Dodane pola: `battery_delta_soc_kwh`, `battery_soc_corrected`, `battery_efficiency_soc_corrected`, `battery_efficiency_from/to`. `USABLE_BATTERY_KWH` usunięte; nota w raporcie PDF zaktualizowana.

## 2. „Straty/sprawność falownika” są tautologiczne  ✅ [x]
Pliki: `backend/main.py`, `backend/energy_flow.py`, `backend/collector.py`, `backend/report.py`, Android (`Models.kt`, `HistoriaScreen.kt`, `SprzetScreen.kt`, `TerazScreen.kt`)
Analiza: w telemetrii 4074/7730 próbek ma dokładnie `house_power = pv1 + pv2 + battery_power + grid_power` (reszta to odchył ~110–130 W w nocy lub błędy odczytu rejestrów); dzienne `_inverter_metrics/_inverter_balance` dają 0/100% (09-12) i 0,18 kWh/99,7% (09-13). Bilans mieszał DC baterii z AC sieci, podwójnie licząc straty magazynu.
- [x] Rejestr 653 (`house_power`) = `pv1 + pv2 + battery_power + grid_power`, więc bilans `_inverter_metrics/_inverter_balance` zawsze daje ~0 strat i 99–100% (na danych 09-12: 0/100%, 09-13: 0.18/99.7%). → usunięto pseudo-bilans; pola `inverter_*` zwracają 0.0 + `inverter_metrics_available: false` i wyjaśnienie, endpoint `/api/v1/inverter/efficiency` również oznacza brak danych; UI (Historia/Sprzęt/Teraz) nie pokazuje już fałszywego 0%/100%, PDF bez wierszy „Sprawność/Straty falownika”.
- [x] Bilans miesza straty ładowania/rozładowania baterii (podwójne liczenie z „stratami magazynu”). → bilans falownika usunięty, bateria rozliczana wyłącznie w `battery_period_metrics()`.
- [x] `house_consumption_kwh` jest wielkością pochodną — wpływa na samowystarczalność. → nowy `house_consumption_ac_kwh()` w `energy_flow.py` liczy zużycie domu po stronie AC z liczników: `PV×0.97 + rozładowanie×0.92 − ładowanie/0.96 + import − eksport`; używany w `/stats/daily`, `_compute_summary`, `/self-sufficiency` i collectorze (nowe wpisy). Na 09-13 daje 26.43 kWh zamiast 28.69 kWh (pochodny rejestr zawyżał o straty konwersji), self-suff przeliczone spójnie.

## 3. Znak baterii w szacunku strat 253 V odwrócony  ✅ [x]
Plik: `backend/equipment.py`
Analiza: `battery_power` ma znak + rozładowanie / − ładowanie, więc eksportowa nadwyżka to `pv + batt − house` (przy ładowaniu `batt<0` odejmuje się od nadwyżki, przy rozładowaniu dodaje). Test syntetyczny: pv=5000, batt=+1000, house=2000 → 4000 W nadwyżki; batt=−1000 → 2000 W. Luka > 600 s dawała wcześniej liniowo doliczoną „stratę” za cały czas bez telemetrii.
- [x] `equipment.py:54,175` – `potential = pv - house - batt` → `pv + batt - house` w `_estimate_losses` i `_interval_loss_kwh`.
- [x] `equipment.py:131–132` – strata bez limitu luki czasowej → `_interval_loss_kwh` zwraca 0 dla `gap <= 0` lub `gap > MAX_SAMPLE_GAP_S (600 s)`.
- [x] `equipment.py:211–219` – `status` breakował na pierwszej fazie ≥248 V → najpierw sprawdzane `any(v > 253)` (crit), potem `any(v >= 248)` (warn), inaczej ok; L1=250, L2=254 daje `crit`.

## 4. Kalkulator zasięgu baterii ignoruje rzeczywiste rozładowanie  ✅ [x]
Plik: `backend/battery_range.py`
Analiza: przy rozładowaniu licznik `hours_left` brał `avg_load` (moc domu), a `avg_batt` (średnia z 1 h) był liczony i nieużywany; najnowsze dane: SOC 46%, bateria 499 W → 8.3 h zamiast 10.9 h z domu 382 W. Dla ładowania PV przyjęto sprawność `ETA_CH=0.96` z `energy_flow.py` i limit mocy ładowania 6 kW (obserwowany plateau ~6.1–6.2 kW na 09-13); testy syntetyczne potwierdziły cap 6000 W i efekt sprawności.
- [x] `battery_range.py:64–65` – `hours_left` używa `avg_batt` (fallback do chwilowego `battery_power`, gdy średnia ≤ 0), z minimum 100 W; dom 382 W / bateria 499 W daje teraz 8.3 h zamiast 10.9 h.
- [x] `battery_range.py` – ładowanie z PV: `solar_charge_power = min((avg_pv - avg_load) × ETA_CH, MAX_CHARGE_POWER_W = 6000 W)`, a `solar_charging_rate_w` zwraca efektywną moc DC; konstruktor przyjmuje `max_charge_power_w` i `charge_efficiency`.

## 5. Samowystarczalność  ✅ [x]
Plik: `backend/main.py`
Analiza: `records[0]` to najnowszy wpis (w bazie Sep, dziś Dec → pokazywał stary dzień jako „dziś”); `utcnow().strftime("%Y-%m")` porównywane z lokalnymi datami; passa liczyła kolejne rekordy bez sprawdzania, czy następują po sobie kalendarzowo (luka między 04.09 i 02.09 sklejała passę 4 dni); `records[:7]` zwracało daty malejąco.
- [x] `main.py:843` – „dzisiejszy” rekord pobierany po lokalnej dacie `datetime.now(WARSAW).date()`; brak wpisu na dziś daje `today_self_sufficiency_pct = 0.0` zamiast starego rekordu.
- [x] `main.py:861–876` – `max_streak` i `current_streak` wymagają ciągłych dni kalendarzowych (luka zeruje passę); `current_streak` liczony wstecz od lokalnego dziś i wymaga wpisu na dziś; brakujący dzień przerywa passę.
- [x] `main.py:850` – miesiąc porównywany po lokalnym `(year, month)` z `datetime.now(WARSAW)` (koniec problemu z `utcnow` na przełomie miesiąca).
- [x] `main.py:885–896` – `last_7_days` zwracane rosnąco chronologicznie (`reversed(records[:7])`).
Test syntetyczny: dni 0–2 dobre, dzień 3 brak, dzień 4 dobry, dzień 5 z importem, dni 6–7 dobre → `current=3`, `max=3` (wcześniej luka dawała `max=4`); brak dnia 0 → `today=0`, `current=0`.

## 6. Godzinowy wykres zużycia/produkcji zaniża/zawyża kWh  ✅ [x]
Plik: `backend/main.py`
Analiza: `/stats/hourly-power` sumował średnie W z każdej godziny `/1000`, traktując częściowe godziny i pojedyncze próbki (np. 09-13 godz. 19: jeden glitch 9527 W) jak pełne 60 min; dodatkowo wykres używał pochodnego `house_power` (rejestr 653). Na 09-13 dawało to 56.20/40.85 kWh zamiast dziennych 55.41/26.43 kWh. Po integracji trapezowej po rzeczywistych interwałach ≤600 s i liczeniu domu po stronie AC: 55.57/26.85 kWh.
- [x] `main.py:822–823` – zamiast sumy średnich godzinowych `/1000` `_hourly_power()` zwraca też energię kWh całkowaną trapezowo po interwałach próbek (max 600 s) i przydzieloną do godziny środka interwału; izolowana próbka nie wnosi energii.
- [x] Wykres używa `_house_power_ac_w()` (ten sam model AC co `house_consumption_ac_kwh()`: PV×97% + rozładowanie×92% − ładowanie/96% + import − eksport) zamiast `house_power` z rejestru 653.
Weryfikacja: 09-13: 55.57/26.85 kWh (dzienne 55.41/26.43), 09-14: 12.73/2.77 (12.69/2.76), 09-12: 0.41/4.16 (0.41/4.45).

## 7. Odczyt temperatury z rejestru (heurystyka > 100)  ✅ [x]
Plik: `backend/collector.py`
Analiza: rejestry Deye 540/586 mają skalę `(raw − 1000) × 0,1 °C` (PLAN §1.3); dotychczasowa heurystyka `raw/10 if abs(raw)>100 else raw` dawała np. raw 1325 → 132,5 °C (poza zakresem → cichy fallback 32,5 °C) oraz raw 100 → 100 °C zamiast 0,0 °C. W bazie 7113/7730 próbek ma stałe 32,5/24,0 bo trafiało w fallback; pierwsze 617 to stare domyślne 30/25 modelu.
- [x] `collector.py` – dekodowanie temperatur wprost `(to_signed_16(raw) - 1000) / 10.0` dla rejestrów 540 i 586; fallback poza zakresem nadal zapewnia liczbę dla API, ale loguje warning z surową wartością zamiast cicho maskować błąd.
Test formuły: 1000→0,0; 1325→32,5; 1240→24,0; 950→−5,0; 2000→100,0 °C.

## 8. Strefy czasowe i daty  ✅ [x]
Pliki: `backend/equipment.py`, `backend/main.py`, `backend/energy_prices.py`, `backend/battery_health.py`, `backend/g12w_calculator.py`, `backend/advisor.py`, `backend/report.py`
Analiza: telemetria jest w UTC (naive), a granice lokalnej doby budowano jako naiwne `00:00` i porównywano z UTC (latem przesunięcie 2 h, zimą 1 h); bucketing `r.timestamp.date()`/`ts.date()` przypisywał próbki 00:00–02:00 do poprzedniego dnia; etykiety `strftime("%H:%M")` pokazywały UTC. `date.today()`/`datetime.now()` zależały od strefy serwera. W `refresh_hourly_exports` `cursor = last + 1 day` pomijał ponowne przeliczenie najnowszego dnia.
- [x] `equipment.py` – helpery `_local_day_bounds_utc()` (poprawnie obsługują DST przez `ZoneInfo`) i `_localize_utc()`; `build_voltage_month_stats`/`build_voltage_snapshot` filtrują po lokalnej dobie i bucketują po lokalnej dacie; wszystkie etykiety czasu (`series`, `latest.time`, `today_max.time`, `fuse_guard.last_event_time`) w czasie Warszawy. Dodatkowo naprawiono duplikowanie ostatniego punktu serii (`last_idx`).
- [x] `main.py` – `_pv_energy_by_day` liczy granice doby lokalnej w UTC i bucketuje po lokalnej dacie (`_localize_utc`); statystyki PV dla 2026-09-13 nadal 55,57 kWh, ale bez wycieku do sąsiednich dni UTC. `get_pv_forecast` używa lokalnego dziś.
- [x] `energy_prices.py` – lokalne `today` (Warszawa), `start_dt` od lokalnej północy w UTC, `cursor = last` zamiast `last + 1 day` (najnowszy zapisany dzień jest przeliczany), `generated_at` w czasie Warszawy.
- [x] `battery_health.py` – `backfill_battery_health` i `track_sample` mapują dzień przez `Europe/Warsaw` (naiwne znaczniki traktowane jako UTC), więc próbki z UTC po 22:00 trafiają do właściwego dnia lokalnego.
- [x] `g12w_calculator.py`, `advisor.py`, `report.py` – domyślne `datetime.now()`/`date.today()` zamienione na czas Warszawy.
Weryfikacja: granice lata 2026-09-13 = 2026-09-12 22:00–2026-09-13 22:00 UTC, zima = 23:00–23:00; syntetyczna próbka 2026-09-12 22:30 UTC trafia do 2026-09-13; etykiety napięć 00:30/01:00/23:59; `refresh_hourly_exports` przelicza istniejący wpis 999 kWh dla najnowszego dnia do 0,002778 kWh i nie rusza starszych.

## 9. Zdrowie baterii / SOH  ✅ [x]
Pliki: `backend/main.py`, `backend/battery_health.py`, `backend/diagnostics.py`
Analiza: wykres dzienny liczył skumulowane `weighted_discharge_kwh` od `0` dla `rows[-90:]`, więc po 90 dniach SOH „resetował się” do ~100% (faktyczne zużycie sprzed okna znikało). `diagnostics.py` używał innej krzywej degradacji (0,005%/cykl, podłoga 70%) niż `BatteryHealthTracker` (20% / 6000 cykli = 0,00333%/cykl, do 80% EOL, bez sztucznej podłogi) – te same cykle dawały różne SOH w `/battery/health` i `/diagnostics`.
- [x] `main.py` – `cum_weighted` startuje od sumy `weighted_discharge_kwh` z rekordów przed 90-dniowym oknem; na 100 dniach po 1 cyklu/dzień pierwszy punkt okna (dzień 11) = 99,96%, ostatni = 99,67% (brak resetu), zgodne z `estimated_soh_percent`.
- [x] `diagnostics.py` – `SystemDiagnostics` przyjmuje współdzielony `BatteryHealthTracker` i liczy SOH przez `soh_for()` (ta sama krzywa 100→80% / 6000 cykli, bez podłogi 70%); `main.py` przekazuje ten sam `health_tracker`. Test: 6000 cykli → 80,0% (wcześniej 70,0%), 3000 cykli → 90,0%.

## 10. Raport PDF  ✅ [x]
Plik: `backend/report.py`
Analiza: `_pick_sales_bucket` dostawało `date`, a porównywało je z `str` (`today.isoformat()`), więc żaden warunek nie był prawdziwy i sekcja „Depozyt prosumencki (RCE)” nigdy się nie renderowała. Dla okresów < 7 dni sprawność AC–AC pochodzi z miesiąca (`_efficiency_range`), ale PDF pokazywał tylko samą wartość bez informacji, jakiego okresu dotyczy.
- [x] `_pick_sales_bucket(sales, d_from, d_to=None)` – porównuje `date` z `date` (dopuszcza też ISO string), a przy podanym `d_to` wymaga zakresu kończącego się lokalnego dziś, żeby historyczny raport nie pokazywał bieżącego miesiąca; `build_report_pdf` przekazuje oba końce zakresu. Test: dziś→`today`, 1. dzień miesiąca→`month`, 1.01→`year`, `date.min`→`total`, zakres historyczny→`None`.
- [x] PDF – wiersz „Sprawność AC–AC” pokazuje adnotację `(okres min. 7 dni: YYYY-MM-DD – YYYY-MM-DD)`, gdy sprawność pochodzi z dłuższego zakresu niż żądany (np. raport 2-dniowy 09-12–09-13 → adnotacja o 09-01–09-13); przy zgodnym zakresie bez adnotacji.

## 11. Nieatomowy odczyt Modbusa  ✅ [x]
Plik: `backend/collector.py`
Analiza: `_fetch_data_sync` wykonywał 6 osobnych odczytów (temp 540, blok baterii 586–590, sieć 625, dom 653, PV 672–673, napięcia 598–600), więc przy zmianie obciążenia wartości pochodziły z różnych chwil (np. dom 2431 W przy pv+batt+grid 47 W). PLAN §1.2 dopuszcza ≤125 rejestrów na zapytanie, więc cały zakres 540–673 (134 rej.) trzeba podzielić na dwa ciągłe bloki.
- [x] `collector.py` – zamiast osobnych odczytów są dwa ciągłe bloki: **540–659** (120 rej.: temp falownika 540, bateria 586–590, napięcia 598–600, sieć 625, dom 653) i **672–673** (PV1/PV2); wszystkie wartości dekodowane przez stałe przesunięcia z jednego snapshotu. Krótka/niepełna odpowiedź bloku rzuca `ValueError` zamiast zwracać częściowe dane.
Test fałszywym klientem: dokładnie 2 wywołania `(540,120)` i `(672,2)`, poprawne dekodowanie SOC/temp/mocy/napięć; odpowiedź 1-rejestrowa dla bloku PV → `None`.

## 12. SQLite / commity / obsługa błędów  ✅ [x]
Pliki: `backend/collector.py`, `backend/battery_health.py`, `backend/main.py`
Analiza: każda próbka (10 s) robiła 3 osobne `commit()` (telemetria, statystyki dzienne, zdrowie baterii), więc częściowy zapis mógł zostawić rozjechane tabele; `collector.py` i `main.py` tworzyły dwa niezależne silniki SQLite na ten sam plik; brak WAL i `busy_timeout` powodował `database is locked` przy wątkach refreshera cen i backfillu; `_fetch_data_sync` łapał każdy wyjątek jako „inverter offline”, a `run()` łapał błędy DB razem z Modbusem, bez tracebacku.
- [x] `collector.py` / `battery_health.py` – `update_daily_stats(..., commit=False)` i `track_sample(..., commit=False)` tylko modyfikują sesję; `run()` zapisuje telemetrię + statystyki dzienne + zdrowie w **jednej transakcji** i jednym `commit()`, a przy błędzie robi `rollback()` i loguje `logger.exception(...)` (pełny traceback) jako błąd zapisu DB. Test: `after_commit` = 1 po całej próbce; rollback nie zostawia żadnego z 3 rekordów.
- [x] `main.py` – używa współdzielonego `engine` i `SessionLocal` z `collector.py` (jeden silnik, `main.engine is collector.engine`); usunięto duplikat `create_engine`.
- [x] `collector.py` – na połączeniu SQLite ustawiane `PRAGMA busy_timeout=30000`, `journal_mode=WAL`, `synchronous=NORMAL` oraz `connect_args timeout=30`. Weryfikacja: `journal_mode=wal`, `busy_timeout=30000`.
- [x] `collector.py` – błędy transportu/Modbusa (`OSError`, `TimeoutError`, `Empty`, `NoSocketAvailableError`, `V5FrameError`, `CRCError`, `ModbusError`) są logowane jako „Modbus/inverter communication error” z tracebackiem i zwracają `None`; błędy dekodowania/logiki propagują do `run()` i są logowane jako nieoczekiwany błąd z tracebackiem; błędy DB mają osobny handler z `rollback()` i tracebackiem. Test: klient offline → `None` z logiem Modbus; uszkodzony blok → `TypeError` propaguje (nie jest maskowany jako offline). `main.py` – błędy pętli cen i backfillu logowane przez `logger.exception`. 

## 13. Backfille na starcie  ✅ [x]
Pliki: `backend/main.py`, `backend/collector.py`, `backend/models.py`
Analiza: `backfill_grid_charge_stats` przy każdym starcie ładowało całe `telemetry_raw` do pamięci (`.all()`) i przeliczało całą historię, mimo że kolumny są już wypełnione; `backfill_pv_strings` przy brakach szukało telemetrii w całym zakresie od–do, a `_pv_energy_by_day` wczytywało wszystkie wiersze zakresu do listy. Brak trwałego znacznika „backfill wykonany” powodował powtarzanie skanu po restarcie.
- [x] `models.py` – nowa tabela `BackfillState(name, completed_at)` jako trwały znacznik jednorazowych migracji.
- [x] `collector.py` – `backfill_grid_charge_stats` sprawdza znacznik `grid_charge_stats` i kończy natychmiast po wykonaniu (również dla pustej bazy); telemetria czytana strumieniowo przez `yield_per(1000)` zamiast `.all()`; znacznik zapisywany w tym samym commicie co wyniki. Test: pierwsze wejście wypełnia dzień, drugie wykonuje tylko zapytanie o znacznik (0 zapytań do `telemetry_raw`).
- [x] `main.py` – `backfill_pv_strings` ma znacznik `pv_strings` (zapisywany także, gdy nie ma celów), a `_pv_energy_by_day` streamuje `(timestamp, pv1_power, pv2_power)` przez `yield_per(1000)` zamiast `.all()`. Na danych 2026-09-13 wynik nadal 55,57 kWh; syntetyczny backfill 3600/1800 W przez 10 s daje 0,01/0,005 kWh, drugie wywołanie nie odpytuje telemetry.

## 14. Prognoza PV / doradca  ✅ [x]
Pliki: `backend/forecast.py`, `backend/advisor.py`, `backend/main.py`
Analiza: `rad` z API mogło być `None` (→ `TypeError` w `rad / 1000`); zachodni string mnożył tę samą godzinę promieniowania co południowy mimo komentarza o późniejszym szczycie; każdy request `/forecast` i `/advisor` uderzał w Open-Meteo (brak cache); `advisor` brał `uv_index_max[1]` na sztywno, co przy krótszej odpowiedzi rzucało `IndexError` (maskowany cichym defaultem 5.0, ale też mylił datę przy braku `time`).
- [x] `forecast.py` – `rad_at()` traktuje `None`/brak indeksu jako 0 i clampuje ujemne; zachodni string używa promieniowania sprzed 3 godzin (`WEST_SHIFT_HOURS=3`), więc szczyt PV2 przesuwa się na ~15–16; cache TTL 900 s z blokadą wątków (`clear_cache()` do testów), nieudane odpowiedzi nie są cache'owane.
- [x] `advisor.py` – konstruktor przyjmuje współdzielony `forecaster` (`main.py` przekazuje ten sam obiekt co `/forecast`, więc jedna cache dla obu endpointów); fallback UV dopasowuje datę jutra w `daily.time` i bezpiecznie pobiera `uv_index_max` (brak daty/wartości → 5.0), zapytanie z `forecast_days=2`.
Test: promieniowanie `[..., None]` → 0,0; dla godz. 14 (rad 1000) PV1 = 7225 W, PV2 = 840 W (rad z godz. 11 = 300); drugi call bez nowego HTTP; TTL=0 odświeża; advisor z UV 7,5 / brakującą wartością jutra nie rzuca wyjątku; `main.advisor.forecaster is main.forecaster`.

## 15. Ceny energii (TGE)  ✅ [x]
Plik: `backend/energy_prices.py`
Analiza: w `ensure_prices` pętla obejmowała tylko wczoraj/dziś/jutro, więc warunek `delivery < today - RETRY_DAYS` nigdy nie był prawdziwy i brakowało retry dla starszych brakujących dni; parser pomijał ceny równe 0 (a także ujemne byłyby odfiltrowane przez `price_mwh == 0`? ujemne przechodziły, zero nie) i zwracał `None` przy <20 godzinach, co powodowało ciche zastąpienie całego dnia cenami demo; `refresh_hourly_exports` bez zapisanych eksportów startowało od `today - 400 dni` i wczytywało całą telemetrię przez `.all()`.
- [x] `ensure_prices` – pętla od `today - RETRY_DAYS` do `today + 1` (dziś-3…jutro), z pomijaniem dni mających już 24 ceny TGE; brak demo dla dni historycznych, dla dziś/jutra jawne `logger.warning` przy przejściu na demo. Test: puste DB → 5 prób pobrania (w tym dziś−3), dzień z 24 cenami TGE pomijany przy kolejnym wywołaniu.
- [x] `_parse_tge_hourly` – zapisuje każdą poprawną cenę, w tym `0` i ujemne; nie odrzuca już dnia przy <20 godzinach (zwraca częściowy wynik i loguje warning `x/24`), `None` tylko gdy nie znaleziono żadnej ceny. Test: 24 godziny z cenami 0 / −50 / 100 PLN/MWh → 0,0 / −0,05 / 0,1 zł/kWh; 15 godzin → zwrócone 15 z warningiem.
- [x] `refresh_hourly_exports` – gdy brak `HourlyExport`, start wyznacza najstarsza próbka telemetrii (`min(timestamp)` w UTC → lokalna data) zamiast sztywnych 400 dni; odczyt streamowany `yield_per(1000)` po `(timestamp, grid_power)`; nadal przelicza najnowszy zapisany dzień i nie dubluje energii. Test: telemetria od 2026-09-13 → zapytanie z granicą 2026-09-12 22:00 UTC (początek doby lokalnej), eksport 0,002778 kWh dla godz. 0, drugi przebieg bez zmiany wartości.

## 16. Alerty — porównanie float  ✅ [x]
Plik: `backend/main.py`
Analiza: pojedyncza próbka z `grid_power == 0.0` (chwilowa równowaga sieci przy pracy baterii) wystarczała do alertu „PGE wyłączyło prąd”.
- [x] `main.py` – usunięty warunek `grid_power == 0.0`; nowy `_is_sustained_grid_loss()` wymaga `|grid_power| <= 10 W` i `house_power > 100 W` przez co najmniej 60 s ciągłej telemetrii (luka > 120 s przerywa serię), dopiero wtedy dodawany jest alert „Zanik sieci (Off-grid)”.
Test: 70 s serii z −3/5 W i domem 300 W → alert; jedna próbka → brak; dom 10 W → brak; 5 W ale luka 130 s → brak; sieć 50 W → brak.

## 17. Nazewnictwo `elapsed_kwh` i heurystyka `grid_charge_pool`  ✅ [x]
Plik: `backend/energy_flow.py`, `backend/main.py`
- [x] `energy_flow.py` – `elapsed_kwh` (dawny błąd nazewnictwa) zastąpione jawnym `kwh_per_watt = elapsed_seconds / 3_600_000.0`; uwaga: sama zmiana nazwy na `elapsed_hours` z dzieleniem przez 3600 wprowadzała ×1000 (W·h zamiast kWh) w `charge_dc`, `discharge_dc` i `grid_charge_ac` — poprawione i pokryte testem (1 kW przez 1 h → 1,0 kWh DC; 30 s → 0,00833 kWh; rozładowanie z puli 0,5/8 kWh → 0,0625×0,92 kWh).
- [x] `_energy_flow_payload()` dopisuje do odpowiedzi `/stats/daily` i `/stats/summary` pola `energy_flow_estimated: true` oraz `energy_flow_note` z tekstem, że `grid_battery_charge_*`/`battery_from_grid_*` są szacunkami heurystycznymi, a nie pomiarem licznika.
Test: payload zawiera oba pola i notę.

## 18. Raport PDF na Windows — brak polskich znaków  ✅ [x]
Plik: `backend/report.py`
Analiza: lista czcionek miała wyłącznie ścieżki linuksowe, więc na Windows zostawał Helvetica bez polskich znaków.
- [x] `report.py` – `_font_candidates()` sprawdza kolejno DejaVu/Liberation/Ubuntu na Linuksie oraz DejaVu/Segoe UI/Arial/Calibri w `%WINDIR%\Fonts`; wybrana para TTF jest rejestrowana dla stylów regularnych i bold; gdy brak żadnej, logowany jest warning o fallbacku Helvetica.
Test na Windows: zarejestrowano `Rpt` (Segoe UI), PDF z polskimi znakami wygenerowany poprawnie.

## 19. Domyślny token API  ✅ [x]
Plik: `backend/auth.py`
- [x] Aktualizacja 2026-12: fallback usunięty, backend bez `API_TOKEN` nie wystartuje.
- [x] (Wcześniej) Fallback `dev-only-change-me` ustawiany był tylko z `logger.warning(...)` (zamiast `print`), więc trafia do logu aplikacji/ systemd. Token z `API_TOKEN` lub `backend/.env` ma pierwszeństwo.
Test: import bez zmiennej i bez `.env` → token `dev-only-change-me` + warning w logu; z `.env` → token z pliku, bez warningu.
