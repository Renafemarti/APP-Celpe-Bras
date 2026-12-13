from __future__ import annotations

import logging
import time
from pathlib import Path
from typing import Any

import httpx

from .config import Settings
from .errors import ApiError, redact
from .prompts import EVALUATION_PROMPT
from .scoring import normalize_evaluation, parse_model_json

log = logging.getLogger("celpe.eval")

RETRYABLE_STATUS = {429, 500, 502, 503, 504}
ATTEMPTS_PER_MODEL = 2
EVALUATION_DEADLINE_S = 480.0


def _fail(settings: Settings, status: int, code: str, message: str, response: httpx.Response | None = None) -> ApiError:
    body = redact(response.text, settings.gemini_api_key)[:900] if response is not None else None
    return ApiError(status, code, message, upstream_status=response.status_code if response is not None else None, upstream_body=body)


def upload_audio(settings: Settings, client: httpx.Client, audio_path: Path) -> dict[str, Any]:
    size = audio_path.stat().st_size
    auth = {"x-goog-api-key": settings.gemini_api_key}
    start = client.post(
        f"{settings.http_base}/upload/v1beta/files",
        headers={
            **auth,
            "X-Goog-Upload-Protocol": "resumable",
            "X-Goog-Upload-Command": "start",
            "X-Goog-Upload-Header-Content-Length": str(size),
            "X-Goog-Upload-Header-Content-Type": "audio/wav",
            "Content-Type": "application/json",
        },
        json={"file": {"display_name": audio_path.name}},
    )
    if start.is_error:
        raise _fail(settings, 502, "upload_start_failed", "Não foi possível iniciar o envio do áudio ao Gemini.", start)
    upload_url = start.headers.get("x-goog-upload-url")
    if not upload_url:
        raise ApiError(502, "upload_no_url", "A Files API não retornou a URL de upload.")

    with audio_path.open("rb") as stream:
        done = client.post(
            upload_url,
            headers={"X-Goog-Upload-Offset": "0", "X-Goog-Upload-Command": "upload, finalize", "Content-Length": str(size)},
            content=stream,
        )
    if done.is_error:
        raise _fail(settings, 502, "upload_failed", "O envio do áudio ao Gemini falhou.", done)
    payload = done.json()
    uploaded = payload.get("file", payload)
    if not uploaded.get("uri"):
        raise ApiError(502, "upload_no_uri", "A Files API não retornou o URI do áudio enviado.")
    return uploaded


def wait_until_active(settings: Settings, client: httpx.Client, uploaded: dict[str, Any], timeout_s: float = 120.0) -> dict[str, Any]:
    deadline = time.monotonic() + timeout_s
    current = uploaded
    while current.get("state", "ACTIVE") == "PROCESSING":
        if time.monotonic() > deadline:
            raise ApiError(504, "file_processing_timeout", "O Gemini demorou demais para processar o áudio enviado.")
        time.sleep(2)
        response = client.get(f"{settings.http_base}/v1beta/{uploaded['name']}", headers={"x-goog-api-key": settings.gemini_api_key})
        if response.is_error:
            raise _fail(settings, 502, "file_status_failed", "Não foi possível consultar o estado do áudio enviado.", response)
        current = response.json()
    if current.get("state") == "FAILED":
        raise ApiError(502, "file_failed", "O Gemini não conseguiu processar o áudio enviado.")
    return current


