package com.nice.mm.core.xiaowei;

/** A command requires a boundary after its exact token; its text never enters the chat payload. */
public final class QuoteXiaoweiCommand {
    private static final String TOKEN = "#小薇";
    private QuoteXiaoweiCommand() { }

    public static boolean matches(String text) {
        return text != null && text.startsWith(TOKEN)
                && (text.length() == TOKEN.length() || Character.isWhitespace(text.charAt(TOKEN.length())));
    }

    /** Null means a recognized but unusable command, and must still be consumed by the caller. */
    public static String prompt(String text, int maximum) {
        if (!matches(text) || text.length() > maximum + TOKEN.length() + 32) return null;
        String prompt = text.substring(TOKEN.length()).strip();
        return prompt.isEmpty() || prompt.length() > maximum ? null : prompt;
    }
}
