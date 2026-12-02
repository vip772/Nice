package com.nice.mm.core;

import com.nice.mm.core.realtail.GroupRealNameTailMessageSender;
import java.util.Objects;

/** Standalone checks of production sender selection; does not run scheduler checks. */
public final class GroupRealNameTailMessageSenderChecks {
    private static final String ROOM = "room@chatroom";
    private static int assertions;

    public static void main(String[] args) {
        selection();
        xmlRules();
        normalization();
        bounds();
        System.out.println("PASS group real-name message sender: " + assertions
                + " assertions; source ordering/LF/XML/Java trim/payload bounds; no device proof");
    }

    private static void selection() {
        check("wxid_prefix", "wxid_prefix:\nbody", ROOM, ROOM);
        check("wxid_prefix", "wxid_prefix:\n<fromusername>xml_user</fromusername>", "pb_user", ROOM);
        check("pb_user", "body", "pb_user", ROOM);
        check("pb_user", "<fromusername>xml_user</fromusername>", "pb_user", ROOM);
        check("xml_user", "<fromusername>xml_user</fromusername>", ROOM, ROOM);
        check(ROOM, "body", ROOM, ROOM);
        check("another@chatroom", "body", "another@chatroom", ROOM);
        check("xml_user", ":\n<fromusername>xml_user</fromusername>", ROOM, ROOM);
        check("xml_user", "<fromusername>xml_user</fromusername>", null, ROOM);
        check("", "body", null, ROOM);
        check("false", "false:\n<fromusername>xml_user</fromusername>", "pb_user", ROOM);
        check("false", "<fromusername>xml_user</fromusername>", "false", ROOM);
        check("", "  \t:\n<fromusername>xml_user</fromusername>", "pb_user", ROOM);
        check("", "; ) ]:\n<fromusername>xml_user</fromusername>", "pb_user", ROOM);
        check("first", "first:\nsecond:\nbody", "pb_user", ROOM);
        check(ROOM, "wxid_prefix:\r\nbody", ROOM, ROOM);
        check("xml_user", "wxid_prefix:\r\n<fromusername>xml_user</fromusername>", ROOM, ROOM);
        check("wxid_prefix", "wxid_prefix:\nbody", ROOM, "room@im.chatroom");
        check("wxid_prefix", "wxid_prefix:\nbody", ROOM, "room@openim");
        check("", "wxid_prefix:\nbody", "pb_user", "private_user");
        check("", "wxid_prefix:\nbody", "pb_user", "room@CHATROOM");
        check("", "wxid_prefix:\nbody", "pb_user", null);
        check("xml_user", "<fromusername>xml_user</fromusername>", "room@im.chatroom", ROOM);
        check("xml_user", "<fromusername>xml_user</fromusername>", "room@openim", ROOM);
        check("room@CHATROOM", "<fromusername>xml_user</fromusername>", "room@CHATROOM", ROOM);
    }

    private static void xmlRules() {
        check("cdata_user", "<fromusername><![CDATA[cdata_user]]></fromusername>", ROOM, ROOM);
        check("later_cdata", "<fromusername>first_plain</fromusername>"
                + "<fromusername><![CDATA[later_cdata]]></fromusername>", ROOM, ROOM);
        check("first_cdata", "<fromusername><![CDATA[first_cdata]]></fromusername>"
                + "<fromusername><![CDATA[second_cdata]]></fromusername>", ROOM, ROOM);
        check("first_plain", "<fromusername>first_plain</fromusername>"
                + "<fromusername>second_plain</fromusername>", ROOM, ROOM);
        // Source's CDATA capture contains the final extra ']', so it is nonempty
        // until normalizeUsername removes it; an empty CDATA does not fall back.
        check("", "<fromusername>plain_user</fromusername>"
                + "<fromusername><![CDATA[]]></fromusername>", ROOM, ROOM);
        check(ROOM, "<fromusername><![CDATA[]></fromusername>", ROOM, ROOM);
        check("single_close", "<fromusername><![CDATA[single_close]></fromusername>", ROOM, ROOM);
        check("", "<fromusername><![CDATA[  \t ]]></fromusername>", ROOM, ROOM);
        check(ROOM, "<fromusername></fromusername>", ROOM, ROOM);
        check("", "<fromusername>  </fromusername>", ROOM, ROOM);
        check(ROOM, "<emoji fromusername=\"attribute_user\"/>", ROOM, ROOM);
        check(ROOM, "<fromusername name=\"value\">xml_user</fromusername>", ROOM, ROOM);
        check(ROOM, "<FromUsername>xml_user</FromUsername>", ROOM, ROOM);
        check(ROOM, "<fromusername>first\nsecond</fromusername>", ROOM, ROOM);
        check(ROOM, "<fromusername><![CDATA[first\rsecond]]></fromusername>", ROOM, ROOM);
        check(ROOM, "<fromusername>first\u2028second</fromusername>", ROOM, ROOM);
        check("user&amp;name", "<fromusername>user&amp;name</fromusername>", ROOM, ROOM);
        check("<nested>xml_user</nested>", "<fromusername><nested>xml_user</nested></fromusername>", ROOM, ROOM);
        check("<![CDATA[user]]>", "<fromusername> <![CDATA[user]]> </fromusername>", ROOM, ROOM);
        check("xml_user", "<fromusername>xml_user</fromusername>", " \t ", ROOM);
        check("xml_user", "<fromusername>xml_user</fromusername>", " room@chatroom ] ; ", ROOM);
    }

