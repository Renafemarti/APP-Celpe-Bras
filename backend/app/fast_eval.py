from __future__ import annotations

import logging
import re
import statistics
import subprocess
import tempfile
import time
import unicodedata
from pathlib import Path
from typing import Any

import httpx

from .config import Settings
from .errors import ApiError, redact
from .prompts import EVALUATION_PROMPT
from .scoring import normalize_evaluation, parse_model_json

log = logging.getLogger("celpe.fast")

GROQ_ASR_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
RETRYABLE = {429, 500, 502, 503, 504}

ASR_PROMPT = "Hum, é... tipo, né? Ahn, eu... eu acho que, é, assim, quer dizer, pois é."
PAUSE_MIN, TURN_GAP = 0.5, 4.0
FILLERS = {"é", "hum", "ahn", "ah", "eh", "uh", "hm", "tipo", "né", "então", "assim", "bom", "pois"}
MAX_TRANSCRIPT_CHARS = 14000

RUBRICA = r"""
CALIBRAÇÃO (siga rigorosamente; seja exigente, não generoso):
- 5 = desempenho quase nativo/avançado superior, sem falhas que afetem a comunicação. Raro.
- 4 = avançado: poucos desvios, discurso desenvolvido e coeso, recursos variados.
- 3 = intermediário superior: comunica bem, mas com erros recorrentes, vocabulário/estruturas limitados ou desenvolvimento irregular.
- 2 = intermediário: comunica o essencial com esforço; respostas curtas, erros frequentes, lacunas lexicais.
- 1 = básico: comunicação fragmentada, depende muito do interlocutor.
- 0 = sem comunicação avaliável.
Regras: não dê 4 ou 5 sem pelo menos 2 evidências literais fortes; sem evidência suficiente use null e explique.
Um aluno que fala pouco (poucas palavras, respostas de uma frase) NÃO pode ter nota alta em Competência interacional nem Fluência.
Use as MÉTRICAS ACÚSTICAS como evidência objetiva para Fluência (ritmo, pausas, hesitações) e para Pronúncia
(a confiança do reconhecimento é só um INDICADOR de inteligibilidade; não é medida fonética: diga isso).
A TRANSCRIÇÃO DO ÁUDIO (Whisper) reflete o que foi realmente dito; use-a para erros gramaticais/lexicais.
Cite como evidência apenas trechos LITERAIS dessa transcrição, com 3 a 12 palavras.
Em cada justificativa, aponte erros concretos (o que foi dito -> forma esperada) e o que faltou para a nota seguinte.
Em feedback.pontos_a_melhorar e sugestoes_estudo seja específico e acionável (estruturas, vocabulário e exercícios concretos).
""".strip()

def compress(audio_path: Path, out_path: Path) -> None:
    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-i", str(audio_path), "-ac", "1", "-ar", "16000",
           "-c:a", "libopus", "-b:a", "24k", "-application", "voip", str(out_path)]
    try:
        subprocess.run(cmd, check=True, capture_output=True, timeout=120)
    except (OSError, subprocess.SubprocessError) as exc:
        raise ApiError(500, "ffmpeg_failed", "Não foi possível comprimir o áudio (ffmpeg instalado?).") from exc

def _groq_key(settings: Settings) -> str:
    return settings.groq_api_key or settings.llm_api_key

def transcribe(settings: Settings, client: httpx.Client, audio_path: Path) -> dict[str, Any]:
    key = _groq_key(settings)
    data = {
        "model": settings.asr_model, "language": "pt", "temperature": "0",
        "response_format": "verbose_json", "prompt": ASR_PROMPT,
        "timestamp_granularities[]": ["word", "segment"],
    }
    for attempt in range(3):
        with audio_path.open("rb") as fh:
            r = client.post(GROQ_ASR_URL, headers={"Authorization": f"Bearer {key}"}, data=data,
                            files={"file": (audio_path.name, fh, "audio/ogg")}, timeout=180)
        if r.status_code in RETRYABLE and attempt < 2:
            time.sleep(min(float(r.headers.get("retry-after", 2) or 2), 8))
            continue
        if r.is_error:
            raise ApiError(502, "asr_failed", "A transcrição do áudio falhou.", upstream_status=r.status_code,
                           upstream_body=redact(r.text, key)[:500])
        return r.json()
    raise ApiError(503, "asr_overloaded", "Serviço de transcrição sobrecarregado. Tente novamente.")

