package com.nice.mm.runtime.host.groupleave;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.TextView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Exact 3180 native LuckyMoney custom-link dispatcher and bounded platform text cleanup. */
final class GroupLeaveLinksRuntime {
    private static final String LEAVE = "退出了群聊";
    private static final Pattern USERNAME = Pattern.compile("<username>(.*?)</username>", Pattern.DOTALL);
    private static final Pattern NICKNAME = Pattern.compile("<nickname>(.*?)</nickname>", Pattern.DOTALL);

    GroupLeaveLinksRuntime(FeatureContext feature, Application application) throws Exception {
        ClassLoader loader = application.getClassLoader();
        boolean modern = feature.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220;
        Class<?> item = Class.forName(modern ? "gc5.n3" : "pb5.n3", false, loader);
        Class<?> callback = Class.forName("com.tencent.mm.pluginsdk.ui.span.z", false, loader);
        Class<?> owner = Class.forName("com.tencent.mm.app.plugin.URISpanHandlerSet$LuckyMoneyUriSpanHandler", false, loader);
        Method getter = item.getDeclaredMethod("e");
        java.lang.reflect.Field messageField = HostReflection.findField(item, "p");
        Class<?> messageType = Class.forName(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader);
        java.lang.reflect.Field talkerField = HostReflection.findField(messageType, "field_talker");
        if (messageField.getType() != messageType || talkerField.getType() != String.class)
            throw new NoSuchFieldException("Group notice span message signature");
        Method click = owner.getDeclaredMethod("d", View.class, item, callback);
        if (getter.getReturnType() != String.class || Modifier.isStatic(getter.getModifiers())
                || click.getReturnType() != boolean.class || Modifier.isStatic(click.getModifiers())
                || Modifier.isAbstract(click.getModifiers())) throw new NoSuchMethodException("Group notice URI dispatcher signature");
        getter.setAccessible(true);
        click.setAccessible(true);
        feature.modify(click, call -> {
            Object value = call.argument(1);
            String uri = value == null ? "" : (String) HostReflection.invoke(getter, value);
            String member = GroupLeaveLinks.memberIdFromUri(uri);
            if (member.isEmpty()) return call.proceed();
            Context context = call.argument(0) instanceof View view ? view.getContext() : application;
            Object message = messageField.get(value);
            String room = message == null ? "" : (String) talkerField.get(message);
            try { openProfile(context, member, room); }
            catch (RuntimeException failure) { feature.report(failure); }
            return true;
        });
        int color = Color.parseColor(cleanColor(feature.setting(com.nice.mm.core.feature.GroupLeaveMonitorSettings.WXID_COLOR)));
        Method setter = TextView.class.getDeclaredMethod("setText", CharSequence.class, TextView.BufferType.class);
        if (setter.getReturnType() != void.class) throw new NoSuchMethodException("Notice platform text setter signature");
        feature.modify(setter, call -> {
            if (call.argument(0) instanceof CharSequence original) {
                CharSequence highlighted = highlight(original, color);
                if (highlighted != original) call.argument(0, highlighted);
            }
            return call.proceed();
        });
    }

    static CharSequence highlight(CharSequence original, int color) {
        if (original.length() == 0 || original.length() > GroupLeaveNoticeText.MAX_TEXT) return original;
        int suffix = suffix(original);
        if (suffix < 0) return original;
        String raw = original.toString();
        String normalized = normalizeLegacy(raw);
        if (normalized == null && (raw.contains("<_wc_custom_link_") || raw.contains("<sysmsg"))) return original;
        CharSequence text = normalized == null ? original : normalized;
        if (normalized != null) suffix = suffix(text);
        int close = suffix - 1;
        while (close > 0 && tailSpace(text.charAt(close))) close--;
        if (close <= 0) return original;
        char end = text.charAt(close), begin = end == ')' ? '(' : end == ']' ? '[' : '\u0000';
        if (begin == '\u0000') return normalized == null ? original : normalized;
        int open = close - 1;
        while (open >= 0 && text.charAt(open) != begin) open--;
        if (open < 0 || open + 1 == close) return normalized == null ? original : normalized;
        String member = text.subSequence(open + 1, close).toString().trim();
        if (!GroupLeaveNoticeText.validMember("", member)) return normalized == null ? original : normalized;
        if (text instanceof Spanned spanned && spanned.getSpans(open + 1, close, WxidColor.class).length > 0) return text;
        SpannableStringBuilder result = new SpannableStringBuilder(text);
        // Native URL/click, mention and unrelated color spans retain their identity and ranges.
        result.setSpan(new WxidColor(color), open + 1, close,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE | (0xff << Spanned.SPAN_PRIORITY_SHIFT));
        return result;
    }
    private static int suffix(CharSequence text) {
        if (text instanceof String value) return value.lastIndexOf(LEAVE);
        outer: for (int start = text.length() - LEAVE.length(); start >= 0; start--) {
            if (text.charAt(start) != LEAVE.charAt(0)) continue;
            for (int i = 1; i < LEAVE.length(); i++) if (text.charAt(start + i) != LEAVE.charAt(i)) continue outer;
            return start;
        }
        return -1;
    }
    private static String normalizeLegacy(String raw) {
        if (!raw.contains("<sysmsg") || !raw.contains("tmpl_type_profile")) return null;
        String username = tag(raw, USERNAME), nickname = tag(raw, NICKNAME);
        String visible = nickname.isBlank() ? username : nickname;
        if (visible.isBlank()) return null;
        if (!visible.contains("(") && !visible.contains("[") && !username.isBlank()) visible += '(' + username + ')';
        return visible + ' ' + LEAVE;
    }
    private static String tag(String raw, Pattern tag) {
        Matcher matcher = tag.matcher(raw);
        return matcher.find() ? GroupLeaveNoticeText.decodeXml(matcher.group(1).trim()) : "";
    }
    private static boolean tailSpace(char value) { return Character.isWhitespace(value) || value == '\u00a0' || value == '\u3000'; }
    static String cleanColor(String value) {
        String raw = value == null ? "" : value.split(",", 2)[0].trim();
        if (!raw.startsWith("#")) raw = '#' + raw;
        if (!(raw.length() == 7 || raw.length() == 9)) return "#576B95";
        for (int i = 1; i < raw.length(); i++) if (Character.digit(raw.charAt(i), 16) < 0) return "#576B95";
        return raw.toUpperCase(java.util.Locale.ROOT);
    }
    private static void openProfile(Context context, String member, String messageRoom) {
        Context current = context;
        Activity activity = null;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof Activity found) { activity = found; break; }
            if (!(current instanceof ContextWrapper wrapper) || wrapper.getBaseContext() == current) break;
            current = wrapper.getBaseContext();
        }
        String room = GroupLeaveNoticeText.validRoom(messageRoom) ? messageRoom
                : activity == null || activity.getIntent() == null ? "" : activity.getIntent().getStringExtra("Chat_User");
        Intent intent = new Intent().setClassName(context.getPackageName(), "com.tencent.mm.plugin.profile.ui.ContactInfoUI")
                .putExtra("Contact_User", member).putExtra("Contact_Scene", GroupLeaveNoticeText.validRoom(room) ? 14 : 3);
        if (GroupLeaveNoticeText.validRoom(room)) intent.putExtra("Contact_ChatRoomId", room).putExtra("room_name", room);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }
    private static final class WxidColor extends ForegroundColorSpan { WxidColor(int color) { super(color); } }
}
