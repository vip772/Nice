package com.nice.mm.runtime.host.monet;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/** Read-only module chrome colors. Callers retain the lifecycle and content of their own UI. */
public final class MonetUiTheme {
    private static final int PROTECTED_FOREGROUND = 0x7e0f4e43;
    private static final String EXTRA = "com.nice.mm.MONET_UI";
    private static final int VERSION = 1;
    private static final int AUTO = 0, LIGHT = 1, DARK = 2;
    private static final int SURFACES = 1, ACCENTS = 2, TEXT = 4, BUBBLES = 8, BARS = 16;
    private static final int ALL_FLAGS = SURFACES | ACCENTS | TEXT | BUBBLES | BARS;
    private static final Role[] ROLES = Role.values();
    private static final int HEADER = 3;
    private static final int WIRE_SIZE = HEADER + 2 * ROLES.length;
    private record Settings(String source, int seed, int mode, int flags) { }
    private record Publication(Settings settings, Snapshot snapshot, long ticket) { }
    private static volatile Publication published;
    private static long publication;

    private MonetUiTheme() { }

    public static void configure(Application application, Map<String, ?> configuration) {
        requireWorker();
        Settings settings = readSettings(configuration);
        final long ticket;
        final Publication prior;
        synchronized (MonetUiTheme.class) { ticket = ++publication; prior = published; }
        Snapshot next = settings != null && MonetSettings.CUSTOM.equals(settings.source)
                && prior != null && prior.settings.equals(settings)
                ? prior.snapshot : resolve(application, settings);
        synchronized (MonetUiTheme.class) {
            if (ticket != publication) return;
            if (next != null && prior != null && prior.snapshot.equals(next)) next = prior.snapshot;
            published = next == null ? null : new Publication(settings, next, ticket);
        }
    }

    /** Re-resolve changed system resource colors without advancing or replacing the config ticket. */
    public static void refresh(Application application) {
        requireWorker();
        final Publication prior = published;
        if (prior == null || !usesSystem(prior.settings)) return;
        Snapshot next = resolve(application, prior.settings);
        synchronized (MonetUiTheme.class) {
            if (published == prior && publication == prior.ticket && !prior.snapshot.equals(next))
                published = new Publication(prior.settings, next, prior.ticket);
        }
    }

    public static synchronized void clear() {
        publication++;
        published = null;
    }

    public static Snapshot snapshot() {
        Publication value = published;
        return value == null ? null : value.snapshot;
    }

    /** UI owners opt out a label's explicit text color or shader before writing it. */
    public static void protectForeground(View view, boolean protect) {
        if (protect != isForegroundProtected(view)) view.setTag(PROTECTED_FOREGROUND, protect ? Boolean.TRUE : null);
    }

    public static boolean isForegroundProtected(View view) {
        return view.getTag(PROTECTED_FOREGROUND) == Boolean.TRUE;
    }

    public static Colors current(Context context) {
        Snapshot value = snapshot();
        return value == null ? null : value.colorsFor(isNight(context));
    }

    public static int color(Context context, Role role, int fallback) {
        Colors color = current(context);
        return color == null ? fallback : color.color(role, fallback);
    }

