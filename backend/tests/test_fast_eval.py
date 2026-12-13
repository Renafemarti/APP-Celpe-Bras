import json
import wave

import httpx
import pytest

from app import evaluation, fast_eval
from app.config import get_settings
from app.errors import ApiError

@pytest.fixture
def wav(tmp_path):
    path = tmp_path / "t.wav"
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
        w.writeframes(b"\x00\x00" * 32000)
    return path

WORDS = "eu acho que o trabalho remoto tem muitas vantagens porque economiza tempo".split()
ASR = {
    "words": [{"word": w, "start": i * 0.4 + (1.5 if i > 5 else 0), "end": i * 0.4 + 0.3 + (1.5 if i > 5 else 0)} for i, w in enumerate(WORDS)],
    "segments": [{"start": 0, "text": " ".join(WORDS), "avg_logprob": -0.2, "no_speech_prob": 0.01}],
}
JUDGE = {"tema": "trabalho", "itens": [{"nome": n, "nota": 3, "evidencias": ["o trabalho remoto tem muitas vantagens", "frase inventada que nao existe"],
         "justificativa": "ok"} for n in ["Compreensão oral", "Competência interacional", "Fluência", "Adequação lexical", "Adequação gramatical", "Pronúncia"]],
         "nota_holistica": 3.5, "justificativa_holistica": "x", "feedback": {}, "confianca": "média"}

def handler(request: httpx.Request):
    if request.url.path.endswith("/audio/transcriptions"):
        return httpx.Response(200, json=ASR)
    if request.url.path.endswith("/chat/completions"):
        model = json.loads(request.content)["model"]
        if model == "openai/gpt-oss-120b":
            return httpx.Response(429, headers={"retry-after": "30"}, text="rate")
        return httpx.Response(200, json={"choices": [{"message": {"content": json.dumps(JUDGE)}}]})
    return httpx.Response(404)

def test_avaliacao_rapida_com_reserva_e_validacao_de_evidencias(monkeypatch, wav):
    monkeypatch.setenv("GROQ_API_KEY", "k")
    monkeypatch.setenv("GEMINI_API_KEY", "")
    with httpx.Client(transport=httpx.MockTransport(handler)) as client:
        report = evaluation.evaluate(get_settings(), client, wav, "ALUNO: oi\nINTERLOCUTOR: Qual a sua opinião?", 60)
    assert report["nota_final"] == 3.25 and report["nivel"] == "Intermediário Superior"
    assert all(len(i["evidencias"]) == 1 for i in report["itens"])
    assert report["metricas"]["pausas_0.5_a_4s"] == 1
    assert any("descartada" in x for x in report["limitacoes"])

def test_sem_fala(monkeypatch, wav):
    monkeypatch.setenv("GROQ_API_KEY", "k")
    monkeypatch.setenv("EVALUATION_PROVIDER", "groq")
    h = lambda r: httpx.Response(200, json={"words": [], "segments": []})
    with httpx.Client(transport=httpx.MockTransport(h)) as client, pytest.raises(ApiError) as e:
        evaluation.evaluate(get_settings(), client, wav, "", 5)
    assert e.value.code == "no_speech" if hasattr(e.value, "code") else True
