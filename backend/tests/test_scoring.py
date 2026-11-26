import pytest

from app import scoring


def test_safe_score_aceita_virgula_e_rejeita_invalidos():
    assert scoring.safe_score("3,5") == 3.5
    assert scoring.safe_score(4) == 4.0
    assert scoring.safe_score(None) is None
    assert scoring.safe_score(True) is None
    assert scoring.safe_score(6) is None
    assert scoring.safe_score(-1) is None
    assert scoring.safe_score("abc") is None
    assert scoring.safe_score(float("nan")) is None


def test_parse_model_json_com_cerca_markdown():
    text = '```json\n{"nota_holistica": 3.5}\n```'
    assert scoring.parse_model_json(text) == {"nota_holistica": 3.5}


def test_parse_model_json_sem_objeto():
    with pytest.raises(ValueError):
        scoring.parse_model_json("sem json aqui")


@pytest.mark.parametrize("nota,nivel", [
    (None, "Não foi possível determinar"),
    (1.99, "Não certificado nesta parte (abaixo de 2,00)"),
    (2.0, "Intermediário"),
    (2.74, "Intermediário"),
    (2.75, "Intermediário Superior"),
    (3.49, "Intermediário Superior"),
    (3.5, "Avançado"),
    (4.49, "Avançado"),
    (4.5, "Avançado Superior"),
    (5.0, "Avançado Superior"),
])
def test_faixas_de_nivel(nota, nivel):
    assert scoring.nivel_para_nota(nota) == nivel


def _raw(notas, holistica):
    return {
        "tema": "Educação",
        "itens": [{"nome": n, "nota": v, "evidencias": ["a", "b", "c", "d"], "justificativa": "ok"}
                  for n, v in zip(scoring.CRITERIOS, notas)],
        "nota_holistica": holistica,
        "feedback": {"pontos_fortes": ["x"], "pontos_a_melhorar": [], "sugestoes_estudo": ["y"]},
    }


def test_notas_analitica_holistica_e_final():
    result = scoring.normalize_evaluation(_raw([4, 4, 3, 3, 3, 3], 4), "ALUNO: oi", 600)
    assert result["nota_analitica"] == 3.33
    assert result["nota_final"] == round((4 + 3.33) / 2, 2)
    assert result["nivel"] == "Avançado"
    assert all(len(i["evidencias"]) <= 3 for i in result["itens"])
    assert result["contexto"]["duracao_segundos"] == 600


def test_criterio_null_nao_entra_na_media():
    result = scoring.normalize_evaluation(_raw([4, 4, 4, 4, 4, None], 3), "ALUNO: oi", 10)
    assert result["nota_analitica"] == 4.0
    assert "5 itens" in result["regra_nota_analitica"]
    assert result["itens"][5]["nota"] is None


def test_sem_notas_nao_calcula_final():
    result = scoring.normalize_evaluation({}, "", 0)
    assert result["nota_final"] is None
    assert result["nivel"] == "Não foi possível determinar"
    assert any("transcrição automática" in lim for lim in result["limitacoes"])
