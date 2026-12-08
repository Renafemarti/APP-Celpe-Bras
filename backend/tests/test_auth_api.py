import httpx
import pytest
from fastapi.testclient import TestClient

from app import main
from tests.fake_gemini import FakeHttp
from tests.test_api import make_wav

UID = "11111111-2222-3333-4444-555555555555"


class FakeSupabaseHttp(FakeHttp):
    """Gemini falso + Supabase falso (um usuário com token 'tok-ana')."""

    def __init__(self):
        super().__init__()
        self.rows: list[dict] = []

    def handler(self, request: httpx.Request) -> httpx.Response:
        if request.url.host == "abc.supabase.co":
            self.requests.append(request)
            if request.url.path == "/auth/v1/user":
                if request.headers.get("authorization") == "Bearer tok-ana":
                    return httpx.Response(200, json={"id": UID, "email": "ana@exemplo.com"})
                return httpx.Response(401, json={"msg": "invalid JWT"})
            if request.url.path == "/rest/v1/evaluations":
                if request.method == "POST":
                    import json as _json
                    body = _json.loads(request.content)
                    self.rows.append({"id": len(self.rows) + 1, "created_ms": 1000 + len(self.rows), "report": body["report"]})
                    return httpx.Response(201)
                return httpx.Response(200, json=list(reversed(self.rows)))
        return super().handler(request)


@pytest.fixture
def env(monkeypatch):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setenv("LIVE_TRANSPORT", "direct")
    monkeypatch.setenv("APP_KEY", "")
    monkeypatch.setenv("SUPABASE_URL", "https://abc.supabase.co")
    monkeypatch.setenv("SUPABASE_SERVICE_KEY", "SERVICE")
    fake = FakeSupabaseHttp()
    real = httpx.Client
    monkeypatch.setattr(main.httpx, "Client", lambda **kw: real(transport=httpx.MockTransport(fake.handler),
                                                                 **{k: v for k, v in kw.items() if k != "transport"}))
    monkeypatch.setattr("app.evaluation.time.sleep", lambda s: None)
    return fake


def post_avaliacao(client, tmp_path, headers=None):
    wav = tmp_path / "a.wav"
    make_wav(wav)
    with wav.open("rb") as f:
        return client.post("/avaliacao", files={"audio": ("a.wav", f, "audio/wav")},
                           data={"transcript": "ALUNO: oi", "duration_seconds": "30"}, headers=headers or {})


ANA = {"Authorization": "Bearer tok-ana"}


def test_praticas_exige_sessao_valida(env):
    client = TestClient(main.app)
    assert client.get("/praticas").status_code == 401
    assert client.get("/praticas", headers={"Authorization": "Bearer falso"}).status_code == 401
    assert client.get("/praticas", headers=ANA).json() == {"items": []}


def test_avaliacao_de_usuario_fica_no_historico(env, tmp_path):
    client = TestClient(main.app)
    r = post_avaliacao(client, tmp_path, ANA)
    assert r.status_code == 200, r.text
    items = client.get("/praticas", headers=ANA).json()["items"]
    assert len(items) == 1 and items[0]["report"]["nota_final"] == 4.0 and items[0]["created_at"] == 1000


def test_avaliacao_de_visitante_nao_e_guardada(env, tmp_path):
    client = TestClient(main.app)
    assert post_avaliacao(client, tmp_path).status_code == 200
    assert env.rows == []


def test_token_invalido_e_tratado_como_visitante(env, tmp_path):
    client = TestClient(main.app)
    assert post_avaliacao(client, tmp_path, {"Authorization": "Bearer falso"}).status_code == 200
    assert env.rows == []


def test_app_key_tambem_protege_historico(env, monkeypatch):
    monkeypatch.setenv("APP_KEY", "xyz")
    client = TestClient(main.app)
    assert client.get("/praticas", headers=ANA).status_code == 401
    assert client.get("/praticas", headers={**ANA, "X-App-Key": "xyz"}).status_code == 200
