package com.nice.mm.core.feature;

import java.util.regex.Pattern;

/** Original timeline/profile cache visibility, restricted to native SnsInfo selects. */
public final class SnsRecallSql {
    private static final int MAX_SQL = 16 * 1024;
    private static final Pattern SELECT = Pattern.compile(
            "^\\s*select\\s+(?:\\*\\s*(?:,\\s*rowid\\s*)?|rowid\\s*,\\s*\\*\\s*)from\\s+(?:main\\.)?SnsInfo\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROFILE = Pattern.compile("\\bWHERE\\b[\\s\\S]*?(?:SnsInfo\\.)?userName\\s*=", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIMELINE = Pattern.compile("\\(\\s*(?:SnsInfo\\.)?sourceType\\s*&\\s*2\\s*!=\\s*0\\s*\\)", Pattern.CASE_INSENSITIVE);
    // 3180 Improve's builder emits the bit expression separately from its comparison.
    private static final Pattern IMPROVE_TIMELINE = Pattern.compile(
            "\\(\\s*SnsInfo\\.sourceType\\s*&\\s*2\\s*\\)\\s*<>\\s*0(?=\\s*(?:\\)|\\b(?:AND|OR|ORDER\\s+BY|LIMIT|OFFSET)\\b|$))", Pattern.CASE_INSENSITIVE);
    private static final Pattern USER = Pattern.compile("\\(\\s*(?:SnsInfo\\.)?sourceType\\s*&\\s*128\\s*!=\\s*0\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern LOWER = Pattern.compile("\\(\\s*snsId\\s*>=", Pattern.CASE_INSENSITIVE);
    private static final Pattern IN = Pattern.compile("\\(\\s*((?:SnsInfo\\.)?sourceType)\\s+in\\s*\\(([0-9,\\s]+)\\)\\s*\\)", Pattern.CASE_INSENSITIVE);
    private SnsRecallSql() { }
    public static String rewrite(String sql) {
        if (sql == null || sql.length() > MAX_SQL || !SELECT.matcher(sql).find()) return sql;
        // Do not match column-looking words inside literals, comments or another statement.
        if (sql.indexOf(';') >= 0 || sql.contains("--") || sql.contains("/*")) return sql;
        java.util.List<String> literals = new java.util.ArrayList<>();
        StringBuilder masked = new StringBuilder(sql.length());
        for (int i = 0; i < sql.length(); i++) {
            char ch = sql.charAt(i);
            if (ch != '\'') { masked.append(ch); continue; }
            int start = i++;
            boolean closed = false;
            for (; i < sql.length(); i++) if (sql.charAt(i) == '\'') {
                if (i + 1 < sql.length() && sql.charAt(i + 1) == '\'') { i++; continue; }
                closed = true; break;
            }
            if (!closed || literals.size() >= 64) return sql;
            literals.add(sql.substring(start, i + 1));
            masked.append('\u0001').append(literals.size() - 1).append('\u0002');
        }
        if (sql.indexOf('\u0001') >= 0 || sql.indexOf('\u0002') >= 0) return sql;
        String result = masked.toString();
        if (PROFILE.matcher(result).find()) {
            var matcher = IN.matcher(result);
            StringBuilder out = new StringBuilder();
            while (matcher.find()) {
                boolean zero = false, two = false;
                for (String token : matcher.group(2).split(",")) {
                    zero |= token.trim().equals("0"); two |= token.trim().equals("2");
                }
                String values = matcher.group(2);
                if (!zero) values = "0," + values;
                if (!two) values = "2," + values;
                matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement("(" + matcher.group(1) + " in (" + values + "))"));
            }
            matcher.appendTail(out); result = out.toString();
            result = USER.matcher(result).replaceAll("(1=1)");
            result = LOWER.matcher(result).replaceAll("(1=1 or snsId >=");
        }
        result = TIMELINE.matcher(result).replaceAll("(1=1)");
        result = IMPROVE_TIMELINE.matcher(result).replaceAll("(1=1)");
        for (int i = 0; i < literals.size(); i++) result = result.replace("\u0001" + i + "\u0002", literals.get(i));
        return result;
    }
}
