from __future__ import annotations

import asyncio
import logging
from datetime import datetime, timedelta, timezone
from typing import Any
from urllib.parse import quote

import httpx
import websockets
from fastapi import WebSocket
from starlette.websockets import WebSocketDisconnect, WebSocketState

from .config import Settings
from .errors import ApiError, redact
from .prompts import INTERLOCUTOR_PROMPT, KICKOFF_TEXT, PROVOCATIVE_QUESTIONS, PROXIMA_PERGUNTA_FUNCTION

log = logging.getLogger("celpe.live")


def build_setup(settings: Settings) -> dict[str, Any]:
    setup: dict[str, Any] = {
        "model": f"models/{settings.live_model}",
        "generationConfig": {
            "responseModalities": ["AUDIO"],
            "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": settings.live_voice}}},
        },
        "systemInstruction": {"parts": [{"text": INTERLOCUTOR_PROMPT}]},
        "inputAudioTranscription": {},
        "outputAudioTranscription": {},
        "sessionResumption": {},
        "contextWindowCompression": {"slidingWindow": {}},
        "tools": [{"functionDeclarations": [PROXIMA_PERGUNTA_FUNCTION]}],
    }
    if settings.live_input_langs:
        #evitar ficar trocando os idiomas na hora da transcrição
        setup["inputAudioTranscription"] = {"languageCodes": list(settings.live_input_langs)}

    if settings.live_silence_ms > 0:
        setup["realtimeInputConfig"] = {
            "automaticActivityDetection": {
                "startOfSpeechSensitivity": "START_SENSITIVITY_LOW",
                "endOfSpeechSensitivity": "END_SENSITIVITY_LOW",
                "silenceDurationMs": settings.live_silence_ms,
            }
        }
    return setup


def _iso(dt: datetime) -> str:
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def mint_ephemeral_token(settings: Settings, client: httpx.Client) -> str:
    if not settings.gemini_api_key:
        raise ApiError(500, "missing_api_key", "GEMINI_API_KEY não foi configurada no backend (.env).")

    now = datetime.now(timezone.utc)
    flat = {
        "uses": 1,
        "expireTime": _iso(now + timedelta(minutes=settings.token_ttl_minutes)),
        "newSessionExpireTime": _iso(now + timedelta(minutes=2)),
    }
    attempts = [("corpo simples", flat), ("corpo com envelope authToken", {"authToken": flat})]
    headers = {"x-goog-api-key": settings.gemini_api_key, "Content-Type": "application/json"}
    failures: list[str] = []
    last_status: int | None = None

    for label, body in attempts:
        try:
            response = client.post(f"{settings.http_base}/v1beta/auth_tokens", headers=headers, json=body, timeout=25)
        except httpx.HTTPError as exc:
            raise ApiError(
                502, "token_network_error",
                f"Não foi possível falar com o Gemini para emitir o token: {type(exc).__name__}.",
            ) from exc
        if response.is_success:
            name = (response.json() or {}).get("name")
            if name:
                return str(name)
            raise ApiError(502, "token_invalid_response", "O Gemini respondeu sem o campo 'name' do token efêmero.")
        last_status = response.status_code
        failures.append(f"[{label}] HTTP {response.status_code}: {redact(response.text, settings.gemini_api_key)[:600]}")
        log.warning("auth_tokens falhou (%s): HTTP %s", label, response.status_code)
        if response.status_code != 400:
            break

    raise ApiError(
        502, "token_failed",
        "O Gemini não emitiu o token efêmero. Veja 'upstream_body' ou use LIVE_TRANSPORT=proxy no .env.",
        upstream_status=last_status,
        upstream_body=" | ".join(failures),
    )


def relay_ws_url(settings: Settings, request_scheme: str, request_netloc: str) -> str:
    if settings.public_base_url:
        base = settings.public_base_url
        base = base.replace("https://", "wss://", 1).replace("http://", "ws://", 1)
        return f"{base}/ws/live"
    scheme = "wss" if request_scheme in ("https", "wss") else "ws"
    return f"{scheme}://{request_netloc}/ws/live"


def build_session(settings: Settings, client: httpx.Client, request_scheme: str, request_netloc: str) -> dict[str, Any]:
    payload: dict[str, Any] = {
        "transport": settings.live_transport,
        "model": settings.live_model,
        "setup": build_setup(settings),
        "kickoff_text": KICKOFF_TEXT,
        "goal_minutes": settings.goal_minutes,
        "questions": list(PROVOCATIVE_QUESTIONS),
    }
    if settings.live_transport == "proxy":
        if not settings.gemini_api_key:
            raise ApiError(500, "missing_api_key", "GEMINI_API_KEY não foi configurada no backend (.env).")
        payload["ws_url"] = relay_ws_url(settings, request_scheme, request_netloc)
    else:
        token = mint_ephemeral_token(settings, client)
        payload["ws_url"] = f"{settings.gemini_ws_constrained_url}?access_token={quote(token, safe='/')}"
    return payload


async def relay(websocket: WebSocket, settings: Settings) -> None:
    await websocket.accept()
    upstream_url = f"{settings.gemini_ws_url}?key={settings.gemini_api_key}"
    try:
        upstream = await websockets.connect(upstream_url, max_size=None, ping_interval=20, open_timeout=20)
    except Exception as exc:  # noqa: BLE001
        reason = redact(f"{type(exc).__name__}: {exc}", settings.gemini_api_key)[:120]
        log.warning("relay: falha ao conectar ao Gemini: %s", reason)
        try:
            await websocket.close(code=1011, reason=f"Gemini: {reason}")
        except (RuntimeError, WebSocketDisconnect):
            pass
        return

    async def app_to_gemini() -> None:
        while True:
            message = await websocket.receive()
            if message["type"] == "websocket.disconnect":
                return
            data = message.get("text")
            if data is None:
                data = message.get("bytes")
            if data is not None:
                await upstream.send(data)

    async def gemini_to_app() -> None:
        async for message in upstream:
            if isinstance(message, bytes):
                await websocket.send_bytes(message)
            else:
                await websocket.send_text(message)

    tasks = [asyncio.create_task(app_to_gemini()), asyncio.create_task(gemini_to_app())]
    try:
        done, pending = await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
        for task in pending:
            task.cancel()
        for task in done:
            exc = task.exception()
            if exc and not isinstance(exc, (WebSocketDisconnect, websockets.ConnectionClosed)):
                log.warning("relay encerrado por erro: %s", redact(repr(exc), settings.gemini_api_key))
    finally:
        for task in tasks:
            task.cancel()
        await asyncio.gather(*tasks, return_exceptions=True)
        try:
            await upstream.close()
        except Exception:  # noqa: BLE001
            pass
        if websocket.application_state == WebSocketState.CONNECTED:
            try:
                await websocket.close()
            except (RuntimeError, WebSocketDisconnect):
                pass