def _norm(text: str) -> str:
    t = unicodedata.normalize("NFKD", text.casefold())
    t = "".join(c for c in t if not unicodedata.combining(c))
    return " ".join(re.sub(r"[^a-z0-9 ]+", " ", t).split())

def compute_metrics(asr: dict[str, Any]) -> dict[str, Any]:
    words = [w for w in asr.get("words") or [] if isinstance(w, dict) and "start" in w and "end" in w]
    segs = [s for s in asr.get("segments") or [] if isinstance(s, dict)]
    tokens = [str(w.get("word", "")).strip() for w in words]
    n = len(words)
    if n == 0:
        return {"palavras": 0}
    speech = sum(max(0.0, w["end"] - w["start"]) for w in words)
    pauses, turn_gaps = [], 0
    for a, b in zip(words, words[1:]):
        gap = b["start"] - a["end"]
        if gap >= TURN_GAP:
            turn_gaps += 1
        elif gap >= PAUSE_MIN:
            pauses.append(gap)
    runs, cur = [], 1
    for a, b in zip(words, words[1:]):
        gap = b["start"] - a["end"]
        if PAUSE_MIN <= gap:
            runs.append(cur); cur = 1
        else:
            cur += 1
    runs.append(cur)
    norm = [_norm(t) or "" for t in tokens]
    fillers = sum(1 for t in norm if t in FILLERS)
    repeats = sum(1 for a, b in zip(norm, norm[1:]) if a and a == b)
    win = 50
    ttr = [len(set(norm[i:i + win])) / win for i in range(0, max(1, n - win + 1), 25)] if n >= win else [len(set(norm)) / n]

    active = speech + sum(pauses)
    conf = [(s, 2.718281828 ** float(s.get("avg_logprob", -1.0))) for s in segs if float(s.get("no_speech_prob", 0)) < 0.6]
    low = sorted(((c, s) for s, c in conf if c < 0.6 and len(str(s.get("text", "")).split()) >= 3), key=lambda x: x[0])[:6]
    return {
        "palavras": n,
        "tempo_de_fala_s": round(speech, 1),
        "palavras_por_min_fala_ativa": round(n / active * 60, 1) if active > 0 else None,
        "pausas_0.5_a_4s": len(pauses),
        "pausas_acima_de_1s": sum(1 for p in pauses if p >= 1.0),
        "maior_pausa_s": round(max(pauses), 1) if pauses else 0.0,
        "pausas_por_100_palavras": round(len(pauses) / n * 100, 1),
        "extensao_media_entre_pausas_palavras": round(statistics.mean(runs), 1),
        "hesitacoes_e_marcadores": fillers,
        "repeticoes_imediatas_de_palavra": repeats,
        "diversidade_lexical_ttr50": round(statistics.mean(ttr), 2),
        "palavras_por_trecho": round(n / max(1, len(segs)), 1),
        "confianca_media_reconhecimento": round(statistics.mean(c for _, c in conf), 2) if conf else None,
        "trechos_de_baixa_confianca": [
            {"t": round(float(s.get("start", 0))), "confianca": round(c, 2), "texto": str(s.get("text", "")).strip()[:120]}
            for c, s in low
        ],
        "trocas_de_turno_detectadas": turn_gaps,
    }

def _timestamped_text(asr: dict[str, Any]) -> str:
    segs = asr.get("segments") or []
    if not segs:
        return str(asr.get("text", "")).strip()
    return "\n".join(f"[{int(s.get('start', 0))}s] {str(s.get('text', '')).strip()}" for s in segs if str(s.get("text", "")).strip())

def _interlocutor_lines(transcript: str) -> str:
    lines = [ln.strip() for ln in transcript.splitlines() if ln.strip().upper().startswith(("INTERLOCUTOR", "IA", "AVALIADOR"))]
    return "\n".join(lines)[:4000]

