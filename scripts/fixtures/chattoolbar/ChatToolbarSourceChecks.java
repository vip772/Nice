package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.ChatToolbarSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Source behavior contracts run directly on production settings and the Nice binary codec. */
public final class ChatToolbarSourceChecks {
    private static int assertions;
    private ChatToolbarSourceChecks() { }
    private static void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        List<String> ids = List.of("quick_reply", "album", "system_camera", "camera", "video_call", "voice_call",
                "location", "red_packet", "gift", "transfer", "voice_input", "favorite", "solitaire", "contact_card", "file", "music");
        List<String> titles = List.of("快捷回复", "相册", "系统拍摄", "拍摄", "视频通话", "语音通话", "位置", "红包", "礼物", "转账",
                "语音输入", "收藏", "接龙", "个人名片", "文件", "音乐");
        check(ChatToolbarSettings.tools().stream().map(ChatToolbarSettings.Tool::id).toList().equals(ids), "all source 16 IDs in original order");
        check(ChatToolbarSettings.tools().stream().map(ChatToolbarSettings.Tool::title).toList().equals(titles), "all source titles retained");
        check(ChatToolbarSettings.defaultItems().size() == 16, "sixteen default flags");
        for (int index = 0; index < ids.size(); index++) {
            var tool = ChatToolbarSettings.tools().get(index);
            check(tool.id().equals(ids.get(index)), "stable tool ID");
            check(ChatToolbarSettings.defaultItems().get(index).enabled() == !tool.id().equals("quick_reply"), "only quick replies default off");
            check(ChatToolbarSettings.toolForHostTitle(" \u3000" + tool.title() + "\u00a0 ") == tool, "source Kotlin trim and title identity");
            for (String resource : tool.resourceNames())
                check(ChatToolbarSettings.toolForResourceName(resource) == tool, "native resource maps to exact tool");
        }
        check(ChatToolbarSettings.toolForHostTitle("多人通话").id().equals("voice_call"), "multitalk source alias");
        check(ChatToolbarSettings.toolForResourceName("panel_icon_multitalk").id().equals("voice_call")
                && ChatToolbarSettings.toolForResourceName("panel_icon_voipvoice").id().equals("voice_call"), "both native voice-call icons");
        check(ChatToolbarSettings.toolForResourceName(null) == null && ChatToolbarSettings.toolForHostTitle("unknown") == null,
                "unknown native items are not misidentified");
        var parsed = ChatToolbarSettings.parseItems("[{\"id\":\"music\",\"enabled\":false},{\"id\":\"album\",\"enabled\":true},"
                + "{\"id\":\"music\",\"enabled\":true},{\"id\":\"unknown\",\"enabled\":true}]");
        check(parsed.size() == 16 && parsed.get(0).equals(new ChatToolbarSettings.Item("music", false))
                && parsed.get(1).equals(new ChatToolbarSettings.Item("album", true)), "source first duplicate wins and explicit order retained");
        check(parsed.subList(2, parsed.size()).stream().map(ChatToolbarSettings.Item::id).toList()
                .equals(ids.stream().filter(id -> !id.equals("music") && !id.equals("album")).toList()), "missing source tools append in default order");
        var reversed = new ArrayList<ChatToolbarSettings.Item>();
        for (int index = ids.size() - 1; index >= 0; index--)
            reversed.add(new ChatToolbarSettings.Item(ids.get(index), index % 3 != 0));
        String items = ChatToolbarSettings.encodeItems(reversed);
        check(ChatToolbarSettings.parseItems(items).equals(reversed), "sort and independent flags round trip without resetting hidden tools");
        List<String> replies = List.of("你好", "第二行\n下一行", "emoji 😄", "引号\"和\\斜杠", "\u3000首尾空格\u00a0", "你好", "  ");
        String encoded = ChatToolbarSettings.encodeQuickReplies(replies);
        List<String> normalized = List.of("你好", "第二行\n下一行", "emoji 😄", "引号\"和\\斜杠", "首尾空格");
        check(ChatToolbarSettings.parseQuickReplies(encoded).equals(normalized), "source save trims/drops blank/deduplicates while preserving order");
        check(ChatToolbarSettings.parseQuickReplies("[\"同文\",\"同文\"]").equals(List.of("同文", "同文")), "source load retains stored duplicate replies");
        for (var key : ChatToolbarSettings.ALL_SETTINGS)
            check(key.backupPolicy() == BackupPolicy.INCLUDE && key.featureId().equals(ChatToolbarSettings.ID), "four settings share owner and backup policy");
        ConfigSchema schema = ConfigSchema.standard();
        for (String mode : List.of("both", "icon", "text")) for (boolean enabled : new boolean[]{false, true})
            for (boolean backup : new boolean[]{false, true}) {
                var values = new HashMap<String,Object>(schema.defaults());
                values.put(ChatToolbarSettings.ENABLED.id(), enabled);
                values.put(ChatToolbarSettings.DISPLAY_MODE.id(), mode);
                values.put(ChatToolbarSettings.ITEMS.id(), items);
                values.put(ChatToolbarSettings.QUICK_REPLIES.id(), encoded);
                var decoded = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                for (var key : ChatToolbarSettings.ALL_SETTINGS)
                    check(values.get(key.id()).equals(decoded.get(key.id())), "mode/flags/order/replies survive native and backup codec");
            }
        ConfigSchema previous = new ConfigSchema(schema.keys().stream().filter(key -> !key.featureId().equals(ChatToolbarSettings.ID)).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, previous.defaults(), backup), backup);
            check(migrated.get(ChatToolbarSettings.ENABLED.id()).equals(false), "older Nice configurations leave toolbar disabled");
            check(migrated.get(ChatToolbarSettings.ITEMS.id()).equals(ChatToolbarSettings.ITEMS.defaultValue()), "old import applies source defaults through new definition");
        }
        check(!ChatToolbarSettings.DISPLAY_MODE.accepts("unknown") && !ChatToolbarSettings.DISPLAY_MODE.accepts(0), "invalid display modes rejected");
        for (String damaged : List.of("[", "{}", "[true]", "[\"bad\\uZZZZ\"]"))
            check(!ChatToolbarSettings.QUICK_REPLIES.accepts(damaged), "damaged quick-reply config rejected before persistence");
        System.out.println("PASS source toolbar settings: " + assertions + " assertions; exact 16 tools/aliases/defaults, three modes, sorting, flags, reply normalization, local/backup codec and legacy defaults; no device claim");
    }
}