def generate_report(settings: Settings, client: httpx.Client, file_info: dict[str, Any], transcript: str, duration_seconds: int) -> dict[str, Any]:
    prompt = (
        EVALUATION_PROMPT
        + "\n\nTRANSCRIÇÃO COMPLETA DA SIMULAÇÃO (pode estar incompleta; não invente trechos):\n"
        + (transcript.strip() or "[Transcrição não disponível]")
        + f"\n\nDURAÇÃO DA SESSÃO EM SEGUNDOS: {duration_seconds}."
    )
    body = {
        "contents": [{
            "role": "user",
            "parts": [
                {"text": prompt},
                {"file_data": {"mime_type": file_info.get("mimeType", "audio/wav"), "file_uri": file_info["uri"]}},
            ],
        }],
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
    }
    headers = {"x-goog-api-key": settings.gemini_api_key, "Content-Type": "application/json"}

    models = [settings.evaluation_model]
    models += [m for m in settings.evaluation_fallback_models if m not in models]
    # o app espera no máximo 10 min pela resposta
    deadline = time.monotonic() + EVALUATION_DEADLINE_S

    last_error: ApiError | None = None
    for model in models:
        url = f"{settings.http_base}/v1beta/models/{model}:generateContent"
        for attempt in range(1, ATTEMPTS_PER_MODEL + 1):
            if time.monotonic() > deadline:
                raise last_error or ApiError(504, "evaluation_timeout", "A avaliação demorou demais. Tente novamente.")
            response = client.post(url, headers=headers, json=body)
            if response.status_code in RETRYABLE_STATUS:
                last_error = _fail(
                    settings, 503, "evaluation_overloaded",
                    "Os servidores do Gemini estão sobrecarregados agora. Aguarde um minuto e tente novamente: a gravação foi mantida.",
                    response,
                )
                log.warning("avaliação: %s respondeu HTTP %s (tentativa %s/%s)", model, response.status_code, attempt, ATTEMPTS_PER_MODEL)
                if attempt < ATTEMPTS_PER_MODEL:
                    time.sleep(3)
                continue
            if response.status_code == 404:
                last_error = _fail(settings, 502, "evaluation_model_not_found", f"O modelo '{model}' não existe para esta chave.", response)
                log.warning("avaliação: modelo %s não encontrado (404)", model)
                break
            if response.is_error:
                raise _fail(settings, 502, "evaluation_failed", "O Gemini não conseguiu avaliar a gravação.", response)
            data = response.json()
            feedback = data.get("promptFeedback") or {}
            if feedback.get("blockReason"):
                raise ApiError(502, "evaluation_blocked", f"O Gemini bloqueou a avaliação ({feedback['blockReason']}).")
            parts = ((data.get("candidates") or [{}])[0].get("content") or {}).get("parts") or []
            text = "\n".join(str(p.get("text", "")) for p in parts if isinstance(p, dict) and not p.get("thought"))
            try:
                report = parse_model_json(text)
            except ValueError as exc:
                last_error = ApiError(502, "evaluation_bad_json", f"O modelo de avaliação não devolveu JSON válido: {exc}")
                log.warning("avaliação com JSON inválido (%s, tentativa %s)", model, attempt)
                continue
            if model != settings.evaluation_model:
                log.info("avaliação concluída com o modelo reserva %s", model)
            return report
    raise last_error or ApiError(502, "evaluation_failed", "A avaliação não pôde ser concluída.")


def evaluate(settings: Settings, client: httpx.Client, audio_path: Path, transcript: str, duration_seconds: int) -> dict[str, Any]:
    provider = settings.evaluation_provider
    if provider in ("auto", "groq") and settings.groq_api_key:
        from . import fast_eval
        try:
            return fast_eval.evaluate(settings, client, audio_path, transcript, duration_seconds)
        except (ApiError, httpx.HTTPError, ValueError) as exc:
            if provider == "groq" or not settings.gemini_api_key:
                if isinstance(exc, ApiError):
                    raise
                raise ApiError(502, "evaluation_network_error", f"Falha na avaliação rápida: {type(exc).__name__}.") from exc
            log.warning("avaliação rápida falhou (%s); usando Gemini como reserva", exc)
    return evaluate_gemini(settings, client, audio_path, transcript, duration_seconds)


def evaluate_gemini(settings: Settings, client: httpx.Client, audio_path: Path, transcript: str, duration_seconds: int) -> dict[str, Any]:
    if not settings.gemini_api_key:
        raise ApiError(500, "missing_api_key", "GEMINI_API_KEY não foi configurada no backend (.env).")
    uploaded: dict[str, Any] | None = None
    try:
        uploaded = upload_audio(settings, client, audio_path)
        active = wait_until_active(settings, client, uploaded)
        raw = generate_report(settings, client, active, transcript, duration_seconds)
        return normalize_evaluation(raw, transcript, duration_seconds)
    except httpx.HTTPError as exc:
        raise ApiError(502, "evaluation_network_error", f"Falha de rede ao falar com o Gemini: {type(exc).__name__}.") from exc
    finally:
        if uploaded and uploaded.get("name"):
            try:
                client.delete(f"{settings.http_base}/v1beta/{uploaded['name']}", headers={"x-goog-api-key": settings.gemini_api_key})
            except Exception:  # noqa: BLE001
                pass