def _judge(settings: Settings, client: httpx.Client, prompt: str) -> dict[str, Any]:
    key = settings.llm_api_key or settings.groq_api_key
    headers = {"Authorization": f"Bearer {key}", "Content-Type": "application/json"}
    last: ApiError | None = None
    for model in settings.judge_models:
        body: dict[str, Any] = {
            "model": model, "temperature": 0.2, "max_tokens": 4500,
            "response_format": {"type": "json_object"},
            "messages": [
                {"role": "system", "content": "Você é um avaliador rigoroso do Celpe-Bras. Responda somente com JSON válido."},
                {"role": "user", "content": prompt},
            ],
        }
        if "gpt-oss" in model:
            body["reasoning_effort"] = "medium"
        for attempt in range(2):
            r = client.post(f"{settings.llm_base_url}/chat/completions", headers=headers, json=body, timeout=120)
            if r.status_code in RETRYABLE or r.status_code == 413:
                wait = float(r.headers.get("retry-after", 3) or 3)
                last = ApiError(503, "judge_overloaded", "Limite do serviço de avaliação atingido. Tente em instantes.",
                                upstream_status=r.status_code, upstream_body=redact(r.text, key)[:400])
                log.warning("juiz %s HTTP %s", model, r.status_code)
                if attempt == 0 and r.status_code != 413 and wait <= 8:
                    time.sleep(wait); continue
                break
            if r.is_error:
                last = ApiError(502, "judge_failed", "O modelo de avaliação falhou.", upstream_status=r.status_code,
                                upstream_body=redact(r.text, key)[:400])
                break
            try:
                return parse_model_json(r.json()["choices"][0]["message"].get("content") or "")
            except (ValueError, KeyError, IndexError) as exc:
                last = ApiError(502, "judge_bad_json", f"O juiz não devolveu JSON válido: {exc}")
    raise last or ApiError(502, "judge_failed", "A avaliação não pôde ser concluída.")

def _verify_evidence(raw: dict[str, Any], student_text: str) -> int:
    hay = _norm(student_text) or ""
    dropped = 0
    for item in raw.get("itens") or []:
        if not isinstance(item, dict) or not isinstance(item.get("evidencias"), list):
            continue
        kept = []
        for ev in item["evidencias"]:
            e = _norm(re.sub(r"^\[\d+s\]\s*", "", str(ev))) or ""
            if len(e) >= 6 and e in hay:
                kept.append(str(ev).strip())
            else:
                dropped += 1
        item["evidencias"] = kept
    return dropped

def evaluate(settings: Settings, client: httpx.Client, audio_path: Path, transcript: str, duration_seconds: int) -> dict[str, Any]:
    t0 = time.monotonic()
    with tempfile.TemporaryDirectory() as tmp:
        small = Path(tmp) / "audio.ogg"
        compress(audio_path, small)
        asr = transcribe(settings, client, small)
    t_asr = time.monotonic() - t0
    metrics = compute_metrics(asr)
    student_text = _timestamped_text(asr)
    if metrics.get("palavras", 0) < 5:
        raise ApiError(422, "no_speech", "Não foi detectada fala suficiente na gravação para avaliar.")

    asr_text = student_text[:MAX_TRANSCRIPT_CHARS]
    prompt = (
        EVALUATION_PROMPT.split("FORMATO DE RESPOSTA")[0].replace("usando a transcrição e o áudio anexados", "")
        + "\n" + RUBRICA
        + "\n\nMATERIAIS DESTA AVALIAÇÃO:\n"
        "(A) TRANSCRIÇÃO DO ÁUDIO DO ESTUDANTE (Whisper, com tempo em segundos; pode ter pequenos erros de reconhecimento):\n"
        + asr_text
        + "\n\n(B) FALAS DO INTERLOCUTOR DE IA (do registro da sessão, para avaliar compreensão e interação):\n"
        + (_interlocutor_lines(transcript) or "[não disponível]")
        + f"\n\n(C) MÉTRICAS ACÚSTICAS OBJETIVAS (calculadas do áudio):\n{metrics}"
        + f"\n\nDURAÇÃO DA SESSÃO EM SEGUNDOS: {duration_seconds}.\n\n"
        "FORMATO DE RESPOSTA\n" + EVALUATION_PROMPT.split("FORMATO DE RESPOSTA")[1]
    )
    raw = _judge(settings, client, prompt)
    dropped = _verify_evidence(raw, student_text + "\n" + transcript)
    report = normalize_evaluation(raw, transcript or student_text, duration_seconds)

    report["metricas"] = metrics
    report["limitacoes"].insert(0, (
        "Pronúncia estimada por inteligibilidade (confiança do reconhecimento de fala + avaliação do texto); "
        "não há análise fonética direta do áudio."
    ))
    if dropped:
        report["limitacoes"].append(f"{dropped} citação(ões) do modelo não constavam na fala do aluno e foram descartadas.")
    if metrics["palavras"] < 150:
        report["limitacoes"].append("Amostra de fala muito curta (<150 palavras): a confiança da avaliação é reduzida.")
    log.info("avaliação rápida: asr=%.1fs total=%.1fs palavras=%s", t_asr, time.monotonic() - t0, metrics["palavras"])
    return report
