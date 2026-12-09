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
        if (socket != null && socket.isReady()) {
            socket.sendText(
                    "A apresentação pessoal terminou. Avise o candidato "
                            + "que esta etapa foi concluída e inicie a conversa "
                            + "sobre os elementos provocadores."
            );
        }
    }

    //verificar se a apresentação pessoal acabou
    private void checkConversationStage(){
        if (paused) return; // pausado: o tempo das etapas não anda
        if(phase != Phase.LIVE && phase != Phase.RECONNECTING){
            return;
        }
        //Verificar o termino da apresentação pessoal.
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
            modelFile = File.createTempFile("celpe_modelo_", ".pcm", context.getCacheDir());
            modelTrack = new ModelTrack(modelFile, SystemClock::elapsedRealtime, SystemClock.elapsedRealtime());
            mic = new MicCapture(new MicCapture.Listener() {
                @Override
                public void onChunk(byte[] pcm, int length) {
                    LiveSocket s = socket;
                    if (s != null) s.sendAudio(pcm, length);
                }

                @Override
                public void onError(String message) {
                    control.execute(() -> handleLiveFailure(sid, message));
                }
            });
            mic.setMuted(muted || paused);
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
                File conversation = signedIn ? prepareConversationAudio() : null;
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
            } catch (IOException | RuntimeException e) {
                if (sid != sessionId) return;
                String reason = e instanceof BackendClient.BackendException || e.getMessage() != null
                        ? e.getMessage() : "Resposta inválida do servidor.";
                setPhase(Phase.EVAL_FAILED, reason);
            }
        });
    }
    
    private File prepareConversationAudio() {
        if (conversationFile != null && conversationFile.exists()) return conversationFile;
        if (wavFile == null || !wavFile.exists() || modelFile == null || !modelFile.exists()) return null;
        try {
            File out = File.createTempFile("celpe_conversa_", ".m4a", context.getCacheDir());
            conversationFile = out;
            ConversationMixer.mixToAac(wavFile, modelFile, out);
            return out;
        } catch (IOException | RuntimeException e) {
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