import wave

import httpx
import pytest
from fastapi.testclient import TestClient

from app import main
from tests.fake_gemini import FakeHttp, FakeLiveServer


@pytest.fixture
def env(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setenv("LIVE_TRANSPORT", "direct")
    monkeypatch.setenv("APP_KEY", "")


def patch_httpx(monkeypatch, fake):
    real = httpx.Client
    monkeypatch.setattr(main.httpx, "Client", lambda **kw: real(transport=httpx.MockTransport(fake.handler), **{k: v for k, v in kw.items() if k != "transport"}))
    monkeypatch.setattr("app.evaluation.time.sleep", lambda s: None)


def make_wav(path, rate=16000):
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate)
        w.writeframes(b"\x00\x00" * 8000)


def test_health(env):
    body = TestClient(main.app).get("/health").json()
    assert body["status"] == "ok" and body["api_key_configured"] is True


def test_session_ok(env, monkeypatch):
    patch_httpx(monkeypatch, FakeHttp("ok"))
    r = TestClient(main.app).get("/session")
    assert r.status_code == 200
    assert "access_token=auth_tokens/abc123" in r.json()["ws_url"]


def test_session_erro_do_google_aparece_no_json(env, monkeypatch):
    patch_httpx(monkeypatch, FakeHttp("forbidden"))
    r = TestClient(main.app).get("/session")
    assert r.status_code == 502
    err = r.json()["error"]
    assert err["code"] == "token_failed" and err["upstream_status"] == 403
    assert "SEGREDO" not in r.text


def test_app_key_exigida(env, monkeypatch):
    monkeypatch.setenv("APP_KEY", "xyz")
    patch_httpx(monkeypatch, FakeHttp("ok"))
    client = TestClient(main.app)
    assert client.get("/session").status_code == 401
    assert client.get("/session", headers={"X-App-Key": "xyz"}).status_code == 200


def test_avaliacao_ok(env, monkeypatch, tmp_path):
    fake = FakeHttp()
    patch_httpx(monkeypatch, fake)
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        r = TestClient(main.app).post("/avaliacao", files={"audio": ("a.wav", f, "audio/wav")},
                                      data={"transcript": "ALUNO: oi", "duration_seconds": "30"})
    assert r.status_code == 200, r.text
    assert r.json()["nota_final"] == 4.0
    assert fake.deleted


def test_avaliacao_rejeita_formato_e_extensao(env, tmp_path):
    client = TestClient(main.app)
    bad = tmp_path / "b.wav"; make_wav(bad, rate=44100)
    with bad.open("rb") as f:
        r = client.post("/avaliacao", files={"audio": ("b.wav", f, "audio/wav")})
    assert r.status_code == 400 and r.json()["error"]["code"] == "bad_audio_format"
    r = client.post("/avaliacao", files={"audio": ("b.mp3", b"123", "audio/mpeg")})
    assert r.status_code == 400 and r.json()["error"]["code"] == "not_wav"


def test_relay_repassa_frames_binarios_e_texto(monkeypatch):
    server = FakeLiveServer().start()
    try:
        monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
        monkeypatch.setenv("LIVE_TRANSPORT", "proxy")
        monkeypatch.setenv("GEMINI_WS_BASE", f"ws://127.0.0.1:{server.port}")
        client = TestClient(main.app)
        with client.websocket_connect("/ws/live") as ws:
            ws.send_text('{"setup": {"model": "models/x"}}')
            assert ws.receive_bytes() == b'{"setupComplete": {}}'
            ws.send_text('{"realtimeInput": {"text": "oi"}}')
            assert b"outputTranscription" in ws.receive_bytes()
        assert "BidiGenerateContent?key=SEGREDO" in server.last_path
    finally:
        server.stop()


