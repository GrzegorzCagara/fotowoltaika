# Deye Home: plan danych i obliczeń

Dokument opisuje, skąd brać każdą liczbę widoczną w makiecie (`index.html`) i jak ją policzyć.
Falownik: numer seryjny **2512103280**. Z funkcji aplikacji (3 fazy, bateria 16 ogniw ≈ 51,2 V) wynika, że to
**trójfazowa hybryda Deye z baterią niskonapięciową (LV)**, czyli rodzina SUN-xK-SG04LP3 / SG05LP3.
Model trzeba potwierdzić w Kroku 0.

Źródło mapy rejestrów: dokumentacja Deye *MODBUS RTU V105.1 (2023-10-06)* w wersji z projektu
`davidrapan/ha-solarman` (plik `inverter_definitions/deye_p3.yaml`, testowany na 12K-SG04LP3).

---

## 0. Weryfikacja przed kodowaniem (1 wieczór)

| Co sprawdzić | Jak | Oczekiwany wynik |
|---|---|---|
| Typ urządzenia | rejestr **0** | `5` lub `0x0500` = *LV 3-Phase Hybrid*. `6` = HV, wtedy skale z kolumny HV poniżej |
| Numer seryjny falownika | rejestry **3–6** (ASCII) | porównaj z tabliczką; patrz uwaga niżej |
| Moc znamionowa | rejestry **20–21** (U32, ×0,1 W) | np. 10000 W |
| Liczba MPPT / faz | rejestr **22** (MPPT = `(v & 0x0F00) >> 8`, fazy = `v & 0x000F`) | 2 MPPT, 3 fazy |
| Zegar falownika | rejestry **62–64** | musi zgadzać się z czasem PL, bo liczniki „Today” zerują się o północy według zegara falownika |
| Znak mocy baterii | podczas ładowania odczytaj **590** | wartość **ujemna** przy ładowaniu, dodatnia przy rozładowaniu |
| Znak mocy sieci | podczas eksportu odczytaj **625** | wartość **ujemna** przy eksporcie, dodatnia przy poborze |
| Który string to Południe | zasłoń jedno pole lub porównaj rano i po południu | PV1 i PV2 przypisz w konfiguracji (`mppt.south = 1`, `mppt.west = 2`) |

> **Uwaga do numeru 2512103280.** Numer seryjny falownika nie mówi, jaki to model. Trzeba odczytać rejestr 0 albo
> tabliczkę. Jeśli 2512103280 to numer **loggera Solarman** (naklejka na „kostce” Wi-Fi), a nie falownika, to właśnie tego numeru
> używa się w nagłówku protokołu Solarman V5 do połączenia lokalnego (patrz §1).

---

## 1. Pobieranie danych

### 1.1 Architektura (rekomendacja)

```
Falownik ── RS485 ── Logger Solarman (Wi-Fi) ──TCP:8899──► Serwer domowy (RPi / NAS / Docker)
                                                           │  polling co 10 s, zapis, obliczenia,
                                                           │  RCE (PSE), Solcast, Telegram
                                                           ▼
                                                    REST/WebSocket API ──► Aplikacja (Kotlin)
```

- Telefon **nie odpytuje falownika bezpośrednio**, bo poza domową siecią Wi-Fi nie ma dostępu do loggera, a w tle Android i tak
  ogranicza pracę aplikacji. Potrzebny jest serwer działający cały czas, który zbiera próbki i wysyła alerty.
  Aplikacja tylko wyświetla dane.
- Połączenie lokalne: protokół **Solarman V5** na porcie 8899 loggera. Ramka V5 zawiera numer seryjny loggera i zapytanie
  Modbus RTU (funkcja 0x03). Gotowe biblioteki: `pysolarmanv5` (Python). W Kotlinie trzeba napisać własną ramkę V5 (~150 linii)
  i dołożyć do niej Modbus RTU, np. przez `j2mod`.
- Alternatywa bez serwera lokalnego: API chmury Solarman / Deye Cloud. Ma rozdzielczość **5 min** i limity zapytań.
  Wystarczy do Historii, ale nie do ekranu „Na żywo” ani alertów 253 V.

