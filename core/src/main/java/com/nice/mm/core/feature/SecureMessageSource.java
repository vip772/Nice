package com.nice.mm.core.feature;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure MsgSource text policy ported from pl/dev secure message.
 * Existing UUIDs, attributes and unrelated nodes are preserved; only the policy fields are replaced.
 */
public final class SecureMessageSource {
    public static final String SEC_XML = "<sec_msg_node><sfn>1</sfn><show-h5></show-h5><clip-len>0</clip-len>"
            + "<share-tip-url></share-tip-url><sec-ctrl-flag></sec-ctrl-flag><fold-reduce>0</fold-reduce>"
            + "<media-to-emoji>0</media-to-emoji><block-range>0</block-range><bubble-type>2</bubble-type>"
            + "<preview-type>0</preview-type><url-click-type>0</url-click-type></sec_msg_node>";
    private static final String POLICY_FIELDS =
            "sfn|show-h5|clip-len|share-tip-url|sec-ctrl-flag|fold-reduce|media-to-emoji|block-range"
                    + "|bubble-type|preview-type|url-click-type";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.DOTALL;
    private static final Pattern NODE = Pattern.compile(
            "<sec_msg_node(?=[\\s/>])[^>]*>.*?</sec_msg_node\\s*>|<sec_msg_node(?=[\\s/>])[^>]*/>", FLAGS);
    private static final Pattern POLICY = Pattern.compile(
            "<(" + POLICY_FIELDS + ")(?=[\\s/>])[^>]*(?:/>|>.*?</\\1\\s*>)", FLAGS);
    private static final Pattern ENABLED = Pattern.compile("<sfn(?=[\\s/>])[^>]*>\\s*1\\s*</sfn\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern OPEN = Pattern.compile("<msgsource(?=[\\s/>])[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOSE = Pattern.compile("</msgsource\\s*>", Pattern.CASE_INSENSITIVE);
    /** Bounded: a hostile or corrupt source larger than this is left untouched. */
    public static final int MAX_SOURCE = 131072;
    private SecureMessageSource() { }
    public static boolean hasNode(String value) {
        return value != null && value.length() <= MAX_SOURCE && NODE.matcher(value).find();
    }
    public static boolean containsMarker(String value) {
        if (value == null || value.length() > MAX_SOURCE) return false;
        Matcher matcher = NODE.matcher(value);
        while (matcher.find()) if (ENABLED.matcher(matcher.group()).find()) return true;
        return false;
    }
    /** Merge the policy while retaining UUIDs, attributes and unrelated MsgSource metadata. */
    public static String addMarker(String value) {
        String current = value == null ? "" : value;
        if (current.length() > MAX_SOURCE) return current;
        Matcher existing = NODE.matcher(current);
        if (existing.find()) {
            String raw = existing.group();
            String opening = raw.substring(0, raw.indexOf('>') + 1).replaceFirst("/\\s*>$", ">");
            String body = raw.trim().endsWith("/>") ? ""
                    : raw.substring(raw.indexOf('>') + 1, raw.lastIndexOf("</"));
            String policy = SEC_XML.substring("<sec_msg_node>".length(), SEC_XML.length() - "</sec_msg_node>".length());
            return current.substring(0, existing.start()) + opening
                    + POLICY.matcher(body).replaceAll("") + policy + "</sec_msg_node>"
                    + current.substring(existing.end());
        }
        Matcher close = CLOSE.matcher(current);
        if (close.find()) {
            return current.substring(0, close.start()) + SEC_XML + current.substring(close.start());
        }
        Matcher open = OPEN.matcher(current);
        if (open.find()) {
            int at = open.end();
            String opening = open.group();
            if (opening.endsWith("/>")) {
                return current.substring(0, open.start()) + opening.substring(0, opening.length() - 2)
                        + ">" + SEC_XML + "</msgsource>" + current.substring(at);
            }
            return current.substring(0, at) + SEC_XML + current.substring(at);
        }
        return "<msgsource>" + current + SEC_XML + "</msgsource>";
    }
    /** Removes only the secure node; other MsgSource content is preserved byte for byte. */
    public static String stripMarker(String value) {
        if (value == null || value.length() > MAX_SOURCE) return value;
        String next = NODE.matcher(value).replaceAll("");
        return next.equals(value) ? value : next;
    }
}