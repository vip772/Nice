package com.nice.mm.runtime.host.payment;

/** Small equality-conjunction recognizer, never executes SQL or guesses rowid identities. */
public final class PaymentWhereIdentity {
    private PaymentWhereIdentity() { }
    public static String find(String where, String[] arguments, String column) {
        if (where == null || arguments == null || where.length() > 4096 || arguments.length > 32) return null;
        int position = 0;
        String match = null;
        String text = where.trim();
        if (text.indexOf('\'') >= 0 || text.indexOf(';') >= 0 || text.contains("--") || text.contains("/*")) return null;
        text = text.replace("(", " ").replace(")", " ");
        String[] terms = text.split("(?i)\\s+AND\\s+", -1);
        if (terms.length > 32) return null;
        for (String term : terms) {
            String[] equality = term.trim().split("=", -1);
            if (equality.length != 2 || !equality[1].trim().equals("?")) return null;
            String key = equality[0].trim();
            if (key.startsWith("\"") && key.endsWith("\"") || key.startsWith("`") && key.endsWith("`")) key = key.substring(1, key.length() - 1);
            if (!key.matches("[A-Za-z_][A-Za-z_0-9]*") || position >= arguments.length) return null;
            String value = arguments[position++];
            if (key.equalsIgnoreCase(column)) {
                if (match != null && !java.util.Objects.equals(match, value)) return null;
                match = value;
            }
        }
        return position == arguments.length ? match : null;
    }
}