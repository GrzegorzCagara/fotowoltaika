# API dostęp zdalny (z poza WiFi) — notatki kontekstu

> Kiedy użytkownik w nowej sesji powie „wystawienie aplikacji do neta" — kontynuuj od tego pliku.

## Cel
Aplikacja mobilna (Android, folder `android`) ma łączyć się z backendem spoza domowego WiFi.
Backend to FastAPI w `backend/main.py`, działa na porcie **8000**, autoryzacja przez nagłówek
`Authorization: Bearer <token>` (token w `backend/.env` jako `API_TOKEN`).

## Decyzje (ustalone)
- **Hosting docelowy: kupiony mini PC z Linux (Debian/Ubuntu)** — serwer NIE zostaje na tym komputerze (Windows).
- Brak domeny, wymóg darmowego rozwiązania → wybrano **Tailscale Funnel**:
  stabilny HTTPS URL `https://<nazwa-maszyny>.<nazwa-tailnetu>.ts.net/` za darmo, bez własnej domeny.
- Alternatywa (np. na pożegnanie): Cloudflare Named Tunnel wymaga domeny (~10 zł/rok); Cloudflare Quick Tunnel zmienia URL po restarcie.

## Stan wykonania (ZROBIONE)
- **Mini PC (serwer 24/7)**: `debian-server` @ `192.168.1.200`, user `grzegorz`, SSH przez `ssh minipc` (klucz).
- **Backend na mini PC**: usługa systemd `fotowoltaika.service` (`backend/deploy/fotowoltaika.service`),
  `systemd enabled`, start `uvicorn main:app` na `0.0.0.0:8000`. Backend usuwalnie startowany wcześnie:
  `pkill -f "uvicorn main:app"` przed pierwszym startem usługi.
- **Repo**: klon na mini PC tylko z backendem (sparse-checkout: `git clone --sparse` + `git sparse-checkout set backend`).
- **Tailscale**: zainstalowany + zalogowany (`moler555` tailnet), Funnel uruchomiony w tle:
  `sudo tailscale funnel --bg 8000` (config w daemonie, przeżywa restart; tailscaled w systemd).
- **Publiczny URL**: `https://debian-server.tail8124e8.ts.net/` → proxy do `127.0.0.1:8000`.
- **Aplikacja Android**: `ApiService.kt` — `USE_REMOTE_URL = true`, `REMOTE_URL` = URL powyżej.
  APK debug: `android/app/build/outputs/apk/debug/app-debug.apk`.

## Parametry operations (do szybkiego przypomnienia)
- Token API: w `backend/.env` na mini PC oraz `deye.api.token=<token>` w `android/local.properties` (ten sam token w obu miejscach; plik nie jest w repo).
- Test działania: `https://debian-server.tail8124e8.ts.net/api/v1/live` (401 bez tokena = OK).
- Zatrzymanie funnela: `sudo tailscale funnel reset`. Włączenie znów: `sudo tailscale funnel --bg 8000`.

## Detale techniczne
- `ApiService.kt`: `BASE_URL` wybiera: remote URL (`USE_REMOTE_URL`) → emulator (10.0.2.2) → LAN IP (192.168.1.199).
- Kolejność wyboru w `ApiService.kt:70-74`.