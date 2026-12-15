package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer.DrawableContainerState;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import java.util.IdentityHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/** Presentation-only resources verified per host build. Never matches user image content. */
final class MonetChatSkins {
    enum Skin {
        CARD_IN, CARD_OUT, CARD_NEUTRAL,
        TRANSFER_ACTIVE, TRANSFER_DONE, TRANSFER_EXPIRED, PACKET_SHELL, PACKET_ART
    }

    private final IdentityHashMap<Object, Skin> skins = new IdentityHashMap<>();
    private final Function<Drawable.ConstantState, Object> patchKey;
    private final Predicate<Drawable> nativeColors;

    MonetChatSkins(Resources resources, Resources.Theme theme, Function<Drawable.ConstantState, Object> patchKey,
                   Predicate<Drawable> nativeColors, boolean modern) {
        this.patchKey = patchKey;
        this.nativeColors = nativeColors;
        if (modern) {
            // Some obfuscated names were reused for different drawables. These match the
            // original selectors by their resolved leaves and day/night payloads, not name.
            register(resources, theme, Skin.CARD_IN, 0x7f0804bb, 0x7f0804c6, 0x7f0804c7, 0x7f080468, 0x7f080469);
            register(resources, theme, Skin.CARD_OUT, 0x7f080544, 0x7f080546, 0x7f080547, 0x7f08049f);
            register(resources, theme, Skin.CARD_NEUTRAL, 0x7f080515, 0x7f0818de, 0x7f080571,
                    0x7f080c0c, 0x7f08178f, 0x7f080479);
            register(resources, theme, Skin.TRANSFER_ACTIVE, 0x7f0803c9, 0x7f0803d6, 0x7f080015, 0x7f08001e);
            register(resources, theme, Skin.TRANSFER_DONE, 0x7f0803ce, 0x7f0803db, 0x7f08001c, 0x7f080025);
            register(resources, theme, Skin.TRANSFER_EXPIRED, 0x7f0803d4, 0x7f0803e1, 0x7f08001d, 0x7f080026);
            register(resources, theme, Skin.PACKET_SHELL, 0x7f081088, 0x7f081089, 0x7f081093, 0x7f081094);
            return;
        }
        // mi/ob: shared link, contact, mini-program, file, location and other message shells.
        register(resources, theme, Skin.CARD_IN, 0x7f0804b6, 0x7f0804c1, 0x7f0804c2, 0x7f080463, 0x7f080464);
        register(resources, theme, Skin.CARD_OUT, 0x7f08053e, 0x7f080540, 0x7f080541, 0x7f08049a);
        register(resources, theme, Skin.CARD_NEUTRAL, 0x7f080510, 0x7f08198d, 0x7f08056c,
                0x7f080c3d, 0x7f081841, 0x7f080474);
        // jd/ld and d4/h4 use separate native skins for transfer, ordinary packet and AA states.
        register(resources, theme, Skin.TRANSFER_ACTIVE, 0x7f0803c4, 0x7f0803d1, 0x7f080011, 0x7f08001a);
        register(resources, theme, Skin.TRANSFER_DONE, 0x7f0803c9, 0x7f0803d6, 0x7f080018, 0x7f080021);
        register(resources, theme, Skin.TRANSFER_EXPIRED, 0x7f0803cf, 0x7f0803dc, 0x7f080019, 0x7f080022);
        // k5/l5 use backgrounds on the two envelope layers, not an image-content tint.
        register(resources, theme, Skin.PACKET_SHELL, 0x7f0810ea, 0x7f0810eb, 0x7f0810f5, 0x7f0810f6);
    }

    static boolean isArtworkResource(int id, boolean modern) {
        if (modern) return switch (id) {
            case 0x7f0803e6, 0x7f08106b, 0x7f08106c, 0x7f08106d, 0x7f08121e, 0x7f08121f,
                    0x7f081220, 0x7f081221, 0x7f081222, 0x7f081223 -> true;
            default -> false;
        };
        return switch (id) {
            case 0x7f0803e1, 0x7f0810cd, 0x7f0810ce, 0x7f0810cf, 0x7f0812a6, 0x7f0812a7,
                    0x7f0812a8, 0x7f0812a9, 0x7f0812aa, 0x7f0812ab -> true;
            default -> false;
        };
    }

    private void register(Resources resources, Resources.Theme theme, Skin skin, int... ids) {
        for (int id : ids) {
            try { remember(resources.getDrawable(id, theme), skin); }
            catch (Resources.NotFoundException ignored) { /* Optional host variant. */ }
        }
    }

