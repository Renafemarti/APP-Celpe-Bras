package br.com.celpebras.app.ui.conversation;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import br.com.celpebras.app.session.ConversationSession;
import br.com.celpebras.app.session.ConversationSession.Phase;
import br.com.celpebras.app.session.ConversationSession.ConversationStage;

public final class ConversationViewModel extends AndroidViewModel {

    public static final class UiState {
        public final Phase phase;
        public final String message;
        public final String agentText;
        public final String userText;

        UiState(Phase phase, String message, String agentText, String userText) {
            this.phase = phase;
            this.message = message;
            this.agentText = agentText;
            this.userText = userText;
        }
    }

    private final MutableLiveData<UiState> state =
            new MutableLiveData<>(new UiState(Phase.IDLE, null, "", ""));

    private final MutableLiveData<String> report = new MutableLiveData<>();

    private final ConversationSession session;

    private Phase phase = Phase.IDLE;
    private String message;
    private String agentText = "";
    private String userText = "";

    public ConversationViewModel(@NonNull Application application) {
        super(application);

        session = new ConversationSession(application, new ConversationSession.Callback() {

            @Override
            public void onPhase(Phase newPhase, String newMessage) {
                publish(newPhase, newMessage, null, null, true);
            }

            @Override
            public void onTranscript(String agent, String user) {
                publish(null, null, agent, user, false);
            }

            @Override
            public void onReport(String reportJson) {
                report.postValue(reportJson);
            }
        });
    }

    private synchronized void publish(
            Phase newPhase,
            String newMessage,
            String agent,
            String user,
            boolean phaseChanged
    ) {
        if (phaseChanged) {
            phase = newPhase;
            message = newMessage;
        }

        if (agent != null) agentText = agent;
        if (user != null) userText = user;

        state.postValue(new UiState(phase, message, agentText, userText));
    }

    public LiveData<UiState> getState() {
        return state;
    }

    public LiveData<String> getReport() {
        return report;
    }

    public void consumeReport() {
        report.setValue(null);
    }

    public Phase getPhase() {
        return session.getPhase();
    }

    public ConversationStage getCurrentStage() {
        return session.getCurrentStage();
    }

    public String getStageLabel() {
        return session.getStageLabel();
    }

    public String getStageTopic() {
        return session.getStageTopic();
    }

    public long getStageElapsedSeconds() {
        return session.getStageElapsedSeconds();
    }

    public long getStageRemainingSeconds() {
        return session.getStageRemainingSeconds();
    }

    public String getStageMaterialText() {
        return session.getStageMaterialText();
    }

    public long getTotalRemainingSeconds() {
        return session.getTotalRemainingSeconds();
    }

    public void start() {
        session.start();
    }

    public void finish() {
        session.finish();
    }

    public void finishWithoutEvaluation() {
        session.finishWithoutEvaluation();
    }

    public void abort() {
        session.abort();
    }

    public void retryEvaluation() {
        session.retryEvaluation();
    }

    public long getElapsedSeconds() {
        return session.getElapsedSeconds();
    }

    public int getGoalMinutes() {
        return session.getGoalMinutes();
    }

    public float getLevel() {
        return Math.max(session.getInputLevel(), session.getOutputLevel());
    }
    public boolean isAgentSpeaking() {
        return session.isAgentSpeaking();
    }
    public void pause() {
        session.pause();
    }

    public void resumeConversation() {
        session.resumeConversation();
    }

    public void repeatLast() {
        session.repeatLast();
    }

    @Override
    protected void onCleared() {
        session.release();
    }
}