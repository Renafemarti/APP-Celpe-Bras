import pytest

from app import supabase
from app.config import get_settings
from app.errors import ApiError

UID = "11111111-2222-3333-4444-555555555555"


class Resp:
    def __init__(self, status=200, body=None, text=""):
        self.status_code, self._body, self.text = status, body, text

    def json(self):
        return self._body


class FakeClient:
    def __init__(self, response=None, error=None):
        self.response, self.error, self.calls = response, error, []

    def _do(self, method, url, **kw):
        self.calls.append((method, url, kw))
        if self.error:
            raise self.error
        return self.response

    def get(self, url, **kw):
        return self._do("GET", url, **kw)

    def post(self, url, **kw):
        return self._do("POST", url, **kw)


@pytest.fixture
def settings(monkeypatch):
    monkeypatch.setenv("SUPABASE_URL", "https://abc.supabase.co/")
    monkeypatch.setenv("SUPABASE_SERVICE_KEY", "SERVICE")
    return get_settings()


def test_get_user_ok_envia_token_do_usuario(settings):
    client = FakeClient(Resp(200, {"id": UID, "email": "a@b.com"}))
    assert supabase.get_user(settings, client, "tok") == {"id": UID, "email": "a@b.com"}
    method, url, kw = client.calls[0]
    assert url == "https://abc.supabase.co/auth/v1/user"
    assert kw["headers"]["Authorization"] == "Bearer tok" and kw["headers"]["apikey"] == "SERVICE"


def test_get_user_token_invalido_vira_visitante(settings):
    assert supabase.get_user(settings, FakeClient(Resp(401, {})), "tok") is None
    assert supabase.get_user(settings, FakeClient(Resp(200, {"id": "nao-e-uuid"})), "tok") is None


def test_get_user_falha_de_rede_ou_servidor_da_erro_502(settings):
    for client in (FakeClient(error=TimeoutError()), FakeClient(Resp(500, {}))):
        with pytest.raises(ApiError) as e:
            supabase.get_user(settings, client, "tok")
        assert e.value.status == 502


def test_sem_configuracao_da_erro_claro(monkeypatch):
    monkeypatch.setenv("SUPABASE_URL", "")
    monkeypatch.setenv("SUPABASE_SERVICE_KEY", "")
    with pytest.raises(ApiError) as e:
        supabase.get_user(get_settings(), FakeClient(Resp(200, {})), "tok")
    assert e.value.code == "database_not_configured"


def test_save_evaluation_grava_na_conta_certa(settings):
    client = FakeClient(Resp(201))
    supabase.save_evaluation(settings, client, UID, {"nota_final": 4.5, "nivel": "x"})
    method, url, kw = client.calls[0]
    assert method == "POST" and url.endswith("/rest/v1/evaluations")
    assert kw["json"] == {"user_id": UID, "nota_final": 4.5, "report": {"nota_final": 4.5, "nivel": "x"}}
    assert kw["headers"]["Authorization"] == "Bearer SERVICE"


def test_save_evaluation_erro_do_banco_levanta(settings):
    with pytest.raises(RuntimeError):
        supabase.save_evaluation(settings, FakeClient(Resp(401, text="no")), UID, {})


def test_list_evaluations_filtra_por_usuario_e_converte(settings):
    rows = [{"id": 2, "created_ms": 20, "report": {"nota_final": 4}}, {"id": 1, "created_ms": 10, "report": {}}]
    client = FakeClient(Resp(200, rows))
    items = supabase.list_evaluations(settings, client, UID, limit=500)
    assert [i["created_at"] for i in items] == [20, 10]
    params = client.calls[0][2]["params"]
    assert params["user_id"] == f"eq.{UID}" and params["limit"] == str(supabase.MAX_LIST)


def test_list_evaluations_recusa_id_que_nao_e_uuid(settings):
    client = FakeClient(Resp(200, []))
    assert supabase.list_evaluations(settings, client, "1 or 1=1") == []
    assert client.calls == []


AUDIO = "a" * 32


class BinResp(Resp):
    def __init__(self, status=200, content=b"", text=""):
        super().__init__(status, None, text)
        self.content = content


def test_save_conversation_usa_pasta_do_usuario(settings):
    client = FakeClient(Resp(200))
    supabase.save_conversation(settings, client, UID, AUDIO, b"m4a")
    method, url, kw = client.calls[0]
    assert method == "POST"
    assert url == f"https://abc.supabase.co/storage/v1/object/conversas/{UID}/{AUDIO}.m4a"
    assert kw["content"] == b"m4a" and kw["headers"]["Content-Type"] == "audio/mp4"


def test_save_conversation_recusa_ids_invalidos_e_erro_do_storage(settings):
    with pytest.raises(ValueError):
        supabase.save_conversation(settings, FakeClient(Resp(200)), UID, "../../x", b"m4a")
    with pytest.raises(RuntimeError):
        supabase.save_conversation(settings, FakeClient(Resp(403, text="no")), UID, AUDIO, b"m4a")


def test_load_conversation_devolve_bytes_ou_none(settings):
    assert supabase.load_conversation(settings, FakeClient(BinResp(200, b"xyz")), UID, AUDIO) == b"xyz"
    assert supabase.load_conversation(settings, FakeClient(BinResp(400)), UID, AUDIO) is None
    assert supabase.load_conversation(settings, FakeClient(BinResp(404)), UID, AUDIO) is None
    assert supabase.load_conversation(settings, FakeClient(BinResp(200)), UID, "../x") is None


def test_load_conversation_falha_do_storage_da_502(settings):
    for client in (FakeClient(error=TimeoutError()), FakeClient(BinResp(500))):
        with pytest.raises(ApiError) as e:
            supabase.load_conversation(settings, client, UID, AUDIO)
        assert e.value.status == 502
