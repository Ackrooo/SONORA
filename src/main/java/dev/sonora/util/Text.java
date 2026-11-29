package dev.sonora.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

public final class Text {
    private Text() {}

    private static final Pattern PARENS = Pattern.compile("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]");
    private static final Pattern SUFFIX = Pattern.compile("\\s+-\\s+(remaster(ed)?|live|mono|stereo|single|radio|version|deluxe|\\d{4}).*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** "SMOOTH_FADE" -> "Smooth Fade". */
    public static String pretty(Enum<?> e) {
        StringBuilder b = new StringBuilder();
        for (String w : e.name().split("_")) {
            if (b.length() > 0) b.append(' ');
            b.append(w.charAt(0)).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        return b.toString();
    }

    public static String fmtTime(long ms) {
        long s = Math.max(0, ms) / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** Normalises titles/artists so "Song (feat. X) - Remastered 2011" matches "song". */
    public static String normalize(String s) {
        if (s == null) return "";
        String t = PARENS.matcher(s).replaceAll("");
        t = SUFFIX.matcher(t).replaceAll("");
        t = NON_ALNUM.matcher(t.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
        return t;
    }

    public static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /**
     * Greedy word wrap. If the text needs more than maxLines the last line is truncated with an ellipsis.
     * CJK text without spaces is wrapped per character.
     */
    public static List<String> wrap(String text, float maxWidth, ToIntFunction<String> width, int maxLines) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        if (maxLines < 1) maxLines = 1;
        List<String> tokens = new ArrayList<>();
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int n = Character.charCount(cp);
            if (cp == ' ') {
                if (w.length() > 0) { tokens.add(w.toString()); w.setLength(0); }
            } else if (isWide(cp)) {
                if (w.length() > 0) { tokens.add(w.toString()); w.setLength(0); }
                tokens.add(new String(Character.toChars(cp)) + "\u0000");
            } else w.appendCodePoint(cp);
            i += n;
        }
        if (w.length() > 0) tokens.add(w.toString());

        StringBuilder line = new StringBuilder();
        for (String tk : tokens) {
            boolean glue = tk.endsWith("\u0000");
            String piece = glue ? tk.substring(0, tk.length() - 1) : tk;
            String cand = line.length() == 0 ? piece : (glue ? line + piece : line + " " + piece);
            if (width.applyAsInt(cand) <= maxWidth || line.length() == 0) {
                line.setLength(0); line.append(cand);
            } else {
                out.add(line.toString());
                line.setLength(0); line.append(piece);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        if (out.size() > maxLines) {
            List<String> cut = new ArrayList<>(out.subList(0, maxLines));
            String last = cut.get(maxLines - 1);
            while (last.length() > 1 && width.applyAsInt(last + "\u2026") > maxWidth) last = last.substring(0, last.length() - 1);
            cut.set(maxLines - 1, last + "\u2026");
            return cut;
        }
        return out;
    }

    private static boolean isWide(int cp) {
        Character.UnicodeScript s = Character.UnicodeScript.of(cp);
        return s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA
                || s == Character.UnicodeScript.KATAKANA || s == Character.UnicodeScript.HANGUL;
    }

    public enum ScriptGroup { LATIN, CJK, CYRILLIC, ARABIC, OTHER }

    public static ScriptGroup dominantScript(String s) {
        int[] c = new int[ScriptGroup.values().length];
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i); i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            Character.UnicodeScript us = Character.UnicodeScript.of(cp);
            ScriptGroup g;
            switch (us) {
                case LATIN: g = ScriptGroup.LATIN; break;
                case HAN: case HIRAGANA: case KATAKANA: case HANGUL: g = ScriptGroup.CJK; break;
                case CYRILLIC: g = ScriptGroup.CYRILLIC; break;
                case ARABIC: g = ScriptGroup.ARABIC; break;
                default: g = ScriptGroup.OTHER;
            }
            c[g.ordinal()]++;
        }
        int best = 0;
        for (int i = 1; i < c.length; i++) if (c[i] > c[best]) best = i;
        return ScriptGroup.values()[best];
    }
}
