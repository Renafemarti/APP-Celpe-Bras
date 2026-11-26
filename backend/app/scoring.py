from __future__ import annotations

import json
from typing import Any

CRITERIOS = [
    "Compreensão oral",
    "Competência interacional",
    "Fluência",
    "Adequação lexical",
    "Adequação gramatical",
    "Pronúncia",
]

AVISO = (
    "Estimativa educacional simulada; não substitui a avaliação dos avaliadores certificados "
    "do Inep e não garante o resultado oficial."
)


def parse_model_json(text: str) -> dict[str, Any]:
    value = text.strip()
    if value.startswith("```"):
        value = value.split("\n", 1)[-1]
        if value.rstrip().endswith("```"):
            value = value.rstrip()[:-3]
    start = value.find("{")
    end = value.rfind("}")
    if start < 0 or end <= start:
        raise ValueError("O modelo não retornou um objeto JSON válido.")
    parsed = json.loads(value[start : end + 1])
    if not isinstance(parsed, dict):
        raise ValueError("O JSON retornado pelo modelo não é um objeto.")
    return parsed


def safe_score(value: Any) -> float | None:
    if value is None or isinstance(value, bool):
        return None
    if isinstance(value, str):
        value = value.strip().replace(",", ".")
    try:
        number = float(value)
    except (TypeError, ValueError):
        return None
    if number != number or number < 0 or number > 5:
        return None
    return round(number, 2)


def normalize_list(value: Any) -> list[str]:
    if not isinstance(value, list):
        return []
    return [str(item).strip() for item in value if str(item).strip()]


def nivel_para_nota(nota_final: float | None) -> str:
    if nota_final is None:
        return "Não foi possível determinar"
    if nota_final < 2.0:
        return "Não certificado nesta parte (abaixo de 2,00)"
    if nota_final < 2.75:
        return "Intermediário"
    if nota_final < 3.50:
        return "Intermediário Superior"
    if nota_final < 4.50:
        return "Avançado"
    return "Avançado Superior"


def normalize_evaluation(raw: dict[str, Any], transcript: str, duration_seconds: int) -> dict[str, Any]:
    raw_items = raw.get("itens") if isinstance(raw.get("itens"), list) else []
    indexed: dict[str, dict[str, Any]] = {}
    for item in raw_items:
        if isinstance(item, dict):
            name = str(item.get("nome", "")).strip().casefold()
            if name:
                indexed[name] = item

    items: list[dict[str, Any]] = []
    scores: list[float] = []
    for criterion in CRITERIOS:
        source = indexed.get(criterion.casefold(), {})
        score = safe_score(source.get("nota"))
        if score is not None:
            scores.append(score)
        items.append({
            "nome": criterion,
            "nota": score,
            "evidencias": normalize_list(source.get("evidencias"))[:3],
            "justificativa": str(source.get("justificativa") or "Não foi fornecida justificativa suficiente.").strip(),
        })

    holistica = safe_score(raw.get("nota_holistica"))
    analitica = round(sum(scores) / len(scores), 2) if scores else None
    final = round((holistica + analitica) / 2, 2) if holistica is not None and analitica is not None else None

    feedback_raw = raw.get("feedback") if isinstance(raw.get("feedback"), dict) else {}
    limitacoes = normalize_list(raw.get("limitacoes"))
    limitacoes.append(
        "Não foi fornecido Elemento Provocador oficial (imagem, texto ou vídeo), questionário do candidato "
        "ou roteiro oficial. O interlocutor apresentou um tema verbal simulado; por isso, a análise do "
        "cumprimento dos propósitos é aproximada."
    )
    limitacoes.append("Não houve registro de vídeo; a linguagem não verbal não foi considerada.")
    if not transcript.strip():
        limitacoes.append(
            "A transcrição automática da conversa não foi recebida. A avaliação textual e as evidências "
            "literais ficam limitadas ao áudio disponível."
        )

    return {
        "contexto": {
            "tema": str(raw.get("tema") or "Tema de conversação oral"),
            "material_disponivel": "Áudio do microfone do estudante e transcrição dos turnos recebidos durante a conversa; sem vídeo e sem EP oficial.",
            "duracao_segundos": duration_seconds,
        },
        "itens": items,
        "nota_analitica": analitica,
        "regra_nota_analitica": (
            f"Média simples dos {len(scores)} itens que puderam receber nota, adotada como convenção deste "
            "protótipo; a forma oficial de agregação deve ser conferida no edital/manual vigente."
        ),
        "nota_holistica": holistica,
        "justificativa_holistica": str(raw.get("justificativa_holistica") or "Não foi fornecida justificativa holística."),
        "nota_final": final,
        "calculo_nota_final": "(nota holística + nota analítica) / 2, com peso de 50% para cada grade, conforme o protocolo de referência fornecido.",
        "nivel": nivel_para_nota(final),
        "feedback": {
            "pontos_fortes": normalize_list(feedback_raw.get("pontos_fortes")),
            "pontos_a_melhorar": normalize_list(feedback_raw.get("pontos_a_melhorar")),
            "sugestoes_estudo": normalize_list(feedback_raw.get("sugestoes_estudo")),
        },
        "limitacoes": limitacoes,
        "confianca": str(raw.get("confianca") or "Confiança não informada pelo avaliador."),
        "aviso": AVISO,
    }
