package br.com.celpebras.app.live;

public final class LiveEvent {
    public enum Type {
        SETUP_COMPLETE,
        INPUT_TEXT,
        OUTPUT_TEXT,
        AUDIO,
        INTERRUPTED,
        TURN_COMPLETE,
        RESUMPTION_HANDLE,
        GO_AWAY,
        ERROR
    }

    public final Type type;
    public final String text;
    public final byte[] audio;

    private LiveEvent(Type type, String text, byte[] audio) {
        this.type = type;
        this.text = text;
        this.audio = audio;
    }

    public static LiveEvent of(Type type) {
        return new LiveEvent(type, null, null);
    }

    public static LiveEvent text(Type type, String text) {
        return new LiveEvent(type, text, null);
    }

    public static LiveEvent audio(byte[] pcm) {
        return new LiveEvent(Type.AUDIO, null, pcm);
    }
}
