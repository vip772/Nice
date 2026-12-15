package com.nice.mm.runtime.host.customnotification;

import android.app.Notification;
import android.os.Bundle;
import com.nice.mm.core.feature.CustomNotificationSettings.Rule;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;

/** Source native builder/item metadata, cleanup scope and foreground sound scope, per generation. */
final class CustomNotificationNative {
    static final String NATIVE_ID = "nice.custom_notification.native_id";
    static final String NATIVE_TEXT = "nice.custom_notification.native_text";
    static final String NATIVE_SUMMARY = "nice.custom_notification.native_summary";
    static final String NATIVE_UNREAD = "nice.custom_notification.native_unread";
    private static final String GENERATION = "nice.custom_notification.native_generation";
    private static final String OVERSIZE = "nice.custom_notification.native_oversize";
    private final String generation = java.util.UUID.randomUUID().toString();
    private final CustomNotificationRuntime runtime;
    private final FeatureContext feature;
    private final ThreadLocal<ArrayDeque<Boolean>> cleanup = new ThreadLocal<>();
    private final ThreadLocal<ArrayDeque<Boolean>> sound = new ThreadLocal<>();
    CustomNotificationNative(CustomNotificationRuntime runtime, FeatureContext feature) { this.runtime = runtime; this.feature = feature; }
    void install(CustomNotificationTargets targets, CustomNotificationMessageObserver messages) throws Exception {
        Class<?> item = targets.type("com.tencent.mm.booter.notification.NotificationItem");
        Field talker = CustomNotificationMessageObserver.field(item, "h", String.class);
        Field notice = CustomNotificationMessageObserver.field(item, "f", Notification.class);
        Field server = CustomNotificationMessageObserver.field(item, "i", long.class);
        Field unread = CustomNotificationMessageObserver.field(item, "m", int.class);
        feature.modify(targets.item(), call -> {
            Notification notification = null;
            if (runtime.active()) try {
                notification = (Notification) notice.get(call.receiver());
                if (notification != null && !module(notification)) {
                    String chat = (String) talker.get(call.receiver());
                    Bundle extras = notification.extras;
                    Rule rule = runtime.rule(chat);
                    if (rule == null || extras != null && extras.containsKey(GENERATION)
                            && (!generation.equals(extras.getString(GENERATION))
                            || !chat.equals(extras.getString(CustomNotificationDelivery.TALKER)))) {
                        clearNative(extras);
                    } else {
                        if (extras == null) notification.extras = extras = new Bundle();
                        extras.putString(GENERATION, generation);
                        extras.putString(CustomNotificationDelivery.TALKER, chat);
                        extras.putLong(NATIVE_ID, server.getLong(call.receiver()));
                        extras.putInt(NATIVE_UNREAD, unread.getInt(call.receiver()));
                    }
                }
            } catch (Exception failure) { feature.report(failure); }
            try { return call.proceed(); }
            finally { if (notification != null) clearNative(notification.extras); }
        });
        Method builder = targets.builder();
        Class<?> payload = builder.getParameterTypes()[0];
        Field payloadTalker = CustomNotificationMessageObserver.field(payload, "o", String.class);
        Field text = CustomNotificationMessageObserver.field(payload, "f", String.class);
        Field summary = CustomNotificationMessageObserver.field(payload, "g", String.class);
        feature.modify(builder, call -> {
            Object result = call.proceed();
            if (runtime.active() && result instanceof Notification notification && !module(notification)) try {
                clearNative(notification.extras);
                Object argument = call.argument(0);
                String chat = argument == null ? null : (String) payloadTalker.get(argument);
                Rule rule = runtime.rule(chat);
                if (rule == null) return result;
                Bundle extras = notification.extras;
                if (extras == null) notification.extras = extras = new Bundle();
                extras.putString(GENERATION, generation);
                extras.putString(CustomNotificationDelivery.TALKER, chat);
                if (rule.showDetail() && rule.mode() != 0) {
                    String detail = selected((String) text.get(argument));
                    if (detail == null) extras.putBoolean(OVERSIZE, true);
                    else if (!detail.isEmpty()) extras.putString(NATIVE_TEXT, detail);
                    else {
                        String fallback = selected((String) summary.get(argument));
                        if (fallback == null) extras.putBoolean(OVERSIZE, true);
                        else if (!fallback.isEmpty()) extras.putString(NATIVE_SUMMARY, fallback);
                    }
                }
            } catch (Exception failure) { feature.report(failure); }
            return result;
        });
        for (Method post : targets.posts()) feature.modify(post, call -> {
            Object last = call.argument(call.argumentCount() - 1);
            if (!(last instanceof Notification notification) || !runtime.active() || module(notification)) return call.proceed();
            Bundle extras = notification.extras;
            if (extras == null || !extras.containsKey(GENERATION)) return call.proceed();
            // Do not forward private builder fields to Android or either avatar owner.
            boolean consumed;
            try { consumed = generation.equals(extras.getString(GENERATION)) && runtime.takeNative(notification); }
            finally { clearNative(extras); }
            return consumed ? null : call.proceed();
        });
        feature.modify(targets.processor(), call -> {
            boolean preserve = false;
            try {
                var message = call.argument(6) instanceof String chat ? messages.snapshot(call.argument(0), chat) : null;
                if (message != null) {
                    runtime.receive(message, false);
                    preserve = runtime.preserveCleanup(message);
                }
            } catch (Exception failure) { feature.report(failure); }
            push(cleanup, preserve);
            try { return call.proceed(); }
            finally { pop(cleanup); }
        });
        feature.modify(targets.cleanup(), call -> enabled(cleanup) ? null : call.proceed());
        feature.modify(targets.foreground(), call -> {
            String chat = call.argument(1) instanceof String value ? value : "";
            Rule rule = runtime.rule(chat);
            boolean suppress = rule != null && (rule.mode() == 0 || CustomNotificationRules.muted(rule));
            push(sound, rule != null && !rule.sound());
            try { return suppress ? null : call.proceed(); }
            finally { pop(sound); }
        });
        for (Method target : targets.sounds()) feature.modify(target, call -> enabled(sound) ? null : call.proceed());
    }
    private static void clearNative(Bundle extras) {
        if (extras == null || !extras.containsKey(GENERATION)) return;
        extras.remove(GENERATION);
        extras.remove(CustomNotificationDelivery.TALKER);
        extras.remove(NATIVE_ID); extras.remove(NATIVE_UNREAD);
        extras.remove(NATIVE_TEXT); extras.remove(NATIVE_SUMMARY); extras.remove(OVERSIZE);
    }
    private static void push(ThreadLocal<ArrayDeque<Boolean>> local, boolean enabled) {
        ArrayDeque<Boolean> stack = local.get();
        if (stack == null) { stack = new ArrayDeque<>(); local.set(stack); }
        if (stack.size() >= 32) throw new IllegalStateException("Notification native scope capacity");
        stack.addLast(enabled);
    }
    private static void pop(ThreadLocal<ArrayDeque<Boolean>> local) {
        ArrayDeque<Boolean> stack = local.get();
        if (stack == null) return;
        if (!stack.isEmpty()) stack.removeLast();
        if (stack.isEmpty()) local.remove();
    }
    private static boolean enabled(ThreadLocal<ArrayDeque<Boolean>> local) {
        ArrayDeque<Boolean> stack = local.get(); return stack != null && Boolean.TRUE.equals(stack.peekLast());
    }
    static boolean module(Notification notification) {
        Bundle extras = notification.extras;
        if (extras != null && (extras.getBoolean(CustomNotificationDelivery.MARKER, false)
                || extras.getBoolean("nice.keyword_notification", false))) return true;
        String channel = android.os.Build.VERSION.SDK_INT >= 26 ? notification.getChannelId() : null;
        // The script owner posts generic notices, not chat messages; skip before any account lookup.
        return channel != null && (channel.equals("Nice_script_plugin_notice")
                || channel.startsWith("Nice_custom_notification_") || channel.startsWith("Nice_keyword_notification_"));
    }
    static CustomNotificationDelivery.Payload payload(Notification notification, boolean showDetail) {
        Bundle extras = notification.extras;
        String text = "";
        if (showDetail && extras != null) {
            if (extras.getBoolean(OVERSIZE, false)) return null;
            // Read only the first usable source; unselected styled text must not allocate copies.
            text = selected(extras.getString(NATIVE_TEXT));
            if (text != null && text.isEmpty()) text = selected(extras.getString(NATIVE_SUMMARY));
            if (text != null && text.isEmpty()) text = sequence(extras, Notification.EXTRA_BIG_TEXT);
            if (text != null && text.isEmpty()) text = sequence(extras, Notification.EXTRA_TEXT);
            if (text != null && text.isEmpty()) text = lastLine(extras);
            if (text != null && text.isEmpty()) text = sequence(extras, Notification.EXTRA_SUMMARY_TEXT);
            if (text != null && text.isEmpty()) text = selected(notification.tickerText);
        }
        if (text == null) return null; // Capacity refusal: caller keeps the original native post.
        return new CustomNotificationDelivery.Payload("", CustomNotificationRules.sanitize(
                CustomNotificationMessageObserver.bounded(text, 32768)), notification.when, 0L,
                extras == null ? 0 : extras.getLong(NATIVE_ID, 0), extras == null ? 0 : extras.getInt(NATIVE_UNREAD, 0), notification.contentIntent);
    }
    private static String selected(CharSequence value) {
        if (value == null) return "";
        if (value.length() > 32768) return null; // Do not allocate a styled oversized copy.
        String text = CustomNotificationMessageObserver.bounded(value.toString(), 32768);
        return text.isBlank() ? "" : text;
    }
    private static String sequence(Bundle extras, String key) {
        return selected(extras.getCharSequence(key));
    }
    private static String lastLine(Bundle extras) {
        CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines == null || lines.length > 128) return "";
        for (int i = lines.length - 1; i >= 0; i--) if (lines[i] != null && lines[i].length() > 0) return selected(lines[i]);
        return "";
    }
}
