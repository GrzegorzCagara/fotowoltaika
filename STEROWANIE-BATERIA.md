# Sterowanie baterią w G12W

Cel: własny algorytm zamiast harmonogramu Deye Cloud. Kupować prąd w T2, a w T1 zasilać dom z baterii.

## Algorytm (`backend/charge_plan.py`)
- Zużycie: średnia z 14 dni dla każdej godziny, osobno dni robocze i wolne, plus 20% zapasu (`LOAD_MARGIN`, do 23.12.2026 było 40%).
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
- Kwiecień: ok. 9 zł drożej od autokonsumpcji przy 40% zapasu zużycia.

## Ochrona baterii
- Limit 95 A ładowania i 157 A rozładowania: zalecenie Deye dla SE-F16-A (maksimum dla obu modeli 160 A / 230 A). Zamontowana jest SE-F16.
  Do potwierdzenia: model z tabliczki baterii i jego karta katalogowa.
- Falownik ma dziś ustawione 150 A. Najwyższe zmierzone ładowanie: 8,7 kW.
- Koszt limitu w symulacji: praktycznie zero, latem i zimą.
- Eksport zatrzymuje się na ok. 6 kW (rejestr 143 = 6000). Przy pełnej baterii i mocnym słońcu
  reszta produkcji przepada. Przed zmianą sprawdzić warunki przyłączenia.
- Sterowanie dobiera najniższy prąd, który wystarczy: ze słońca od 40 A, z sieci od 20 A. Duże nocne ładowanie kończy się krótko przed 6:00, małe doładowanie wcześniej.
- Cel ładowania zależy od prognozy słońca, więc przed słonecznym dniem zostaje miejsce w baterii.
- Limit 95% sprawdzony i odrzucony: ok. 0,5 punktu pojemności mniej straty w 10 lat, a kosztuje 35–40 zł rocznie.
- Limit energii z instrukcji SE-F16: 25 MWh. Zużycie pokazuje raport PDF (licznik falownika).
- Zapas zużycia do sprawdzenia w styczniu 2027. Zwiększyć do 30–40%, jeśli w dni robocze bateria będzie pusta przed 22:00,
  a cel ładowania był niższy niż 100%. Symulacja październik–grudzień: 20% kosztuje 6 zł więcej niż 40%, a 0% o 23 zł więcej.
  Zużycie 15–22 w 19 dniach roboczych: średnio 77% baterii (46–95%), najwięcej w czwartki i piątki.
- Do zrobienia przed latem:
  - latem niższy górny limit (80% kosztuje ok. 34 zł za czerwiec–sierpień, 90% ok. 13 zł)
    i co jakiś czas pełne ładowanie do wyrównania ogniw.

## Etapy
1. **Na sucho (działa).** `backend/charge_shadow.py` tylko czyta dane. Tabela `shadow_hours` porównuje plan z rzeczywistością.
2. **Próba zapisu (udana 22.12.2026).** Limit ładowania z sieci 40 → 35 → 40 A.
3. **Automat (włączony 29.12.2026 o 14:06, po odcięciu Deye Cloud).** `backend/inverter_control.py`.
   Test 29.12.2026 bez odcinania Deye: od 9:05 do 13:42 Deye Cloud nadpisał ustawienia 3 razy i program się zatrzymał.
   Oba sterowania naraz nie działają, najpierw trzeba odciąć Deye.
4. **Przyciski w aplikacji (gotowe).** Karta „Plan baterii” na ekranie „Dom”.

## Uruchomienie sterowania
1. Do `backend/.env` na serwerze dodać `CONTROL_TOKEN=` z długim losowym hasłem, innym niż `API_TOKEN`. Bez niego sterowanie jest zablokowane.
   Ten sam token wpisać jako `deye.control.token=` w `android/local.properties` i zbudować aplikację. Bez niego przyciski są ukryte.
