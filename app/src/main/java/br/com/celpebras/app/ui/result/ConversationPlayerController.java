package br.com.celpebras.app.ui.result;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import br.com.celpebras.app.R;
import br.com.celpebras.app.data.AuthStore;
import br.com.celpebras.app.data.BackendClient;
import br.com.celpebras.app.util.Formatters;
import com.google.android.material.button.MaterialButton;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;


final class ConversationPlayerController {
    private static final Pattern AUDIO_ID = Pattern.compile("^[0-9a-f]{32}$");
    private static final long TICK_MS = 250;

    private final Activity activity;
    private final String audioId;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final TextView tvHint;
    private final TextView tvTime;
    private final MaterialButton button;
    private final SeekBar seek;

    private MediaPlayer player;
    private boolean loading;
    private boolean completed;
    private boolean userSeeking;
    private boolean released;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (released || player == null) return;
            if (player.isPlaying() && !userSeeking) {
                seek.setProgress(player.getCurrentPosition());
                showTime(player.getCurrentPosition());
            }
            if (player.isPlaying()) main.postDelayed(this, TICK_MS);
        }
    };

    /** Mostra o cartão só se a prática tem áudio guardado. */
    static ConversationPlayerController attach(Activity activity, View card, String audioId) {
        if (audioId == null || !AUDIO_ID.matcher(audioId).matches()) return null;
        card.setVisibility(View.VISIBLE);
        return new ConversationPlayerController(activity, card, audioId);
    }

    private ConversationPlayerController(Activity activity, View card, String audioId) {
        this.activity = activity;
        this.audioId = audioId;
        tvHint = card.findViewById(R.id.tvConversationHint);
        tvTime = card.findViewById(R.id.tvConversationTime);
        button = card.findViewById(R.id.btnPlayConversation);
        seek = card.findViewById(R.id.seekConversation);

        tvHint.setText(R.string.hist_conversation_hint);
        button.setText(R.string.hist_play);
        seek.setEnabled(false);
        tvTime.setText("");
        button.setOnClickListener(v -> onButton());
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) showTime(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                userSeeking = false;
                if (player != null && !released) {
                    player.seekTo(bar.getProgress());
                    completed = false;
                }
            }
        });
    }

    private void onButton() {
        if (loading || released) return;
        if (player == null) {
            load();
        } else if (player.isPlaying()) {
            player.pause();
            button.setText(R.string.hist_resume);
        } else {
            if (completed) {
                player.seekTo(0);
                completed = false;
            }
            player.start();
            button.setText(R.string.hist_pause);
            main.post(ticker);
        }
    }

    private void load() {
        loading = true;
        button.setEnabled(false);
        button.setText(R.string.hist_loading_button);
        tvHint.setText(R.string.hist_conversation_loading);
        io.execute(() -> {
            File dir = new File(activity.getCacheDir(), "conversas");
            File file = new File(dir, audioId + ".m4a");
            try {
                if (!file.exists() || file.length() == 0) {
                    if (!dir.exists() && !dir.mkdirs()) throw new IOException("sem cache");
                    String token = AuthStore.get(activity).freshAccessToken();
                    if (token == null) throw new BackendClient.SessionExpiredException("Sessão expirada.");
                    new BackendClient().downloadConversation(token, audioId, file);
                }
                main.post(() -> prepare(file));
            } catch (IOException | RuntimeException e) {
                main.post(this::showError);
            }
        });
    }

    private void prepare(File file) {
        if (released) return;
        MediaPlayer mp = new MediaPlayer();
        try {
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnPreparedListener(m -> {
                if (released) return;
                player = m;
                loading = false;
                seek.setMax(m.getDuration());
                seek.setEnabled(true);
                tvHint.setText(R.string.hist_conversation_hint);
                button.setEnabled(true);
                button.setText(R.string.hist_pause);
                showTime(0);
                m.start();
                main.post(ticker);
            });
            mp.setOnCompletionListener(m -> {
                completed = true;
                seek.setProgress(seek.getMax());
                showTime(seek.getMax());
                button.setText(R.string.hist_replay);
            });
            mp.setOnErrorListener((m, what, extra) -> {
                if (!file.delete()) file.deleteOnExit(); //arquivo ruim baixa de novo na próxima vez
                showError();
                return true;
            });
            mp.prepareAsync();
        } catch (IOException | RuntimeException e) {
            mp.release();
            if (!file.delete()) file.deleteOnExit();
            showError();
        }
    }

    private void showError() {
        if (released) return;
        if (player != null) {
            player.release();
            player = null;
        }
        loading = false;
        completed = false;
        seek.setEnabled(false);
        seek.setProgress(0);
        tvTime.setText("");
        button.setEnabled(true);
        button.setText(R.string.hist_play);
        tvHint.setText(R.string.hist_conversation_error);
    }

    private void showTime(int positionMs) {
        int duration = player != null ? player.getDuration() : 0;
        tvTime.setText(activity.getString(R.string.hist_time_format,
                Formatters.clock(positionMs / 1000), Formatters.clock(duration / 1000)));
    }

    /** Chamado quando a tela sai da frente: o áudio não continua tocando escondido. */
    void pause() {
        if (released || player == null) return;
        if (player.isPlaying()) {
            player.pause();
            button.setText(R.string.hist_resume);
        }
    }

    void release() {
        released = true;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
