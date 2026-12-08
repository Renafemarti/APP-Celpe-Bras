package br.com.celpebras.app.session;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import br.com.celpebras.app.R;
import br.com.celpebras.app.audio.AudioRouter;
import br.com.celpebras.app.audio.MicCapture;
import br.com.celpebras.app.audio.SpeakerPlayer;
import br.com.celpebras.app.audio.WavFile;
import br.com.celpebras.app.config.AppConfig;
import br.com.celpebras.app.data.BackendClient;
import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.data.model.SessionConfig;
import br.com.celpebras.app.live.LiveEvent;
import br.com.celpebras.app.live.LiveSocket;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class ConversationSession {

    public enum Phase {
        IDLE, PREPARING, CONNECTING, LIVE, RECONNECTING, FINISHING, EVALUATING, EVAL_FAILED, ERROR
    }

    // Etapas da conversa oral:
    // 1. Apresentação pessoal (aproximadamente 5 minutos).
    // 2. Conversa sobre os elementos provocadores.
    public enum ConversationStage {
        INTRODUCTION,
        ELEMENT_1,
        ELEMENT_2,
        ELEMENT_3
    }

    private volatile ConversationStage conversationStage =  //Etapa atual da conversa, iniciada pela apresentação pessoal.
            ConversationStage.INTRODUCTION;
    public interface Callback {
        void onPhase(Phase phase, String message);

        void onTranscript(String agentText, String userText);

        void onReport(String reportJson);
    }

    private static final long LAST_TRANSCRIPT_WAIT_MS = 1200;

    private static final long STAGE_DURATION_MS = 5 * 60 * 1000;

    private static final int TOTAL_STAGES = 4;

    private final Context context;
    private final Callback callback;
    private final BackendClient backend = new BackendClient();
    private final ExecutorService control = Executors.newSingleThreadExecutor(named("celpe-control"));
    private final ExecutorService evaluator = Executors.newSingleThreadExecutor(named("celpe-eval"));

    private volatile Phase phase = Phase.IDLE;
    private volatile int sessionId;
    private volatile long liveStartedAt;
    private volatile long stageStartedAt; //guarda o horário que etapa atual começou
    private volatile long frozenSeconds;

    private TranscriptBuffer transcript = new TranscriptBuffer();
    private SessionConfig config;
    private AudioRouter router;
    private SpeakerPlayer player;
    private MicCapture mic;
    private LiveSocket socket;
    private File pcmFile;
    private File wavFile;
    private int recordedSeconds;
    private String pendingNotice;
    //executor responsável por verificar o tempo da etapa atual
    private final ScheduledExecutorService stageScheduler =
            Executors.newSingleThreadScheduledExecutor(named("celpe-stage"));
    private ScheduledFuture<?>stageCheckTask;

    //Verificar se o tempo destinado à apresentação pessoal terminou.
    // Verifica se o tempo da etapa atual terminou.
    private boolean stageTimeFinished() {
        return stageStartedAt > 0
                && SystemClock.elapsedRealtime() - stageStartedAt
                >= STAGE_DURATION_MS;
    }

    // Avança para a próxima etapa da prova oral.
    private void advanceConversationStage() {

        if (phase != Phase.LIVE && phase != Phase.RECONNECTING) {
            return;
        }

        switch (conversationStage) {

            case INTRODUCTION:
                conversationStage = ConversationStage.ELEMENT_1;
                break;

            case ELEMENT_1:
                conversationStage = ConversationStage.ELEMENT_2;
                break;

            case ELEMENT_2:
                conversationStage = ConversationStage.ELEMENT_3;
                break;

            case ELEMENT_3:
                doFinish(null);
                return;
        }

        stageStartedAt = SystemClock.elapsedRealtime();

        String instruction = buildProvocativeElement(conversationStage);

        sendStageInstruction(instruction);
    }


    // Monta o conteúdo dos elementos provocadores.
    private String buildProvocativeElement(ConversationStage stage) {

        switch (stage) {

            case ELEMENT_1:
                return "O primeiro elemento provocador tem como tema: "
                        + "EDUCAÇÃO E TECNOLOGIA.\n\n"
                        + "Apresente oralmente o seguinte texto ao candidato:\n\n"
                        + "\"A tecnologia está transformando a educação. "
                        + "Atualmente, estudantes podem utilizar plataformas digitais, "
                        + "videoaulas e ferramentas de inteligência artificial para "
                        + "aprender e pesquisar. Apesar dessas vantagens, nem todos "
                        + "possuem acesso à internet ou aos equipamentos necessários. "
                        + "Isso levanta discussões sobre a qualidade do ensino e "
                        + "a desigualdade no acesso à educação.\"\n\n"
                        + "Depois de apresentar o texto, faça perguntas como:\n"
                        + "1. Você acredita que a tecnologia melhora a educação? Por quê?\n"
                        + "2. Quais são os principais problemas do ensino a distância?\n"
                        + "3. A inteligência artificial pode substituir os professores?\n\n"
                        + "Faça uma pergunta por vez. Aguarde a resposta do candidato, "
                        + "comente brevemente e aprofunde a discussão com novas perguntas. "
                        + "Estimule opiniões, exemplos e justificativas.";

            case ELEMENT_2:
                return "O segundo elemento provocador tem como tema: "
                        + "MEIO AMBIENTE E SUSTENTABILIDADE.\n\n"
                        + "Apresente oralmente o seguinte texto ao candidato:\n\n"
                        + "\"O crescimento das cidades e o aumento do consumo "
                        + "trazem diversos desafios ambientais. O descarte incorreto "
                        + "de resíduos, o desmatamento e a poluição afetam a qualidade "
                        + "de vida da população. Algumas cidades têm investido em "
                        + "reciclagem, transporte público e áreas verdes, mas essas "
                        + "medidas dependem também da participação dos cidadãos.\"\n\n"
                        + "Depois de apresentar o texto, faça perguntas como:\n"
                        + "1. Quais problemas ambientais você percebe na sua cidade?\n"
                        + "2. De quem é a responsabilidade de preservar o meio ambiente?\n"
                        + "3. Que atitudes poderiam tornar as cidades mais sustentáveis?\n\n"
                        + "Faça uma pergunta por vez. Aguarde a resposta do candidato, "
                        + "comente brevemente e aprofunde a discussão com novas perguntas. "
                        + "Peça exemplos e estimule a argumentação.";

            case ELEMENT_3:
                return "O terceiro elemento provocador tem como tema: "
                        + "SOCIEDADE, CULTURA E COMPORTAMENTO.\n\n"
                        + "Apresente oralmente o seguinte texto ao candidato:\n\n"
                        + "\"As redes sociais mudaram a maneira como as pessoas "
                        + "se comunicam e compartilham informações. Por um lado, "
                        + "elas aproximam pessoas e facilitam o acesso às notícias. "
                        + "Por outro, podem contribuir para a divulgação de notícias "
                        + "falsas, comparações sociais e conflitos. Por isso, "
                        + "é importante refletir sobre como utilizamos essas ferramentas "
                        + "no cotidiano.\"\n\n"
                        + "Depois de apresentar o texto, faça perguntas como:\n"
                        + "1. As redes sociais aproximam ou afastam as pessoas?\n"
                        + "2. Como podemos identificar notícias falsas na internet?\n"
                        + "3. Você acredita que as redes sociais influenciam "
                        + "o comportamento das pessoas?\n\n"
                        + "Faça uma pergunta por vez. Aguarde a resposta do candidato, "
                        + "comente brevemente e aprofunde a discussão com novas perguntas. "
                        + "Estimule diferentes perspectivas e peça justificativas.";

            default:
                return "";
        }
    }


    // Retorna o material apresentado ao candidato na etapa atual.
    public String getStageMaterialText() {

        switch (conversationStage) {

            case ELEMENT_1:
                return "A tecnologia está transformando a educação.\n\n"
                        + "Atualmente, estudantes podem utilizar plataformas "
                        + "digitais, videoaulas e ferramentas de inteligência "
                        + "artificial para aprender e pesquisar. Apesar dessas "
                        + "vantagens, nem todos possuem acesso à internet ou "
                        + "aos equipamentos necessários. Isso levanta discussões "
                        + "sobre a qualidade do ensino e a desigualdade no "
                        + "acesso à educação.";

            case ELEMENT_2:
                return "O crescimento das cidades e o aumento do consumo.\n\n"
                        + "O crescimento das cidades e o aumento do consumo "
                        + "trazem diversos desafios ambientais. O descarte "
                        + "incorreto de resíduos, o desmatamento e a poluição "
                        + "afetam a qualidade de vida da população. Algumas "
                        + "cidades têm investido em reciclagem, transporte "
                        + "público e áreas verdes, mas essas medidas dependem "
                        + "também da participação dos cidadãos.";

            case ELEMENT_3:
                return "As relações sociais na era digital.\n\n"
                        + "As redes sociais mudaram a maneira como as pessoas "
                        + "se comunicam e compartilham informações. Por um lado, "
                        + "elas aproximam pessoas e facilitam o acesso às notícias. "
                        + "Por outro, podem contribuir para a divulgação de notícias "
                        + "falsas, comparações sociais e conflitos. Por isso, "
                        + "é importante refletir sobre como utilizamos essas "
                        + "ferramentas no cotidiano.";

            default:
                return "";
        }
    }


    // Envia as instruções para o agente de IA.
    private void sendStageInstruction(String instruction) {

        if (socket != null && socket.isReady()) {
            socket.sendText(instruction);
        }
    }


    // Verifica periodicamente o tempo da etapa atual.
    private void checkConversationStage() {

        if (phase != Phase.LIVE && phase != Phase.RECONNECTING) {
            return;
        }

        if (stageTimeFinished()) {
            advanceConversationStage();
        }
    }


    // Inicia a verificação periódica do tempo da conversa.
    private void startStageChecker() {

        if (stageCheckTask != null && !stageCheckTask.isDone()) {
            return;
        }

        stageCheckTask = stageScheduler.scheduleWithFixedDelay(
                () -> control.execute(this::checkConversationStage),
                1,
                1,
                TimeUnit.SECONDS
        );
    }


    private synchronized int nextSessionId() {
        return ++sessionId;
    }
    private volatile boolean paused = false;

     //métodos de pausa
    public void pause() {
    control.execute(() ->{
        paused = true;
    });
    }
    public void resumeConversation(){
        control.execute(() ->{
            paused = false;

        });
    }

    public void repeatLast(){
        control.execute(() ->{
            LiveSocket s = socket;
            if(s != null && s.isReady()){
                s.sendText("Poderia repetir a última pergunta ou instrução, por favor?");
            }
        });
    }


    // Cancela a verificação periódica do tempo da conversa.
    private void stopStageChecker() {

        if (stageCheckTask != null) {
            stageCheckTask.cancel(false);
            stageCheckTask = null;
        }
    }


    public ConversationSession(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
    }

    public Phase getPhase() {
        return phase;
    }

    // Retorna a etapa atual da conversa.
    public ConversationStage getCurrentStage() {
        return conversationStage;
    }

    // Retorna o nome da etapa atual.
    public String getStageLabel() {
        switch (conversationStage) {
            case INTRODUCTION:
                return "Apresentação pessoal";

            case ELEMENT_1:
                return "Elemento provocador 1";

            case ELEMENT_2:
                return "Elemento provocador 2";

            case ELEMENT_3:
                return "Elemento provocador 3";

            default:
                return "Aguardando início";
        }
    }

    // Retorna o tema da etapa atual.
    public String getStageTopic() {
        switch (conversationStage) {
            case INTRODUCTION:
                return "Apresentação pessoal";

            case ELEMENT_1:
                return "Educação e tecnologia";

            case ELEMENT_2:
                return "Meio ambiente e sustentabilidade";

            case ELEMENT_3:
                return "Sociedade, cultura e comportamento";

            default:
                return "";
        }
    }

    // Retorna quantos segundos já passaram na etapa.
    public long getStageElapsedSeconds() {
        if (stageStartedAt <= 0
                || (phase != Phase.LIVE && phase != Phase.RECONNECTING)) {
            return 0;
        }

        return (SystemClock.elapsedRealtime() - stageStartedAt) / 1000;
    }

    // Retorna quantos segundos faltam para terminar a etapa.
    public long getStageRemainingSeconds() {
        return Math.max(0, (STAGE_DURATION_MS / 1000) - getStageElapsedSeconds());
    }

    // Retorna quantos segundos faltam para terminar a prova.
    public long getTotalRemainingSeconds() {
        long totalSeconds = getGoalMinutes() * 60L;

        return Math.max(0, totalSeconds - getElapsedSeconds());
    }

    public void start() {
        control.execute(this::doStart);
    }

    public void finish() {
        control.execute(() -> doFinish(null));
    }

    public void finishWithoutEvaluation() {
        control.execute(() -> {
            if (phase != Phase.LIVE && phase != Phase.RECONNECTING) return;
            nextSessionId();
            teardownLive();
            deleteFiles();
            frozenSeconds = 0;
            setPhase(Phase.IDLE, context.getString(R.string.status_ended_without_eval));
        });
    }

    public void abort() {
        nextSessionId();
        control.execute(() -> {
            teardownLive();
            deleteFiles();
            setPhase(Phase.IDLE, null);
        });
    }

    public void retryEvaluation() {
        control.execute(() -> {
            if (phase == Phase.EVAL_FAILED && wavFile != null && wavFile.exists()) startEvaluation(sessionId);
        });
    }

    public void release() {
        abort();
        control.shutdown();
        evaluator.shutdown();
    }

    public long getElapsedSeconds() {
        if (phase == Phase.LIVE || phase == Phase.RECONNECTING) {
            return (SystemClock.elapsedRealtime() - liveStartedAt) / 1000;
        }
        return frozenSeconds;
    }

    public float getInputLevel() {
        MicCapture m = mic;
        return m != null ? m.getLevel() : 0f;
    }

    public float getOutputLevel() {
        SpeakerPlayer p = player;
        return p != null ? p.getLevel() : 0f;
    }


    public boolean isAgentSpeaking() {
        SpeakerPlayer p = player;
        return p != null && p.isSpeaking();
    }

    public int getGoalMinutes() {
        return config != null ? config.goalMinutes : 20;
    }

    private void doStart() {
        if (phase != Phase.IDLE && phase != Phase.ERROR) return;

        final int sid = nextSessionId();
        deleteFiles();
        transcript = new TranscriptBuffer();
        // Toda nova sessão começa pela etapa de apresentação pessoal.
        conversationStage = ConversationStage.INTRODUCTION;
        frozenSeconds = 0;
        callback.onTranscript("", "");
        setPhase(Phase.PREPARING, null);

        try {
            config = backend.fetchSession();
        } catch (IOException e) {
            fail(sid, e.getMessage());
            return;
        }
        if (sid != sessionId) return;

        try {
            router = new AudioRouter(context);
            router.start();
            player = new SpeakerPlayer();
            player.start();
        } catch (RuntimeException e) {
            teardownLive();
            fail(sid, "Não foi possível preparar o áudio do aparelho: " + e.getMessage());
            return;
        }

        setPhase(Phase.CONNECTING, null);
        socket = new LiveSocket(config.wsUrl, config.setup, config.isProxy() ? AppConfig.appKey() : null,
                new LiveSocket.Listener() {
                    @Override
                    public void onSetupComplete(boolean resumed) {
                        control.execute(() -> handleSetupComplete(sid, resumed));
                    }

                    @Override
                    public void onEvent(LiveEvent event) {
                        if (sid == sessionId) handleEvent(event);
                    }

                    @Override
                    public void onReconnecting() {
                        control.execute(() -> {
                            if (sid == sessionId && phase == Phase.LIVE) setPhase(Phase.RECONNECTING, null);
                        });
                    }

                    @Override
                    public void onFailed(String message) {
                        control.execute(() -> handleLiveFailure(sid, message));
                    }
                });
        socket.connect();
    }

    private void handleSetupComplete(int sid, boolean resumed) {
        if (sid != sessionId) return;
        if (resumed) {
            setPhase(Phase.LIVE, null);
            return;
        }
        try {
            pcmFile = File.createTempFile("celpe_", ".pcm", context.getCacheDir());
            mic = new MicCapture(new MicCapture.Listener() {
                @Override
                public void onChunk(byte[] pcm, int length) {
                    if (!paused) {
                        LiveSocket s = socket;
                        if (s != null) s.sendAudio(pcm, length);
                    }
                }

                @Override
                public void onError(String message) {
                    control.execute(() -> handleLiveFailure(sid, message));
                }
            });
            mic.start(pcmFile);
        } catch (SecurityException e) {
            teardownLive();
            fail(sid, "Sem permissão para usar o microfone.");
            return;
        } catch (IOException e) {
            teardownLive();
            fail(sid, e.getMessage());
            return;
        }
        liveStartedAt = SystemClock.elapsedRealtime(); // o início da sessão
        stageStartedAt = SystemClock.elapsedRealtime(); // o início da etapa atual
        setPhase(Phase.LIVE, null);
        // iniciar a contagem para a transição automática das etapas
        startStageChecker();
        socket.sendText(
                config.kickoffText
                        + "\n\nA prova oral possui quatro etapas de cinco minutos. "
                        + "Neste momento, conduza somente a apresentação pessoal. "
                        + "Faça perguntas sobre o nome, a origem, os estudos, "
                        + "a rotina, os interesses e as experiências do candidato. "
                        + "Não apresente ainda os elementos provocadores."
        );
    }

    private void handleEvent(LiveEvent event) {
        switch (event.type) {
            case AUDIO:
                SpeakerPlayer p = player;
                if (p != null) p.play(event.audio);
                break;
            case INTERRUPTED:
                SpeakerPlayer pl = player;
                if (pl != null) pl.flush();
                break;
            case INPUT_TEXT:
                if (!TranscriptFilter.isLatinText(event.text)) break;
                transcript.addUserFragment(event.text);
                publishTranscript();
                break;
            case OUTPUT_TEXT:
                transcript.addAgentFragment(event.text);
                publishTranscript();
                break;
            case TURN_COMPLETE:
                transcript.turnComplete();
                break;
            default:
                break;
        }
    }

    private void publishTranscript() {
        callback.onTranscript(transcript.lastAgentText(), transcript.lastUserText());
    }

    private void handleLiveFailure(int sid, String message) {
        if (sid != sessionId) return;
        Phase current = phase;
        if ((current == Phase.LIVE || current == Phase.RECONNECTING) && recordedSecondsNow() >= AppConfig.MIN_EVALUATION_SECONDS) {
            doFinish(message + " Vamos avaliar o que foi gravado.");
        } else if (current != Phase.IDLE && current != Phase.ERROR) {
            teardownLive();
            fail(sid, message);
        }
    }

    private int recordedSecondsNow() {
        return pcmFile == null ? 0 : (int) WavFile.seconds(pcmFile.length(), AppConfig.INPUT_SAMPLE_RATE);
    }

    private void doFinish(String notice) {
        if (phase != Phase.LIVE && phase != Phase.RECONNECTING) return;
        final int sid = sessionId;
        pendingNotice = notice;
        setPhase(Phase.FINISHING, null);

        if (mic != null) mic.stop();
        recordedSeconds = recordedSecondsNow();
        frozenSeconds = recordedSeconds;
        LiveSocket s = socket;
        if (s != null && s.isReady()) {
            s.endAudioStream();
            sleep(LAST_TRANSCRIPT_WAIT_MS);
        }
        teardownLive();

        if (recordedSeconds < AppConfig.MIN_EVALUATION_SECONDS) {
            deleteFiles();
            setPhase(Phase.IDLE, context.getString(R.string.status_too_short, AppConfig.MIN_EVALUATION_SECONDS));
            return;
        }
        try {
            wavFile = File.createTempFile("celpe_", ".wav", context.getCacheDir());
            WavFile.fromPcm(pcmFile, wavFile, AppConfig.INPUT_SAMPLE_RATE);
            if (pcmFile.exists() && !pcmFile.delete()) {
                Log.w("ConversationSession", "Não foi possível excluir o arquivo PCM.");
            }
        } catch (IOException e) {
            fail(sid, "Não foi possível salvar a gravação: " + e.getMessage());
            return;
        }
        startEvaluation(sid);
    }

    private void startEvaluation(int sid) {
        setPhase(Phase.EVALUATING, pendingNotice);
        pendingNotice = null;
        final File wav = wavFile;
        final String text = transcript.fullText();
        final int seconds = recordedSeconds;
        evaluator.execute(() -> {
            try {
                String json = backend.evaluate(wav, text, seconds);
                EvaluationReport.fromJson(json);
                if (sid != sessionId) return;
                deleteFiles();
                setPhase(Phase.IDLE, null);
                callback.onReport(json);
            } catch (IOException | RuntimeException e) {
                if (sid != sessionId) return;
                String reason = e instanceof BackendClient.BackendException || e.getMessage() != null
                        ? e.getMessage() : "Resposta inválida do servidor.";
                setPhase(Phase.EVAL_FAILED, reason);
            }
        });
    }

    private void teardownLive() {
        stopStageChecker(); // verificar o tempo a cada segundo cancela a verificação para evitar tarefas desnecesaria
        if (socket != null) socket.close();
        if (mic != null) mic.stop();
        if (player != null) player.stop();
        if (router != null) router.stop();
        socket = null;
        mic = null;
        player = null;
        router = null;
    }

    private void deleteFiles() {
        if (pcmFile != null && pcmFile.exists() && !pcmFile.delete()) {
            Log.w("ConversationSession", "Não foi possível excluir o arquivo PCM.");
        }

        if (wavFile != null && wavFile.exists() && !wavFile.delete()) {
            Log.w("ConversationSession", "Não foi possível excluir o arquivo WAV.");
        }
        pcmFile = null;
        wavFile = null;
    }

    private void fail(int sid, String message) {
        if (sid != sessionId) return;
        deleteFiles();
        setPhase(Phase.ERROR, message);
    }

    private void setPhase(Phase newPhase, String message) {
        phase = newPhase;
        callback.onPhase(newPhase, message);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static java.util.concurrent.ThreadFactory named(String name) {
        return r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        };
    }
}
