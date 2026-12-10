import pytest

from app import live
from app.config import get_settings
from app.errors import ApiError
from tests.fake_gemini import FakeHttp


@pytest.fixture
def settings(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setenv("LIVE_TRANSPORT", "direct")
    return get_settings()


def test_setup_tem_modelo_audio_transcricao_e_retomada(settings):
    setup = live.build_setup(settings)
    assert setup["model"] == "models/gemini-3.8-live"
    assert setup["generationConfig"]["responseModalities"] == ["AUDIO"]
    assert "inputAudioTranscription" in setup and "outputAudioTranscription" in setup
    assert setup["sessionResumption"] == {}
    assert setup["tools"][0]["functionDeclarations"][0]["name"] == "proxima_pergunta"
    prompt = setup["systemInstruction"]["parts"][0]["text"]
    assert "CELPE-Bras" in prompt
    assert "sotaque" in prompt and "peça com gentileza que ele repita" in prompt
    vad = setup["realtimeInputConfig"]["automaticActivityDetection"]
    assert vad["silenceDurationMs"] == 2000


def test_setup_sem_vad_quando_zero(monkeypatch, settings):
    monkeypatch.setenv("LIVE_VAD_SILENCE_MS", "0")
    assert "realtimeInputConfig" not in live.build_setup(get_settings())


def test_token_ok(settings):
    fake = FakeHttp("ok")
    with fake.client() as client:
        assert live.mint_ephemeral_token(settings, client) == "auth_tokens/abc123"
    sent = fake.requests[0]
    assert sent.headers["x-goog-api-key"] == "SEGREDO"
    assert b"newSessionExpireTime" in sent.content


def test_token_tenta_envelope_quando_400(settings):
    fake = FakeHttp("needs_envelope")
    with fake.client() as client:
        assert live.mint_ephemeral_token(settings, client) == "auth_tokens/wrapped"
    assert len(fake.requests) == 2


def test_token_403_mostra_erro_real_sem_vazar_chave(settings):
    fake = FakeHttp("forbidden")
    with fake.client() as client, pytest.raises(ApiError) as info:
        live.mint_ephemeral_token(settings, client)
    err = info.value.to_dict()["error"]
    assert err["code"] == "token_failed"
    assert err["upstream_status"] == 403
    assert "not allowed" in err["upstream_body"]
    assert "SEGREDO" not in err["upstream_body"]
    assert len(fake.requests) == 1


def test_sessao_direct_monta_url_constrained_com_access_token(settings):
    fake = FakeHttp("ok")
    with fake.client() as client:
        payload = live.build_session(settings, client, "http", "192.168.0.5:8000")
    assert payload["transport"] == "direct"
    assert payload["ws_url"].endswith("BidiGenerateContentConstrained?access_token=auth_tokens/abc123")
    assert payload["ws_url"].startswith("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.")
    assert payload["setup"]["model"] == "models/gemini-3.8-live"


def test_sessao_proxy_aponta_para_o_proprio_backend(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setenv("LIVE_TRANSPORT", "proxy")
    fake = FakeHttp("forbidden")
    with fake.client() as client:
        payload = live.build_session(get_settings(), client, "http", "192.168.0.5:8000")
    assert payload["ws_url"] == "ws://192.168.0.5:8000/ws/live"
    assert fake.requests == []
    assert "SEGREDO" not in str(payload)
