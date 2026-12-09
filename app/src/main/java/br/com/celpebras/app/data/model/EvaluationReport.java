package br.com.celpebras.app.data.model;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.util.ArrayList;
import java.util.List;

public final class EvaluationReport {
    public static final class Context {
        public String tema;
        @SerializedName("duracao_segundos") public int duracaoSegundos;
    }

    public static final class Item {
        public String nome;
        public Double nota;
        public List<String> evidencias = new ArrayList<>();
        public String justificativa;
    }

    public static final class Feedback {
        @SerializedName("pontos_fortes") public List<String> pontosFortes = new ArrayList<>();
        @SerializedName("pontos_a_melhorar") public List<String> pontosAMelhorar = new ArrayList<>();
        @SerializedName("sugestoes_estudo") public List<String> sugestoesEstudo = new ArrayList<>();
    }

    public Context contexto;
    public List<Item> itens = new ArrayList<>();
    @SerializedName("nota_analitica") public Double notaAnalitica;
    @SerializedName("nota_holistica") public Double notaHolistica;
    @SerializedName("justificativa_holistica") public String justificativaHolistica;
    @SerializedName("nota_final") public Double notaFinal;
    public String nivel;
    public Feedback feedback;
    public List<String> limitacoes = new ArrayList<>();
    public String confianca;
    public String aviso;
    @SerializedName("audio_id") public String audioId;

    public String toJson() {
        return new Gson().toJson(this);
    }

    public static EvaluationReport fromJson(String json) {
        EvaluationReport report = new Gson().fromJson(json, EvaluationReport.class);
        if (report == null) throw new IllegalArgumentException("Relatório vazio.");
        if (report.itens == null) report.itens = new ArrayList<>();
        if (report.limitacoes == null) report.limitacoes = new ArrayList<>();
        if (report.feedback == null) report.feedback = new Feedback();
        return report;
    }
}
