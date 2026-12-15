package com.nice.mm.runtime.features.mention;

import android.content.Intent;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.MotionEvent;
import android.graphics.RectF;
import android.view.ViewGroup;
import android.widget.TextView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.runtime.platform.AvatarBadge;
import com.nice.mm.runtime.platform.FeatureUi;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Rendering is confined to the native message bind; never scans a view tree or queries contacts. */
final class MentionRendering {
    private static final class Visible {
        private final java.lang.ref.WeakReference<ViewGroup> row;
        private java.lang.ref.WeakReference<View> image;
        private MentionPolicy.AvatarSummary summary;
        private boolean incoming;
        Visible(ViewGroup row, View image) {
            this.row = new java.lang.ref.WeakReference<>(row);
            this.image = new java.lang.ref.WeakReference<>(image);
        }
        ViewGroup row() { return row.get(); }
        View image() { return image.get(); }
    }
    // Cross-generation restore metadata, at most 64 entries; weak views and compact labels only.
    private static final java.util.ArrayList<Visible> visible = new java.util.ArrayList<>();
    private final FeatureContext context;
    private final HostReflection access;
    private final WeChatMentionApi api;
    private final MessageSnapshot.Reader reader;
    private final FeatureUi ui;
    private static final class BindFrame {
        final MessageSnapshot message;
        CharSequence rendered;
        BindFrame(MessageSnapshot message) { this.message = message; }
    }
    @FunctionalInterface
    private interface RowLookup { Object read(Object adapter, int position) throws Exception; }
    private final ThreadLocal<BindFrame> binding = new ThreadLocal<>();
    private final boolean highlight, notice, avatar;
    private java.lang.ref.WeakReference<View> pressedView = new java.lang.ref.WeakReference<>(null);
    private Profile pressed;
    private float downX, downY;