    private void remember(Drawable drawable, Skin skin) {
        if (drawable == null) return;
        var state = drawable.getConstantState();
        if (state == null) return;
        DrawableContainerState container = selector(drawable);
        if (container != null) {
            if (container.getChildCount() > 4) return;
            for (int i = 0; i < container.getChildCount(); i++) {
                Drawable leaf = container.getChild(i);
                if (leaf == null || selector(leaf) != null) return;
                rememberLeaf(leaf, skin);
            }
        }
        rememberLeaf(drawable, skin);
    }

    private void rememberLeaf(Drawable drawable, Skin skin) {
        var state = drawable.getConstantState();
        if (state == null) return;
        skins.put(state, skin); // Android's resource cache holds ConstantState weakly.
        Object key = key(drawable, state);
        if (key != null) skins.put(key, skin);
    }

    private Object key(Drawable drawable, Drawable.ConstantState state) {
        if (drawable.getClass() == NinePatchDrawable.class) return patchKey.apply(state);
        if (drawable.getClass() == BitmapDrawable.class) return ((BitmapDrawable) drawable).getBitmap();
        return state;
    }

    Skin sourceSkin(Object key) { return skins.get(key); }

    Object sourceKey(Drawable drawable) {
        return drawable == null ? null : key(drawable, drawable.getConstantState());
    }

    Skin match(Drawable drawable) { return match(drawable, null); }

    Skin match(Drawable drawable, Function<Object, Skin> remembered) {
        if (drawable == null || nativeColors.test(drawable)) return null;
        var container = selector(drawable);
        if (container == null) return matchLeaf(drawable, remembered);
        int count = container.getChildCount();
        if (count < 1 || count > 4) return null;
        Skin result = null;
        for (int i = 0; i < count; i++) {
            Drawable leaf = container.getChild(i);
            if (leaf == null || nativeColors.test(leaf) || selector(leaf) != null) return null;
            Skin skin = matchLeaf(leaf, remembered);
            if (skin == null || result != null && result != skin) return null;
            result = skin;
        }
        return result;
    }

    private Skin matchLeaf(Drawable drawable, Function<Object, Skin> remembered) {
        Object key = sourceKey(drawable);
        Skin matched = skins.get(key);
        return matched == null && remembered != null ? remembered.apply(key) : matched;
    }

    static Role foregroundSurface(Skin skin) {
        return switch (skin) {
            case CARD_IN, CARD_NEUTRAL -> Role.BUBBLE_INCOMING;
            case CARD_OUT -> Role.BUBBLE_OUTGOING;
            default -> null; // Payment/envelope labels retain the original foreground and state.
        };
    }

    static void recolor(Drawable drawable, Skin skin, MonetPalette palette) {
        Role role = foregroundSurface(skin);
        if (role != null) {
            int normal = palette.color(role);
            int foreground = palette.color(role == Role.BUBBLE_INCOMING ? Role.ON_BUBBLE_INCOMING : Role.ON_BUBBLE_OUTGOING);
            MonetBackgroundColors.tint(drawable, drawable instanceof StateListDrawable
                    ? stateTint(normal, blendToward(normal, foreground)) : ColorStateList.valueOf(normal));
            return;
        }
        int accent = palette.color(Role.PRIMARY);
        if (skin == Skin.PACKET_ART) {
            // Partial SRC_ATOP retains the original cover lettering, shading and transparency.
            drawable.setColorFilter(new PorterDuffColorFilter(0x48000000 | (accent & 0xffffff), PorterDuff.Mode.SRC_ATOP));
            return;
        }
        int scale = switch (skin) {
            case TRANSFER_ACTIVE, PACKET_SHELL -> 142;
            case TRANSFER_DONE -> 113;
            case TRANSFER_EXPIRED -> 85;
            default -> throw new IllegalArgumentException("Unexpected card skin");
        };
        int normal = darken(accent, scale);
        int pressed = darken(accent, scale * 4 / 5);
        MonetBackgroundColors.tint(drawable, stateTint(normal, pressed));
    }

    private static ColorStateList stateTint(int normal, int pressed) {
        return new ColorStateList(new int[][]{{android.R.attr.state_pressed},
                {android.R.attr.state_focused}, {android.R.attr.state_selected}, {}},
                new int[]{pressed, pressed, pressed, normal});
    }

    private static int blendToward(int base, int foreground) {
        int result = 0xff000000;
        for (int shift = 0; shift < 24; shift += 8)
            result |= ((9 * (base >>> shift & 255) + (foreground >>> shift & 255)) / 10) << shift;
        return result;
    }

    private static int darken(int color, int scale) {
        return 0xff000000 | (((color >>> 16) & 255) * scale / 255 << 16)
                | (((color >>> 8) & 255) * scale / 255 << 8) | ((color & 255) * scale / 255);
    }

    private static DrawableContainerState selector(Drawable drawable) {
        return drawable.getClass() == StateListDrawable.class
                && drawable.getConstantState() instanceof DrawableContainerState state ? state : null;
    }
}
