package com.nice.mm.core;

import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.feature.SpecifiedMentionTargets;
import com.nice.mm.core.feature.TextMentionSettings;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;

public final class SpecifiedMentionChecks {
    private static final String A = "account_a", B = "account_b", R = "one@chatroom", S = "two@chatroom";
    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    public static void main(String[] ignored) throws Exception {
        String stored = SpecifiedMentionTargets.decode("").updated(A, R, List.of(" user1 ", "", "user2", "user1", A));
        check(stored.equals(A + "\thidden_mentions_targets_" + R + "\tuser1,user2"), "Delimited recipient field");
        stored = SpecifiedMentionTargets.decode(stored).updated(B, R, List.of("user3"));
        var state = SpecifiedMentionTargets.decode(stored);
        check(state.get(A, R).equals(List.of("user1", "user2")) && state.get(A, S).isEmpty()
                && state.get(B, R).equals(List.of("user3")), "Account and group isolation");
        check(SpecifiedMentionTargets.current(state.get(A, R), Set.of("user2")).equals(List.of("user2"))
                && SpecifiedMentionTargets.current(state.get(A, R), null).equals(state.get(A, R)), "Prune on known roster only");
        var cleared = SpecifiedMentionTargets.decode(state.updated(A, R, List.of()));
        check(cleared.get(A, R).isEmpty() && cleared.get(B, R).equals(List.of("user3")), "Clear just the edited group");
        check(!SpecifiedMentionTargets.valid(stored + "\n" + stored), "Duplicate scope rejected");
        check(!SpecifiedMentionTargets.valid(A + "\thidden_mentions_targets_" + R + "\tnotify@all"), "No all-members sentinel");
        check(!SpecifiedMentionTargets.active(false, true, 3) && !SpecifiedMentionTargets.active(true, false, 3)
                && !SpecifiedMentionTargets.active(true, true, 0) && SpecifiedMentionTargets.active(true, true, 3), "All gates required");
        var schema = ConfigSchema.standard();
        var values = new TreeMap<>(schema.defaults());
        values.put(TextMentionSettings.CARRIER.id(), 3);
        values.put(MentionExtensionSettings.SPECIFIED_TARGETS.id(), stored);
        var olderKeys = new ArrayList<>(schema.keys());
        olderKeys.remove(TextMentionSettings.CARRIER);
        olderKeys.remove(MentionExtensionSettings.SPECIFIED_TARGETS);
        var olderSchema = new ConfigSchema(olderKeys);
        for (boolean backup : new boolean[]{false, true}) {
            var previous = new TreeMap<>(ConfigCodec.decode(olderSchema, ConfigCodec.encode(schema, values, backup), backup));
            check(Boolean.FALSE.equals(previous.get(TextMentionSettings.ENABLED.id())), "New mode must not enable old broadcast");
            previous.put(MentionExtensionSettings.ALL.id(), true);
            Map<String, Object> next = ConfigCodec.decode(schema, ConfigCodec.encode(olderSchema, previous, backup), backup);
            check(next.get(TextMentionSettings.CARRIER.id()).equals(3) && next.get(MentionExtensionSettings.SPECIFIED_TARGETS.id()).equals(stored)
                    && next.get(MentionExtensionSettings.ALL.id()).equals(true), "Format 3 retains data through old schema edit/export");
        }
        String raw = "12<&>😀\r\n";
        String source = MentionPolicy.merge("<msgsource><other>kept</other></msgsource>", List.of("user2"));
        var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(
                MentionPolicy.specifiedTextXml(raw, source))));
        for (String tag : List.of("title", "des", "content"))
            check(doc.getElementsByTagName(tag).item(0).getTextContent().equals(raw), "Original text survives literal XML encoding");
        check(doc.getElementsByTagName("type").item(0).getTextContent().equals("1")
                && doc.getElementsByTagName("atuserlist").item(0).getTextContent().equals("user2")
                && doc.getElementsByTagName("other").item(0).getTextContent().equals("kept"), "AppMsg carrier and source nodes");
        System.out.println("PASS specified mention policy, format-3 round trip, and XML text carrier");
    }
}