### 1.2 Harmonogram odczytów

| Blok | Rejestry | Co ile | Po co |
|---|---|---|---|
| A: moce, napięcia, prądy | **586–600**, **604–659**, **672–683** (≤ 125 rej. w zapytaniu, np. 586–659 i 672–708) | **10 s** | Teraz, 253 V, strażnik faz |
| B: liczniki energii | **500–558** | **60 s** | Historia, depozyt, samowystarczalność |
| C: BMS | **210–223**, **10032–10063** (Battery 1) | **60 s** | bateria, ochrona zimowa |
| D: info | **0–22**, **62–64** | przy starcie i raz na dobę | identyfikacja, zegar |

Każdą próbkę zapisz z sygnaturą czasu serwera (UTC) w bazie szeregów czasowych (TimescaleDB, InfluxDB albo SQLite z
tabelą `samples(ts, key, value)`). Po każdej pełnej godzinie licz agregaty godzinowe (§6).

### 1.3 Dekodowanie

| Reguła | Znaczenie |
|---|---|
| U16 | bez znaku |
| S16 | ze znakiem (uzupełnienie do 2) |
| U32 `[lo, hi]` | `hi * 65536 + lo`: **pierwszy rejestr to młodsze słowo** |
| S32 `[lo, hi]` | jak wyżej, potem ze znakiem |
| Temperatura | `(raw − 1000) × 0,1` °C |

Skale zależne od wersji baterii (LV/HV) w tabelach podaję dla **LV**, a w nawiasie dla HV.

---

## 2. Rejestry: słownik

### Moce i napięcia (blok A)

| Klucz w kodzie | Rejestr | Typ | Skala | Jedn. | Uwagi |
|---|---|---|---|---|---|
| `pv1Power` | 672 | U16 | ×1 (HV ×10) | W | MPPT1 (Południe) |
| `pv2Power` | 673 | U16 | ×1 (HV ×10) | W | MPPT2 (Zachód) |
| `pv1Voltage` / `pv1Current` | 676 / 677 | U16 | ×0,1 | V / A | diagnostyka stringu |
| `pv2Voltage` / `pv2Current` | 678 / 679 | U16 | ×0,1 | V / A | |
| `battTemp` | 586 | U16 | (raw−1000)×0,1 | °C | temperatura z czujnika falownika |
| `battVoltage` | 587 | U16 | ×0,01 (HV ×0,1) | V | |
| `soc` | 588 | U16 | ×1 | % | |
| `battPower` | 590 | S16 | ×1 (HV ×10) | W | **+ rozładowanie, − ładowanie** |
| `battCapacityAh` | 592 | U16 | ×1 | Ah | „corrected capacity” |
| `gridV1..3` | 598, 599, 600 | U16 | ×0,1 | V | **napięcie sieci L1–L3** (253 V) |
| `gridFreq` | 609 | U16 | ×0,01 | Hz | |
| `extCt1..3Current` | 613, 614, 615 | S16 | ×0,01 | A | prąd na przyłączu (jeśli jest zewnętrzny CT/licznik) |
| `intCt1..3Current` | 610, 611, 612 | S16 | ×0,01 | A | wewnętrzny CT |
| `gridL1..3Power` | [622,687], [623,688], [624,689] | S32 | ×1 | W | moc na fazę na przyłączu |
| `gridPower` | [625, 690] | S32 | ×1 | W | **+ pobór, − eksport** |
| `inverterPower` | [636, 694] | S32 | ×1 | W | moc AC falownika |
| `loadL1..3Power` | [650,656], [651,657], [652,658] | S32 | ×1 | W | |
| `loadPower` | [653, 659] | S32 | ×1 | W | zużycie domu |
| `upsPower` | [643, 699] | S32 | ×1 | W | wyjście backup/UPS |
| `gridRelay` | 552 | U16 | bity | – | stan przekaźnika sieci (tryb UPS / wyłączenie) |
| `deviceState` | 500 | U16 | 0 standby, 1 self-test, 2 normal, 3 alarm, 4 fault | – | |
| `alarm` / `fault` | [553,554] / [555–558] | bity | – | – | kody błędów (np. przepięcie sieci) |

