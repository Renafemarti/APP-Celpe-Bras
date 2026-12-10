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
        TOOL_CALL,
        ERROR
    }

    public final Type type;
    public final String text;
    public final byte[] audio;
    /** Só em TOOL_CALL: nome da função chamada pelo modelo ({@code text} traz o id da chamada). */
    public final String name;

    private LiveEvent(Type type, String text, byte[] audio) {
        this(type, text, audio, null);
    }

    private LiveEvent(Type type, String text, byte[] audio, String name) {
        this.type = type;
        this.text = text;
        this.audio = audio;
        this.name = name;
    }

    public static LiveEvent toolCall(String id, String name) {
        return new LiveEvent(Type.TOOL_CALL, id, null, name);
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
