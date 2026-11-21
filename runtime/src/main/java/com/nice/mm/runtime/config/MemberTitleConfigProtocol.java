package com.nice.mm.runtime.config;

import android.os.Bundle;
import com.nice.mm.core.feature.MemberTitleSettings;
import com.nice.mm.core.membertitle.MemberTitleEntries;
import com.nice.mm.core.membertitle.MemberTitleModel;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** One member compare-and-merge; concurrent edits of other members are preserved. */
public final class MemberTitleConfigProtocol {
    public static final String METHOD = "member-title-update";
    private static final String[] FIELDS = {"room", "member", "title", "color", "textColor", "beforeTitle", "beforeColor", "beforeTextColor"};
    private MemberTitleConfigProtocol() { }

    public record Request(String room, String member, String title, String color, String textColor,
                          String beforeTitle, String beforeColor, String beforeTextColor) {
        public Request {
            if (room == null || member == null || !room.equals(MemberTitleModel.trimWhitespace(room))
                    || !member.equals(MemberTitleModel.trimWhitespace(member))
                    || !MemberTitleModel.isRoomId(room) || !MemberTitleModel.isMemberId(member))
                throw new IllegalArgumentException("Invalid member title target");
            for (String text : new String[]{title, beforeTitle})
                if (text == null || text.length() > MemberTitleModel.MAX_TITLE_LENGTH
                        || !text.equals(MemberTitleModel.cleanTitle(text)))
                    throw new IllegalArgumentException("Invalid member title text");
            for (String value : new String[]{color, textColor, beforeColor, beforeTextColor})
                if (value == null || value.length() > MemberTitleModel.MAX_COLOR_LENGTH
                        || !value.equals(MemberTitleModel.cleanColorSpec(value)))
                    throw new IllegalArgumentException("Invalid member title color");
        }
    }

    @SuppressWarnings("deprecation")
    public static Request decode(Bundle bundle) {
        if (bundle == null || bundle.size() != FIELDS.length) throw new IllegalArgumentException("Member title request capacity");
        String[] values = new String[FIELDS.length];
        for (int i = 0; i < FIELDS.length; i++) {
            Object raw = bundle.get(FIELDS[i]);
            if (!(raw instanceof String text) || text.length() > (i == 0 ? 160 : i == 1 ? 80 : 19))
                throw new IllegalArgumentException("Invalid member title request field");
            values[i] = text;
        }
        if (!MemberTitleModel.isRoomId(values[0]) || !MemberTitleModel.isMemberId(values[1]))
            throw new IllegalArgumentException("Invalid member title target");
        for (int i : new int[]{2, 5}) if (!values[i].equals(MemberTitleModel.cleanTitle(values[i])))
            throw new IllegalArgumentException("Invalid member title text");
        for (int i : new int[]{3, 4, 6, 7}) if (!values[i].equals(MemberTitleModel.cleanColorSpec(values[i])))
            throw new IllegalArgumentException("Invalid member title color");
        return new Request(values[0], values[1], values[2], values[3], values[4], values[5], values[6], values[7]);
    }

    public static Bundle encode(String room, String member, MemberTitleEntries.Entry before,
                                String title, String color, String textColor) {
        String[] values = {room, member, MemberTitleModel.cleanTitle(title), MemberTitleModel.cleanColorSpec(color),
                MemberTitleModel.cleanColorSpec(textColor), before == null ? "" : before.title(),
                before == null ? "" : before.color(), before == null ? "" : before.textColor()};
        Bundle result = new Bundle();
        for (int i = 0; i < FIELDS.length; i++) result.putString(FIELDS[i], values[i]);
        decode(result);
        return result;
    }

    public static Map<String, Object> apply(Map<String, Object> current, Request request) {
        if (!Boolean.TRUE.equals(current.get(MemberTitleSettings.ENABLED.id()))) return null;
        MemberTitleEntries entries = MemberTitleEntries.decode((String) current.get(MemberTitleSettings.CUSTOM_ENTRIES.id()));
        MemberTitleEntries.Entry before = entries.get(request.room(), request.member());
        if (!Objects.equals(before == null ? "" : before.title(), request.beforeTitle())
                || !Objects.equals(before == null ? "" : before.color(), request.beforeColor())
                || !Objects.equals(before == null ? "" : before.textColor(), request.beforeTextColor())) return null;
        MemberTitleEntries next = entries.with(request.room(), request.member(), request.title(), request.color(), request.textColor());
        TreeMap<String, Object> values = new TreeMap<>(current);
        values.put(MemberTitleSettings.CUSTOM_ENTRIES.id(), next.encode());
        return values;
    }
}