### Liczniki energii (blok B), skala ×0,1 kWh

| Klucz | Rejestr | Typ | Opis |
|---|---|---|---|
| `todayProduction` | 529 | U16 | produkcja PV dziś |
| `totalProduction` | [534, 535] | U32 | produkcja od początku |
| `todayBattCharge` / `todayBattDischarge` | 514 / 515 | U16 | |
| `totalBattCharge` / `totalBattDischarge` | [516,517] / [518,519] | U32 | |
| `todayImport` / `todayExport` | 520 / 521 | U16 | pobór / oddanie do sieci dziś |
| `totalImport` / `totalExport` | [522,523] / [524,525] | U32 | |
| `todayLoad` | 526 | U16 | zużycie domu dziś |
| `totalLoad` | [527, 528] | U32 | |
| `dcTemp` / `acTemp` | 540 / 541 | S16 | (raw−1000)×0,1 °C, temperatury falownika |

### BMS (blok C)

| Klucz | Rejestr | Skala | Opis |
|---|---|---|---|
| `bmsSoc` | 214 | ×1 % | SOC wg BMS |
| `bmsVoltage` | 215 | ×0,01 V | |
| `bmsCurrent` | 216 | S16 ×1 A | |
| `bmsMaxChargeCurrent` | 218 | ×1 A | limit narzucony przez BMS (np. zimą) |
| `bmsMaxDischargeCurrent` | 219 | ×1 A | |
| `bmsAlarm` / `bmsFault` | 220 / 221 | bity | |
| `b1MaxCellTemp` / `b1MinCellTemp` | 10043 / 10044 | (raw−1000)×0,1 °C | **ochrona zimowa** |
| `b1Soh` | 10048 | ×0,1 % | **SOH** |
| `b1CapacityAh` | 10050 | ×0,1 Ah | |
| `b1MaxCellV` / `b1MinCellV` | 10054 / 10055 | ×0,001 V | **balans ogniw** |
| `b1Cycles` | 10056 | ×1 | cykle |

> Rejestry 10032+ działają tylko wtedy, gdy bateria rozmawia z falownikiem po CAN/RS485 w protokole obsługiwanym przez Deye
> i firmware je udostępnia. Jeśli zwracają 0, SOH, cykle i napięcia ogniw są dostępne tylko przez aplikację producenta baterii.
>
> **Korekta względem makiety:** falownik podaje tylko **min i max napięcia ogniwa**, a nie 16 osobnych wartości. Wykres 16 słupków
> zastąp kafelkiem „min / max / Δ mV” z trendem Δ z 30 dni.

---

## 3. Konfiguracja użytkownika (plik lub ekran ustawień)

```yaml
battery:
  capacityKwh: 16.0          # użyteczna pojemność
  minSocPercent: 10
  winterTempC: 12            # próg ochrony zimowej
  winterMaxCRate: 0.2
mppt: { south: 1, west: 2 }
fuse:
  amps: 25                   # bezpiecznik przedlicznikowy
  warnPercent: 80
  critPercent: 95
tariff:
  current: G12
  g12:
    t1PricePerKwh: 1.12      # energia + dystrybucja zmienna, brutto
    t2PricePerKwh: 0.62
    t2Hours: ["22-06", "13-15"]   # zależne od OSD; w PGE 13–15 tylko w lecie, sprawdź na umowie
  g11:
    pricePerKwh: 0.98
netBilling:
  priceCoefficient: 1.23     # współczynnik do RCE; sprawdź na fakturze od sprzedawcy
  negativePriceValue: 0      # przy RCE < 0 wartość eksportu = 0 zł
voltage:
  deratingV: 248
  tripV: 253
solcast:
  apiKey: "…"
  siteSouth: "xxxx-xxxx"     # konto hobbystyczne pozwala na 2 strony dachu: Południe i Zachód
  siteWest:  "yyyy-yyyy"
```

