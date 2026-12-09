"""Acesso ao Supabase: confere o usuário de um token e guarda/lista as avaliações.

O login em si (cadastro, senha, e-mail) é feito pelo app direto no Supabase Auth. O backend só:
  1. descobre quem é o dono de um token (`GET /auth/v1/user`);
  2. guarda e lê a tabela `evaluations` com a chave de serviço (que nunca sai do servidor).
"""
from __future__ import annotations

import logging
import re
from typing import Any

from .config import Settings
from .errors import ApiError

log = logging.getLogger("celpe.supabase")
_UUID_RE = re.compile(r"^[0-9a-fA-F-]{36}$")
TIMEOUT = 15.0
STORAGE_TIMEOUT = 60.0
MAX_LIST = 100
CONVERSATION_BUCKET = "conversas"
_AUDIO_ID_RE = re.compile(r"^[0-9a-f]{32}$")


def configured(settings: Settings) -> bool:
    return bool(settings.supabase_url and settings.supabase_service_key)


def _headers(settings: Settings, bearer: str | None = None) -> dict[str, str]:
    key = settings.supabase_service_key
    return {"apikey": key, "Authorization": f"Bearer {bearer or key}"}


def get_user(settings: Settings, client: Any, token: str) -> dict[str, Any] | None:
    """Usuário dono do token, ou None se o token é inválido/expirado."""
    if not configured(settings):
        raise ApiError(503, "database_not_configured", "O banco de dados (Supabase) não está configurado no servidor.")
    try:
        response = client.get(f"{settings.supabase_url}/auth/v1/user", headers=_headers(settings, token), timeout=TIMEOUT)
    except Exception as exc:
        log.warning("falha ao validar sessão no Supabase: %s", type(exc).__name__)
        raise ApiError(502, "auth_unavailable", "Não consegui validar sua sessão agora. Tente novamente.") from exc
    if response.status_code in (401, 403):
        return None
    if response.status_code != 200:
        log.warning("Supabase /auth/v1/user respondeu %s", response.status_code)
        raise ApiError(502, "auth_unavailable", "Não consegui validar sua sessão agora. Tente novamente.")
    body = response.json()
    user_id = str(body.get("id", ""))
    if not _UUID_RE.match(user_id):
        return None
    return {"id": user_id, "email": body.get("email")}


def save_evaluation(settings: Settings, client: Any, user_id: str, report: dict[str, Any]) -> None:
    nota = report.get("nota_final")
    row = {"user_id": user_id, "nota_final": nota if isinstance(nota, (int, float)) else None, "report": report}
    response = client.post(
        f"{settings.supabase_url}/rest/v1/evaluations",
        headers={**_headers(settings), "Content-Type": "application/json", "Prefer": "return=minimal"},
        json=row,
        timeout=TIMEOUT,
    )
    if response.status_code not in (200, 201, 204):
        raise RuntimeError(f"Supabase recusou a gravação ({response.status_code}): {response.text[:200]}")


def list_evaluations(settings: Settings, client: Any, user_id: str, limit: int = 30) -> list[dict[str, Any]]:
    if not _UUID_RE.match(user_id):
        return []
    limit = max(1, min(int(limit), MAX_LIST))
    try:
        response = client.get(
            f"{settings.supabase_url}/rest/v1/evaluations",
            headers=_headers(settings),
            params={
                "user_id": f"eq.{user_id}",
                "select": "id,created_ms,report",
                "order": "created_ms.desc,id.desc",
                "limit": str(limit),
            },
            timeout=TIMEOUT,
        )
    except Exception as exc:
        log.warning("falha ao ler histórico no Supabase: %s", type(exc).__name__)
        raise ApiError(502, "database_unavailable", "Não consegui ler seu histórico agora.") from exc
    if response.status_code != 200:
        log.warning("Supabase /rest/v1/evaluations respondeu %s", response.status_code)
        raise ApiError(502, "database_unavailable", "Não consegui ler seu histórico agora.")
    return [{"id": r["id"], "created_at": r["created_ms"], "report": r["report"]} for r in response.json()]


def valid_audio_id(audio_id: str) -> bool:
    return bool(_AUDIO_ID_RE.match(audio_id or ""))


def _conversation_url(settings: Settings, user_id: str, audio_id: str) -> str:
    return f"{settings.supabase_url}/storage/v1/object/{CONVERSATION_BUCKET}/{user_id}/{audio_id}.m4a"


def save_conversation(settings: Settings, client: Any, user_id: str, audio_id: str, data: bytes) -> None:
    """Guarda a conversa completa (áudio do aluno + do examinador) no Storage privado."""
    if not _UUID_RE.match(user_id) or not valid_audio_id(audio_id):
        raise ValueError("identificador inválido")
    response = client.post(
        _conversation_url(settings, user_id, audio_id),
        headers={**_headers(settings), "Content-Type": "audio/mp4", "x-upsert": "false"},
        content=data,
        timeout=STORAGE_TIMEOUT,
    )
    if response.status_code not in (200, 201):
        raise RuntimeError(f"Supabase Storage recusou o áudio ({response.status_code}): {response.text[:200]}")


def load_conversation(settings: Settings, client: Any, user_id: str, audio_id: str) -> bytes | None:
    """Áudio da conversa do próprio usuário, ou None se não existe."""
    if not _UUID_RE.match(user_id) or not valid_audio_id(audio_id):
        return None
    try:
        response = client.get(_conversation_url(settings, user_id, audio_id), headers=_headers(settings), timeout=STORAGE_TIMEOUT)
    except Exception as exc:
        log.warning("falha ao ler a conversa no Storage: %s", type(exc).__name__)
        raise ApiError(502, "storage_unavailable", "Não consegui carregar a conversa agora.") from exc
    if response.status_code in (400, 404):
        return None
    if response.status_code != 200:
        log.warning("Supabase Storage respondeu %s", response.status_code)
        raise ApiError(502, "storage_unavailable", "Não consegui carregar a conversa agora.")
    return response.content
