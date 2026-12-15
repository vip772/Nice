package com.nice.mm.runtime.features.antirecall;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import java.util.ArrayList;
import java.util.Locale;
/** Resolve the admitted host's concrete row schemas once, off the scrolling path. */
final class RecallContent implements AutoCloseable {
    private record Schema(Field click, Field card, Field[] content) { }
    private final Class<?>[] types;
    private final Schema[] schemas;
    private final Method main;
    private final Rect bounds = new Rect();
    RecallContent(FeatureContext context, ClassLoader loader) throws Exception {
        boolean modern = context.hostProfile() == HostProfile.V8080_3220;
        String[] names = modern ? HOLDERS_3220 : HOLDERS;
        types = new Class<?>[names.length];
        schemas = new Schema[names.length];
        Class<?> base = Class.forName("com.tencent.mm.ui.chatting.viewitems.h0", false, loader);
        main = RecallAccess.method(base, "getMainContainerView");
        Field click = RecallAccess.field(base, "clickArea");
        int index = 0;
        long bytes = 4096;
        for (String name : names) {
            Class<?> type = Class.forName(name, false, loader);
            if (!base.isAssignableFrom(type)) throw new ClassCastException(name);
            ArrayList<Field> fields = new ArrayList<>();
            for (Class<?> current = type; current != null && base.isAssignableFrom(current); current = current.getSuperclass()) {
                for (Field f : current.getDeclaredFields()) {
                    if (!View.class.isAssignableFrom(f.getType()) || auxiliary(f.getName())) continue;
                    f.setAccessible(true); fields.add(f);
                }
            }
            String cardName = modern ? switch (name) {
                case "com.tencent.mm.ui.chatting.viewitems.hs", "ao5.w9" -> "b";
                case "com.tencent.mm.ui.chatting.viewitems.c4" -> "clickArea";
                case "com.tencent.mm.ui.chatting.viewitems.cf" -> "c";
                case "com.tencent.mm.ui.chatting.viewitems.x1" -> "q";
                case "com.tencent.mm.ui.chatting.viewitems.jd" -> "e";
                case "com.tencent.mm.ui.chatting.viewitems.lb" -> "f";
                default -> null;
            } : switch (name) {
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
    // The 80 concrete h0 declarations are version-specific. In particular, 3220 id is not 3180 id.
    private static final String ROW = "com.tencent.mm.ui.chatting.viewitems.";
    private static final String[] HOLDERS_3220 = {
            "ao5.a5", "ao5.d3", "ao5.d7", "ao5.i4", "ao5.ia", "ao5.j1", "ao5.n7", "ao5.w9", "ao5.zb",
            ROW + "au", ROW + "b5", ROW + "be", ROW + "bu", ROW + "c6", ROW + "ca", ROW + "cf",
            ROW + "cu", ROW + "dg", ROW + "dn", ROW + "ds", ROW + "eb", ROW + "g3", ROW + "hb",
            ROW + "hl", ROW + "hn", ROW + "hs", ROW + "i6", ROW + "id", ROW + "ih", ROW + "jd",
            ROW + "jf", ROW + "k9", ROW + "lb", ROW + "n7", ROW + "o4", ROW + "o5", ROW + "p9",
            ROW + "pd", ROW + "pl", ROW + "pn", ROW + "r5", ROW + "rq", ROW + "rr", ROW + "t6",
            ROW + "tn", ROW + "v9", ROW + "vr", ROW + "wa", ROW + "x1", ROW + "x4", ROW + "x5",
            ROW + "xd", ROW + "xm", ROW + "yc", ROW + "yf", ROW + "yo", ROW + "c4", ROW + "k5",
            ROW + "ChattingItemAppMsgFinderOrder$AppMsgFinderOrderHolder",
            ROW + "a8", ROW + "se", ROW + "tm", ROW + "vm",
            ROW + "ChattingItemAppMsgFinderProduct$AppMsgFinderProductHolder",
            ROW + "ChatingItemAppMsgFinderLiveFeed$AppMsgFinderLiveFeedHolder",
            ROW + "a9", ROW + "b7", ROW + "e9", ROW + "f8", ROW + "fm", ROW + "h7", ROW + "i9",
            ROW + "j8", ROW + "n8", ROW + "q7", ROW + "x6", ROW + "y7", ROW + "lf", ROW + "p6", ROW + "am"
    };
}