---

## 4. Źródła zewnętrzne

### 4.1 RCE (PSE)
- API: `https://api.raporty.pse.pl/api/rce-pln?$filter=business_date eq '2026-09-24'`.
  Nazwy pól (cena i okres) sprawdź w pierwszej odpowiedzi.
- Ceny są podawane **w zł/MWh**, więc dziel przez 1000, żeby mieć zł/kWh.
- Od przejścia rynku na 15-minutowe okresy rozliczeniowe PSE publikuje RCE **co 15 min**. Przechowuj rekordy 15-minutowe.
  Do rozliczenia net-billing i wykresu godzinowego licz średnią z 4 kwadransów, chyba że sprzedawca rozlicza kwadransami
  (sprawdź na fakturze).
- Ceny na jutro pojawiają się ok. **14:00–15:00**. Pobieraj je co 15 min od 13:30 do skutku, a raz na dobę pobierz ponownie dzień
  bieżący.

### 4.2 Solcast
- `GET https://api.solcast.com.au/rooftop_sites/{site}/forecasts?format=json` (limit hobbystyczny: ~10 zapytań na dobę na konto).
- Pole `pv_estimate` to moc w kW dla okresu 30 min. Energia okresu = `pv_estimate × 0,5 h`.
- Pobieraj o 05:00, 09:00, 12:00, 15:00 i 21:00 dla obu stron dachu. Sumuj Południe + Zachód, żeby mieć prognozę całości.
- Zapisuj też `pv_estimate10` / `pv_estimate90`, żeby w przyszłości pokazać przedział niepewności.

---

## 5. Obliczenia na żywo (ekran Teraz)

Oznaczenia z próbki co 10 s: `P_pv = pv1Power + pv2Power`, `P_bat = battPower`, `P_grid = gridPower`, `P_load = loadPower`.

### 5.1 Przepływ mocy
| Linia | Wartość | Kierunek |
|---|---|---|
| Panele → falownik | `P_pv` | zawsze do falownika |
| Falownik ↔ bateria | `abs(P_bat)` | `P_bat < 0`: do baterii (ładowanie), `> 0`: z baterii |
| Falownik ↔ sieć | `abs(P_grid)` | `P_grid < 0`: do sieci (eksport), `> 0`: z sieci |
| Falownik → dom | `P_load` | zawsze do domu |
| Sprawność falownika (środek) | `(P_load + max(−P_bat,0) + max(−P_grid,0)) / (P_pv + max(P_bat,0) + max(P_grid,0))` | pokazuj średnią z 5 min, bo chwilowa wartość skacze |

- Próg „linia nieaktywna”: `< 50 W`.
- Prędkość kropek: `czasPrzejścia = clamp(3,4 − 0,35 × kW, 0,9 s, 3,4 s)`.
- Podpis pod panelami „S x,x · W y,y” to `pv1Power` i `pv2Power`.

### 5.2 Kafelki
| Kafelek | Wartość | Podpis |
|---|---|---|
| Produkcja PV | `P_pv` | sparkline z próbek od świtu (średnie 5-min) |
| Bateria | `soc` | `P_bat` (ładowanie/rozładowanie), `battTemp` |
| Czas do pełna / pustej | ładowanie: `(100 − soc)/100 × capacityKwh / (|P_bat|/1000)`; rozładowanie: `(soc − minSoc)/100 × capacityKwh / (P_bat/1000)` | licz ze średniej `P_bat` z 5 min |
| Zużycie domu | `P_load` | szczyt dnia = max z próbek od 00:00 i jego godzina |
| Sieć netto | `P_grid` | `todayImport`, `todayExport` |

### 5.3 Karta „Dziś”
- **Samowystarczalność dziś** = `1 − todayImport / todayLoad` (ogranicz do przedziału 0–100%).
- **Skąd dom brał energię** (donut): całkuj po próbkach (Δt = 10 s):
  ```
  pvToLoad   = min(P_pv_ac, P_load)             // P_pv_ac ≈ P_pv × ηfalownika
  battToLoad = min(max(P_bat, 0), P_load − pvToLoad)
  gridToLoad = max(P_load − pvToLoad − battToLoad, 0)
  E_x += x × Δt / 3600 / 1000   [kWh]
  ```
  Kontrola spójności: `E_pv + E_bat + E_grid ≈ todayLoad` (±5%). Jeśli różnica jest większa, przeskaluj proporcjonalnie do `todayLoad`.
