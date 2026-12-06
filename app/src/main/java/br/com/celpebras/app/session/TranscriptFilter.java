package br.com.celpebras.app.session;
public final class TranscriptFilter {
    private TranscriptFilter() {}

    public static boolean isLatinText(String fragment) {
        if (fragment == null) return false;
        for (int i = 0; i < fragment.length(); ) {
            int cp = fragment.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (script != Character.UnicodeScript.LATIN
                    && script != Character.UnicodeScript.COMMON
                    && script != Character.UnicodeScript.INHERITED) {
                return false;
            }
        }
        return true;
        
    }
}