    private final int[] highlightColors, noticeColors, avatarColors;
    MentionRendering(FeatureContext context, HostReflection access, WeChatMentionApi api,
                     MessageSnapshot.Reader reader, FeatureUi ui) {
        this.context = context; this.access = access; this.api = api; this.reader = reader; this.ui = ui;
        highlight = context.setting(MentionExtensionSettings.HIGHLIGHT);
        notice = context.setting(MentionExtensionSettings.NOTICE);
        avatar = context.setting(MentionExtensionSettings.AVATAR);
        highlightColors = colors(context.setting(MentionExtensionSettings.HIGHLIGHT_COLOR));
        noticeColors = colors(context.setting(MentionExtensionSettings.NOTICE_COLOR));
        avatarColors = colors(context.setting(MentionExtensionSettings.AVATAR_COLOR));
    }
    private static int[] colors(String spec) {
        return java.util.Arrays.stream(spec.split(",")).mapToInt(Color::parseColor).toArray();
    }
    void install() throws Exception {
        if (highlight || notice || context.setting(MentionExtensionSettings.ALL) ||
                context.setting(MentionExtensionSettings.HIDDEN)) installText();
        if (avatar) installAvatar();

    }
    private void installText() throws Exception {
        // Reminder coloring uses its marker directly. It does not need to parse every
        // historical message while entering or scrolling a chat.
        if (highlight || context.setting(MentionExtensionSettings.ALL) || context.setting(MentionExtensionSettings.HIDDEN))
            installBinding();
        installSetters();
    }
    private RowLookup rows(Class<?> adapter) throws Exception {
        if (api.modern) {
            Method get = access.method(adapter, "getItem", int.class);
            if (Modifier.isStatic(get.getModifiers()) || get.getReturnType() != Object.class)
                throw new NoSuchMethodException("Mention message getter");
            return (owner, position) -> HostReflection.invoke(get, owner, position);
        }
        Field items = access.field(adapter, "data");
        Field model = access.field(access.type("am5.d"), "d");
        Field nativeMessage = access.field(access.type("hn5.a"), "b");
        return (owner, position) -> {
            Object data = items.get(owner);
            if (!(data instanceof List<?> list) || position < 0 || position >= list.size()) return null;
            Object value = list.get(position);
            if (!model.getDeclaringClass().isInstance(value)) return null;
            Object wrapped = model.get(value);
            return wrapped == null ? null : nativeMessage.get(wrapped);
        };
    }
    private void installBinding() throws Exception {
        Class<?> adapter = access.type("com.tencent.mm.ui.chatting.adapter.k");
        RowLookup rows = rows(adapter);
        Method bind = access.method(adapter, api.modern ? "C0" : "E0", access.type(api.modern ? "qw5.s0" : "vv5.s0"), int.class);
        if (bind.getReturnType() != void.class || Modifier.isStatic(bind.getModifiers()))
            throw new NoSuchMethodException("Mention full binding");
        context.modify(bind, call -> {
            BindFrame previous = binding.get();
            binding.remove();
            try {
                int position = (Integer) call.argument(1);
                Object nativeValue = position < 0 ? null : rows.read(call.receiver(), position);
                if (api.messageType().isInstance(nativeValue)) {
                    String talker = reader.talker(nativeValue);
                    if (talker.endsWith("@chatroom")) {
                        if (highlight && highlightType(reader.type(nativeValue)))
                            binding.set(new BindFrame(reader.read(nativeValue)));
                        if (context.setting(MentionExtensionSettings.ALL)) api.prepareRoom(talker);
                    }
                }
            } catch (Exception failure) { context.report(failure); }
            try { return call.proceed(); }
            finally { if (previous == null) binding.remove(); else binding.set(previous); }
        });
    }
    private void installSetters() throws Exception {
        if (!highlight && !notice) return;
        Set<Method> setters = new HashSet<>();
        Set<Method> touches = new HashSet<>();
        context.own(() -> ui.cleanup(() -> { pressedView.clear(); pressed = null; }));
        var renderers = api.modern
                ? List.of("com.tencent.neattextview.textview.view.NeatTextView", "com.tencent.mm.ui.widget.MMNeat7extView")
                : List.of("com.tencent.mm.view.x2c.X2CTextView", "com.tencent.neattextview.textview.view.NeatTextView",
                          "com.tencent.mm.ui.widget.MMNeat7extView");
        for (String name : renderers) {
            Class<?> type = access.type(name);
            if (highlight) {
                Method touch = access.method(type, "onTouchEvent", MotionEvent.class);
                if (touch.getDeclaringClass() != View.class && touch.getDeclaringClass() != TextView.class) touches.add(touch);
            }
            if (api.modern) {
                // Do not capture setHint or unrelated AppCompat methods with the same argument types.
                for (Method setter : List.of(access.method(type, "b", CharSequence.class),
                        access.method(type, "c", CharSequence.class, TextView.BufferType.class, Boolean.class))) {
                    if (setter.getDeclaringClass() != type || setter.getReturnType() != void.class || Modifier.isStatic(setter.getModifiers()))
                        throw new NoSuchMethodException("Mention text setter");
                    setters.add(setter);
                }
                continue;
            }
            for (Class<?> current = type; current != null && current != View.class && current != TextView.class;
                 current = current.getSuperclass()) {
                for (Method method : current.getDeclaredMethods()) {
                    Class<?>[] args = method.getParameterTypes();
                    if (Modifier.isStatic(method.getModifiers()) || Modifier.isAbstract(method.getModifiers()) || args.length == 0 ||
                            args[0] != CharSequence.class) continue;
                    if (args.length == 1 || (args.length == 2 && args[1] == boolean.class) ||
                            (args.length == 3 && args[1] == TextView.BufferType.class && args[2] == Boolean.class)) setters.add(method);
                }
            }
        }
        if (setters.isEmpty()) throw new NoSuchMethodException("Message text renderers");
        for (Method setter : setters) context.modify(setter, call -> {
            BindFrame frame = binding.get();
            MessageSnapshot message = frame == null ? null : frame.message;
            if (call.argument(0) instanceof CharSequence text) {
                boolean marked = notice && startsWithMarker(text);
                if (message == null && !marked) return call.proceed();
                try {
                    CharSequence result = render(text, message, marked);
                    if (frame != null) {
                        if (result instanceof Spanned spans && spans.getSpans(0, result.length(), Gradient.class).length > 0)
                            frame.rendered = result;
                        else if (frame.rendered != null && android.text.TextUtils.equals(frame.rendered, text))
                            result = frame.rendered;
                    }
                    if (result != text) call.argument(0, result);
                }
                catch (Exception failure) { context.report(failure); }
            }
            return call.proceed();
        });
        for (Method touch : touches) context.modify(touch, call -> {
            if (!(call.receiver() instanceof View view) || !(call.argument(0) instanceof MotionEvent event)) return call.proceed();
            try {
                int action = event.getActionMasked();
                if (action != MotionEvent.ACTION_DOWN && (pressed == null || pressedView.get() != view))
                    return call.proceed();
                Profile hit = action == MotionEvent.ACTION_CANCEL ? null : hit(view, event.getX(), event.getY());
                if (action == MotionEvent.ACTION_DOWN && hit != null) {
                    pressed = hit; pressedView = new java.lang.ref.WeakReference<>(view);
                    downX = event.getX(); downY = event.getY(); return true;
                }
                if (pressedView.get() == view && pressed != null) {
                    Profile selected = pressed;
                    if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
                        pressed = null; pressedView.clear();
                        if (action == MotionEvent.ACTION_UP && selected == hit &&
                                Math.abs(event.getX() - downX) < 24 * view.getResources().getDisplayMetrics().density &&
                                Math.abs(event.getY() - downY) < 24 * view.getResources().getDisplayMetrics().density) selected.onClick(view);
                        return true;
                    }
                    if (action == MotionEvent.ACTION_MOVE && hit != selected) { pressed = null; pressedView.clear(); }
                }
            } catch (Exception failure) { context.report(failure); }
            return call.proceed();
        });
    }
    private void installAvatar() throws Exception {
            AvatarBadge badges = new AvatarBadge(context, ui);
            Class<?> holder = access.type("com.tencent.mm.ui.chatting.viewitems.h0");
            Field image = access.field(holder, "avatarIV");
            Field root = access.field(holder, "convertView");
            boolean above = context.setting(MentionExtensionSettings.POSITION).equals("above");
            ui.cleanup(() -> {
                if (!context.isActive()) return;
                visible.removeIf(entry -> entry.row() == null || entry.image() == null);
                for (Visible entry : visible) {
                    ViewGroup group = entry.row(); View imageView = entry.image();
                    if (group != null && imageView != null)
                        badges.bind(group, imageView, entry.summary.label(api.self(), entry.incoming), above, avatarColors);
                }
            });
            context.after(access.method(access.type("com.tencent.mm.ui.chatting.viewitems.b0"), "o", holder,
                    access.type(api.modern ? "wk5.d" : "gk5.d"), String.class, api.messageType()), call -> {
                try {
                    Object row = root.get(call.argument(0)), view = image.get(call.argument(0));
                    Object nativeValue = call.argument(3);
                    if (nativeValue != null && row instanceof ViewGroup group && view instanceof View avatarView) {
                        boolean groupMessage = reader.talker(nativeValue).endsWith("@chatroom");
                        MentionPolicy.AvatarSummary summary = MentionPolicy.avatarSummary(
                                groupMessage ? reader.read(nativeValue).users() : List.of());
                        boolean incoming = reader.direction(nativeValue) == 0;
                        Visible found = null;
                        for (int i = visible.size() - 1; i >= 0; i--) {
                            Visible entry = visible.get(i);
                            ViewGroup known = entry.row();
                            if (known == null) visible.remove(i);
                            else if (known == group) { found = entry; break; }
                        }
                        if (found == null) {
                            if (visible.size() == 64) visible.remove(0);
                            found = new Visible(group, avatarView);
                            visible.add(found);
                        } else if (found.image() != avatarView) {
                            found.image = new java.lang.ref.WeakReference<>(avatarView);
                        }
                        found.summary = summary;
                        found.incoming = incoming;
                        // Empty/global summaries do not need an account lookup to form the label.
                        String self = incoming && summary.count() == 1
                                ? api.self() : "";
                        badges.bind(group, avatarView, summary.label(self, incoming), above, avatarColors);
                    }
                } catch (Exception failure) { context.report(failure); }
            });
    }
    private static boolean startsWithMarker(CharSequence text) {
        if (text.length() < MentionPolicy.MARKER.length()) return false;
        for (int i = 0; i < MentionPolicy.MARKER.length(); i++)
            if (text.charAt(i) != MentionPolicy.MARKER.charAt(i)) return false;
        return true;
    }
    private static boolean highlightType(int type) { return type == 1 || (type & 0xffff) == 49; }
    private CharSequence render(CharSequence text, MessageSnapshot message, boolean marked) {
        if (text.length() == 0 || text.length() > 32768) return text;
        if (text instanceof Spanned spans && spans.getSpans(0, text.length(), Gradient.class).length > 0) return text;
        if (marked) {
            SpannableStringBuilder result = new SpannableStringBuilder(text);
            gradient(result, MentionPolicy.MARKER.length(), text.length(), noticeColors);
            return result;
        }
        if (message == null) return text;
        List<String> users = message.users();
        if (users.isEmpty() || users.size() > 64) return text;
        if (message.type() != 1 && !ownTitle(message.body()).contentEquals(text)) return text;
        String raw = text.toString();
        Spanned spans = text instanceof Spanned value ? value : new SpannableStringBuilder(text);
        ClickableSpan[] original = spans.getSpans(0, text.length(), ClickableSpan.class);
        java.util.ArrayList<ClickableSpan> mentions = new java.util.ArrayList<>();
        for (ClickableSpan span : original) {
            int start = spans.getSpanStart(span);
            if (start >= 0 && start < raw.length() && raw.charAt(start) == '@') mentions.add(span);
        }
        mentions.sort(java.util.Comparator.comparingInt(spans::getSpanStart));
        if (mentions.size() != users.size()) {
            // Native U+2005 terminates an actual mention; require an exact positional match.
            java.util.ArrayList<int[]> ranges = new java.util.ArrayList<>();
            int cursor = 0;
            while (ranges.size() <= 64) {
                int at = raw.indexOf('@', cursor);
                if (at < 0) break;
                int end = raw.indexOf('\u2005', at + 1);
                if (end < 0) return text;
                ranges.add(new int[]{at, end}); cursor = end + 1;
            }
            if (ranges.size() != users.size()) return text;
            SpannableStringBuilder result = new SpannableStringBuilder(text);
            for (int i = 0; i < users.size(); i++) {
                if (users.get(i).endsWith("@all")) continue;
                int[] range = ranges.get(i);
                result.setSpan(new Profile(context, message.talker(), users.get(i)), range[0], range[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                gradient(result, range[0], range[1], highlightColors);
            }
            return result;
        }
        SpannableStringBuilder result = new SpannableStringBuilder(text);
        for (int i = 0; i < users.size(); i++) {
            String user = users.get(i);
            if (user.endsWith("@all")) continue;
            ClickableSpan old = mentions.get(i);
            int start = spans.getSpanStart(old), end = spans.getSpanEnd(old);
            result.removeSpan(old);
            result.setSpan(new Profile(context, message.talker(), user, old), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            gradient(result, start, end, highlightColors);
        }
        return result;
    }
    private Profile hit(View view, float eventX, float eventY) throws Exception {
        if (view.getClass().getName().contains("Neat")) {
            Object value = access.call(view, "a");
            if (!(value instanceof Spanned text)) return null;
            Object layout = access.call(view, "getLayout");
            if (layout == null) return null;
            float x = eventX - ((Number) access.call(view, "getHorizontalOffset")).floatValue();
            float y = eventY - ((Number) access.call(view, "getVerticalOffset")).floatValue();
            Object visual = access.call(layout, "m");
            if (visual instanceof Iterable<?> entries) {
                int checked = 0;
                for (Object entry : entries) {
                    if (++checked > 128) break;
                    Object candidate = access.get(entry, "g");
                    if (!(candidate instanceof Profile profile) || text.getSpanStart(profile) < 0) continue;
                    Object rectangles = access.get(entry, "d");
                    if (rectangles instanceof Iterable<?> rects) {
                        int count = 0;
                        for (Object rect : rects) {
                            if (++count > 64) break;
                            if (rect instanceof RectF bounds && bounds.contains(x, y)) return profile;
                        }
                    }
                }
            }
            Object offset = HostReflection.invoke(access.method(layout.getClass(), "k", int.class, int.class), layout, (int) x, (int) y);
            if (offset instanceof Number number) return at(text, number.intValue());
            return null;
        }
        if (view instanceof TextView widget && widget.getText() instanceof Spanned text && widget.getLayout() != null) {
            android.text.Layout layout = widget.getLayout();
            float x = eventX - widget.getTotalPaddingLeft() + widget.getScrollX();
            float y = eventY - widget.getTotalPaddingTop() + widget.getScrollY();
            if (y < 0 || y >= layout.getHeight()) return null;
            int line = layout.getLineForVertical((int) y);
            if (x < layout.getLineLeft(line) || x >= layout.getLineRight(line)) return null;
            return at(text, layout.getOffsetForHorizontal(line, x));
        }
        return null;
    }
    private static Profile at(Spanned text, int offset) {
        if (offset < 0 || offset >= text.length()) return null;
        for (Profile span : text.getSpans(offset, offset, Profile.class))
            if (offset >= text.getSpanStart(span) && offset < text.getSpanEnd(span)) return span;
        return null;
    }
    private static String ownTitle(String xml) {
        int quote = xml.indexOf("<refermsg>");
        String own = quote < 0 ? xml : xml.substring(0, quote);
        int begin = own.indexOf("<title>"), end = own.indexOf("</title>");
        if (begin < 0 || end < begin) return "";
        String title = own.substring(begin + 7, end);
        if (title.startsWith("<![CDATA[") && title.endsWith("]]>")) return title.substring(9, title.length() - 3);
        return title.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }
    private static void gradient(SpannableStringBuilder text, int start, int end, int[] colors) {
        for (int offset = start; offset < end;) {
            int next = Math.min(end, offset + Character.charCount(Character.codePointAt(text, offset)));
            float position = (float) (offset - start) / Math.max(1, end - start - 1) * (colors.length - 1);
            int stop = Math.min(colors.length - 2, (int) position);
            float fraction = position - stop;
            int from = colors[stop], to = colors[stop + 1];
            int color = Color.argb(blend(Color.alpha(from), Color.alpha(to), fraction),
                    blend(Color.red(from), Color.red(to), fraction), blend(Color.green(from), Color.green(to), fraction),
                    blend(Color.blue(from), Color.blue(to), fraction));
            text.setSpan(new Gradient(color), offset, next, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            offset = next;
        }
    }
    private static int blend(int from, int to, float fraction) { return Math.round(from + (to - from) * fraction); }
    private static final class Gradient extends android.text.style.ForegroundColorSpan {
        Gradient(int color) { super(color); }
    }
    private static final class Profile extends ClickableSpan {
        private final java.lang.ref.WeakReference<FeatureContext> owner;
        private final String room, user;
        private final ClickableSpan nativeClick;
        Profile(FeatureContext context, String room, String user) { this(context, room, user, null); }
        Profile(FeatureContext context, String room, String user, ClickableSpan nativeClick) {
            this.owner = new java.lang.ref.WeakReference<>(context);
            this.room = room; this.user = user; this.nativeClick = nativeClick;
        }
        @Override public void updateDrawState(TextPaint paint) { paint.setUnderlineText(false); }
        @Override public void onClick(View view) {
            if (nativeClick != null) { nativeClick.onClick(view); return; }
            FeatureContext context = owner.get();
            if (context == null || !context.isActive()) return;
            try {
                Intent intent = new Intent().setClassName(view.getContext().getPackageName(), "com.tencent.mm.plugin.profile.ui.ContactInfoUI")
                        .putExtra("Contact_User", user).putExtra("Contact_ChatRoomId", room).putExtra("room_name", room)
                        .putExtra("Contact_Scene", 14).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (!(view.getContext() instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                view.getContext().startActivity(intent);
            } catch (RuntimeException failure) { context.report(failure); }
        }
    }
}