- **Produkcja (z prognozy)**: `todayProduction` / suma Solcast dla dzisiaj.
- **Do depozytu** (§7.2).

### 5.4 Banery (pokazuj tylko przy aktywnym warunku)
| Baner | Warunek wejścia | Wyjście |
|---|---|---|
| Ujemna RCE | RCE bieżącego okresu < 0 | RCE ≥ 0 |
| Zanik sieci / UPS | `gridRelay` rozłączony **i** `gridV1..3 < 100 V` | powrót napięcia przez 60 s |
| 253 V | `max(gridV) ≥ 253` przez ≥ 10 s **lub** alarm przepięcia w `fault/alarm` | < 250 V przez 5 min |
| Faza blisko limitu | §8.3 | |

---

## 6. Agregacja (podstawa Historii)

- **Energia godzinowa z liczników** (dokładna, bo pochodzi z liczników falownika): zapisz stan `todayX` na koniec każdej godziny,
  a `E_h = todayX(h) − todayX(h−1)`. Przy przejściu przez północ licznik spada do zera, więc wtedy `E_h = todayX(h)`.
  Dotyczy liczników: produkcji, importu, eksportu, ładowania i rozładowania baterii, zużycia domu.
  Rozdzielczość rejestru to 0,1 kWh, więc sumy dzienne są dokładne, a pojedyncze godziny mają błąd ±0,1 kWh.
- **Podział Południe/Zachód**: liczniki energii nie rozdzielają MPPT, więc całkuj `pv1Power` i `pv2Power` z próbek, a potem
  przeskaluj, żeby suma zgadzała się z `todayProduction`:
  `E_south = todayProduction × ∫pv1 / (∫pv1 + ∫pv2)`.
- **Dzień/Miesiąc/Rok/Całość**: sumy z tabel godzinowych/dziennych. „Całość” dla produkcji, importu i eksportu bierz
  z liczników `total*`. Porównanie m/m licz na **tej samej liczbie dni** (1–24 września vs 1–24 sierpnia).
- **Luki w danych** (brak połączenia): liczniki `today*` same się uzupełnią przy następnym odczycie. Całki z próbek
  oznacz jako niepełne i nie przeskalowuj ich na siłę.

---

## 7. Rynek (RCE, depozyt, plan dnia)

### 7.1 Wykres RCE
- Kolor słupka:
  - `cena ≥ progOpłacalnościEksportu`: zielony;
  - `cena < 0`: czerwony;
  - pozostałe: szary.
- `progOpłacalnościEksportu` = `t2PricePerKwh / η_bat / priceCoefficient` (patrz §7.3). Domyślnie wychodzi ok. 0,55 zł.
- Pasek T1/T2 pod osią generuj z `tariff.g12.t2Hours`.

### 7.2 Depozyt prosumencki
```
wartośćOkresu = E_export(okres) × max(RCE(okres), 0) × priceCoefficient
depozytDziś   = Σ wartośćOkresu (od 00:00)
```
- `E_export(okres)` to przyrost licznika `todayExport` w danym okresie (15 min lub godzina, zgodnie z rozliczeniem).
- Średnia cena sprzedaży = `depozyt / E_export`.
- Saldo depozytu = saldo z ostatniej faktury (wpisywane ręcznie) + suma od daty faktury − wartość rozliczona z importem.
  Dokładne saldo zna tylko sprzedawca, więc aplikacja pokazuje **szacunek** i datę ostatniej synchronizacji z fakturą.

### 7.3 Doradca (reguły, kolejność = priorytet)

