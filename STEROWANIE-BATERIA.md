# Sterowanie baterią w G12W

Cel: własny algorytm zamiast harmonogramu Deye Cloud. Kupować prąd w T2, a w T1 zasilać dom z baterii.

## Algorytm (`backend/charge_plan.py`)
- Zużycie: średnia z 14 dni dla każdej godziny, osobno dni robocze i wolne, plus 40% zapasu.
- Produkcja: prognoza Open-Meteo dla obu połaci.
- Przed każdym blokiem T1 ładuje tyle, ile zabraknie do jego końca, z rezerwą 20%.
- Gdy okno 13–15 nie wystarczy na wieczór, więcej ładuje już w nocy.
- W T2 zużywa z baterii tyle, ile słońce odda przed następnym drogim blokiem. Resztę trzyma.
  Latem dom działa więc nocą na baterii, a zimą nocne ładowanie auta jej nie opróżnia.
- Weekendy i święta: bez ładowania aż do nocy przed dniem roboczym.
- Plan jest liczony od nowa co 15 minut z aktualnej prognozy i stanu baterii.

## Sprawdzenie wstecz (1.10–21.12.2026)
- Zakup w T1: 68 zamiast 291 kWh, taniej o ok. 112 zł (w tym grudzień ok. 47 zł).
- Przy ładowaniu 2 kW zamiast 5 kW grudzień dałby ok. 35 zł.
- To symulacja godzinowa. Prognoza pogody z archiwum może być lepsza niż ta znana dzień wcześniej.

## Sprawdzenie na lato (pogoda III–VIII 2026, zużycie z września)
- Czerwiec–sierpień: 0 kWh ładowania baterii z sieci, 14 kWh pobrane nocami przez 3 miesiące.
- Koszt praktycznie taki sam jak przy zwykłej autokonsumpcji (różnica ok. 2 zł).
- Kwiecień: ok. 9 zł drożej od autokonsumpcji przez 40% zapasu zużycia.

## Etapy
1. **Na sucho (gotowe).** `backend/charge_shadow.py` tylko czyta dane. Tabela `shadow_hours` porównuje plan z rzeczywistością.
2. **Próba zapisu.** Jedna wartość, odczyt kontrolny, powrót do poprzedniej.
3. **Automat.** Najpierw wyłączyć harmonogram w Deye Cloud, potem włączyć zapis.
4. **Obsługa w aplikacji.** „Naładuj teraz”, „Wstrzymaj”, rezerwa, powrót do starych ustawień.

## Zasady zapisu (etapy 2–4)
- Plan trafia do 6 przedziałów falownika, więc awaria serwera nie zatrzymuje pracy.
- Zapis tylko przy zmianie, z odczytem kontrolnym i sztywnymi limitami.
- Ładowanie z sieci do 5 kW. Przyłącze ma 14 kW.
- Osobny token do sterowania.
- Kopia ustawień falownika przed pierwszym zapisem.

Rejestry falownika odczytane 22.12.2026 (znaczenie do potwierdzenia przy próbie zapisu):
146 = 255 (dni), 148–153 = godziny, 154–159 = moc, 166–171 = docelowy % baterii,
172–177 = ładowanie z sieci, 128 = 40 A (limit ładowania z sieci), 108/109 = 150 A.
