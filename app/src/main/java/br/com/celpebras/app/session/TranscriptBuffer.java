package br.com.celpebras.app.session;

import java.util.ArrayList;
import java.util.List;

public final class TranscriptBuffer {
    public static final String USER = "ALUNO";
    public static final String AGENT = "INTERLOCUTOR";

    private static final class Line {
        final String speaker;
        final StringBuilder text = new StringBuilder();
        boolean closed;

        Line(String speaker) {
            this.speaker = speaker;
        }
    }

    private final List<Line> lines = new ArrayList<>();

    public synchronized void addUserFragment(String fragment) {
        add(USER, fragment);
    }

    public synchronized void addAgentFragment(String fragment) {
        add(AGENT, fragment);
    }

    public synchronized void turnComplete() {
        if (!lines.isEmpty()) lines.get(lines.size() - 1).closed = true;
    }

    private void add(String speaker, String fragment) {
        if (fragment == null || fragment.isEmpty()) return;
        Line last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
        if (last == null || last.closed || !last.speaker.equals(speaker)) {
            last = new Line(speaker);
            lines.add(last);
        }
        last.text.append(fragment);
    }

    public synchronized String lastUserText() {
        return lastOf(USER);
    }

    public synchronized String lastAgentText() {
        return lastOf(AGENT);
    }

    private String lastOf(String speaker) {
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (lines.get(i).speaker.equals(speaker)) return clean(lines.get(i).text);
        }
        return "";
    }

    public synchronized String fullText() {
        StringBuilder out = new StringBuilder();
        for (Line line : lines) {
            String text = clean(line.text);
            if (text.isEmpty()) continue;
            out.append(line.speaker).append(": ").append(text).append('\n');
        }
        return out.toString();
    }

    public synchronized boolean isEmpty() {
        return fullText().isEmpty();
    }

    private static String clean(CharSequence raw) {
        return raw.toString().replaceAll("\\s+", " ").trim();
    }
}
