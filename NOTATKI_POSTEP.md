# Notatka postępu — straty falownika

Data: 2026-11-06 (aktualizacja 2026-11-11)
Status: kod gotowy i zweryfikowany, **niezacommitowany**.

## Co zostało zrobione

Nowa statystyka: **straty i sprawność samego falownika** (MPPT + ładowarka +
DC/AC + pobór jałowy). Nie obejmuje strat wewnętrznych baterii.

Bilans energii:

```
wejście  = PV + rozładowanie baterii + import z sieci
wyjście  = zużycie domu + ładowanie baterii + eksport do sieci
straty   = wejście - wyjście   (na dobę, ujemne dni zerowane)
sprawność = (wejście - straty) / wejście * 100%
```

Straty liczone per dzień (`_inverter_balance`), żeby stare/błędne dni nie
zaniżały sumy. Dla pojedynczego dnia używane jest `_inverter_metrics`.

## Zmienione pliki

- `backend/main.py`
  - `_inverter_metrics(...)` — bilans dla jednego dnia
  - `_inverter_balance(records)` — suma dziennych strat (clamp >= 0)
  - nowe pola w `/api/v1/stats/daily` i `/api/v1/stats/summary`:
    `inverter_losses_kwh`, `inverter_efficiency_pct`,
    `inverter_input_kwh`, `inverter_output_kwh`
  - nowy endpoint: `GET /api/v1/inverter/efficiency` (opcjonalne `from`/`to`)
- `backend/report.py`
  - PDF: wiersze „Sprawność falownika” i „Straty falownika” + przypis
- `android/app/src/main/java/com/example/deyemonitor/data/Models.kt`
  - pola `inverterLossesKwh`, `inverterEfficiencyPct`,
    `inverterInputKwh`, `inverterOutputKwh` w `DailyStats` i `SummaryStats`
- `android/app/src/main/java/com/example/deyemonitor/ui/HistoriaScreen.kt`
  - nowa karta `FalownikCard` („Straty falownika”) w Historii
- `android/app/src/main/java/com/example/deyemonitor/ui/TerazScreen.kt`
  - sprawność falownika na żywo w środku przepływu mocy
    (`(dom + ładowanie + eksport) / (PV + rozładowanie + import)`)
- `android/app/src/main/java/com/example/deyemonitor/ui/SprzetScreen.kt`
  - karta „Falownik” ze sprawnością, stratami i przetworzoną energią

## Weryfikacja

- `python -m py_compile main.py report.py` — OK
- Test na `backend/energy.db` (2026-09-11..14): 0,57 kWh strat, 99,3% sprawności
- Android skompilowany: `gradle :app:compileDebugKotlin` — BUILD SUCCESSFUL

## Co dalej / jak wznowić

1. `git status` i `git diff` — pokażą wszystkie zmiany (także te sprzed tej notatki).
2. Sprawdzić wizualnie kartę „Straty falownika” (Historia), „Falownik” (Sprzęt)
   i procent sprawności w środku przepływu mocy (Teraz).
3. Opcjonalnie: commit, np. `backend+android: statystyka strat falownika`.

## Uwaga

W repo były już wcześniej niezacommitowane zmiany w `ApiService.kt`,
`MainViewModel.kt`, `RynekScreen.kt` i spora część `HistoriaScreen.kt`
(wykresy godzinowe/miesięczne) — nie były częścią tej pracy i nie zostały
cofnięte.
