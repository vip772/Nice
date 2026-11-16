package com.nice.mm.runtime;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.host.groupbar.*;
import com.nice.mm.runtime.config.ConfigStore;
import java.util.*;

/** Production normalization, JSON boundary and unified backup checks; no host/UI substitute. */
public final class PinnedGroupModelChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void invalid(String value) {
        try { GroupBarStore.validate(value); throw new AssertionError("Expected invalid group refusal"); }
        catch (Exception expected) { }
    }
    public static void main(String[] args) throws Exception {
        var store = GroupBarStore.INSTANCE;
        var defaults = store.decode("[]");
        check(defaults.size() == 5 && defaults.stream().allMatch(BarGroup::getFixed));
        var groups = new ArrayList<>(defaults);
        for (int index = 1; index <= 5; index++) groups.add(new BarGroup("custom_" + index, "分组" + index, true,
                new LinkedHashSet<>(List.of("friend_" + index, "room@chatroom", "gh_account"))));
        String encoded = store.encode(groups);
        GroupBarStore.validate(encoded);
        check(store.decode(encoded).equals(groups));
        groups.add(new BarGroup("custom_extra", "extra", true, Set.of()));
        check(store.normalize(groups).size() == 10);
        Collections.reverse(groups);
        String reversed = store.encode(groups);
        GroupBarStore.validate(reversed);
        check(store.decode(reversed).get(0).getId().equals("custom_extra"));
        invalid("{}"); invalid("[] trailing");
        invalid("[{\"id\":\"all\",\"name\":\"全部\",\"enabled\":true,\"members\":[\"member\"]}]");
        invalid("[{\"id\":\"custom_1\",\"name\":\"x\",\"enabled\":true,\"members\":[\"a\",\"a\"]}]");
        invalid("[{\"id\":\"custom_1\",\"name\":\"x\",\"enabled\":true,\"members\":[],\"unknown\":true}]");
        invalid("[{\"id\":\"custom_1\",\"name\":\"x\",\"enabled\":\"true\",\"members\":[]}]");
        var schema = ConfigSchema.standard();
        var config = new HashMap<String,Object>(schema.defaults());
        config.put(PinnedGroupSettings.ENABLED.id(), true);
        config.put(PinnedGroupSettings.GROUPS.id(), encoded);
        config.put(PinnedGroupSettings.NEXT_NUMBER.id(), 6);
        config.put(PinnedGroupSettings.STYLE.id(), 1);
        config.put(PinnedGroupSettings.TRANSPARENCY.id(), 42);
        for (boolean backup : new boolean[]{false, true}) {
            var result = ConfigCodec.decode(schema, ConfigCodec.encode(schema, config, backup), backup);
            check(result.get(PinnedGroupSettings.GROUPS.id()).equals(encoded));
            GroupBarStore.validate((String) result.get(PinnedGroupSettings.GROUPS.id()));
        }
        var boundary = ConfigStore.class.getDeclaredMethod("validatePinnedGroups", Map.class);
        boundary.setAccessible(true); boundary.invoke(null, config);
        config.put(PinnedGroupSettings.GROUPS.id(), "bad");
        try { boundary.invoke(null, config); throw new AssertionError(); }
        catch (java.lang.reflect.InvocationTargetException expected) { check(expected.getCause() instanceof java.io.IOException); }
        System.out.println("PASS production group normalization, 5+5 cap, ordered name/member roundtrip, malformed/type/duplicate/foreign-field rejection, all-setting backup and unified write/import validation");
    }
}