Wejścia:
- `soc`, `capacityKwh`, `η_bat` (sprawność magazynu z §9.3, domyślnie 0,90);
- `PVrest` (prognoza Solcast od teraz do końca dnia);
- `LOADrest` (prognoza zużycia do końca dnia: średnia z tych samych godzin z 4 ostatnich tych samych dni tygodnia);
- RCE dziś i jutro, ceny T1/T2.

1. **Ujemna / zerowa RCE teraz**: „Ładuj baterię, ogranicz eksport”. Jeśli bateria ≥ 98%: „Włącz bufor CWU / odbiorniki”.
2. **Nadwyżka do pełna**: `potrzeba = (100 − soc)/100 × capacityKwh`. Jeśli `PVrest − LOADrest ≥ potrzeba`, bateria naładuje się
   sama. Godzinę naładowania szacuj, idąc po kolejnych 30-minutowych okresach Solcast i odejmując zużycie.
3. **Okno sprzedaży wieczorem**: dla godzin h z `RCE(h) × priceCoefficient > t2PricePerKwh / η_bat` opłaca się **eksportować PV,
   a dom zasilać z baterii**. Brak w baterii odkupisz w nocy w T2 i nadal jesteś na plusie.
   Zysk szacunkowy = `Σ min(PVh, eksportMax) × (RCE(h) × coef − t2/η_bat)`.
4. **Ładowanie z sieci w nocy (T2)**: ładuj tylko wtedy, gdy spełnione są oba warunki:
   - `PVjutro_do_13 − LOADjutro_do_13 < energia potrzebna do przejścia przez szczyt T1 rano`;
   - `t2PricePerKwh / η_bat < t1PricePerKwh`.
   Ładuj do SOC = `min(100, minSoc + brak / capacityKwh × 100)`.
5. **Domyślnie**: „Autokonsumpcja”.

Każda rekomendacja ma: tytuł (tryb rozkazujący), jedno zdanie „dlaczego” oraz 2–3 chipy z liczbami (prognoza, godzina 100%,
zysk). Plan dnia to te same reguły zastosowane do kolejnych bloków godzinowych od teraz do 06:00 następnego dnia.
Scal sąsiednie godziny z tą samą akcją.

### 7.4 Prognoza vs rzeczywista
- Prognoza = Solcast (Południe + Zachód), próbki 30 min.
- Rzeczywista = średnia `P_pv` w tych samych 30-minutowych oknach.
- Współczynnik trafności dnia = `todayProduction / ΣSolcast(dzień)`. Przechowuj go, bo przyda się do kalibracji (§8.2).

---

## 8. Sieć i sprzęt

### 8.1 Napięcie faz
- Pasek na żywo: `gridV1..3`, skala 230–256 V. Kolory:
  - `< 248 V` normalny;
  - `248–253 V` ostrzeżenie (początek ograniczania mocy);
  - `≥ 253 V` krytyczny.
- Wykres „najwyższe napięcie dziś”: `max(gridV1,V2,V3)` jako średnia 1-minutowa, z liniami 248 V i 253 V.
- **Średnia 10-minutowa** (do raportu): norma PN-EN 50160 i rozporządzenie systemowe dopuszczają, żeby 10-minutowe
  średnie napięcia mieściły się w ±10% Un (**≤ 253 V**) przez 95% czasu tygodnia. Licz `avg10(gridVx)` dla każdej fazy
  w stałych oknach :00, :10, :20…

### 8.2 Straty przez 253 V
Okres jest **ograniczony napięciem**, gdy w oknie 5 min spełnione są wszystkie warunki:
1. `max(gridV) ≥ deratingV` albo nastąpiło wyłączenie (alarm przepięcia / zmiana `gridRelay` / `deviceState` ≠ normal).
2. Ograniczenie **nie jest zamierzone**: RCE ≥ 0 (brak zero-export) **i nie** zachodzi „bateria pełna + limit eksportu”.
3. Jest słońce: Solcast `pv_estimate > 0,3 kW`.

