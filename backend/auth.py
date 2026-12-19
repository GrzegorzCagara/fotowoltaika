import logging
import os
import secrets
from pathlib import Path

from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

logger = logging.getLogger("DeyeMonitor")
bearer_scheme = HTTPBearer(auto_error=False)


def _load_token() -> str:
    token = os.environ.get("API_TOKEN", "").strip()
    if token:
        return token

    env_file = Path(__file__).resolve().parent / ".env"
    if env_file.is_file():
        for raw_line in env_file.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if line and not line.startswith("#") and "=" in line:
                key, _, value = line.partition("=")
                if key.strip() == "API_TOKEN":
                    return value.strip().strip('"').strip("'")

    return ""


API_TOKEN = _load_token()
if not API_TOKEN:
    API_TOKEN = "dev-only-change-me"
    logger.warning(
        "API_TOKEN not set (env or .env) — using insecure default token "
        "dev-only-change-me. Set API_TOKEN in production!"
    )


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