    private static void normalization() {
        // Literal source Java trim/punctuation/newline loop is the independent oracle.
        String[] samples = {
                "", " ", "\u0000\t user \r\n", " user ", "user]", "user)", "user，",
                "user,", "user;", "user；", " user ] ) ， , ; ； ", "; ] ) ",
                "user\nrest", "user;\nrest", "user ] \nrest)", "user\r\nrest",
                "\u00a0user\u00a0", "\u2003user\u2003", "user）", "[user[", "user}",
                "user\u0085rest", "user\u2028rest", "\ud800user\udc00"
        };
        for (String sample : samples) {
            check(referenceNormalize(sample), sample + ":\nbody", null, ROOM);
            check(referenceNormalize(referenceNormalize(sample)), "body", sample, ROOM);
        }
        for (int value = 0; value <= 0x20; value++) {
            String sample = (char) value + "wxid_user" + (char) value;
            check(referenceNormalize(sample), sample + ":\nbody", ROOM, ROOM);
        }
        // A bounded long suffix must normalize without a substring allocation per mark.
        check("wxid_user", "wxid_user" + "; ".repeat(8_000) + ":\nbody", ROOM, ROOM);
    }

    private static void bounds() {
        int limit = GroupRealNameTailMessageSender.MAX_PAYLOAD_CHARS;
        String prefix = "wxid_user:\n";
        String exact = prefix + "x".repeat(limit - prefix.length());
        check("wxid_user", exact, ROOM, ROOM);
        check("", exact + "x", ROOM, ROOM);
        check("", "<fromusername>xml_user</fromusername>", "x".repeat(limit + 1), ROOM);
        String longestFrom = "x".repeat(limit);
        check(longestFrom, "body", longestFrom, ROOM);
        check("", "wxid_user:\nbody", ROOM, "x".repeat(limit) + "@chatroom");
        check("", "", "pb_user", ROOM);
        check("", null, "pb_user", ROOM);
        String maximumXml = "x".repeat(limit - "<fromusername>xml_user</fromusername>".length())
                + "<fromusername>xml_user</fromusername>";
        check("xml_user", maximumXml, ROOM, ROOM);
    }

    private static void check(String expected, String content, String from, String room) {
        String actual = GroupRealNameTailMessageSender.resolve(content, from, room);
        assertions++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("sender case " + assertions + ": expected [" + expected
                    + "] but got [" + actual + "]");
        }
    }

    // WeChatMessageParseApi.java:105-115, preserved literally except Android's empty helper.
    private static String referenceNormalize(String value) {
        if (value == null || value.isEmpty()) return "";
        String v = value.trim();
        while (v.endsWith("]") || v.endsWith(")") || v.endsWith("，")
                || v.endsWith(",") || v.endsWith(";") || v.endsWith("；")) {
            v = v.substring(0, v.length() - 1).trim();
        }
        int newline = v.indexOf('\n');
        if (newline > 0) v = v.substring(0, newline).trim();
        return v;
    }
}