```
oczekiwana(okno) = Solcast.pv_estimate(okno) × kalibracja
kalibracja       = mediana(todayProduction / ΣSolcast) z ostatnich 14 dni BEZ zdarzeń napięciowych
strata(okno)     = max(0, oczekiwana − rzeczywista_P_pv) × 5/60   [kWh]
stratyMiesiąc    = Σ strata
wartość          = Σ strata(okno) × max(RCE(okno), 0) × coef
```
- **Zdarzenie (wyłączenie)** = przejście `max(gridV)` przez 253 V albo rozłączenie przekaźnika. Scal zdarzenia odległe o mniej niż 5 min.
- Liczniki na karcie: liczba zdarzeń, liczba dni ze zdarzeniem, kWh, zł.

**Raport reklamacyjny (PDF)** dla operatora (PGE/Tauron/Enea/Energa), za wybrany okres:
- dane PPE, adres, numer licznika (z ustawień);
- tabela zdarzeń: data, godzina od–do, fazy, `max V`, czas trwania, strata kWh;
- tygodniowe statystyki 10-minutowych średnich: % czasu > 253 V dla każdej fazy (to jest argument formalny);
- wykres napięcia dla 3 najgorszych dni;
- oświadczenie, że pomiar pochodzi z falownika (podaj numer seryjny i model).

### 8.3 Strażnik bezpiecznika
- Prąd fazy na przyłączu:
  - jeśli jest zewnętrzny CT/licznik: `|extCtXCurrent|`;
  - w przeciwnym razie: `|gridLxPower| / gridVx`.
- Liczy się prąd **pobierany z sieci**, bo przy eksporcie przez fazę też płynie prąd, a bezpiecznik zadziała niezależnie
  od kierunku. Dlatego bierz wartość bezwzględną.
- Stan liczony ze **średniej 30 s** (EWMA), żeby nie reagować na szpilki przy rozruchu silników:
  - `≥ warnPercent × fuse.amps`: ostrzeżenie;
  - `≥ critPercent × fuse.amps`: krytyczny i alert push.
- „Ostatnie ostrzeżenie”: zapisz czas, fazę, prąd i 3 największe odbiory w tej chwili. Moce odbiorów można podać ręcznie
  albo odczytać ze skoku `loadLxPower` (skok +2 kW na L2 o 18:10 = „płyta indukcyjna?”).

### 8.4 Bateria
| Pole | Wartość |
|---|---|
| SOH | `b1Soh` (jeśli 0: `b1CapacityAh / pojemność nominalna Ah`) |
| Cykle | `b1Cycles` (jeśli 0: `totalBattDischarge / capacityKwh`) |
| Temperatura ogniw | `b1MinCellTemp`–`b1MaxCellTemp` (jeśli 0: `battTemp`) |
| Balans | `Δ = (b1MaxCellV − b1MinCellV) × 1000` mV: **< 30 mV** zbalansowane, 30–80 mV obserwuj, **> 80 mV** alert |

**Ochrona zimowa**
```
C-rate = |bmsCurrent| / b1CapacityAh        (albo |battPower| / battVoltage / Ah)
aktywna  gdy  minCellTemp < winterTempC
alert    gdy  aktywna  I  ładowanie  I  C-rate > winterMaxCRate
```
Pokaż też `bmsMaxChargeCurrent`, bo BMS sam ogranicza prąd zimą. Jeśli ten limit jest niższy niż prąd ładowania,
to BMS ogranicza ładowanie i jest to stan normalny, a nie błąd.

---

## 9. Historia: wskaźniki i pieniądze

Wszystko dla okresu P (dzień/miesiąc/rok/całość), z sum dziennych liczników.

### 9.1 Wskaźniki
```
samowystarczalność = 1 − Import(P) / Zużycie(P)
autokonsumpcja     = (Produkcja(P) − Eksport(P)) / Produkcja(P)
```

### 9.2 Skąd dom brał energię (miesiąc)
Suma dziennych całek z §5.3 (`E_pv`, `E_bat`, `E_grid`) po przeskalowaniu do `todayLoad`.