def test_relay_desligado_no_modo_direct(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setenv("LIVE_TRANSPORT", "direct")
    from starlette.websockets import WebSocketDisconnect
    with pytest.raises(WebSocketDisconnect):
        with TestClient(main.app).websocket_connect("/ws/live") as ws:
            ws.receive_text()


def test_avaliacao_salva_copia_do_audio_quando_pedido(env, monkeypatch, tmp_path):
    monkeypatch.setenv("DEBUG_SAVE_AUDIO_DIR", str(tmp_path / "debug_audio"))
    patch_httpx(monkeypatch, FakeHttp())
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        r = TestClient(main.app).post("/avaliacao", files={"audio": ("a.wav", f, "audio/wav")},
                                      data={"transcript": "ALUNO: oi", "duration_seconds": "30"})
    assert r.status_code == 200, r.text
    saved = list((tmp_path / "debug_audio").glob("sessao_*.wav"))
    assert len(saved) == 1 and saved[0].stat().st_size == wav.stat().st_size


def test_avaliacao_nao_salva_audio_por_padrao(env, monkeypatch, tmp_path):
    monkeypatch.delenv("DEBUG_SAVE_AUDIO_DIR", raising=False)
    patch_httpx(monkeypatch, FakeHttp())
    monkeypatch.chdir(tmp_path)
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        TestClient(main.app).post("/avaliacao", files={"audio": ("a.wav", f, "audio/wav")})
    assert list(tmp_path.glob("**/sessao_*.wav")) == []


UID = "11111111-2222-3333-4444-555555555555"


def _logged_in(monkeypatch):
    saved = {}
    monkeypatch.setattr(main, "_user_from_request", lambda request, settings: {"id": UID})
    monkeypatch.setattr(main.supabase, "save_evaluation", lambda s, c, uid, report: saved.update(report=report, uid=uid))
    monkeypatch.setattr(main.supabase, "save_conversation", lambda s, c, uid, aid, data: saved.update(audio=(uid, aid, data)))
    return saved


def test_avaliacao_guarda_conversa_e_liga_ao_relatorio(env, monkeypatch, tmp_path):
    patch_httpx(monkeypatch, FakeHttp())
    saved = _logged_in(monkeypatch)
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        r = TestClient(main.app).post(
            "/avaliacao",
            files={"audio": ("a.wav", f, "audio/wav"), "conversation": ("c.m4a", b"AAC-BYTES", "audio/mp4")},
            data={"transcript": "ALUNO: oi", "duration_seconds": "30"},
        )
    assert r.status_code == 200, r.text
    audio_id = r.json()["audio_id"]
    assert saved["audio"] == (UID, audio_id, b"AAC-BYTES")
    assert saved["report"]["audio_id"] == audio_id


def test_avaliacao_sem_conversa_nao_tem_audio_id(env, monkeypatch, tmp_path):
    patch_httpx(monkeypatch, FakeHttp())
    saved = _logged_in(monkeypatch)
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        r = TestClient(main.app).post("/avaliacao", files={"audio": ("a.wav", f, "audio/wav")})
    assert r.status_code == 200 and "audio_id" not in r.json()
    assert "audio" not in saved and "report" in saved


def test_avaliacao_continua_se_o_storage_falhar(env, monkeypatch, tmp_path):
    patch_httpx(monkeypatch, FakeHttp())
    saved = _logged_in(monkeypatch)

    def boom(*args):
        raise RuntimeError("storage fora")

    monkeypatch.setattr(main.supabase, "save_conversation", boom)
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        r = TestClient(main.app).post(
            "/avaliacao", files={"audio": ("a.wav", f, "audio/wav"), "conversation": ("c.m4a", b"X", "audio/mp4")})
    assert r.status_code == 200 and "audio_id" not in r.json()
    assert "audio_id" not in saved["report"]


def test_visitante_nao_guarda_conversa(env, monkeypatch, tmp_path):
    patch_httpx(monkeypatch, FakeHttp())
    called = []
    monkeypatch.setattr(main, "_user_from_request", lambda request, settings: None)
    monkeypatch.setattr(main.supabase, "save_conversation", lambda *a: called.append(a))
    wav = tmp_path / "a.wav"; make_wav(wav)
    with wav.open("rb") as f:
        r = TestClient(main.app).post(
            "/avaliacao", files={"audio": ("a.wav", f, "audio/wav"), "conversation": ("c.m4a", b"X", "audio/mp4")})
    assert r.status_code == 200 and called == []


def test_baixar_conversa_do_proprio_usuario(env, monkeypatch):
    monkeypatch.setattr(main, "_user_from_request", lambda request, settings: {"id": UID})
    seen = {}

    def load(settings, client, uid, aid):
        seen["args"] = (uid, aid)
        return b"M4A"

    monkeypatch.setattr(main.supabase, "load_conversation", load)
    client = TestClient(main.app)
    r = client.get("/conversas/" + "b" * 32)
    assert r.status_code == 200 and r.content == b"M4A" and r.headers["content-type"] == "audio/mp4"
    assert seen["args"] == (UID, "b" * 32)
    assert client.get("/conversas/nao-e-id").status_code == 404


def test_baixar_conversa_inexistente_da_404(env, monkeypatch):
    monkeypatch.setattr(main, "_user_from_request", lambda request, settings: {"id": UID})
    monkeypatch.setattr(main.supabase, "load_conversation", lambda *a: None)
    assert TestClient(main.app).get("/conversas/" + "c" * 32).status_code == 404


def test_baixar_conversa_exige_login(env, monkeypatch):
    monkeypatch.setattr(main, "_user_from_request", lambda request, settings: None)
    assert TestClient(main.app).get("/conversas/" + "c" * 32).status_code == 401
