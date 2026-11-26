#!/usr/bin/env python3
from __future__ import annotations

import argparse
import asyncio
import json
import sys
from urllib.parse import quote

import httpx
import websockets
from dotenv import load_dotenv

load_dotenv()

from app import live  # noqa: E402
from app.config import Settings, get_settings  # noqa: E402
from app.errors import ApiError, redact  # noqa: E402


def ok(msg: str) -> None:
    print(f"  [OK]    {msg}")


def fail(msg: str) -> None:
    print(f"  [FALHA] {msg}")


async def live_probe(url: str, settings: Settings, label: str) -> bool:
    setup = live.build_setup(settings)
    try:
        async with websockets.connect(url, max_size=None, open_timeout=20) as ws:
            await ws.send(json.dumps({"setup": setup}))
            first = json.loads(await asyncio.wait_for(ws.recv(), timeout=20))
            if "setupComplete" not in first:
                fail(f"{label}: primeira mensagem não foi setupComplete: {redact(json.dumps(first), settings.gemini_api_key)[:300]}")
                return False
            ok(f"{label}: setupComplete recebido")
            await ws.send(json.dumps({"realtimeInput": {"text": "Diga apenas: olá, tudo bem?"}}))
            audio_bytes, transcript = 0, ""
            try:
                while True:
                    msg = json.loads(await asyncio.wait_for(ws.recv(), timeout=15))
                    content = msg.get("serverContent", {})
                    for part in (content.get("modelTurn") or {}).get("parts", []):
                        audio_bytes += len(part.get("inlineData", {}).get("data", ""))
                    transcript += (content.get("outputTranscription") or {}).get("text", "")
                    if content.get("turnComplete"):
                        break
            except asyncio.TimeoutError:
                pass
            if audio_bytes:
                ok(f"{label}: recebeu áudio (~{audio_bytes * 3 // 4} bytes PCM). Transcrição: {transcript.strip()!r}")
                return True
            fail(f"{label}: conectou, mas não chegou áudio em 15 s.")
            return False
    except Exception as exc:  # noqa: BLE001
        fail(f"{label}: {type(exc).__name__}: {redact(str(exc), settings.gemini_api_key)[:400]}")
        return False


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--proxy", action="store_true", help="testa também a conexão com a chave permanente")
    args = parser.parse_args()
    settings = get_settings()
    problems = 0

    print("1) Configuração")
    if not settings.gemini_api_key or settings.gemini_api_key.startswith("COLOQUE"):
        fail("GEMINI_API_KEY ausente no .env")
        return 1
    ok(f"chave configurada ({len(settings.gemini_api_key)} caracteres) | live={settings.live_model} | avaliação={settings.evaluation_model}")

    print("2) Chave e modelos")
    with httpx.Client(timeout=25) as client:
        for name in (settings.live_model, settings.evaluation_model):
            r = client.get(f"{settings.http_base}/v1beta/models/{name}", headers={"x-goog-api-key": settings.gemini_api_key})
            if r.is_success:
                methods = ", ".join(r.json().get("supportedGenerationMethods", [])) or "?"
                ok(f"modelo {name} existe (métodos: {methods})")
            else:
                problems += 1
                fail(f"modelo {name}: HTTP {r.status_code}: {redact(r.text, settings.gemini_api_key)[:300]}")

        print("3) Token efêmero (modo direct)")
        token = None
        try:
            token = live.mint_ephemeral_token(settings, client)
            ok(f"token emitido ({token[:16]}…)")
        except ApiError as exc:
            problems += 1
            fail(f"{exc.message}")
            print(f"          status do Google: {exc.extra.get('upstream_status')}\n          corpo: {exc.extra.get('upstream_body')}")

    if token:
        print("4) Conversa Live direta (token efêmero)")
        url = f"{settings.gemini_ws_constrained_url}?access_token={quote(token, safe='/')}"
        if not asyncio.run(live_probe(url, settings, "direct")):
            problems += 1

    if args.proxy or not token:
        print("5) Conversa Live com chave permanente (modo proxy)")
        url = f"{settings.gemini_ws_url}?key={settings.gemini_api_key}"
        if not asyncio.run(live_probe(url, settings, "proxy")):
            problems += 1

    print()
    if problems:
        print(f"{problems} etapa(s) com problema. Veja as mensagens acima.")
        return 1
    print("Tudo certo: o backend e o Gemini estão funcionando.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