### 9.3 Sprawność magazynu
```
η_bat = (BattDischarge(P) + ΔSOC(P) × capacityKwh) / BattCharge(P)
ΔSOC  = (soc na końcu P − soc na początku P) / 100
```
Licz tylko dla okresów ≥ 7 dni, bo dla jednego dnia wynik jest zdominowany przez ΔSOC.
Straty magazynu = `BattCharge − BattDischarge − ΔSOC × capacityKwh`.

### 9.4 G12 vs G11
```
Import_T1 = Σ E_import(h) dla h ∉ t2Hours
Import_T2 = Σ E_import(h) dla h ∈ t2Hours
koszt_G12 = Import_T1 × t1Price + Import_T2 × t2Price
koszt_G11 = (Import_T1 + Import_T2) × g11Price
oszczędność = koszt_G11 − koszt_G12   (i % = oszczędność / koszt_G11)
```
- Ceny wpisuj **brutto, razem ze zmienną częścią dystrybucji**. Opłaty stałe (abonament, mocowa) pomiń, bo w obu taryfach są
  zbliżone. Dopisz w UI przypis „bez opłat stałych”.
- Ceny zmieniają się w czasie, więc trzymaj historię cen z datą „obowiązuje od” i do każdej godziny bierz cenę obowiązującą
  w tej godzinie.

### 9.5 Depozyt (miesiąc)
- Suma z §7.2 dla okresu.
- Eksport z licznika `todayExport`.
- Średnia cena = wartość / eksport.

---

## 10. Alerty i raporty (Telegram / push)

| Alert | Warunek | Anty-spam |
|---|---|---|
| Zanik sieci / UPS | §5.4 | 1 × na zdarzenie + „sieć wróciła po X min” |
| Napięcie ≥ 253 V | ≥ 3 min powyżej progu | max 1 na godzinę, podsumowanie dzienne |
| Ujemna RCE | po publikacji cen na jutro: lista godzin < 0 | 1 × dziennie ok. 14:30 |
| Obciążenie fazy | §8.3 `≥ critPercent` przez 30 s | 1 na 15 min na fazę |
| Niska temp. baterii | §8.4 alert | 1 × dziennie |
| Rada Doradcy | zmiana akcji w bieżącym bloku | nie częściej niż co 30 min |
| Podsumowanie dnia | 21:00 | produkcja, eksport, depozyt, samowystarczalność, straty 253 V |
| Raport miesięczny PDF | 1. dnia miesiąca, 07:00 | |

Bot Telegram: `sendMessage` / `sendDocument` z Bot API. `chat_id` zapisuje się po komendzie `/start`.
Status „Online” w aplikacji = udane `getMe` w ostatnich 5 min.

---

## 11. Kolejność wdrażania

1. **Krok 0 (§0)**: weryfikacja modelu, znaków, zegara i przypisania MPPT.
2. Poller + zapis próbek + dekodowanie (§1–2), z testami jednostkowymi dekodera na próbkach z logów.
3. Ekran Teraz na danych na żywo (§5).
4. Agregacja godzinowa/dzienna (§6) i Historia (§9).
5. RCE + depozyt + wykres (§4.1, §7.1–7.2).
6. Solcast + prognoza + Doradca (§4.2, §7.3–7.4).
7. Napięcie / 253 V / raport (§8.1–8.2): najpierw zbieraj dane przez 2 tygodnie, zanim pokażesz straty (potrzebna kalibracja).
8. Strażnik faz i bateria (§8.3–8.4).
9. Alerty Telegram (§10).

## 12. Otwarte kwestie

- Czy 2512103280 to numer falownika, czy loggera? Od tego zależy konfiguracja połączenia V5.
- Czy na przyłączu jest zewnętrzny CT/licznik (np. Chint DTSU666)? Bez niego odczyt prądów faz do strażnika bezpiecznika jest mniej dokładny.
- Czy bateria udostępnia rejestry 10032+? Jeśli nie, pola SOH, cykle i balans ogniw wymagają API producenta baterii.
- Jak sprzedawca rozlicza depozyt: godzinowo czy kwadransowo, i jaki stosuje współczynnik? Sprawdź na fakturze.
- Godziny T2 u Twojego OSD (lato/zima).
