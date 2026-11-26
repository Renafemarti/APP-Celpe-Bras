from __future__ import annotations

import logging
import shutil
import tempfile
import time
import wave
from pathlib import Path
from typing import Any

import httpx
from dotenv import load_dotenv
from fastapi import Depends, FastAPI, File, Form, Request, UploadFile, WebSocket
from fastapi.responses import JSONResponse
from starlette.concurrency import run_in_threadpool

from . import evaluation, live
from .config import Settings, get_settings
from .errors import ApiError

load_dotenv()
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")

app = FastAPI(title="CELPE-Bras Oral Backend", version="1.0.0")


def settings_dep() -> Settings:
    return get_settings()


def require_app_key(request: Request, settings: Settings = Depends(settings_dep)) -> None:
    if settings.app_key and request.headers.get("x-app-key", "") != settings.app_key:
        raise ApiError(401, "unauthorized", "Chave do aplicativo ausente ou incorreta.")


@app.exception_handler(ApiError)
async def api_error_handler(_: Request, exc: ApiError) -> JSONResponse:
    return JSONResponse(status_code=exc.status, content=exc.to_dict())


@app.get("/health")
async def health(settings: Settings = Depends(settings_dep)) -> dict[str, Any]:
    return {
        "status": "ok",
        "transport": settings.live_transport,
        "live_model": settings.live_model,
        "evaluation_model": settings.evaluation_model,
        "api_key_configured": bool(settings.gemini_api_key),
    }


@app.get("/session", dependencies=[Depends(require_app_key)])
async def create_session(request: Request, settings: Settings = Depends(settings_dep)) -> dict[str, Any]:
    def work() -> dict[str, Any]:
        with httpx.Client() as client:
            return live.build_session(settings, client, request.url.scheme, request.url.netloc)

    return await run_in_threadpool(work)


@app.websocket("/ws/live")
async def live_relay(websocket: WebSocket) -> None:
    settings = get_settings()
    if settings.live_transport != "proxy" or not settings.gemini_api_key:
        await websocket.close(code=1008, reason="Relay desativado (LIVE_TRANSPORT != proxy) ou sem chave.")
        return
    if settings.app_key and websocket.headers.get("x-app-key", "") != settings.app_key:
        await websocket.close(code=1008, reason="Chave do aplicativo ausente ou incorreta.")
        return
    await live.relay(websocket, settings)


def _validate_wav(path: Path) -> None:
    if path.stat().st_size <= 44:
        raise ApiError(400, "empty_audio", "A gravação WAV está vazia.")
    try:
        with wave.open(str(path), "rb") as wav:
            if wav.getnchannels() != 1 or wav.getframerate() != 16000 or wav.getsampwidth() != 2:
                raise ApiError(400, "bad_audio_format", "O WAV precisa estar em mono, 16 kHz e PCM de 16 bits.")
    except wave.Error as exc:
        raise ApiError(400, "bad_wav", f"Arquivo WAV inválido: {exc}") from exc


def _save_debug_copy(settings: Settings, wav_path: Path) -> None:
    if not settings.debug_audio_dir:
        return
    try:
        target = Path(settings.debug_audio_dir)
        target.mkdir(parents=True, exist_ok=True)
        shutil.copy2(wav_path, target / f"sessao_{time.strftime('%Y%m%d_%H%M%S')}.wav")
    except OSError as exc:
        logging.getLogger("celpe.main").warning("não foi possível salvar o áudio de diagnóstico: %s", exc)


@app.post("/avaliacao", dependencies=[Depends(require_app_key)])
async def create_evaluation(
    audio: UploadFile = File(...),
    transcript: str = Form(""),
    duration_seconds: int = Form(0),
    settings: Settings = Depends(settings_dep),
) -> dict[str, Any]:
    if not audio.filename or not audio.filename.lower().endswith(".wav"):
        raise ApiError(400, "not_wav", "Envie a gravação em formato WAV.")
    if len(transcript) > 150_000:
        raise ApiError(413, "transcript_too_long", "A transcrição excede o limite permitido.")

    temp_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(prefix="celpe_oral_", suffix=".wav", delete=False) as temp:
            temp_path = Path(temp.name)
            total = 0
            while chunk := await audio.read(1024 * 1024):
                total += len(chunk)
                if total > settings.max_audio_bytes:
                    raise ApiError(413, "audio_too_large", f"Áudio maior que o limite de {settings.max_audio_bytes // (1024 * 1024)} MB.")
                temp.write(chunk)
        _validate_wav(temp_path)
        _save_debug_copy(settings, temp_path)

        def work() -> dict[str, Any]:
            with httpx.Client(timeout=httpx.Timeout(600.0, connect=30.0)) as client:
                return evaluation.evaluate(settings, client, temp_path, transcript, max(0, duration_seconds))

        return await run_in_threadpool(work)
    finally:
        await audio.close()
        if temp_path is not None:
            temp_path.unlink(missing_ok=True)
