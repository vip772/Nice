package com.nice.mm.runtime.features.antirecall;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import com.nice.mm.core.feature.FeatureContext;
import java.util.ArrayList;
import java.util.Locale;
/** PL semantic content selection; metadata resolved at installation for host 3180. */
final class RecallContent implements AutoCloseable {
    private record Schema(Field click, Field card, Field[] content) { }
    private final Class<?>[] types = new Class<?>[HOLDERS.length];
    private final Schema[] schemas = new Schema[HOLDERS.length];
    private final Method main;
    private final Rect bounds = new Rect();
    RecallContent(FeatureContext context, ClassLoader loader) throws Exception {
        Class<?> base = Class.forName("com.tencent.mm.ui.chatting.viewitems.h0", false, loader);
        main = RecallAccess.method(base, "getMainContainerView");
        Field click = RecallAccess.field(base, "clickArea");
        int index = 0;
        long bytes = 4096;
        for (String name : HOLDERS) {
            Class<?> type = Class.forName(name, false, loader);
            ArrayList<Field> fields = new ArrayList<>();
            for (Class<?> current = type; current != null && base.isAssignableFrom(current); current = current.getSuperclass()) {
                for (Field f : current.getDeclaredFields()) {
                    if (!View.class.isAssignableFrom(f.getType()) || auxiliary(f.getName())) continue;
                    f.setAccessible(true); fields.add(f);
                }
            }
            String cardName = switch (name) {
                case "com.tencent.mm.ui.chatting.viewitems.cs", "kn5.d9" -> "b";
                case "com.tencent.mm.ui.chatting.viewitems.b4" -> "clickArea";
                case "com.tencent.mm.ui.chatting.viewitems.bf" -> "c";
                case "com.tencent.mm.ui.chatting.viewitems.w1" -> "q";
                case "com.tencent.mm.ui.chatting.viewitems.id" -> "e";
                case "com.tencent.mm.ui.chatting.viewitems.kb" -> "f";
                default -> null;
            };
            bytes += 256L + fields.size() * 256L;
            types[index] = type;
            schemas[index++] = new Schema(click, cardName == null ? null : RecallAccess.field(type, cardName), fields.toArray(Field[]::new));
        }
        context.<String, Object>cache().put("recall-content-schema", this, bytes);
        context.own(this);
    }
    @Override public void close() { java.util.Arrays.fill(types, null); java.util.Arrays.fill(schemas, null); }
    View select(Object holder, ViewGroup row) throws Exception {
        if (holder == null) return null;
        Schema schema = null;
        for (int i = 0; i < types.length; i++) if (types[i] == holder.getClass()) { schema = schemas[i]; break; }
        if (schema == null) return null;
        View click = (View) schema.click.get(holder);
        if (valid(click, row)) return click;
        View mainView = (View) RecallAccess.invoke(main, holder);
        if (valid(mainView, row)) return mainView;
        View card = schema.card == null ? null : (View) schema.card.get(holder);
        if (valid(card, row)) return card;
        View best = null; int score = 0;
        for (Field field : schema.content) {
            View view = (View) field.get(holder);
            if (view == click || !valid(view, row)) continue;
            int value = score(view);
            if (value > score) { score = value; best = view; }
        }
        return best;
    }
    private boolean valid(View view, ViewGroup row) {
        if (view == null || view == row || view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) return false;
        android.view.ViewParent parent = view.getParent();
        int depth = 0;
        while (parent != row && parent instanceof View && depth++ < 32) parent = parent.getParent();
        if (parent != row || row.getWidth() <= 0) return false;
        bounds.set(0, 0, view.getWidth(), view.getHeight()); row.offsetDescendantRectToMyCoords(view, bounds);
        float inset = 8 * view.getResources().getDisplayMetrics().density;
        return bounds.width() < row.getWidth() - row.getPaddingLeft() - row.getPaddingRight() - inset ||
                bounds.left > row.getPaddingLeft() + inset || bounds.right < row.getWidth() - row.getPaddingRight() - inset;
    }
    private static boolean auxiliary(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("usertv") || lower.equals("convertview") || lower.contains("time") || lower.contains("avatar") ||
                lower.contains("click") || lower.contains("history") || lower.contains("nomore") || lower.contains("mask") || lower.contains("check");
    }
    private static int score(View view) {
        float density = view.getResources().getDisplayMetrics().density;
        int width = view.getWidth(), height = view.getHeight();
        int value = Math.min(width, (int)(420 * density)) + Math.min(height, (int)(420 * density));
        if (view instanceof TextView) value += 80;
        if (view instanceof ViewGroup group) value += Math.min(group.getChildCount(), 8) * 20;
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params != null && (params.width == -1 || params.width == -2)) value += 40;
        CharSequence description = view.getContentDescription();
        if (description != null && description.toString().toLowerCase(Locale.ROOT).contains("avatar")) value -= 600;
        if (width <= 72 * density && height <= 72 * density) value -= 500;
        return value;
    }
    private static final String[] HOLDERS = {
        "com.tencent.mm.ui.chatting.viewitems.cs",
        "com.tencent.mm.ui.chatting.viewitems.db",
        "com.tencent.mm.ui.chatting.viewitems.fl",
        "com.tencent.mm.ui.chatting.viewitems.hd",
        "com.tencent.mm.ui.chatting.viewitems.hh",
        "com.tencent.mm.ui.chatting.viewitems.j9",
        "com.tencent.mm.ui.chatting.viewitems.mr",
        "com.tencent.mm.ui.chatting.viewitems.od",
        "com.tencent.mm.ui.chatting.viewitems.on",
        "com.tencent.mm.ui.chatting.viewitems.pt",
        "com.tencent.mm.ui.chatting.viewitems.q5",
        "com.tencent.mm.ui.chatting.viewitems.rt",
        "com.tencent.mm.ui.chatting.viewitems.sm",
        "com.tencent.mm.ui.chatting.viewitems.wd",
        "com.tencent.mm.ui.chatting.viewitems.xc",
        "com.tencent.mm.ui.chatting.viewitems.ym",
        "com.tencent.mm.ui.chatting.viewitems.ChattingItemAppMsgFinderOrder$AppMsgFinderOrderHolder",
        "com.tencent.mm.ui.chatting.viewitems.ae",
        "com.tencent.mm.ui.chatting.viewitems.ba",
        "com.tencent.mm.ui.chatting.viewitems.bf",
        "com.tencent.mm.ui.chatting.viewitems.cg",
        "com.tencent.mm.ui.chatting.viewitems.cn",
        "com.tencent.mm.ui.chatting.viewitems.f3",
        "com.tencent.mm.ui.chatting.viewitems.gb",
        "com.tencent.mm.ui.chatting.viewitems.h6",
        "com.tencent.mm.ui.chatting.viewitems.id",
        "com.tencent.mm.ui.chatting.viewitems.if",
        "com.tencent.mm.ui.chatting.viewitems.j5",
        "com.tencent.mm.ui.chatting.viewitems.kb",
        "com.tencent.mm.ui.chatting.viewitems.kn",
        "com.tencent.mm.ui.chatting.viewitems.m7",
        "com.tencent.mm.ui.chatting.viewitems.mq",
        "com.tencent.mm.ui.chatting.viewitems.o9",
        "com.tencent.mm.ui.chatting.viewitems.om",
        "com.tencent.mm.ui.chatting.viewitems.qm",
        "com.tencent.mm.ui.chatting.viewitems.qt",
        "com.tencent.mm.ui.chatting.viewitems.re",
        "com.tencent.mm.ui.chatting.viewitems.s6",
        "com.tencent.mm.ui.chatting.viewitems.to",
        "com.tencent.mm.ui.chatting.viewitems.u9",
        "com.tencent.mm.ui.chatting.viewitems.va",
        "com.tencent.mm.ui.chatting.viewitems.w1",
        "com.tencent.mm.ui.chatting.viewitems.w5",
        "com.tencent.mm.ui.chatting.viewitems.xf",
        "com.tencent.mm.ui.chatting.viewitems.yr",
        "com.tencent.mm.ui.chatting.viewitems.z7",
        "kn5.c3",
        "kn5.c7",
        "kn5.d9",
        "kn5.fb",
        "kn5.h4",
        "kn5.i1",
        "kn5.m7",
        "kn5.z4",
        "com.tencent.mm.ui.chatting.viewitems.a5",
        "com.tencent.mm.ui.chatting.viewitems.b4",
        "com.tencent.mm.ui.chatting.viewitems.b6",
        "com.tencent.mm.ui.chatting.viewitems.n4",
        "com.tencent.mm.ui.chatting.viewitems.w4",
        "com.tencent.mm.ui.chatting.viewitems.ChatingItemAppMsgFinderLiveFeed$AppMsgFinderLiveFeedHolder",
        "com.tencent.mm.ui.chatting.viewitems.ChattingItemAppMsgFinderProduct$AppMsgFinderProductHolder",
        "com.tencent.mm.ui.chatting.viewitems.a7",
        "com.tencent.mm.ui.chatting.viewitems.d9",
        "com.tencent.mm.ui.chatting.viewitems.dm",
        "com.tencent.mm.ui.chatting.viewitems.e8",
        "com.tencent.mm.ui.chatting.viewitems.g7",
        "com.tencent.mm.ui.chatting.viewitems.h9",
        "com.tencent.mm.ui.chatting.viewitems.i8",
        "com.tencent.mm.ui.chatting.viewitems.m8",
        "com.tencent.mm.ui.chatting.viewitems.n5",
        "com.tencent.mm.ui.chatting.viewitems.p7",
        "com.tencent.mm.ui.chatting.viewitems.qr",
        "com.tencent.mm.ui.chatting.viewitems.w6",
        "com.tencent.mm.ui.chatting.viewitems.x7",
        "com.tencent.mm.ui.chatting.viewitems.z8",
        "com.tencent.mm.ui.chatting.viewitems.kf",
        "com.tencent.mm.ui.chatting.viewitems.o6",
        "com.tencent.mm.ui.chatting.viewitems.nl",
        "kn5.p9",
        "com.tencent.mm.ui.chatting.viewitems.yl"
    };
}