    /** Use an existing configuration worker. The result contains neither a Context nor settings. */
    public static Snapshot resolve(Context context, Map<String, ?> configuration) {
        requireWorker();
        return resolve(context, readSettings(configuration));
    }

    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Module theme resolution requires worker");
    }

    private static boolean usesSystem(Settings settings) {
        return settings != null && MonetSettings.SYSTEM.equals(settings.source) && Build.VERSION.SDK_INT >= 31;
    }

    private static Settings readSettings(Map<String, ?> configuration) {
        if (!setting(configuration, MonetSettings.ENABLED)) return null;
        String source = setting(configuration, MonetSettings.SOURCE);
        int seed = MonetPalette.parseSeed(setting(configuration, MonetSettings.SEED));
        int mode = switch (setting(configuration, MonetSettings.MODE)) {
            case MonetSettings.LIGHT -> LIGHT;
            case MonetSettings.DARK -> DARK;
            default -> AUTO;
        };
        int flags = (setting(configuration, MonetSettings.SURFACES) ? SURFACES : 0)
                | (setting(configuration, MonetSettings.ACCENTS) ? ACCENTS : 0)
                | (setting(configuration, MonetSettings.TEXT) ? TEXT : 0)
                | (setting(configuration, MonetSettings.BUBBLES) ? BUBBLES : 0)
                | (setting(configuration, MonetSettings.SYSTEM_BARS) ? BARS : 0);
        return new Settings(source, seed, mode, flags);
    }

    private static Snapshot resolve(Context context, Settings settings) {
        if (settings == null) return null;
        int[] wire = new int[WIRE_SIZE];
        wire[0] = VERSION;
        wire[1] = settings.mode;
        wire[2] = settings.flags;
        for (int night = 0; night <= 1; night++) {
            MonetPalette palette = resolvePalette(context, settings.source, settings.seed, night != 0);
            for (Role role : ROLES) wire[HEADER + night * ROLES.length + role.ordinal()] = palette.color(role);
        }
        return new Snapshot(wire);
    }

    private static MonetPalette resolvePalette(Context context, String source, int seed, boolean dark) {
        if (MonetSettings.SYSTEM.equals(source) && Build.VERSION.SDK_INT >= 31) {
            Resources resources = context.getResources();
            EnumMap<Role, Integer> resolved = new EnumMap<>(Role.class);
            for (Role role : ROLES) {
                String name = MonetPalette.systemColorName(role, dark);
                if (name == null) continue;
                int id = resources.getIdentifier(name, "color", "android");
                if (id == 0) continue;
                try { resolved.put(role, resources.getColor(id, context.getTheme())); }
                catch (Resources.NotFoundException ignored) { /* The seed supplies missing platform roles. */ }
            }
            if (resolved.containsKey(Role.PRIMARY) && resolved.containsKey(Role.SURFACE))
                return MonetPalette.fromSystem(dark, resolved);
        }
        return MonetPalette.custom(seed, dark);
    }

    private static <T> T setting(Map<String, ?> configuration, SettingKey<T> key) {
        Object value = configuration.get(key.id());
        return key.accepts(value) ? key.type().cast(value) : key.defaultValue();
    }

    private static boolean isNight(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Optional decor palette on an existing authorized host launch. Adds only fixed-size colors. */
    public static Intent attach(Intent intent) {
        Snapshot value = snapshot();
        if (value != null) intent.putExtra(EXTRA, value.wire.clone());
        return intent;
    }

    /** Read after HostSession authorization. A malformed or absent extra uses the original theme. */
    public static Snapshot fromIntent(Intent intent) {
        if (intent == null) return null;
        try {
            int[] wire = intent.getIntArrayExtra(EXTRA);
            if (wire == null || wire.length != WIRE_SIZE || wire[0] != VERSION || wire[1] < AUTO
                    || wire[1] > DARK || (wire[2] & ~ALL_FLAGS) != 0) return null;
            for (int i = HEADER; i < wire.length; i++) if ((wire[i] >>> 24) != 255) return null;
            return new Snapshot(wire.clone());
        } catch (RuntimeException malformedExtra) { return null; }
    }

    public static final class Snapshot {
        private final int[] wire;
        private final Colors light, dark;

        private Snapshot(int[] wire) {
            this.wire = wire;
            light = new Colors(wire, false);
            dark = new Colors(wire, true);
        }

        public Colors colorsFor(boolean systemDark) {
            return wire[1] == DARK || (wire[1] == AUTO && systemDark) ? dark : light;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Snapshot theme && Arrays.equals(wire, theme.wire);
        }

        @Override public int hashCode() { return Arrays.hashCode(wire); }
    }

    public static final class Colors {
        private final int[] wire;
        private final boolean dark;
        private final int offset;

        private Colors(int[] wire, boolean dark) {
            this.wire = wire;
            this.dark = dark;
            offset = HEADER + (dark ? ROLES.length : 0);
        }

        public boolean isDark() { return dark; }
        public boolean text() { return has(TEXT); }
        public boolean surfaces() { return has(SURFACES) && text(); }
        public boolean accents() { return has(ACCENTS); }
        public boolean bubbles() { return has(BUBBLES) && text(); }
        public boolean systemBars() { return has(BARS); }
        private boolean has(int flag) { return (wire[2] & flag) != 0; }

        /** Map a module-owned native surface using the same policy as host chrome. */
        public int nativeBackgroundColor(int original) {
            Role role = MonetColorPolicy.role(original, MonetColorPolicy.Use.BACKGROUND,
                    surfaces(), accents(), text(), bubbles());
            return role == null ? original : (original & 0xff000000) | (wire[offset + role.ordinal()] & 0x00ffffff);
        }

        public int color(Role role, int fallback) {
            if ((fallback >>> 24) == 0 || !enabled(role)) return fallback;
            return (fallback & 0xff000000) | (wire[offset + role.ordinal()] & 0x00ffffff);
        }

        private boolean enabled(Role role) {
            return switch (role) {
                case BACKGROUND, SURFACE, SURFACE_VARIANT, DIVIDER -> surfaces();
                case ON_SURFACE, ON_SURFACE_VARIANT -> text();
                case PRIMARY, ON_PRIMARY, PRIMARY_CONTAINER, ON_PRIMARY_CONTAINER, SECONDARY,
                        ON_SECONDARY, SECONDARY_CONTAINER, ON_SECONDARY_CONTAINER, OUTLINE -> accents();
                case BUBBLE_INCOMING, ON_BUBBLE_INCOMING, BUBBLE_OUTGOING, ON_BUBBLE_OUTGOING -> bubbles();
                case STATUS_BAR, NAVIGATION_BAR -> systemBars();
            };
        }
    }

    /** Contrast fallback for an opt-in label on a known opaque surface. */
    public static int readable(int preferred, int original, int surface) {
        return readable(preferred, original, surface, surface);
    }

    public static int readable(int preferred, int original, int surface, int originalSurface) {
        if (preferred == original && surface == originalSurface) return original;
        if ((surface >>> 24) != 255 || (preferred >>> 24) != 255) return original;
        if (MonetPalette.contrast(preferred, surface) >= 4.5) return preferred;
        if (MonetPalette.contrast(original, surface) >= 4.5) return original;
        return MonetPalette.contrast(0xff000000, surface) >= 4.5 ? 0xff000000 : 0xffffffff;
    }
}
