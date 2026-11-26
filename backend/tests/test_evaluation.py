import wave

import pytest

from app import evaluation
from app.config import get_settings
from app.errors import ApiError
from tests.fake_gemini import FakeHttp


@pytest.fixture
def wav(tmp_path):
    path = tmp_path / "t.wav"
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
        w.writeframes(b"\x00\x00" * 16000)
    return path


def test_avaliacao_completa_apaga_arquivo_remoto(monkeypatch, wav):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setattr(evaluation.time, "sleep", lambda s: None)
    fake = FakeHttp()
    with fake.client() as client:
        report = evaluation.evaluate(get_settings(), client, wav, "ALUNO: oi\nINTERLOCUTOR: olá", 90)
    assert report["nota_final"] == 4.0
    assert report["nivel"] == "Avançado"
    assert report["contexto"]["duracao_segundos"] == 90
    assert fake.polls == 1
    assert fake.deleted
    generate = [r for r in fake.requests if r.url.path.endswith(":generateContent")][0]
    assert b"gemini-3.8-flash" in generate.url.path.encode()
    assert b"file_data" in generate.content and b"ALUNO: oi" in generate.content


def _generate_models(fake):
    return [r.url.path.rsplit("/", 1)[-1].split(":")[0] for r in fake.requests if r.url.path.endswith(":generateContent")]


def test_modelo_principal_sobrecarregado_usa_reserva(monkeypatch, wav):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setattr(evaluation.time, "sleep", lambda s: None)
    fake = FakeHttp()
    fake.overloaded_models = {"gemini-3.8-flash"}
    with fake.client() as client:
        report = evaluation.evaluate(get_settings(), client, wav, "ALUNO: oi", 90)
    assert report["nota_final"] == 4.0
    assert _generate_models(fake) == ["gemini-3.8-flash", "gemini-3.8-flash", "gemini-3.7-flash"]
    assert fake.deleted


def test_modelo_inexistente_passa_para_o_proximo_sem_repetir(monkeypatch, wav):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setattr(evaluation.time, "sleep", lambda s: None)
    fake = FakeHttp()
    fake.missing_models = {"gemini-3.8-flash"}
    with fake.client() as client:
        evaluation.evaluate(get_settings(), client, wav, "ALUNO: oi", 90)
    assert _generate_models(fake) == ["gemini-3.8-flash", "gemini-3.7-flash"]


def test_todos_os_modelos_sobrecarregados_da_erro_claro_e_apaga_arquivo(monkeypatch, wav):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setattr(evaluation.time, "sleep", lambda s: None)
    fake = FakeHttp()
    fake.overloaded_models = {"gemini-3.8-flash", "gemini-3.7-flash", "gemini-3.5-flash"}
    with fake.client() as client, pytest.raises(ApiError) as info:
        evaluation.evaluate(get_settings(), client, wav, "ALUNO: oi", 90)
    err = info.value.to_dict()["error"]
    assert info.value.status == 503
    assert err["code"] == "evaluation_overloaded" and err["upstream_status"] == 503
    assert "SEGREDO" not in str(err)
    assert len(_generate_models(fake)) == 6
    assert fake.deleted


def test_reservas_configuraveis_e_vazias(monkeypatch, wav):
    monkeypatch.setenv("GEMINI_API_KEY", "SEGREDO")
    monkeypatch.setenv("GEMINI_EVALUATION_FALLBACK_MODELS", "")
    monkeypatch.setattr(evaluation.time, "sleep", lambda s: None)
    fake = FakeHttp()
    fake.overloaded_models = {"gemini-3.8-flash"}
    with fake.client() as client, pytest.raises(ApiError):
        evaluation.evaluate(get_settings(), client, wav, "ALUNO: oi", 90)
    assert set(_generate_models(fake)) == {"gemini-3.8-flash"}
