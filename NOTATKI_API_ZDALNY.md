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

## Co już zrobione
- `android/app/src/main/java/com/example/deyemonitor/data/ApiService.kt`:
  dodane stałe `USE_REMOTE_URL` (konst. `false`) i `REMOTE_URL` (placeholder `https://MACHINE.TAILNET.ts.net/`).
  `BASE_URL` wybiera: remote URL → emulator (10.0.2.2) → LAN IP (192.168.1.199).

## Kroki do zrobienia na mini PC (po szkoleniu, we wtorek)
1. Install: `curl -fsSL https://tailscale.com/install.sh | sh`
2. Login (darmowe konto): `sudo tailscale up` → link w przeglądarce.
3. Funnel: `sudo tailscale funnel 8000`
4. Sprawdzenie URL: `tailscale status` (nazwa maszyny + tailnet).
5. Test: `https://<machine>.<tailnet>.ts.net/api/v1/live` (401 = OK, autoryzacja działa).

## Kroki po uzyskaniu URL (do zrobienia tutaj)
1. W `ApiService.kt` wpisać realny URL do `REMOTE_URL` i ustawić `USE_REMOTE_URL = true`.
2. Upewnić się że backend na mini PC nasłuchuje na `0.0.0.0:8000` (backend już to robi).
3. Zweryfikować poprawnie z telefonu (poza WiFi), np. przez `/api/v1/live`.