import os
import secrets
from pathlib import Path

from fastapi import Depends, Header, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

bearer_scheme = HTTPBearer(auto_error=False)


def _load_token(name) -> str:
    token = os.environ.get(name, "").strip()
    if token:
        return token

    env_file = Path(__file__).resolve().parent / ".env"
    if env_file.is_file():
        for raw_line in env_file.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if line and not line.startswith("#") and "=" in line:
                key, _, value = line.partition("=")
                if key.strip() == name:
                    return value.strip().strip('"').strip("'")

    return ""


API_TOKEN = _load_token("API_TOKEN")
if not API_TOKEN:
    raise RuntimeError("API_TOKEN is not set. Define it in the environment or in backend/.env.")


def verify_api_token(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
):
    if credentials is None or not secrets.compare_digest(credentials.credentials, API_TOKEN):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing API token",
            headers={"WWW-Authenticate": "Bearer"},
        )
    return credentials


CONTROL_TOKEN = _load_token("CONTROL_TOKEN")


def verify_control_token(x_control_token: str = Header(default="")):
    if not CONTROL_TOKEN or not secrets.compare_digest(x_control_token.encode(), CONTROL_TOKEN.encode()):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Control is not allowed")
