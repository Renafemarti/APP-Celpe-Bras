from __future__ import annotations

import os
from dataclasses import dataclass


def _int(name: str, default: int) -> int:
    raw = os.getenv(name, "").strip()
    try:
        return int(raw) if raw else default
    except ValueError:
        return default


def _csv(name: str, default: str) -> tuple[str, ...]:
    raw = os.getenv(name)
    raw = default if raw is None else raw
    return tuple(item.strip() for item in raw.split(",") if item.strip())


@dataclass(frozen=True)
class Settings:
    gemini_api_key: str
    live_model: str
    evaluation_model: str
    evaluation_fallback_models: tuple[str, ...]
    live_voice: str
    live_transport: str
    live_silence_ms: int
    live_input_langs: tuple[str, ...]
    goal_minutes: int
    token_ttl_minutes: int
    max_audio_bytes: int
    app_key: str
    public_base_url: str
    debug_audio_dir: str
    http_base: str
    ws_base: str
    supabase_url: str = ""
    supabase_service_key: str = ""
    max_conversation_bytes: int = 40 * 1024 * 1024
    evaluation_provider: str = "auto"
    groq_api_key: str = ""
    llm_base_url: str = "https://api.groq.com/openai/v1"
    llm_api_key: str = ""
    asr_model: str = "whisper-large-v3-turbo"
    judge_models: tuple[str, ...] = ("openai/gpt-oss-120b", "llama-3.3-70b-versatile")

    @property
    def gemini_ws_url(self) -> str:
        return f"{self.ws_base}/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    @property
    def gemini_ws_constrained_url(self) -> str:
        return f"{self.ws_base}/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained"


def get_settings() -> Settings:
    transport = os.getenv("LIVE_TRANSPORT", "direct").strip().lower()
    if transport not in ("direct", "proxy"):
        transport = "direct"
    return Settings(
        gemini_api_key=os.getenv("GEMINI_API_KEY", "").strip(),
        live_model=os.getenv("GEMINI_LIVE_MODEL", "gemini-3.8-live").strip(),
        evaluation_model=os.getenv("GEMINI_EVALUATION_MODEL", "gemini-3.8-flash").strip(),
        evaluation_fallback_models=_csv("GEMINI_EVALUATION_FALLBACK_MODELS", "gemini-3.7-flash,gemini-3.5-flash"),
        live_voice=os.getenv("GEMINI_LIVE_VOICE", "Kore").strip(),
        live_transport=transport,
        live_silence_ms=_int("LIVE_VAD_SILENCE_MS", 2000),
        live_input_langs=_csv("LIVE_INPUT_LANGS", "pt-BR"),
        goal_minutes=_int("SESSION_GOAL_MINUTES", 20),
        token_ttl_minutes=_int("TOKEN_TTL_MINUTES", 40),
        max_audio_bytes=_int("MAX_AUDIO_MB", 120) * 1024 * 1024,
        app_key=os.getenv("APP_KEY", "").strip(),
        public_base_url=os.getenv("PUBLIC_BASE_URL", "").strip().rstrip("/"),
        debug_audio_dir=os.getenv("DEBUG_SAVE_AUDIO_DIR", "").strip(),
        http_base=os.getenv("GEMINI_HTTP_BASE", "https://generativelanguage.googleapis.com").strip().rstrip("/"),
        ws_base=os.getenv("GEMINI_WS_BASE", "wss://generativelanguage.googleapis.com").strip().rstrip("/"),
        supabase_url=os.getenv("SUPABASE_URL", "").strip().rstrip("/"),
        supabase_service_key=os.getenv("SUPABASE_SERVICE_KEY", "").strip(),
        max_conversation_bytes=_int("MAX_CONVERSATION_MB", 40) * 1024 * 1024,
        evaluation_provider=os.getenv("EVALUATION_PROVIDER", "auto").strip().lower(),
        groq_api_key=os.getenv("GROQ_API_KEY", "").strip(),
        llm_base_url=os.getenv("LLM_BASE_URL", "https://api.groq.com/openai/v1").strip().rstrip("/"),
        llm_api_key=os.getenv("LLM_API_KEY", "").strip(),
        asr_model=os.getenv("ASR_MODEL", "whisper-large-v3-turbo").strip(),
        judge_models=_csv("JUDGE_MODELS", "openai/gpt-oss-120b,llama-3.3-70b-versatile"),
    )