2. Próba zapisu: `POST /api/v1/control/probe`.
3. Odciąć loggerowi internet na jego stronie `http://192.168.1.166`, zakładka Quick set (router tego nie potrafi):
   - „Obtain an IP address automatically”: Disable, adres i maska bez zmian, „Gateway address”: `192.168.1.254` (nieużywany adres).
   - W polu „Password” trzeba wpisać hasło domowego Wi-Fi (sieci z pola „Network name (SSID)”), nie nowe i nie to od `AP_…`.
     Przy złym haśle logger znika z sieci: połączyć się z jego Wi-Fi `AP_…`, wejść na `http://10.10.100.254` i poprawić.
   - Po „Save” logger się restartuje, wraca po 1–3 minutach. Przeglądarka może pokazywać starą stronę, odświeżyć Ctrl+F5.
   - Sprawdzić: „Remote server A” to Not connected, a mini PC nadal czyta dane.
   - Cofnięcie: brama `192.168.1.1` i Enable. Gdy logger zniknie z sieci: jego własne Wi-Fi `AP_…` i `http://10.10.100.254`.
   - Przestaną działać Deye Cloud i jego aplikacja, także zdalny serwis instalatora.
   - Dostęp dla instalatora: najpierw wyłączyć sterowanie (punkt 5), dopiero potem cofnąć. Inaczej Deye Cloud i program będą się nadpisywać.
4. Włączyć zaraz po odcięciu: `POST /api/v1/control/mode/auto`. Bez tego w falowniku zostają ostatnie ustawienia Deye,
   np. bez ładowania z sieci i z limitem poboru 1000 W.
5. Wyłączyć: `POST /api/v1/control/mode/off`. Zostaje zwykła autokonsumpcja bez ładowania z sieci.
6. Na chwilę: `POST /api/v1/control/override/charge` albo `hold` (do końca bieżącej strefy), powrót: `plan`.

Zapytania wymagają nagłówków `Authorization: Bearer <API_TOKEN>` i `X-Control-Token: <CONTROL_TOKEN>`.

## Zabezpieczenia
- Harmonogram działa według zegara falownika, a ten potrafi odjechać (23.12.2026 spieszył się o 47 minut). Zapis zegara przez Modbus
  falownik ignoruje (Time Sync jest wyłączony), więc program co 15 minut mierzy różnicę i przesuwa o nią godziny w harmonogramie.
  Krok to 5 minut. Przy różnicy ponad 30 minut jest alert: ustawić godzinę na ekranie falownika.
- Plan jest zapisany w 6 przedziałach falownika, więc awaria serwera nie zatrzymuje pracy.
- Zapisywane są tylko rejestry: 108 i 128 (prąd ładowania), 148–153 (godziny), 166–171 (% baterii), 172–177 (ładowanie z sieci), 191 (limit poboru z sieci).
  Limitu oddawania do sieci (143) program nie dotyka. 6 kW to moc zgłoszona w PGE, zmiana planowana wiosną 2027.
- Limity na sztywno: bateria 20–100%, prąd do 95 A. Złe wartości są odrzucane przed zapisem.
- Limit poboru z sieci (Grid Peak Shaving, 191) program ustawia na 12 500 W. Deye Cloud zmienia go w ciągu dnia
  (29.12.2026: 1749, potem 1000 W), a przy niskim limicie bateria oddaje prąd do domu mimo ładowania.
- Każdy zapis jest odczytywany i porównywany. Drobnych zmian nie zapisuje, a zmiany na później
  czekają do ostatniej godziny przed startem, chyba że są duże (15% baterii, 30 A).
- Pobór z sieci powyżej 12,5 kW zmniejsza ładowanie (przyłącze 14 kW).
- 3 obce zmiany w ciągu doby (np. Deye Cloud) zatrzymują sterowanie i dają alert.
- Brak łączności lub planu przez 30 minut daje alert.

Znaczenie rejestrów potwierdzone 22.12.2026 w mapie `deye_p3` projektu ha-solarman i odczytami z falownika.
