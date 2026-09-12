# Deye Hybrid 12kW Local Monitor & G12W Optimizer - Project State

## Hardware & Network
- Inverter IP: `192.168.1.166`
- Port: `8899`
- Modbus Slave ID: `1`
- Logger Serial Number (S/N): `1110731616`
- PV Strings:
  - PV1 (South): 8.5 kW, tilt 40°
  - PV2 (West): 3.5 kW, tilt 40°

## Architecture
- **Backend**: Python + FastAPI + SQLAlchemy + SQLite (`energy.db`) + PySolarmanV5 (with `try...finally` socket cleanup)
- **Frontend / Mobile**: Android (Kotlin + Jetpack Compose) matching Deye Cloud UI design.

## Key Features Implemented
1. **Modbus Data Collection**: Polling every 10s (registers 540-673 covering temp, SOC, battery power, grid power, house power, PV1, PV2).
2. **G12W Tariff Calculator**: PGE Dystrybucja T1 / T2 zones with Polish holidays (`holidays.Poland()`).
3. **Night Charging Advisor**: Open-Meteo weather integration advising whether to charge battery from grid in T2 based on tomorrow's sunshine.
4. **Financial Savings Counter**: PLN calculations comparing G12w (T1=0.7221 zł, T2=0.5271 zł) vs G11 flat rate (0.6189 zł).
5. **System Diagnostics**: PV string asymmetry detection, inverter/battery temperature monitoring, and battery SOH / cycle counting for warranty verification.
6. **PV Weather Forecasting**: Open-Meteo solar radiation integration for hourly generation forecast.
7. **Rzeczywista sprawność magazynu energii (Round-trip efficiency)**: Analiza energii wtłoczonej vs wyciągniętej z akumulatora na podstawie rejestrów falownika oraz miesięczne podsumowanie strat i sprawności.
8. **Wskaźnik Samowystarczalności**: Wskaźnik procentowy stopnia niezależności od PGE w ujęciu dziennym/miesięcznym oraz system grywalizacji (passa dni bez poboru energii z sieci, odznaki/osiągnięcia).
9. **Dynamiczny kalkulator zasięgu baterii**: Szacowanie czasu pracy/zasięgu dla zakresu poboru 20-100% (uwzględniając rezerwę 20%) oraz prognoza czasu ładowania akumulatora ze słońca na podstawie danych pogodowych.
10. **Zakładka Prognoza Pogody**: Dedykowana 4. zakładka w aplikacji z temperaturą falownika, indeksem UV, doradcą ładowania nocnego oraz szczegółowym harmonogramem produkcji PV.

## Roadmap (Wszystkie funkcjonalności zebrane w dedykowanym panelu "Wskaźniki" w aplikacji mobilnej)
1. **Monitor Napięcia Fazowego**: Odczyt rejestrów napięcia V osobno dla każdej z 3 faz z Modbusa, wykres "Jakości sieci" z pikami napięcia z ostatnich dni oraz powiadomienia Push w przypadku zbliżania się do progu odcięcia (253V).
2. **Symulator Opłacalności Taryf G11 vs G12w**: Zakładka w aplikacji analizująca profil zużycia z ostatniego miesiąca i przeliczająca rachunki dla taryfy płaskiej G11 kontra G12w (z podsumowaniem w PLN).
3. **Dynamiczny kalkulator zasięgu baterii**: Szacowanie czasu do rozładowania baterii w czasie rzeczywistym na podstawie aktualnego poboru mocy domu (wzorowane na licznikach zasięgu w autach elektrycznych/laptopach).
4. **Wskaźnik Samowystarczalności**: Wskaźnik procentowy stopnia niezależności od PGE w ujęciu dziennym/miesięcznym oraz system grywalizacji (np. passa dni bez poboru energii z sieci).
5. **Rzeczywista sprawność magazynu energii (Round-trip efficiency)**: Analiza energii wtłoczonej vs wyciągniętej z akumulatora na podstawie rejestrów falownika oraz miesięczne podsumowanie strat i sprawności.
