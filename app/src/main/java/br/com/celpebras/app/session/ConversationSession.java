package br.com.celpebras.app.session;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import br.com.celpebras.app.R;
import br.com.celpebras.app.audio.AudioRouter;
import br.com.celpebras.app.audio.ConversationMixer;
import br.com.celpebras.app.audio.MicCapture;
import br.com.celpebras.app.audio.ModelTrack;
import br.com.celpebras.app.audio.SpeakerPlayer;
import br.com.celpebras.app.audio.WavFile;
import br.com.celpebras.app.config.AppConfig;
import br.com.celpebras.app.data.AuthStore;
import br.com.celpebras.app.data.BackendClient;
import br.com.celpebras.app.data.model.EvaluationReport;
import br.com.celpebras.app.data.model.SessionConfig;
import br.com.celpebras.app.live.LiveEvent;
import br.com.celpebras.app.live.LiveSocket;
import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.List;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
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
    public enum ConversationStage{
        INTRODUCTION,
        PROVOCATIVE_ELEMENTS
    }

    private volatile ConversationStage conversationStage =  //Etapa atual da conversa, iniciada pela apresentação pessoal.
            ConversationStage.INTRODUCTION;
    public interface Callback {
        void onPhase(Phase phase, String message);

        void onTranscript(String agentText, String userText);

        void onReport(String reportJson);
    }

    private static final long LAST_TRANSCRIPT_WAIT_MS = 1200;
    private static final long INTRODUCTION_DURATION_MS = 5 * 60 * 1000; // apresentação pessoal
    private static final long PROVOCATIVE_DURATION_MS = 15 * 60 * 1000; // avaliação
    // tempo elementos provocadores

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
    // etapa de avaliação: perguntas entregues pelo aplicativo, uma de cada vez
    private volatile int questionIndex;        // 0 = ainda na etapa 1; 1..N = pergunta atual
    private volatile long questionStartedAt;
    private volatile boolean closing;          // última pergunta respondida: despedida e encerramento
    private volatile boolean goodbyeStarted;
    private static final long QUESTION_MAX_MS = 5 * 60 * 1000;     // tempo máximo por assunto
    private static final long MIN_SPEECH_MS = 60 * 1000;           // o aluno deve falar ao menos 1 min por assunto
    private static final float SPEECH_LEVEL = 0.06f;               // volume mínimo para contar como fala
    private static final long MIX_TIMEOUT_SECONDS = 90;            // limite para montar o áudio do histórico
    private final AtomicLong themeSpeechMs = new AtomicLong();     // tempo de fala do aluno no assunto atual
    private static final long GOODBYE_FALLBACK_MS = 25 * 1000;
    private static final String TOOL_NEXT_QUESTION = "proxima_pergunta";
    private volatile boolean muted;
    private volatile boolean paused;
    private volatile long pausedAt; // horário em que a pausa começou

    private TranscriptBuffer transcript = new TranscriptBuffer();
    private SessionConfig config;
    private AudioRouter router;
    private SpeakerPlayer player;
    private MicCapture mic;
    private LiveSocket socket;
    private File pcmFile;
    private File wavFile;
    // voz do examinador alinhada no tempo e a conversa completa (aluno + examinador) para guardar
    private volatile ModelTrack modelTrack;
    private File modelFile;
    private File conversationFile;
    private int recordedSeconds;
    private String pendingNotice;
    //executor responsável por verificar o tempo da etapa atual
    private final ScheduledExecutorService stageScheduler =
            Executors.newSingleThreadScheduledExecutor(named("celpe-stage"));
    private ScheduledFuture<?>stageCheckTask;

    //Verificar se o tempo destinado à apresentação pessoal terminou.
    private boolean introductionTimeFinished(){
        return conversationStage == ConversationStage.INTRODUCTION
                && (SystemClock.elapsedRealtime() - stageStartedAt)//CALCULA QUANTO TEMPO PASSOU DESDE O INÍCIO DA ETAPA ATUAL
                >= INTRODUCTION_DURATION_MS;



       /* void handleEvent(LiveEvent event){
            // verificar se chegou o momento de iniciar a próxima etapa00
            if (introductionTimeFinished()) {
                startProvocativeElements();
            }
        }*/
    }
    private List<String> questions() {
        SessionConfig c = config;
        return c != null && c.questions != null ? c.questions : Collections.<String>emptyList();
    }

    /** O estudante passou do tempo da pergunta: o aplicativo manda o modelo seguir (ou encerrar). */
    private void advanceByTimer() {
        List<String> qs = questions();
        LiveSocket s = socket;
        if (s == null || !s.isReady()) return;
        if (questionIndex < qs.size()) {
            questionIndex++;
            questionStartedAt = SystemClock.elapsedRealtime();
            themeSpeechMs.set(0);
            s.sendText("[Tempo do assunto esgotado] Agradeça brevemente a resposta e apresente agora, mudando "
                    + "totalmente de tema, o ASSUNTO " + questionIndex + " de " + qs.size() + " (leia o texto e faça "
                    + "as 3 perguntas, uma de cada vez): " + qs.get(questionIndex - 1));
        } else {
            startClosing();
            s.sendText("[Tempo esgotado] Agradeça, diga que a avaliação terminou e despeça-se em até duas frases, "
                    + "sem fazer novas perguntas.");
        }
    }

    /** Modelo pediu a próxima pergunta (estudante terminou de responder). */
    private void handleToolCall(String id, String name) {
        LiveSocket s = socket;
        if (s == null) return;
        JsonObject response = new JsonObject();
        List<String> qs = questions();
        long now = SystemClock.elapsedRealtime();
        if (!TOOL_NEXT_QUESTION.equals(name)) {
            response.addProperty("erro", "Função desconhecida.");
        } else if (conversationStage != ConversationStage.PROVOCATIVE_ELEMENTS || questionIndex == 0 || qs.isEmpty()) {
            response.addProperty("resultado", "A etapa de avaliação ainda não começou. Continue a conversa inicial "
                    + "e não chame esta função agora.");
        } else if (closing) {
            response.addProperty("fim", true);
            response.addProperty("instrucao", "A avaliação já terminou. Apenas se despeça.");
        } else if (themeSpeechMs.get() < MIN_SPEECH_MS && now - questionStartedAt < QUESTION_MAX_MS) {
            long spoken = themeSpeechMs.get() / 1000;
            response.addProperty("avancar", false);
            response.addProperty("resultado", "O estudante falou cerca de " + spoken + " segundos neste assunto e o "
                    + "mínimo é 60. NÃO avance. Continue no MESMO assunto: reformule a pergunta com outras palavras, "
                    + "peça um exemplo, um motivo ou uma comparação, ou peça que ele explique melhor. Não repita a "
                    + "mesma frase.");
        } else if (questionIndex < qs.size()) {
            questionIndex++;
            questionStartedAt = now;
            themeSpeechMs.set(0);
            response.addProperty("numero", questionIndex);
            response.addProperty("total", qs.size());
            response.addProperty("proximo_assunto", qs.get(questionIndex - 1));
            response.addProperty("instrucao", "Apresente este assunto agora: leia o texto e faça as 3 perguntas, uma "
                    + "de cada vez. Mude completamente de tema e não volte ao anterior.");
        } else {
            startClosing();
            response.addProperty("fim", true);
            response.addProperty("instrucao", "Todas as perguntas foram respondidas. Agradeça, diga que a avaliação "
                    + "terminou e despeça-se em até duas frases. Não faça novas perguntas.");
        }
        s.sendToolResponse(id, name, response);
    }

    /** Última pergunta respondida: deixa o agente se despedir e então encerra e avalia sozinho. */
    private void startClosing() {
        closing = true;
        goodbyeStarted = false;
        stageScheduler.schedule(() -> control.execute(this::finishAfterGoodbye),
                GOODBYE_FALLBACK_MS, TimeUnit.MILLISECONDS);
    }

    private void finishAfterGoodbye() {
        if (!closing || (phase != Phase.LIVE && phase != Phase.RECONNECTING)) return;
        closing = false;
        // espera a despedida terminar de tocar (no máximo 8 s) antes de encerrar
        SpeakerPlayer p = player;
        for (int i = 0; i < 40 && p != null && p.isSpeaking(); i++) sleep(200);
        doFinish(null);
    }

    //verificação da segunda etapa
    private boolean provocativeTimeFinished(){
        return conversationStage == ConversationStage.PROVOCATIVE_ELEMENTS
                && (SystemClock.elapsedRealtime() - stageStartedAt)
                >= PROVOCATIVE_DURATION_MS;
    }

    private void startProvocativeElements() {
        // evitar executar a transição mais de uma vez.

        if(conversationStage != ConversationStage.INTRODUCTION){
            return;
        }
        conversationStage = ConversationStage.PROVOCATIVE_ELEMENTS;

        stageStartedAt = SystemClock.elapsedRealtime();

        //solicita ao examinador que encerre a apresentação e inicie
        //a conversa sobre os elementos provocadores.

        // Envia a instrução somente se a conexão estiver ativa.
        List<String> qs = questions();
        if (socket != null && socket.isReady()) {
            if (qs.isEmpty()) {
                socket.sendText(
                        "A apresentação pessoal terminou. Avise o candidato "
                                + "que esta etapa foi concluída e inicie a conversa "
                                + "sobre os elementos provocadores."
                );
            } else {
                questionIndex = 1;
                questionStartedAt = SystemClock.elapsedRealtime();
                themeSpeechMs.set(0);
                socket.sendText("[ETAPA 2] A etapa 1 terminou. Avise o estudante, em uma frase, que a primeira etapa "
                        + "acabou e que agora começa a avaliação, com " + qs.size() + " assuntos. Apresente agora o "
                        + "ASSUNTO 1 de " + qs.size() + " (leia o texto e faça as 3 perguntas, uma de cada vez): "
                        + qs.get(0));
            }
        }
    }

    //verificar se a apresentação pessoal acabou
    private void checkConversationStage(){
        if (paused) return; // pausado: o tempo das etapas não anda
        if(phase != Phase.LIVE && phase != Phase.RECONNECTING){
            return;
        }
        //Verificar o termino da apresentação pessoal.
        if (questionIndex > 0 && !closing && !questions().isEmpty()
                && SystemClock.elapsedRealtime() - questionStartedAt >= QUESTION_MAX_MS) {
            advanceByTimer();
            return;
        }
        if(introductionTimeFinished()){
            startProvocativeElements();
            return;
        }
        //verificar o termino dos elementos provocadores
        if(provocativeTimeFinished()){
            doFinish(null);
        }
    }

    //iniciar a verificação periodica do tempo da apresentação pessoal.
    private void startStageChecker(){

        if(stageCheckTask !=null && !stageCheckTask.isDone()){
            return;
        }
        stageCheckTask = stageScheduler.scheduleWithFixedDelay(
                () -> control.execute(this:: checkConversationStage),
                1,
                1,
                TimeUnit.SECONDS
        );
    }

    private synchronized int nextSessionId(){
        return ++sessionId;
    }



    //cancela a verificação periodicar do tempo de conversa.
    private void stopStageChecker(){
        if(stageCheckTask != null){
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

    public boolean isMuted() {
        return muted;
    }

    public boolean isPaused() {
        return paused;
    }

    /** Muta/desmuta o microfone: enquanto mutado, nada é gravado nem enviado ao agente. */
    public void setMuted(boolean value) {
        muted = value;
        MicCapture m = mic;
        if (m != null) m.setMuted(value || paused);
    }

    /** Pausa a conversa: microfone parado, fala do agente descartada e relógios congelados. */
    public void pause() {
        if (phase != Phase.LIVE || paused) return;
        pausedAt = SystemClock.elapsedRealtime();
        paused = true;
        MicCapture m = mic;
        if (m != null) m.setMuted(true);
        SpeakerPlayer p = player;
        if (p != null) p.flush();
    }

    public void resume() {
        if (!paused) return;
        long delta = SystemClock.elapsedRealtime() - pausedAt;
        liveStartedAt += delta;   // o tempo parado não conta
        stageStartedAt += delta;
        questionStartedAt += delta;
        paused = false;
        MicCapture m = mic;
        if (m != null) m.setMuted(muted);
    }

    public long getElapsedSeconds() {
        if (paused && (phase == Phase.LIVE || phase == Phase.RECONNECTING)) {
            return (pausedAt - liveStartedAt) / 1000;
        }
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
        questionIndex = 0;
        themeSpeechMs.set(0);
        closing = false;
        goodbyeStarted = false;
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
        final boolean proxy = config.isProxy();
        socket = new LiveSocket(config.wsUrl,
                proxy ? null : () -> backend.fetchSession().wsUrl, // reconexão (a cada ~10 min): token novo
                config.setup, proxy ? AppConfig.appKey() : null,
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

    /** Sessão nova depois de uma queda: conta ao modelo em que ponto a conversa estava. */
    private void sendResumeContext() {
        LiveSocket s = socket;
        if (s == null || !s.isReady()) return;
        List<String> qs = questions();
        StringBuilder sb = new StringBuilder("[RETOMADA] A conexão caiu e voltou. Não se apresente de novo nem "
                + "cumprimente; continue de onde parou. ");
        if (questionIndex > 0 && !qs.isEmpty() && questionIndex <= qs.size()) {
            sb.append("Estamos na ETAPA 2 (avaliação), ASSUNTO ").append(questionIndex).append(" de ").append(qs.size())
                    .append(". Este é o assunto, com o texto e as perguntas: ").append(qs.get(questionIndex - 1))
                    .append(" Não leia o texto de novo; retome a pergunta em andamento com uma frase curta. ");
        } else {
            sb.append("Estamos na ETAPA 1 (conversa inicial). Faça a próxima pergunta aberta sobre o que o estudante "
                    + "estava contando. ");
        }
        String lastUser = transcript.lastUserText();
        String lastAgent = transcript.lastAgentText();
        if (lastAgent != null && !lastAgent.isEmpty()) sb.append("Sua última fala foi: \"").append(lastAgent).append("\". ");
        if (lastUser != null && !lastUser.isEmpty()) sb.append("A última fala do estudante foi: \"").append(lastUser).append("\".");
        s.sendText(sb.toString());
    }

    private void handleSetupComplete(int sid, boolean resumed) {
        if (sid != sessionId) return;
        if (resumed) {
            setPhase(Phase.LIVE, null);
            return;
        }
        if (mic != null) {
            // a retomada falhou e o LiveSocket abriu uma sessão NOVA: o microfone e as gravações continuam,
            // só é preciso dar ao modelo o contexto para seguir de onde parou
            setPhase(Phase.LIVE, null);
            sendResumeContext();
            return;
        }
        try {
            pcmFile = File.createTempFile("celpe_", ".pcm", context.getCacheDir());
            modelFile = File.createTempFile("celpe_modelo_", ".pcm", context.getCacheDir());
            modelTrack = new ModelTrack(modelFile, SystemClock::elapsedRealtime, SystemClock.elapsedRealtime());
            mic = new MicCapture(new MicCapture.Listener() {
                @Override
                public void onChunk(byte[] pcm, int length) {
                    LiveSocket s = socket;
                    if (s != null) s.sendAudio(pcm, length);
                    MicCapture m = mic;
                    if (m != null && !paused && m.getLevel() >= SPEECH_LEVEL) {
                        themeSpeechMs.addAndGet(length / 32); // 16 kHz, 16 bits: 32 bytes por ms
                    }
                }

                @Override
                public void onError(String message) {
                    control.execute(() -> handleLiveFailure(sid, message));
                }
            });
            mic.setMuted(muted || paused);
            if (AppConfig.MIC_MUTE_WHILE_MODEL_SPEAKS) {
                mic.setEchoGuard(() -> {
                    SpeakerPlayer sp = player;
                    AudioRouter r = router;
                    return sp != null && sp.isSpeaking() && (r == null || !r.hasHeadset());
                });
            }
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
        socket.sendText(config.kickoffText);
    }

    private void handleEvent(LiveEvent event) {
        switch (event.type) {
            case AUDIO:
                if (paused) break; // pausado: a fala do agente é descartada
                if (closing) goodbyeStarted = true;
                SpeakerPlayer p = player;
                if (p != null) p.play(event.audio);
                ModelTrack track = modelTrack;
                if (track != null) track.add(event.audio);
                break;
            case INTERRUPTED:
                SpeakerPlayer pl = player;
                if (pl != null) pl.flush();
                ModelTrack interrupted = modelTrack;
                if (interrupted != null) interrupted.interrupt();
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
            case TOOL_CALL:
                final String callId = event.text;
                final String callName = event.name;
                control.execute(() -> handleToolCall(callId, callName));
                break;
            case TURN_COMPLETE:
                if (closing && goodbyeStarted) control.execute(this::finishAfterGoodbye);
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
        // a conexão caiu, mas já há conversa suficiente: avalia em vez de descartar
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
        final boolean signedIn = AuthStore.get(context).isSignedIn();
        evaluator.execute(() -> {
            try {
                // a conversa completa só é guardada para quem tem conta; falhar aqui não impede a avaliação
                File conversation = signedIn ? prepareConversationAudioWithTimeout() : null;
                String token;
                try {
                    token = AuthStore.get(context).freshAccessToken();
                } catch (BackendClient.SessionExpiredException expired) {
                    token = null; // sessão perdida: a avaliação é feita como visitante (não fica guardada)
                }
                String json = backend.evaluate(wav, conversation, text, seconds, token);
                EvaluationReport.fromJson(json);
                if (sid != sessionId) return;
                deleteFiles();
                setPhase(Phase.IDLE, null);
                callback.onReport(json);
            } catch (Throwable e) { // inclui erros inesperados: nunca deixa a tela presa em "avaliando"
                Log.e("ConversationSession", "Falha na avaliação", e);
                if (sid != sessionId) return;
                String reason = e.getMessage() != null ? e.getMessage() : "Resposta inválida do servidor.";
                setPhase(Phase.EVAL_FAILED, reason);
            }
        });
    }

    /** Monta o áudio do histórico em até 90 s; se demorar ou falhar, a avaliação segue sem ele. */
    private File prepareConversationAudioWithTimeout() {
        ExecutorService mixer = Executors.newSingleThreadExecutor(named("celpe-mix"));
        Future<File> job = mixer.submit(this::prepareConversationAudio);
        try {
            return job.get(MIX_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException | ExecutionException | InterruptedException e) {
            Log.w("ConversationSession", "Áudio do histórico não ficou pronto; avaliando sem ele.", e);
            job.cancel(true);
            conversationFile = null;
            return null;
        } finally {
            mixer.shutdownNow();
        }
    }

    /** Junta a voz do aluno e a do examinador em um .m4a pequeno; null se não foi possível. */
    private File prepareConversationAudio() {
        if (conversationFile != null && conversationFile.exists()) return conversationFile;
        if (wavFile == null || !wavFile.exists() || modelFile == null || !modelFile.exists()) return null;
        try {
            File out = File.createTempFile("celpe_conversa_", ".m4a", context.getCacheDir());
            conversationFile = out;
            ConversationMixer.mixToAac(wavFile, modelFile, out);
            return out;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Log.w("ConversationSession", "Não foi possível montar o áudio da conversa: " + e.getMessage());
            if (conversationFile != null && !conversationFile.delete()) conversationFile.deleteOnExit();
            conversationFile = null;
            return null;
        }
    }

    private void closeModelTrack() {
        ModelTrack track = modelTrack;
        modelTrack = null;
        if (track != null) track.close();
    }

    private void teardownLive() {
        muted = false;
        paused = false;
        stopStageChecker(); // verificar o tempo a cada segundo cancela a verificação para evitar tarefas desnecesaria
        if (socket != null) socket.close();
        if (mic != null) mic.stop();
        if (player != null) player.stop();
        if (router != null) router.stop();
        closeModelTrack();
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
        closeModelTrack();
        if (modelFile != null && modelFile.exists() && !modelFile.delete()) {
            Log.w("ConversationSession", "Não foi possível excluir a trilha do examinador.");
        }
        if (conversationFile != null && conversationFile.exists() && !conversationFile.delete()) {
            Log.w("ConversationSession", "Não foi possível excluir o áudio da conversa.");
        }
        pcmFile = null;
        wavFile = null;
        modelFile = null;
        conversationFile = null;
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