from __future__ import annotations

import logging
import shutil
import tempfile
import time
import uuid
import wave
from pathlib import Path
from typing import Any

import httpx
from dotenv import load_dotenv
from fastapi import Depends, FastAPI, File, Form, Request, UploadFile, WebSocket
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse, Response
from starlette.concurrency import run_in_threadpool

from . import evaluation, live, supabase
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


@app.exception_handler(RequestValidationError)
async def validation_error_handler(_: Request, __: RequestValidationError) -> JSONResponse:
    return JSONResponse(
        status_code=422,
        content={"error": {"code": "invalid_request", "message": "Dados da requisição inválidos."}},
    )


def _bearer_token(request: Request) -> str:
    header = request.headers.get("authorization", "")
    scheme, _, value = header.partition(" ")
    return value.strip() if scheme.lower() == "bearer" else ""


def _user_from_request(request: Request, settings: Settings) -> dict[str, Any] | None:
    """Dono do token Bearer (Supabase), ou None se não há token ou ele não vale (visitante)."""
    token = _bearer_token(request)
    if not token:
        return None
    with httpx.Client() as client:
        return supabase.get_user(settings, client, token)


async def require_user(request: Request, settings: Settings = Depends(settings_dep)) -> dict[str, Any]:
    user = await run_in_threadpool(_user_from_request, request, settings)
    if user is None:
        raise ApiError(401, "invalid_session", "Sua sessão expirou. Entre novamente.")
    return user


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


@app.get("/praticas", dependencies=[Depends(require_app_key)])
async def list_practices(
    limit: int = 30,
    user: dict[str, Any] = Depends(require_user),
    settings: Settings = Depends(settings_dep),
) -> dict[str, Any]:
    def work() -> list[dict[str, Any]]:
        with httpx.Client() as client:
            return supabase.list_evaluations(settings, client, user["id"], limit)

    return {"items": await run_in_threadpool(work)}


@app.get("/conversas/{audio_id}", dependencies=[Depends(require_app_key)])
async def get_conversation(
    audio_id: str,
    user: dict[str, Any] = Depends(require_user),
    settings: Settings = Depends(settings_dep),
) -> Response:
    if not supabase.valid_audio_id(audio_id):
        raise ApiError(404, "audio_not_found", "Conversa não encontrada.")

    def work() -> bytes | None:
        with httpx.Client() as client:
            return supabase.load_conversation(settings, client, user["id"], audio_id)

    data = await run_in_threadpool(work)
    if data is None:
        raise ApiError(404, "audio_not_found", "Conversa não encontrada.")
    return Response(content=data, media_type="audio/mp4", headers={"Cache-Control": "private, max-age=3600"})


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


def _store_report(settings: Settings, user_id: str, report: dict[str, Any]) -> None:
    try:
        with httpx.Client() as client:
            supabase.save_evaluation(settings, client, user_id, report)
    except Exception:  # noqa: BLE001 - falha ao guardar não pode perder a avaliação já feita
        logging.getLogger("celpe.main").exception("não foi possível guardar a avaliação do usuário %s", user_id)


def _store_conversation(settings: Settings, user_id: str, audio_id: str, data: bytes) -> bool:
    try:
        with httpx.Client() as client:
            supabase.save_conversation(settings, client, user_id, audio_id, data)
        return True
    except Exception:  # noqa: BLE001 - sem o áudio a avaliação continua valendo
        logging.getLogger("celpe.main").exception("não foi possível guardar a conversa do usuário %s", user_id)
        return False


async def _read_limited(upload: UploadFile, limit: int) -> bytes | None:
    """Lê o arquivo inteiro; devolve None se passar do limite (a conversa é opcional)."""
    data = bytearray()
    while chunk := await upload.read(1024 * 1024):
        data.extend(chunk)
        if len(data) > limit:
            logging.getLogger("celpe.main").warning("conversa maior que o limite de %s bytes; não será guardada", limit)
            return None
    return bytes(data) or None


@app.post("/avaliacao", dependencies=[Depends(require_app_key)])
async def create_evaluation(
    request: Request,
    audio: UploadFile = File(...),
    conversation: UploadFile | None = File(None),
    transcript: str = Form(""),
    duration_seconds: int = Form(0),
    settings: Settings = Depends(settings_dep),
) -> dict[str, Any]:
    if not audio.filename or not audio.filename.lower().endswith(".wav"):
        raise ApiError(400, "not_wav", "Envie a gravação em formato WAV.")
    if len(transcript) > 150_000:
        raise ApiError(413, "transcript_too_long", "A transcrição excede o limite permitido.")

    # com token válido a avaliação é guardada na conta; visitante (sem token) não guarda nada.
    # Token inválido/expirado também é tratado como visitante; se o Supabase estiver fora do ar,
    # recusa antes de gastar a avaliação (o app pode tentar de novo).
    user = await run_in_threadpool(_user_from_request, request, settings)

    # a conversa completa (aluno + examinador) é opcional e só vale para quem tem conta
    conversation_bytes: bytes | None = None
    if conversation is not None and user is not None:
        conversation_bytes = await _read_limited(conversation, settings.max_conversation_bytes)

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

        report = await run_in_threadpool(work)
        if user is not None:
            if conversation_bytes:
                audio_id = uuid.uuid4().hex
                if await run_in_threadpool(_store_conversation, settings, user["id"], audio_id, conversation_bytes):
                    report["audio_id"] = audio_id
            await run_in_threadpool(_store_report, settings, user["id"], report)
        return report
    finally:
        await audio.close()
        if conversation is not None:
            await conversation.close()
        if temp_path is not None:
            temp_path.unlink(missing_ok=True)
