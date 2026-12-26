package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.NinePatch;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer.DrawableContainerState;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.ScaleDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.RotateDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.lang.ref.WeakReference;
import java.lang.ref.ReferenceQueue;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Native UI adapter: bounded journal/queues, weak pages, reversible writes and no idle polling. */
public final class MonetServices implements DeferredCleanup, MonetSurfaceHandoff.Owner {
    private static final int TAG = 0x7e0f4e41;
    static final int TAG_ADAPTER_PARENT = 0x7e0f4e47;
    static final int MAX_VIEWS = 2048;
    static final int MAX_ROOTS = 32;
    private static final int MAX_ADAPTER_PARENTS_PER_WINDOW = 64;
    // Cache superclass-name resolution for the global attach hook without an AndroidX dependency.
    private static final ClassValue<Boolean> RECYCLER_VIEW_TYPES = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            for (Class<?> current = type; current != null; current = current.getSuperclass())
                if (current.getName().equals("androidx.recyclerview.widget.RecyclerView")) return true;
            return false;
        }
    };
    static final int NODES_PER_FRAME = 48;
    static final int MAX_DEPTH = 48;
    static final int MAX_TRAVERSAL = 4096;
    private static final int JOURNAL_BYTES = 4 * 1024 * 1024;
    private static final int STATE_BYTES = 1024;
    private static final int MAX_VISIBLE_BATCH = 384;
    private static final int NATIVE_BYTES = 128;
    private static final int BACKGROUND_BYTES = 1024;
    private static final int MAX_COLOR_STATES = 16;
    private static final int MAX_SELECTOR_STATES = 4;
    private final MonetResources ids;
    private static final String STANDALONE_CHAT_ACTIVITY = "com.tencent.mm.ui.chatting.ChattingUI";
    private static final int TRACE_SURFACE_APP = 1, TRACE_SURFACE_EMOJI = 2, TRACE_SURFACE_WALLET = 3;
    private static final String CHAT_FOOTER_HOST = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter";
    private static final int MAX_CACHED_TYPES = 128;
    private static final String CHAT_RECYCLER = "com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView";
    private static final String HOST_ME_ROOT = "com.tencent.mm.ui.ProfileDispatchTouchEventLayout";

    private enum Property { TEXT, HINT, LINK, NEAT_TEXT, IMAGE, BUTTON, PROGRESS, INDETERMINATE, PROGRESS_BACKGROUND, THUMB, TRACK,
        BACKGROUND_TINT, FOREGROUND_TINT, COMPOUND_TINT }
    private enum NativeColor { SWITCH_OFF, SWITCH_ON, SWITCH_KNOB, ICON, TAB_SELECTED, TAB_UNSELECTED, STATUS_BACKGROUND, NAVIGATION_BACKGROUND, FOOTER_PANEL }
    private record Change(ColorStateList original, ColorStateList applied, MonetPalette palette,
                          MonetColorPolicy.Use use, int effectiveBackground) { }
    private record NativeChange(int original, int applied) { }
    private record ProfileIcon(WeakReference<Drawable> image, ColorFilter original,
                               PorterDuffColorFilter applied, MonetPalette palette) { }
    private static final class Background {
        final Drawable.ConstantState original;
        final WeakReference<Drawable> applied;
        final int nativeColor;
        final Role surfaceRole;
        final int appliedColor;
        final MonetBackgroundColors.Journal colors;
        Background(Drawable.ConstantState original, Drawable applied, int nativeColor, Role surfaceRole) {
            this(original, applied, nativeColor, surfaceRole, null);
        }
        Background(Drawable.ConstantState original, Drawable applied, int nativeColor, Role surfaceRole,
                   MonetBackgroundColors.Journal colors) {
            this.original = original;
            this.applied = new WeakReference<>(applied);
            this.nativeColor = nativeColor;
            this.surfaceRole = surfaceRole;
            this.appliedColor = backgroundColor(applied);
            this.colors = colors;
        }
    }
    private static final class ChromeChange {
        final Method setter;
        final Drawable.ConstantState original;
        final WeakReference<Drawable> applied;
        final int appliedColor;
        ChromeChange(Method setter, Drawable.ConstantState original, Drawable applied) {
            this.setter = setter; this.original = original; this.applied = new WeakReference<>(applied);
            this.appliedColor = backgroundColor(applied);
        }
    }
    private static final class NativeSnapshot {
        final IdentityHashMap<Field, Object> originalFilters = new IdentityHashMap<>(2);
        final IdentityHashMap<Field, Object> appliedFilters = new IdentityHashMap<>(2);
        final EnumMap<NativeColor, Object> charges = new EnumMap<>(NativeColor.class);
        final EnumMap<NativeColor, NativeChange> changes = new EnumMap<>(NativeColor.class);
        final IdentityHashMap<Field, ChromeChange> chrome = new IdentityHashMap<>(3);
        final IdentityHashMap<Field, Object> chromeCharges = new IdentityHashMap<>(3);
        FooterPanelChange footerPanel;
        FooterInputChange footerInput;
    }
    private record FooterInputChange(WeakReference<Drawable> panel, int originalRgb, int appliedRgb,
                                     MonetPalette palette) { }
    // Self-drawn chat footer panel (nt5.p4): the original opaque fills and their palette
    // replacements. Strokes, shadows and alpha belong to Paint objects and stay untouched.
    private record FooterPanelChange(WeakReference<Drawable> panel,
                                     int d, int e, int f, int o, int p,
                                     int nd, int ne, int nf, int no, int np,
                                     int ownedMask, MonetPalette palette, boolean rendererReady) { }

    private static NativeSnapshot nativeState(State state) {
        if (state.nativeColors == null) state.nativeColors = new NativeSnapshot();
        return state.nativeColors;
    }

    private static final class State {
        final WeakReference<MonetServices> owner;
        final CollectedView view;
        final WeakReference<Activity> activity;
        final WeakReference<View> windowRoot;
        final EnumMap<Property, Change> changes = new EnumMap<>(Property.class);
        final EnumMap<Property, Object> colorCharges = new EnumMap<>(Property.class);
        final HashMap<Object, Integer> weights = new HashMap<>();
        NativeSnapshot nativeColors;
        ProfileIcon profileIcon;
        Object profileIconCharge;
        Object entryCharge, backgroundCharge;
        Background background;
        MonetDrawableTheme.Journal shapeBackground, shapeForeground;
        Object shapeBackgroundCharge, shapeForegroundCharge;
        Background chatImage;
        Object chatImageCharge;
        MonetPalette palette;
        int weight, index = -1;
        long retirementPass;
        State(MonetServices owner, View view, Activity activity, View windowRoot) {
            this.owner = new WeakReference<>(owner);
            this.view = new CollectedView(view, owner.collectedViews, this);
            this.activity = new WeakReference<>(activity);
            this.windowRoot = new WeakReference<>(windowRoot);
        }
    }
    private static final class CollectedView extends WeakReference<View> {
        final State state;
        CollectedView(View view, ReferenceQueue<View> queue, State state) {
            super(view, queue);
            this.state = state;
        }
    }
    private static final class Root {
        final WeakReference<View> view, windowRoot;
        final WeakReference<Activity> activity;
        final boolean retiring;
        Root(View view, Activity activity, View windowRoot) {
            this(view, activity, windowRoot, false);
        }
        Root(View view, Activity activity, View windowRoot, boolean retiring) {
            this.view = new WeakReference<>(view);
            this.activity = new WeakReference<>(activity);
            this.windowRoot = new WeakReference<>(windowRoot);
            this.retiring = retiring;
        }
    }
    private static final class Node {
        View view;
        int child = -1;
        boolean chat, revealSurface;
        void set(View view, boolean chat) { set(view, chat, false); }
        void set(View view, boolean chat, boolean revealSurface) {
            this.view = view; this.chat = chat; this.revealSurface = revealSurface; child = -1;
        }
    }
    private static final class RetiredNode {
        WeakReference<View> view;
        int child = -1;
    }
    /** One weak parent per block of 64 child positions. Visible separators do not cost
     * additional roots. If a pending child moves, recheck only the affected parent. */
    private static final class ClippedRun extends WeakReference<View> {
        final int first;
        private int[] identities = new int[4];
        private long pending;

        ClippedRun(ViewGroup parent, int index, View child) {
            super(parent);
            first = index;
            remember(child, index);
        }

        boolean remember(View child, int index) {
            int slot = index - first;
            if (slot < 0 || slot >= Long.SIZE) return false;
            if (slot >= identities.length)
                identities = Arrays.copyOf(identities, Integer.highestOneBit(slot) * 2);
            identities[slot] = System.identityHashCode(child);
            pending |= 1L << slot;
            return true;
        }
    }
    private static final class Bars {
        final WeakReference<Activity> activity;
        final WeakReference<View> decor;
        final WeakReference<Window> window;
        final boolean primary;
        WeakReference<ViewTreeObserver> drawObserver;
        ViewTreeObserver.OnPreDrawListener beforeDraw;
        View.OnLayoutChangeListener resizeListener;
        WeakReference<ViewTreeObserver> scrollObserver;
        ViewTreeObserver.OnScrollChangedListener onScroll;
        ViewTreeObserver.OnGlobalLayoutListener onLayout;
        final ArrayList<WeakReference<View>> clipped = new ArrayList<>();
        final ArrayList<WeakReference<ViewGroup>> adapterParents = new ArrayList<>();
        WeakReference<View> clippedRoot;
        final Rect clipBounds = new Rect();
        boolean clippedOverflow;
        boolean hiddenBranches;
        boolean clipRootScan, clipRootSeen, clippedForScroll, clipScrollSeen;
        WeakReference<ViewGroup> chatList;
        final ArrayList<WeakReference<View>> chatChildren = new ArrayList<>();
        int chatChildCount = -1;
        WeakReference<ViewGroup> layoutChatList;
        WeakReference<View> pendingChatMount;
        boolean chatShown, chatStructureDirty, boundaryDirty, completingPreDraw, mountDrawPending;
        boolean stopped, removed, exitDeferred;
        int waitingViewSlots;
        int status, navigation, appliedStatus, appliedNavigation, originalLightFlags, appliedLightFlags;
        boolean applied, appliedDrawnStatus, appliedDrawnNavigation;
        WeakReference<View> drawnStatusFrame, drawnNavigationFrame;
        MonetPalette palette;
        WindowTemplates templates;
        Bars(Activity activity, View decor) {
            this(activity, decor, activity.getWindow().getDecorView() == decor ? activity.getWindow() : null);
        }
        Bars(Activity activity, View decor, Window window) {
            this.activity = new WeakReference<>(activity);
            this.decor = new WeakReference<>(decor);
            this.window = new WeakReference<>(window);
            this.primary = activity.getWindow().getDecorView() == decor;
        }
    }

    private static final class ExitWatch implements View.OnAttachStateChangeListener {
        final WeakReference<MonetServices> owner;
        final Bars bars; // Bars contains only weak page/window identities, not a strong View.
        boolean listening, detached;
        ExitWatch(MonetServices owner, Bars bars) {
            this.owner = new WeakReference<>(owner); this.bars = bars;
        }
        @Override public void onViewAttachedToWindow(View view) { }
        @Override public void onViewDetachedFromWindow(View view) {
            MonetServices service = owner.get();
            if (service != null) service.exitDetached(this, view);
        }
    }

    private final FeatureContext feature;
    private final Application application;
    private final MonetTrace trace;
    private final com.nice.mm.core.lifecycle.BudgetCache<Object, Boolean> journalBudget;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayList<State> journal = new ArrayList<>();
    private final ReferenceQueue<View> collectedViews = new ReferenceQueue<>();
    private final ArrayList<Bars> windows = new ArrayList<>();
    private final ArrayList<WeakReference<View>> pendingWalletVisibility = new ArrayList<>(4);
    private final ArrayList<WeakReference<View>> pendingEmojiVisibility = new ArrayList<>(4);
    private final ArrayList<WeakReference<View>> pendingAppPanelVisibility = new ArrayList<>(4);
    private final ArrayList<ExitWatch> exitWatches = new ArrayList<>();
    private boolean exitWatchRefused;
    private final ArrayList<WeakReference<Activity>> activeActivities = new ArrayList<>(16);
    private final ArrayDeque<Root> roots = new ArrayDeque<>();
    private final ArrayList<View> visibleBatch = new ArrayList<>(MAX_VISIBLE_BATCH);
    private final ArrayList<Root> batchRoots = new ArrayList<>(MAX_ROOTS);
    private record ShapePlans(MonetDrawableTheme.Plan background, MonetDrawableTheme.Plan foreground) { }
    private final IdentityHashMap<View, ShapePlans> batchShapePlans = new IdentityHashMap<>();
    private final IdentityHashMap<View, Boolean> batchChatPath = new IdentityHashMap<>(MAX_DEPTH);
    private final IdentityHashMap<View, Boolean> batchPanelPath = new IdentityHashMap<>(MAX_DEPTH);
    // Main-thread scratch: bounded by the already recorded direct children; never retains a row.
    private final IdentityHashMap<View, Boolean> previousChatRows = new IdentityHashMap<>();
    private final MonetDrawableTheme drawableTheme = new MonetDrawableTheme();
    private final MonetBackgroundColors backgroundColors;
    // zk.f supplies opaque SRC_ATOP filters and keeps alpha on the drawable. Equality is
    // public SDK API and compares both color and mode; no private-field lookup on the UI thread.
    private final PorterDuffColorFilter voiceCursorFilter = new PorterDuffColorFilter(0xff95ec69, PorterDuff.Mode.SRC_ATOP);
    private final PorterDuffColorFilter[] profileLinkFilters = {
            new PorterDuffColorFilter(0xff576b95, PorterDuff.Mode.SRC_ATOP),
            new PorterDuffColorFilter(0xff7d90a9, PorterDuff.Mode.SRC_ATOP),
            new PorterDuffColorFilter(0xff4c6590, PorterDuff.Mode.SRC_ATOP)};
    private volatile PaletteMapper lightMapper, darkMapper;
    private int invalidating;
    private final class PaletteMapper implements MonetDrawableTheme.Mapper {
        final MonetPalette palette;
        PaletteMapper(MonetPalette palette) { this.palette = palette; }
        @Override public int map(int color) { return mapNativeColor(color, MonetColorPolicy.Use.BACKGROUND, palette); }
        @Override public ColorStateList map(ColorStateList colors) { return MonetServices.this.map(colors, MonetColorPolicy.Use.BACKGROUND, palette); }
        @Override public ColorStateList stroke(ColorStateList colors) { return MonetServices.this.map(colors, MonetColorPolicy.Use.OUTLINE, palette); }
        @Override public ColorStateList ripple(ColorStateList colors) { return MonetServices.this.map(colors, MonetColorPolicy.Use.ACCENT, palette); }
    }
    private PaletteMapper shapeMapper(MonetPalette palette) {
        return palette == dark ? darkMapper : lightMapper;
    }
    private final Node[] traversal = new Node[MAX_DEPTH];
    private final RetiredNode[] retiredTraversal = new RetiredNode[MAX_DEPTH];
    private final Rect batchBounds = new Rect();
    private final IdentityHashMap<Class<?>, Boolean> foreignTypes = new IdentityHashMap<>();
    private final Field stateSpecs, stateColors, neatTextColors, managerParentWindow;
    private final Class<?> windowManagerType;
    private Method globalWindowInstance, globalWindowViews;
    private Class<?> decorWindowType;
    private Field decorWindowField;
    private final Method launcherAccessor;
    private record ProfileSvgAccess(Class<?> type, Field paint) { }
    private final ProfileSvgAccess profileSvg;
    private final Class<?> switchType, iconType, neatType, tabIconType, statusFrameType, edgeStatusFrameType;
    private final Field statusBackground, statusForegroundMode, statusHeight, statusSupported, navigationBackground;
    private final Method statusColorWrite, navigationColorWrite;
    private final Field navigationBottom, navigationLeft, navigationRight, navigationInsets, insetLeft, insetRight, statusPaint;
    private final Field switchOff, switchOn, switchKnob, tabSelectedPaint, tabUnselectedPaint;
    private final Class<?> footerPanelType, footerInputType, chatFooterType, chatAppPanelType, chatEmojiPanelType;
    private Class<?> walletKeyboardType;
    private final Method footerPanelBoundsChanged;
    private final Field footerPanelA, footerPanelB, footerPanelD, footerPanelE, footerPanelF, footerPanelO, footerPanelP, footerPanelQ, footerPanelPaint, footerInputPaint;
    private final Method switchOffSetter, iconColorSetter, iconColorGetter, neatColorSetter, tabIconInit, neatRefresh, neatWrapped;
    private final Field ninePatch;
    private record Templates(Map<Object, Role> backgrounds, Map<Object, Integer> stories, MenuPatch menu,
                             MonetChatSkins skins) { }
    private record MenuPatch(Drawable.ConstantState state, Object key, int fill) {
        boolean matches(Drawable.ConstantState candidate, Object patch) {
            return state == candidate || key != null && key == patch;
        }
    }
    private record TemplateSource(Resources resources, Resources.Theme theme) {
        // Theme.equals/hashCode follow its mutable style key on Android. A resource snapshot
        // belongs to these exact source objects; native applyStyle must not move a map key.
        @Override public boolean equals(Object value) {
            return value instanceof TemplateSource other && resources == other.resources && theme == other.theme;
        }
        @Override public int hashCode() {
            return 31 * System.identityHashCode(resources) + System.identityHashCode(theme);
        }
    }
    private record WindowLoad(Bars owner, TemplateSource source) { }
    private record LoadedWindow(WindowLoad request, Templates templates) { }
    private record WindowTemplates(WeakReference<Resources> resources, WeakReference<Resources.Theme> theme,
                                   boolean themed, long revision, Templates templates) {
        boolean matches(TemplateSource source) {
            return resources.get() == source.resources() && themed == (source.theme() != null)
                    && theme.get() == source.theme();
        }
    }
    private Templates applicationTemplates;
    // Previously proved native resource identities survive selector clones and resource reloads.
    // One weak index and one existing reservation cover ALL roles, not an extra cache per page.
    private static final int BUBBLE_SOURCE_BYTES = MAX_VIEWS * 256;
    private enum SourceKind {
        UNKNOWN, INCOMING(Role.BUBBLE_INCOMING), OUTGOING(Role.BUBBLE_OUTGOING),
        SURFACE(Role.SURFACE), STORY(Role.BACKGROUND), STORY_LIGHT(255), STORY_DARK(25),
        CARD_IN(MonetChatSkins.Skin.CARD_IN), CARD_OUT(MonetChatSkins.Skin.CARD_OUT),
        CARD_NEUTRAL(MonetChatSkins.Skin.CARD_NEUTRAL), TRANSFER_ACTIVE(MonetChatSkins.Skin.TRANSFER_ACTIVE),
        TRANSFER_DONE(MonetChatSkins.Skin.TRANSFER_DONE), TRANSFER_EXPIRED(MonetChatSkins.Skin.TRANSFER_EXPIRED),
        PACKET_SHELL(MonetChatSkins.Skin.PACKET_SHELL);
        final Role role;
        final Integer storyTop;
        final MonetChatSkins.Skin skin;
        SourceKind() { role = null; storyTop = null; skin = null; }
        SourceKind(Role value) { role = value; storyTop = null; skin = null; }
        SourceKind(int value) { role = null; storyTop = value; skin = null; }
        SourceKind(MonetChatSkins.Skin value) { role = null; storyTop = null; skin = value; }
        static SourceKind background(Role role) {
            return switch (role) {
                case BUBBLE_INCOMING -> INCOMING;
                case BUBBLE_OUTGOING -> OUTGOING;
                case BACKGROUND -> STORY;
                case SURFACE -> SURFACE;
                default -> UNKNOWN;
            };
        }
        static SourceKind card(MonetChatSkins.Skin skin) {
            return switch (skin) {
                case CARD_IN -> CARD_IN; case CARD_OUT -> CARD_OUT; case CARD_NEUTRAL -> CARD_NEUTRAL;
                case TRANSFER_ACTIVE -> TRANSFER_ACTIVE; case TRANSFER_DONE -> TRANSFER_DONE;
                case TRANSFER_EXPIRED -> TRANSFER_EXPIRED; case PACKET_SHELL -> PACKET_SHELL;
                case PACKET_ART -> UNKNOWN; // Artwork keeps its separate exact-resource guard.
            };
        }
    }
    private final Map<Object, SourceKind> bubblePatchRoles = new java.util.WeakHashMap<>();
    private final java.util.function.Function<Object, MonetChatSkins.Skin> cachedSkin = this::cachedSkin;
    private Object bubbleSourcesCharge;

    private final java.util.WeakHashMap<Drawable, Boolean> packetArtwork = new java.util.WeakHashMap<>();
    private int hostMode;
    private final Method chatFallback, actionBarColor;
    private final Class<?> actionBarContainer;
    private final Field[] chromeFields;
    private final Method[] chromeSetters;
    private final boolean surfaces, accents, text, bubbles, systemBars;
    private record PaletteSettings(String source, String mode, int seed) { }
    private record ResolvedPalette(PaletteSettings settings, MonetPalette light, MonetPalette dark) { }
    private static volatile MonetServices installed;
    private volatile ResolvedPalette requestedPalette;
    private ResolvedPalette currentPalette;
    private final Runnable applyPalette = this::applyRequestedPalette;
    // Main-thread state. One task snapshots at most the 16 registered windows.
    private boolean palettePending, systemSamplePending;
    private long resourceRevision, loadedResourceRevision;
    private volatile MonetPalette light, dark;
    private volatile boolean closed, cleaned;
    private boolean retirementPending, retirementDirty, drawingBatch;
    private Bars batchWindow;
    private Root retiringRoot;
    private int retiredDepth;
    private long retirementPass;
    private int retirementCursor = -1;
    private int writing, cleanupIndex, retainedBytes, reportedLimits, chromeVisits;
    private volatile Throwable cleanupFailure;
    private final Runnable retirement = this::retireOffWindow;
    private final Runnable cleanupFrame = this::drainCleanup;

    private MonetServices(FeatureContext feature, Application application) throws Exception {
        this.feature = feature;
        this.application = application;
        ids = new MonetResources(feature.requireHostCapability(HostCapability.MONET_COLORS));
        trace = MonetTrace.open(application);
        for (int i = 0; i < MAX_DEPTH; i++) {
            traversal[i] = new Node();
            retiredTraversal[i] = new RetiredNode();
        }
        journalBudget = feature.cache();
        surfaces = feature.setting(MonetSettings.SURFACES);
        accents = feature.setting(MonetSettings.ACCENTS);
        text = feature.setting(MonetSettings.TEXT);
        bubbles = feature.setting(MonetSettings.BUBBLES);
        systemBars = feature.setting(MonetSettings.SYSTEM_BARS);
        PaletteSettings settings = new PaletteSettings(feature.setting(MonetSettings.SOURCE),
                feature.setting(MonetSettings.MODE), MonetPalette.parseSeed(feature.setting(MonetSettings.SEED)));
        // Exact stable platform fields are resolved once on the control worker. Unknown layouts fail closed.
        windowManagerType = Class.forName("android.view.WindowManagerImpl", false, View.class.getClassLoader());
        managerParentWindow = field(windowManagerType, "mParentWindow");
        if (managerParentWindow.getType() != Window.class) throw new NoSuchFieldException("WindowManagerImpl.mParentWindow");
        resolveWindowDiscovery();
        stateSpecs = ColorStateList.class.getDeclaredField("mStateSpecs");
        stateColors = ColorStateList.class.getDeclaredField("mColors");
        stateSpecs.setAccessible(true);
        stateColors.setAccessible(true);
        Class<?> launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, application.getClassLoader());
        launcherAccessor = launcher.getDeclaredMethod("getInstance");
        launcherAccessor.setAccessible(true);
        switchType = Class.forName("com.tencent.mm.ui.widget.MMSwitchBtn", false, application.getClassLoader());
        iconType = Class.forName("com.tencent.mm.ui.widget.imageview.WeImageView", false, application.getClassLoader());
        neatType = Class.forName("com.tencent.neattextview.textview.view.NeatTextView", false, application.getClassLoader());
        tabIconType = Class.forName("com.tencent.mm.ui.TabIconView", false, application.getClassLoader());
        neatTextColors = field(neatType, "i");
        neatRefresh = neatType.getDeclaredMethod("m");
        neatWrapped = neatType.getMethod("getWrappedTextView");
        switchOff = field(switchType, "B"); switchOn = field(switchType, "C"); switchKnob = field(switchType, "D");
        tabSelectedPaint = field(tabIconType, "m"); tabUnselectedPaint = field(tabIconType, "n");
        // ChatFooter.E: use only the selected generation's self-drawn fill, never stroke or shadow.
        footerPanelType = Class.forName(ids.modern ? "iu5.z4" : "nt5.p4", false, application.getClassLoader());
        if (!Drawable.class.isAssignableFrom(footerPanelType)) throw new NoSuchFieldException("Native footer panel drawable contract");
        footerPanelBoundsChanged = footerPanelType.getDeclaredMethod("onBoundsChange", Rect.class);
        footerPanelBoundsChanged.setAccessible(true);
        if (footerPanelBoundsChanged.getReturnType() != void.class)
            throw new NoSuchMethodException("Native footer panel bounds render contract");
        footerPanelA = footerPanelType.getDeclaredField("a"); footerPanelB = footerPanelType.getDeclaredField("b");
        footerPanelD = footerPanelType.getDeclaredField(ids.modern ? "g" : "d");
        footerPanelE = footerPanelType.getDeclaredField(ids.modern ? "h" : "e");
        footerPanelF = footerPanelType.getDeclaredField(ids.modern ? "i" : "f");
        footerPanelO = footerPanelType.getDeclaredField(ids.modern ? "j" : "o");
        footerPanelP = footerPanelType.getDeclaredField(ids.modern ? "k" : "p");
        footerPanelQ = footerPanelType.getDeclaredField(ids.modern ? "l" : "q");
        for (Field f : new Field[]{footerPanelA, footerPanelB, footerPanelD, footerPanelE, footerPanelF, footerPanelO, footerPanelP, footerPanelQ})
            f.setAccessible(true);
        if (footerPanelA.getType() != boolean.class || footerPanelB.getType() != boolean.class
                || footerPanelD.getType() != int.class || footerPanelE.getType() != int.class
                || footerPanelF.getType() != int.class || footerPanelO.getType() != int.class
                || footerPanelP.getType() != int.class || footerPanelQ.getType() != int.class)
            throw new NoSuchFieldException("Native footer panel color field contract");
        footerPanelPaint = footerPanelType.getDeclaredField(ids.modern ? "n" : "g"); footerPanelPaint.setAccessible(true);
        footerInputType = Class.forName(ids.modern ? "iu5.x4" : "e0.v1", false, application.getClassLoader());
        footerInputPaint = footerInputType.getDeclaredField("c"); footerInputPaint.setAccessible(true);
        if (!Drawable.class.isAssignableFrom(footerInputType) || footerPanelPaint.getType() != Paint.class
                || footerInputPaint.getType() != Paint.class)
            throw new NoSuchFieldException("Native footer fill paint contract");
        chatFooterType = Class.forName(CHAT_FOOTER_HOST, false, application.getClassLoader());
        chatAppPanelType = Class.forName("com.tencent.mm.pluginsdk.ui.chat.AppPanel", false, application.getClassLoader());
        chatEmojiPanelType = Class.forName("com.tencent.mm.pluginsdk.ui.ChatFooterPanel", false, application.getClassLoader());
        Field appPanelField = chatFooterType.getDeclaredField("h");
        Method appPanelVisibility = chatFooterType.getDeclaredMethod("setAppPanelVisible", int.class);
        Method emojiPanelVisibility = chatEmojiPanelType.getDeclaredMethod("setVisibility", int.class);
        if (!View.class.isAssignableFrom(chatAppPanelType) || !View.class.isAssignableFrom(chatEmojiPanelType)
                || appPanelField.getType() != chatAppPanelType || appPanelVisibility.getReturnType() != void.class
                || emojiPanelVisibility.getReturnType() != void.class
                || java.lang.reflect.Modifier.isStatic(appPanelVisibility.getModifiers())
                || java.lang.reflect.Modifier.isStatic(emojiPanelVisibility.getModifiers()))
            throw new NoSuchMethodException("Native chat panel visibility contract");
        switchOffSetter = switchType.getDeclaredMethod("setOffColor", int.class);
        iconColorSetter = iconType.getMethod("setIconColor", int.class);
        iconColorGetter = iconType.getMethod("getIconColor");
        neatColorSetter = neatType.getMethod("setTextColor", int.class);
        tabIconInit = tabIconType.getDeclaredMethod("a", int.class, int.class, int.class, boolean.class);
        if (!View.class.isAssignableFrom(switchType) || !ImageView.class.isAssignableFrom(iconType)
                || !View.class.isAssignableFrom(neatType) || !ImageView.class.isAssignableFrom(tabIconType)
                || switchOff.getType() != int.class || switchOn.getType() != int.class || switchKnob.getType() != int.class
                || neatTextColors.getType() != ColorStateList.class || tabSelectedPaint.getType() != Paint.class
                || tabUnselectedPaint.getType() != Paint.class || iconColorGetter.getReturnType() != int.class)
            throw new NoSuchFieldException("Native color field contract");
        for (Method method : new Method[]{switchOffSetter, iconColorSetter, neatColorSetter, tabIconInit, neatRefresh})
            if (method.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(method.getModifiers()))
                throw new NoSuchMethodException("Native color method contract");
        Class<?> chat = Class.forName(ids.modern ? "com.tencent.mm.ui.chatting.component.a3"
                : "com.tencent.mm.ui.chatting.component.v2", false, application.getClassLoader());
        chatFallback = chat.getDeclaredMethod(ids.modern ? "B0" : "A0", int.class);
        Class<?> controller = Class.forName(ids.modern ? "com.tencent.mm.ui.la" : "com.tencent.mm.ui.ha",
                false, application.getClassLoader());
        actionBarColor = controller.getDeclaredMethod(ids.modern ? "o0" : "p0", int.class);
        for (Method color : new Method[]{chatFallback, actionBarColor})
            if (color.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(color.getModifiers()))
                throw new NoSuchMethodException("Native background color method contract");
        actionBarContainer = Class.forName("androidx.appcompat.widget.ActionBarContainer", false, application.getClassLoader());
        chromeFields = new Field[]{field(actionBarContainer, "h"), field(actionBarContainer, "i"), field(actionBarContainer, "m")};
        chromeSetters = new Method[]{actionBarContainer.getMethod("setPrimaryBackground", Drawable.class),
                actionBarContainer.getMethod("setStackedBackground", Drawable.class),
                actionBarContainer.getMethod("setSplitBackground", Drawable.class)};
        for (int i=0; i<chromeFields.length; i++)
            if (chromeFields[i].getType() != Drawable.class || chromeSetters[i].getReturnType() != void.class)
                throw new NoSuchFieldException("Native ActionBarContainer native drawable contract");
        statusFrameType = Class.forName("com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout", false, application.getClassLoader());
        edgeStatusFrameType = Class.forName("com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout", false, application.getClassLoader());
        if (edgeStatusFrameType.getSuperclass() != statusFrameType)
            throw new NoSuchFieldException("Native edge status bar parent");
        navigationBackground = field(edgeStatusFrameType, "C");
        navigationColorWrite = edgeStatusFrameType.getDeclaredMethod("setNavigationBarBackgroundColor", int.class);
        if (navigationBackground.getType() != int.class
                || java.lang.reflect.Modifier.isStatic(navigationBackground.getModifiers())
                || navigationColorWrite.getReturnType() != void.class
                || java.lang.reflect.Modifier.isStatic(navigationColorWrite.getModifiers()))
            throw new NoSuchFieldException("Native drawn navigation bar contract");
        navigationBottom = field(edgeStatusFrameType, "y");
        navigationLeft = field(edgeStatusFrameType, "z");
        navigationRight = field(edgeStatusFrameType, "A");
        navigationInsets = field(edgeStatusFrameType, "B");
        insetLeft = field(navigationInsets.getType(), "a");
        insetRight = field(navigationInsets.getType(), "c");
        statusPaint = field(statusFrameType, "g");
        for (Field dimension : new Field[]{navigationBottom, navigationLeft, navigationRight, insetLeft, insetRight}) {
            if (dimension.getType() != int.class || java.lang.reflect.Modifier.isStatic(dimension.getModifiers()))
                throw new NoSuchFieldException("Native navigation geometry contract");
        }
        if (!android.graphics.Paint.class.isAssignableFrom(statusPaint.getType())
                || java.lang.reflect.Modifier.isStatic(statusPaint.getModifiers())
                || java.lang.reflect.Modifier.isStatic(navigationInsets.getModifiers()))
            throw new NoSuchFieldException("Native navigation painter contract");
        statusBackground = field(statusFrameType, "i");
        statusForegroundMode = field(statusFrameType, "n");
        statusHeight = field(statusFrameType, "h");
        statusSupported = field(statusFrameType, "v");
        statusColorWrite = statusFrameType.getDeclaredMethod("T", int.class, boolean.class, boolean.class);
        if (!ViewGroup.class.isAssignableFrom(statusFrameType) || statusBackground.getType() != int.class
                || statusForegroundMode.getType() != boolean.class || statusHeight.getType() != int.class
                || statusSupported.getType() != boolean.class || !java.lang.reflect.Modifier.isStatic(statusSupported.getModifiers())
                || statusColorWrite.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(statusColorWrite.getModifiers()))
            throw new NoSuchFieldException("Native drawn status bar contract");
        profileSvg = (accents || bubbles) && text ? resolveProfileSvg() : null;
        ninePatch = resolveNinePatchField();
        backgroundColors = new MonetBackgroundColors(feature::report);
        applicationTemplates = loadTemplates(source(application));
        hostMode = application.getResources().getConfiguration().uiMode;

        currentPalette = requestedPalette = resolvePalettes(settings);
        light = currentPalette.light();
        dark = currentPalette.dark();
        lightMapper = new PaletteMapper(light); darkMapper = new PaletteMapper(dark);
    }

    public static void install(FeatureContext feature, Application application) throws Exception {
        MonetServices owner = new MonetServices(feature, application);
        feature.own(owner);
        owner.start();
        installed = owner;
    }
    /** Called by the host control worker after applying the validated configuration. */
    public static void configurePalette(Application application, Map<String, Object> config) {
        MonetServices owner = installed;
        if (owner == null || owner.application != application || !owner.active()) return;
        PaletteSettings settings = new PaletteSettings((String) config.get(MonetSettings.SOURCE.id()),
                (String) config.get(MonetSettings.MODE.id()), MonetPalette.parseSeed((String) config.get(MonetSettings.SEED.id())));
        if (!settings.equals(owner.requestedPalette.settings())) owner.publishPalette(owner.resolvePalettes(settings));
    }
    private synchronized void publishPalette(ResolvedPalette palette) {
        if (!active()) return;
        requestedPalette = palette;
        main.removeCallbacks(applyPalette);
        main.post(applyPalette);
    }
    private void applyRequestedPalette() {
        if (!active()) return;
        ResolvedPalette next = requestedPalette;
        if (next == currentPalette) return;
        currentPalette = next;
        if (!light.equals(next.light())) { light = next.light(); lightMapper = new PaletteMapper(light); }
        if (!dark.equals(next.dark())) { dark = next.dark(); darkMapper = new PaletteMapper(dark); }
        for (Bars owner : List.copyOf(windows)) {
            View root = owner.decor.get();
            if (validRegisteredWindow(owner.activity.get(), root)) enqueue(root, owner);
        }
    }

    /** Copy native template colours, never another feature's temporary theme result. */
    public static ColorStateList nativeTextColors(TextView view) {
        ColorStateList current = view.getTextColors();
        if (view.getTag(TAG) instanceof State state) {
            MonetServices owner = state.owner.get();
            Change change = state.changes.get(Property.TEXT);
            if (owner != null && owner.active() && change != null && current == change.applied())
                return change.original();
        }
        return current;
    }

    /** Return only temporary foreground mappings before an explicit colour owner captures them. */
    public static void releaseForeground(View view) {
        if (!onMain() || !(view.getTag(TAG) instanceof State state)) return;
        MonetServices owner = state.owner.get();
        if (owner == null || !owner.active()) return;
        owner.writing++;
        try {
            for (Property property : new Property[]{Property.NEAT_TEXT, Property.TEXT, Property.LINK}) {
                Change change = state.changes.get(property);
                if (change == null) continue;
                if (owner.read(view, property) == change.applied()) owner.write(view, property, change.original());
                owner.forgetColor(state, property);
            }
        } finally { owner.writing--; }
    }

    /** Rejoin the existing dirty-view queue after the explicit owner has restored its baseline. */
    public static void refreshForeground(View view) {
        MonetServices owner = installed;
        if (onMain() && owner != null && owner.active()) owner.refresh(view);
    }

    private boolean active() { return !closed && feature.isActive(); }

    private void start() throws Exception {
        Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) { traceWindow("created", a); }
            @Override public void onActivityStarted(Activity a) {
                traceWindow("started", a);
                if (active() && eligible(a)) rememberActiveActivity(a);
                activatePage(a);
            }
            @Override public void onActivityResumed(Activity a) {
                traceWindow("resumed", a);
                if (active() && eligible(a)) {
                    rememberActiveActivity(a);
                    activatePage(a);
                    requestPalette(true);
                }
            }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) {
                traceWindow("stopped", a);
                if (active() && onMain()) cancelDraw(a);
            }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                traceWindow("destroyed", a);
                if (active()) {
                    forget(a);
                    activeActivities.removeIf(reference -> reference.get() == null || reference.get() == a);
                }
            }
        };
        feature.listen(() -> {
            application.registerActivityLifecycleCallbacks(lifecycle);
            return () -> application.unregisterActivityLifecycleCallbacks(lifecycle);
        });
        ComponentCallbacks configuration = new ComponentCallbacks() {
            @Override public void onConfigurationChanged(Configuration c) {
                if (!active()) return;
                // A window resize can reload native resources without a resume or a palette
                // change. Reapply the current palette at the next traversal of each live root.
                if (onMain()) requestResourceRefresh();
                else postPaletteCompletion(MonetServices.this::requestResourceRefresh);
            }
            @Override public void onLowMemory() { }
        };
        feature.listen(() -> {
            application.registerComponentCallbacks(configuration);
            return () -> application.unregisterComponentCallbacks(configuration);
        });
        installWindowHooks();
        installActivityWindowObservations();
        if (surfaces || accents || text || bubbles) installWalletKeyboardVisibilityObservations();
        if (surfaces || accents || text || bubbles) installChatPanelVisibilityObservations();
        if (bubbles && text) installBubbleResourceObservation();
        feature.modify(ViewGroup.class.getDeclaredMethod("attachViewToParent", View.class, int.class, ViewGroup.LayoutParams.class), call -> {
            Object result = call.proceed();
            if (writing != 0 || !active() || !onMain() || !(call.receiver() instanceof ViewGroup list)
                    || !(call.argument(0) instanceof View child)) return result;
            if (adapterParent(list) && !isChatListType(list) && !chatPanelHost(list)) {
                // RecyclerView/AdapterView recycling bypasses onViewAdded. Prefer the weak owner tag for
                // parents discovered in a registered visible window; untagged attached rows use
                // the bounded registered-window fallback below (including initial mounts).
                Bars owner = adapterParentOwner(list);
                // The bounded weak registry is only a fast path. If its 64-parent/window quota is
                // full, resolve this visible adapter against the already-registered root on demand;
                // never silently drop a rebind at the cap. Reject detached/foreign rows before
                // the rare root-registry fallback to keep ordinary recycling work minimal.
                if (owner == null && child.isAttachedToWindow() && list.isShown() && !foreignNode(child))
                    owner = windowFor(list);
                if (owner != null && !owner.stopped && child.isAttachedToWindow() && !foreignNode(child)) {
                    rememberAdapterParent(owner, list);
                    enqueue(child, owner);
                }
                return result;
            }
            boolean chatList = isChatListType(list);
            if (!chatList && !chatPanelHost(list)) return result;
            Bars owner = windowFor(list); // Never infer a window from a cached child.
            if (owner != null && !owner.stopped && inChat(list) && !foreign(list)) {
                if (chatList) {
                    if (!canPaintChangedRows(owner, list) || child.getParent() != list || !enqueue(child, owner)) {
                        if (owner.layoutChatList == null || owner.layoutChatList.get() != list)
                            owner.layoutChatList = new WeakReference<>(list);
                        owner.chatStructureDirty = true;
                        enqueue(list, owner); // A new/hidden list still needs its structural pass.
                    }
                } else if (!foreign(child) && child.isAttachedToWindow()) {
                    enqueue(child, owner); // AdapterView reuses children without onViewAdded.
                }
            }
            return result;
        });
        Method draw = ViewTreeObserver.class.getDeclaredMethod("dispatchOnDraw");
        if (draw.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(draw.getModifiers()))
            throw new NoSuchMethodException("ViewTreeObserver draw completion contract");
        feature.modify(draw, call -> {
            Object result = call.proceed(); // AOSP records display lists only after all native OnDraw listeners.
            if (call.receiver() instanceof ViewTreeObserver observer) completeDraw(observer, true);
            return result;
        });
        // A prebuilt row subtree is processed as a unit on the next draw of its own window.
        feature.modify(ViewGroup.class.getDeclaredMethod("onViewAdded", View.class), call -> {
            Object result = call.proceed();
            if (writing == 0 && active() && onMain() && call.argument(0) instanceof View child) {
                refresh(child);
                markChatMount(child);
            }
            return result;
        });
        feature.modify(ViewGroup.class.getDeclaredMethod("onViewRemoved", View.class), call -> {
            Object result = call.proceed();
            if (writing == 0 && active() && onMain() && call.receiver() instanceof View parent
                    && call.argument(0) instanceof View child) {
                if (ownedState(child) != null || child instanceof ViewGroup) {
                    Bars owner = retirementWindowFor(parent);
                    if (owner != null) scheduleRetirement(child, owner);
                }
            }
            return result;
        });
        installSetter(TextView.class, "setTextColor", int.class, Property.TEXT);
        installSetter(TextView.class, "setTextColor", ColorStateList.class, Property.TEXT);
        installSetter(TextView.class, "setLinkTextColor", int.class, Property.LINK);
        installSetter(TextView.class, "setLinkTextColor", ColorStateList.class, Property.LINK);
        installSetter(View.class, "setBackgroundTintList", ColorStateList.class, Property.BACKGROUND_TINT);
        installSetter(View.class, "setForegroundTintList", ColorStateList.class, Property.FOREGROUND_TINT);
        installSetter(TextView.class, "setCompoundDrawableTintList", ColorStateList.class, Property.COMPOUND_TINT);
        installSetter(TextView.class, "setHintTextColor", int.class, Property.HINT);
        installSetter(TextView.class, "setHintTextColor", ColorStateList.class, Property.HINT);
        installSetter(ImageView.class, "setImageTintList", ColorStateList.class, Property.IMAGE);
        installSetter(CompoundButton.class, "setButtonTintList", ColorStateList.class, Property.BUTTON);
        installSetter(ProgressBar.class, "setIndeterminateTintList", ColorStateList.class, Property.INDETERMINATE);
        installSetter(ProgressBar.class, "setProgressTintList", ColorStateList.class, Property.PROGRESS);
        installSetter(ProgressBar.class, "setProgressBackgroundTintList", ColorStateList.class, Property.PROGRESS_BACKGROUND);
        installSetter(SeekBar.class, "setThumbTintList", ColorStateList.class, Property.THUMB);
        installSetter(Switch.class, "setThumbTintList", ColorStateList.class, Property.THUMB);
        installSetter(Switch.class, "setTrackTintList", ColorStateList.class, Property.TRACK);
        // AOSP setBackground/setBackgroundResource reach setBackgroundDrawable. Color writes may
        // mutate the existing ColorDrawable in place. Both share the success hook with immersive.
        feature.after(View.class.getDeclaredMethod("setBackgroundDrawable", Drawable.class), call -> {
            if (call.receiver() instanceof View view) backgroundWritten(view);
        });
        feature.after(View.class.getDeclaredMethod("setBackgroundColor", int.class), call -> {
            if (call.receiver() instanceof View view) backgroundWritten(view);
        });
        feature.modify(View.class.getDeclaredMethod("setForeground", Drawable.class), call -> {
            Object result = call.proceed();
            if (call.receiver() instanceof View view && active() && onMain() && writing == 0
                    && view.isAttachedToWindow() && (ownedState(view) != null
                    || shapePlan(view.getForeground(), null, palette(view)) != null)) refresh(view);
            return result;
        });
        feature.modify(Drawable.class.getDeclaredMethod("invalidateSelf"), call -> {
            // This nesting guard belongs to the main-thread journal. A background media
            // callback must never suppress a concurrent main-thread color invalidation.
            if (writing != 0 || !onMain() || !active() || invalidating != 0) return call.proceed();
            invalidating++;
            Object result;
            try { result = call.proceed(); } finally { invalidating--; }
            if (active() && writing == 0 && call.receiver() instanceof Drawable drawable)
                drawableInvalidated(drawable);
            return result;
        });
        feature.after(ImageView.class.getDeclaredMethod("setImageDrawable", Drawable.class), call -> imageContentWritten(call.receiver()));
        feature.after(ImageView.class.getDeclaredMethod("setImageBitmap", android.graphics.Bitmap.class), call -> imageContentWritten(call.receiver()));
        feature.after(ImageView.class.getDeclaredMethod("setImageResource", int.class), call -> imageContentWritten(call.receiver()));
        installTabSelectionObservation();
        if (bubbles && text) {
            installChatLayoutObservation();
            installPreDrawCompletionObservation();
            feature.after(View.class.getDeclaredMethod("setBackgroundResource", int.class), this::backgroundResourceWritten);
        }
        installNativeControlHooks();
        main.post(feature.guard(() -> {
            try {
                Object current = launcherAccessor.invoke(null);
                if (current instanceof Activity activity && eligible(activity)
                        && windowFor(activity.getWindow().getDecorView()) == null) refreshPage(activity);
            } catch (ReflectiveOperationException failure) { feature.report(failure); }
            discoverRegisteredWindows();
        }));
    }

    private void imageContentWritten(Object receiver) {
        if (writing == 0 && active() && onMain() && receiver instanceof ImageView image
                && image.isAttachedToWindow()) {
            traceView(MonetTrace.NATIVE, "image_write", image, null);
            State state = ownedState(image);
            if (state != null && (state.profileIcon != null || state.chatImage != null || state.changes.containsKey(Property.IMAGE)
                    || state.nativeColors != null && state.nativeColors.changes.containsKey(NativeColor.ICON))) refresh(image);
            else if (profileIconCandidate(image) || voiceCursorCandidate(image) || surfaces && text && isChatCanvas(image) && image.getDrawable() instanceof ColorDrawable
                    || propertyAllowed(image, Property.IMAGE)
                    && mayMap(image.getImageTintList(), MonetColorPolicy.Use.ACCENT, palette(image))) refresh(image);
        }
    }

    private void backgroundResourceWritten(com.nice.mm.core.feature.FeatureInvocation call) {
        if (!active() || !onMain() || writing != 0 || !(call.receiver() instanceof View view)
                || !(call.argument(0) instanceof Integer id)) return;
        if (isTextBubble(view)) {
            Role role = bubbleResourceRole(id);
            if (role != null) rememberBubbleSource(view, view.getBackground(), role);
            else return;
            if (view.isAttachedToWindow()) refresh(view);
            return;
        }
        if (!(view instanceof ImageView) || view.getId() != ids.packetFront
                || !packetLayer(view) || !MonetChatSkins.isArtworkResource(id, ids.modern)) return;
        // The platform has already resolved the resource; do not load or retain the artwork here.
        Drawable drawable = view.getBackground();
        if (drawable == null || drawable.getConstantState() == null) return;
        if (packetArtwork.size() >= MAX_VIEWS) packetArtwork.clear();
        packetArtwork.put(drawable, Boolean.TRUE);
        refresh(view);
    }
    private static TemplateSource source(Context context) {
        return new TemplateSource(context.getResources(), context.getTheme());
    }
    private Templates loadTemplates(TemplateSource source) {
        return new Templates(loadTrustedBackgrounds(source), surfaces && text ? loadStoryPatches(source) : Map.of(),
                surfaces && text ? loadMenuPatch(source) : null,
                bubbles && text ? new MonetChatSkins(source.resources(), source.theme(), this::patchKey,
                        backgroundColors::nativeColors, ids.modern) : null);
    }
    private static TemplateSource windowSource(Activity activity, View decor, TemplateSource app) {
        TemplateSource root = source(decor.getContext());
        TemplateSource page = source(activity);
        return root.resources() == app.resources() && page.resources() != app.resources() ? page : root;
    }
    private Templates templates(View view) {
        Bars owner = batchWindow != null ? batchWindow : windowFor(view);
        WindowTemplates window = owner == null ? null : owner.templates;
        if (window != null && window.resources().get() == view.getResources() && window.templates() != null)
            return window.templates();
        return applicationTemplates;
    }

    private void installChatLayoutObservation() throws Exception {
        // 3180's ScrollControlRecyclerView inherits this declaration. Success means that
        // RecyclerView has laid out and bound the children for the upcoming draw.
        Class<?> type = Class.forName(CHAT_RECYCLER, false, application.getClassLoader());
        if (!ViewGroup.class.isAssignableFrom(type)) throw new NoSuchMethodException(CHAT_RECYCLER);
        Method layout = type.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class);
        if (layout.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(layout.getModifiers()))
            throw new NoSuchMethodException("ChattingRecyclerView layout contract");
        feature.after(layout, call -> {
            if (active() && onMain() && writing == 0 && call.receiver() instanceof ViewGroup list)
                applyChatLayout(list);
        });
    }

    private void installPreDrawCompletionObservation() throws Exception {
        // AOSP dispatch returns only after the complete listener snapshot. Listeners added by
        // later native callbacks are otherwise deferred to the next frame.
        Method dispatch = ViewTreeObserver.class.getDeclaredMethod("dispatchOnPreDraw");
        if (dispatch.getReturnType() != boolean.class || java.lang.reflect.Modifier.isStatic(dispatch.getModifiers()))
            throw new NoSuchMethodException("ViewTreeObserver pre-draw completion contract");
        feature.after(dispatch, this::completePreDraw);
    }

    private void completePreDraw(com.nice.mm.core.feature.FeatureInvocation call) {
        if (Boolean.FALSE.equals(call.result()) && call.receiver() instanceof ViewTreeObserver observer)
            completeDraw(observer, false);
    }

    private void markChatMount(View child) {
        if ((!bubbles && !surfaces) || !text || !child.isAttachedToWindow() || foreign(child)) return;
        if (!bubbles && child instanceof ViewGroup group && isChatListType(group)) return;
        Bars owner = resolveWindow(child);
        if (owner == null || owner.stopped) return;
        View decor = owner.decor.get();
        View ancestor = child.getParent() instanceof View parent ? parent : null;
        for (int depth = 0; ancestor != null && depth < MAX_DEPTH; depth++) {
            if (ancestor instanceof ViewGroup group && isChatListType(group) && inChat(group)) {
                if (!bubbles) return; // Surface-only footer discovery never probes message rows.
                if (owner.layoutChatList != null && owner.layoutChatList.get() == group && batchChatList(group, decor)) return;
                child = group; // A new parent list is the identity hint, not another walk of the row subtree.
                break;
            }
            if (ancestor == decor) break;
            ancestor = ancestor.getParent() instanceof View parent ? parent : null;
        }
        if (!(child instanceof ViewGroup)) return;
        rememberChatMount(owner, child);
    }

    private void rememberChatMount(Bars owner, View child) {
        View decor = owner.decor.get();
        if (decor == null || owner.stopped || owner.removed) return;
        View previous = owner.pendingChatMount == null ? null : owner.pendingChatMount.get();
        // One weak event hint per existing window, not a scan from each onViewAdded hook.
        // Cached ChattingUILayout can contain the list under clipped entry ancestors.
        View mounted = previous != null && withinWindow(previous, decor)
                ? commonRoot(previous, child, decor) : child;
        owner.pendingChatMount = new WeakReference<>(mounted);
        owner.mountDrawPending = true;
    }

    /** Preserve a known native fill's Footer route if its dirty root merges into a clipped ancestor. */
    private void markFooterSurfaceWrite(View view, Bars owner) {
        if (!surfaces || !text || (view.getId() != ids.footerButton && view.getId() != ids.footerInput)
                || !isChatFooterPanel(view, view.getBackground())) return;
        View footer = view;
        for (int depth = 0; footer != null && depth < MAX_DEPTH; depth++) {
            if (chatFooterSurfaceRoot(footer)) {
                // Reuse the one-shot mount hint and its existing probe/path/traversal budgets.
                rememberChatMount(owner, footer);
                return;
            }
            footer = footer.getParent() instanceof View parent ? parent : null;
        }
    }

    private void completeDraw(ViewTreeObserver observer, boolean afterNativeDraw) {
        if (!active() || !onMain() || writing != 0 || drawingBatch) return;
        for (Bars owner : windows) {
            View decor = owner.decor.get();
            if (owner.stopped || decor == null || decor.getViewTreeObserver() != observer) continue;
            ViewGroup chat = owner.layoutChatList == null ? null : owner.layoutChatList.get();
            boolean shown = chat != null && chat.getRootView() == decor && chat.isShown();
            boolean entered = shown && !owner.chatShown;
            owner.chatShown = shown;
            // Refused batches remain queued but cannot turn clean frames into polling.
            View mounted = afterNativeDraw && owner.mountDrawPending && owner.pendingChatMount != null ? owner.pendingChatMount.get() : null;
            if (afterNativeDraw) owner.mountDrawPending = false;
            // One native draw completion belongs to a mount; a refused retained hint alone
            // never retries clean frames. Native OnDraw may late-write the just-mounted subtree.
            if (!entered && !owner.boundaryDirty && owner.beforeDraw == null && mounted == null) return;
            owner.completingPreDraw = true;
            try {
                if (entered || shown && owner.chatStructureDirty && owner.boundaryDirty) enqueue(chat, owner);
                if (mounted != null && mounted.isShown() && mounted.getRootView() == decor) enqueue(mounted, owner);
                owner.boundaryDirty = false;
                removeDraw(owner);
                consumeWindow(owner, false);
            } catch (RuntimeException failure) { feature.report(failure); }
            finally { owner.completingPreDraw = false; }
            return;
        }
    }

    private void installChatPanelVisibilityObservations() throws Exception {
        feature.after(chatFooterType.getDeclaredMethod("setAppPanelVisible", int.class), call -> {
            if (!(call.receiver() instanceof View footer)) return;
            int visibility = call.argument(0) instanceof Integer value ? value : -1;
            int flags = trace == null ? 0 : (active() ? 1 : 0) | (writing == 0 ? 2 : 0) | (onMain() ? 4 : 0)
                    | (footer.isAttachedToWindow() ? 8 : 0) | (inChat(footer) ? 16 : 0) | (!foreign(footer) ? 32 : 0);
            traceSurface("visibility_callback", TRACE_SURFACE_APP, footer, visibility, flags);
            if (!active() || writing != 0 || !onMain() || visibility != View.VISIBLE
                    || !footer.isAttachedToWindow() || !inChat(footer) || foreign(footer)) return;
            View panel = footer.findViewById(ids.appPanel);
            if (panel != null && chatAppPanelType.isInstance(panel) && panel.getVisibility() == View.VISIBLE) {
                traceSurface("visible_accepted", TRACE_SURFACE_APP, panel, visibility, flags);
                rememberPendingAppPanel(panel);
                refresh(panel);
            }
        });
        feature.after(chatEmojiPanelType.getDeclaredMethod("setVisibility", int.class), call -> {
            if (!(call.receiver() instanceof View panel)) return;
            int visibility = call.argument(0) instanceof Integer value ? value : -1;
            int flags = trace == null ? 0 : (active() ? 1 : 0) | (writing == 0 ? 2 : 0) | (onMain() ? 4 : 0)
                    | (panel.isAttachedToWindow() ? 8 : 0) | (inChat(panel) ? 16 : 0) | (!foreign(panel) ? 32 : 0);
            traceSurface("visibility_callback", TRACE_SURFACE_EMOJI, panel, visibility, flags);
            if (!active() || writing != 0 || !onMain() || visibility != View.VISIBLE
                    || !chatEmojiPanelType.isInstance(panel) || !panel.isAttachedToWindow()
                    || !inChat(panel) || foreign(panel)) return;
            traceSurface("visible_accepted", TRACE_SURFACE_EMOJI, panel, visibility, flags);
            rememberPendingEmoji(panel);
            refresh(panel);
        });
    }

    private void installBubbleResourceObservation() throws Exception {
        Class<?> body = Class.forName("com.tencent.mm.ui.widget.MMNeat7extView", false, application.getClassLoader());
        if (!neatType.isAssignableFrom(body)) throw new NoSuchMethodException("Native text bubble class contract");
        feature.after(body.getDeclaredConstructor(Context.class, android.util.AttributeSet.class), call -> {
            if (!active() || !(call.receiver() instanceof View view) || !isTextBubble(view)
                    || !(call.argument(1) instanceof android.util.AttributeSet attributes)) return;
            // ul/w7 XML constructors do not traverse kw5.g.r. Read the explicit attribute,
            // not a guessed style/color; no TypedArray allocation or resource decode here.
            int id = attributes.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "background", 0);
            Role role = bubbleResourceRole(id);
            if (role != null) rememberBubbleSource(view, view.getBackground(), role);
        });
        Class<?> loader = Class.forName(ids.modern ? "fx5.g" : "kw5.g", false, application.getClassLoader());
        Method method = loader.getDeclaredMethod("r", Context.class, View.class, String.class, String.class, int.class);
        if (method.getReturnType() != Drawable.class || !java.lang.reflect.Modifier.isFinal(method.getModifiers())
                || java.lang.reflect.Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException("Native X2C background loader contract");
        feature.after(method, call -> {
            if (!active() || !(call.argument(1) instanceof View view) || !isTextBubble(view)
                    || !(call.result() instanceof Drawable drawable)) return;
            Role role;
            if (Integer.valueOf(ids.incoming).equals(call.argument(4)) && "@drawable/chatfrom_bg".equals(call.argument(3)))
                role = Role.BUBBLE_INCOMING;
            else if (Integer.valueOf(ids.outgoing).equals(call.argument(4)) && "@drawable/chatto_bg".equals(call.argument(3)))
                role = Role.BUBBLE_OUTGOING;
            else return;
            rememberBubbleSource(view, drawable, role);
        });
    }
    private boolean isTextBubble(View view) {
        return view.getId() == ids.textBubble
                && view.getClass().getName().equals("com.tencent.mm.ui.widget.MMNeat7extView");
    }
    private static boolean bubbleRole(Role role) {
        return role == Role.BUBBLE_INCOMING || role == Role.BUBBLE_OUTGOING;
    }
    private Role bubbleResourceRole(int id) {
        if (id == ids.incoming || id == ids.incomingLight || id == ids.incomingDark) return Role.BUBBLE_INCOMING;
        if (id == ids.outgoing || id == ids.outgoingLight || id == ids.outgoingDark) return Role.BUBBLE_OUTGOING;
        return null;
    }
    private Object bubblePatch(Drawable drawable) {
        if (drawable == null || backgroundColors.filter(drawable) != null) return null;
        DrawableContainerState selector = selectorState(drawable);
        if (selector != null) {
            if (selector.getChildCount() != 1) return null;
            drawable = selector.getChild(0);
        }
        if (drawable == null || drawable.getClass() != NinePatchDrawable.class || backgroundColors.filter(drawable) != null) return null;
        return patchKey(drawable.getConstantState());
    }
    private void rememberBubbleSource(View view, Drawable drawable, Role role) {
        if (!active() || !isTextBubble(view) || !bubbleRole(role)) return;
        rememberSource(bubblePatch(drawable), SourceKind.background(role));
    }
    private void rememberSource(Object key, SourceKind kind) {
        if (key == null || kind == null || !active()) return;
        synchronized (bubblePatchRoles) {
            if (!active()) return;
            SourceKind previous = bubblePatchRoles.get(key);
            if (previous != null) {
                if (previous != kind) bubblePatchRoles.put(key, SourceKind.UNKNOWN);
                return;
            }
            if (bubblePatchRoles.size() >= MAX_VIEWS) return;
            // This same fixed reservation covers bubbles, profile bands and card leaves.
            // It is inside the existing 4MiB journal, charged only on a proved native source.
            if (bubbleSourcesCharge == null) {
                Object reservation = new Object();
                try { journalBudget.put(reservation, Boolean.TRUE, BUBBLE_SOURCE_BYTES); }
                catch (Exception failure) { reportLimit(Limit.CACHE); return; }
                bubbleSourcesCharge = reservation;
            }
            bubblePatchRoles.put(key, kind);
        }
    }
    private SourceKind rememberedSource(Object key) {
        synchronized (bubblePatchRoles) { return key == null ? null : bubblePatchRoles.get(key); }
    }
    private static SourceKind mergeSource(SourceKind first, SourceKind next) {
        return first == null ? next : next == null || first == next ? first : SourceKind.UNKNOWN;
    }
    private static SourceKind templateSource(Object key, Templates templates) {
        if (key == null || templates == null) return null;
        Role background = templates.backgrounds().get(key);
        Integer top = templates.stories().get(key);
        MonetChatSkins.Skin skin = templates.skins() == null ? null : templates.skins().sourceSkin(key);
        SourceKind kind = background == null ? null : SourceKind.background(background);
        kind = mergeSource(kind, top == null ? null : top == 255 ? SourceKind.STORY_LIGHT : SourceKind.STORY_DARK);
        return mergeSource(kind, skin == null ? null : SourceKind.card(skin));
    }
    private SourceKind checkedSource(Object key, Templates templates) {
        SourceKind known = rememberedSource(key);
        SourceKind current = templateSource(key, templates);
        if (templates != applicationTemplates) current = mergeSource(current, templateSource(key, applicationTemplates));
        if (known == SourceKind.UNKNOWN || current == SourceKind.UNKNOWN
                || known != null && current != null && known != current) {
            rememberSource(key, SourceKind.UNKNOWN);
            return SourceKind.UNKNOWN;
        }
        return known;
    }
    private SourceKind rememberedBackground(Drawable drawable, Templates templates) {
        if (drawable == null || backgroundColors.filter(drawable) != null) return null;
        if (drawable.getClass() == NinePatchDrawable.class) return checkedSource(patchKey(drawable.getConstantState()), templates);
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null || selector.getChildCount() < 1 || selector.getChildCount() > MAX_SELECTOR_STATES) return null;
        SourceKind result = null;
        boolean consistent = true;
        for (int i = 0; i < selector.getChildCount(); i++) {
            Drawable child = selector.getChild(i);
            if (child == null || child.getClass() != NinePatchDrawable.class || backgroundColors.filter(child) != null) return null;
            SourceKind kind = checkedSource(patchKey(child.getConstantState()), templates);
            if (kind == SourceKind.UNKNOWN) return SourceKind.UNKNOWN;
            if (kind == null || result != null && kind != result) consistent = false;
            if (result == null && kind != null) result = kind;
        }
        return consistent ? result : null;
    }
    private boolean sourceConflict(Drawable drawable, Templates templates) {
        if (drawable == null) return false;
        if (drawable.getClass() == NinePatchDrawable.class)
            return checkedSource(patchKey(drawable.getConstantState()), templates) == SourceKind.UNKNOWN;
        if (drawable.getClass() == BitmapDrawable.class)
            return checkedSource(((BitmapDrawable) drawable).getBitmap(), templates) == SourceKind.UNKNOWN;
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null || selector.getChildCount() > MAX_SELECTOR_STATES) return false;
        for (int i = 0; i < selector.getChildCount(); i++) {
            Drawable child = selector.getChild(i);
            Object key = child != null && child.getClass() == NinePatchDrawable.class ? patchKey(child.getConstantState())
                    : child != null && child.getClass() == BitmapDrawable.class ? ((BitmapDrawable) child).getBitmap() : null;
            if (key != null && checkedSource(key, templates) == SourceKind.UNKNOWN) return true;
        }
        return false;
    }

    private void rememberBackgroundSource(View view, Drawable drawable, Role role) {
        if (bubbleRole(role) && !isTextBubble(view) || role == Role.BACKGROUND && !isStoryList(view)) return;
        SourceKind kind = SourceKind.background(role);
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null) rememberSource(bubblePatch(drawable), kind);
        else for (int i = 0; i < selector.getChildCount(); i++)
            rememberSource(bubblePatch(selector.getChild(i)), kind);
    }
    private MonetChatSkins.Skin cachedSkin(Object key) {
        SourceKind source = rememberedSource(key);
        return source == null ? null : source.skin;
    }
    private void rememberCard(Drawable drawable, MonetChatSkins.Skin skin, MonetChatSkins templates) {
        DrawableContainerState selector = selectorState(drawable);
        SourceKind kind = SourceKind.card(skin);
        if (selector == null) rememberSource(templates.sourceKey(drawable), kind);
        else for (int i = 0; i < selector.getChildCount(); i++)
            rememberSource(templates.sourceKey(selector.getChild(i)), kind);
    }
    private void installActivityWindowObservations() throws Exception {
        String launcher = "com.tencent.mm.ui.LauncherUI";
        observeActivityWindow(launcher, "onMultiWindowModeChanged", boolean.class);
        observeActivityWindow(launcher, "onConfigurationChanged", Configuration.class);
        observeActivityWindow(STANDALONE_CHAT_ACTIVITY, "onConfigurationChanged", Configuration.class);
        observeActivityWindow("com.tencent.mm.plugin.profile.ui.ContactInfoUI", "onConfigurationChanged", Configuration.class);
    }

    private void installWalletKeyboardVisibilityObservations() throws Exception {
        Class<?> keyboardType = Class.forName("com.tencent.mm.wallet_core.keyboard.WcPayKeyboard", false,
                application.getClassLoader());
        walletKeyboardType = keyboardType;
        if (!View.class.isAssignableFrom(keyboardType))
            throw new NoSuchMethodException("Native WcPayKeyboard View contract");
        Method visibility = View.class.getDeclaredMethod("setVisibility", int.class);
        if (visibility.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(visibility.getModifiers()))
            throw new NoSuchMethodException("AOSP View.setVisibility(I)V contract");
        feature.after(visibility, this::walletDescendantVisibilityChanged);
        for (String name : ids.modern ? new String[]{"s", "t"} : new String[]{"u", "v"}) {
            Method show = keyboardType.getDeclaredMethod(name);
            if (show.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(show.getModifiers()))
                throw new NoSuchMethodException("Native WcPayKeyboard." + name + "()V contract");
            feature.after(show, call -> {
                if (!(call.receiver() instanceof View keyboard)) return;
                int flags = trace == null ? 0 : (active() ? 1 : 0) | (onMain() ? 2 : 0) | (writing == 0 ? 4 : 0)
                        | (keyboard.isAttachedToWindow() ? 8 : 0) | (keyboard.isShown() ? 16 : 0)
                        | (!foreign(keyboard) ? 32 : 0);
                traceSurface("visibility_callback_" + name, TRACE_SURFACE_WALLET, keyboard, 1, flags);
                enqueueVisibleWallet(keyboard, keyboardType, "visible_accepted_" + name);
            });
        }
        // The animated shell can return before its child is shown. In 8080 t() shows the
        // child directly and cz5.d.onAnimationStart is empty with no keyboard reference.
        installWalletAnimationStartObservation(keyboardType, ids.modern ? "cz5.e" : "gy5.e", "onAnimationStart",
                android.animation.Animator.class, "d", "e");
        if (!ids.modern) installWalletAnimationStartObservation(keyboardType, "gy5.j", "onAnimationStart",
                android.view.animation.Animation.class, null, "b");
    }
    private void installWalletAnimationStartObservation(Class<?> keyboardType, String listenerName, String methodName,
                                                        Class<?> parameter, String bridgeFieldName, String keyboardFieldName) throws Exception {
        Class<?> listenerType = Class.forName(listenerName, false, application.getClassLoader());
        Method started = listenerType.getDeclaredMethod(methodName, parameter);
        if (started.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(started.getModifiers()))
            throw new NoSuchMethodException("Native " + listenerName + "." + methodName + " contract");
        Field bridge = bridgeFieldName == null ? null : listenerType.getDeclaredField(bridgeFieldName);
        Class<?> ownerType = bridge == null ? listenerType : bridge.getType();
        Field keyboard = ownerType.getDeclaredField(keyboardFieldName);
        if (keyboard.getType() != keyboardType) throw new NoSuchFieldException("Native " + listenerName + " keyboard owner contract");
        if (bridge != null) bridge.setAccessible(true);
        keyboard.setAccessible(true);
        feature.after(started, call -> {
            try {
                Object owner = bridge == null ? call.receiver() : bridge.get(call.receiver());
                enqueueVisibleWallet(keyboard.get(owner), keyboardType, "animation_visible_" + listenerName.replace('.', '_'));
            } catch (IllegalAccessException failure) { feature.report(failure); }
        });
    }
    private void enqueueVisibleWallet(Object candidate, Class<?> keyboardType, String event) {
        if (!active() || !onMain() || writing != 0 || !keyboardType.isInstance(candidate)
                || !(candidate instanceof View keyboard) || !keyboard.isAttachedToWindow()
                || !keyboard.isShown() || foreign(keyboard)) return;
        Bars owner = windowFor(keyboard);
        if (owner != null && !owner.stopped) {
            if (event.startsWith("visible_accepted_")) rememberPendingWallet(keyboard);
            traceSurface(event, TRACE_SURFACE_WALLET, keyboard, 1,
                    (active() ? 1 : 0) | (onMain() ? 2 : 0) | (writing == 0 ? 4 : 0)
                            | (keyboard.isAttachedToWindow() ? 8 : 0) | (keyboard.isShown() ? 16 : 0)
                            | (!foreign(keyboard) ? 32 : 0));
            enqueue(keyboard, owner);
        }
    }

    private void rememberPendingWallet(View keyboard) {
        pendingWalletVisibility.removeIf(reference -> reference.get() == null || reference.get() == keyboard);
        if (pendingWalletVisibility.size() >= MAX_ROOTS) pendingWalletVisibility.remove(0);
        pendingWalletVisibility.add(new WeakReference<>(keyboard));
    }

    /** Catch the actual inner keyboard visibility write, which can occur after the u()/v() shell callback. */
    private void walletDescendantVisibilityChanged(com.nice.mm.core.feature.FeatureInvocation call) {
        if (!active() || writing != 0 || !onMain()
                || !(call.receiver() instanceof View changed) || !(call.argument(0) instanceof Integer visibility)) return;
        // These two panel roots have stricter, chat-only admission in their own hooks.
        if (visibility == View.VISIBLE && !chatEmojiPanelType.isInstance(changed)
                && !chatAppPanelType.isInstance(changed) && changed.isAttachedToWindow() && changed.isShown()) {
            // The shared visibility adapter excludes redundant VISIBLE setters. A true reveal
            // under a still-hidden ancestor is covered when that ancestor is shown.
            Bars owner = windowFor(changed);
            if (owner != null && !owner.stopped && !foreign(changed)
                    && (owner.hiddenBranches || insidePendingPanel(pendingEmojiVisibility, changed)
                            || insidePendingPanel(pendingAppPanelVisibility, changed))) enqueue(changed, owner);
        } else if (visibility != View.VISIBLE) {
            forgetPanel(pendingEmojiVisibility, changed);
            forgetPanel(pendingAppPanelVisibility, changed);
        }
        if (pendingWalletVisibility.isEmpty()) return;
        for (var iterator = pendingWalletVisibility.iterator(); iterator.hasNext();) {
            View keyboard = iterator.next().get();
            if (keyboard == null || !keyboard.isAttachedToWindow()) { iterator.remove(); continue; }
            if (changed == keyboard) {
                if (visibility != View.VISIBLE) iterator.remove();
                continue;
            }
            if (visibility != View.VISIBLE || !changed.isShown() || foreign(changed)
                    || !withinWindow(changed, keyboard)) continue;
            Bars owner = windowFor(keyboard);
            if (owner != null && !owner.stopped) enqueue(keyboard, owner);
            iterator.remove();
        }
    }

    /**
     * A native emoji panel can reveal its initially hidden page descendants after the panel's
     * own VISIBLE callback. Keep only weak references to currently visible, exact chat panels;
     * their real descendant VISIBLE writes re-enter the same bounded window queue.
     */
    private void rememberPendingEmoji(View panel) {
        pendingEmojiVisibility.removeIf(reference -> reference.get() == null || reference.get() == panel);
        if (pendingEmojiVisibility.size() >= MAX_ROOTS) pendingEmojiVisibility.remove(0);
        pendingEmojiVisibility.add(new WeakReference<>(panel));
    }
    private void rememberPendingAppPanel(View panel) {
        pendingAppPanelVisibility.removeIf(reference -> reference.get() == null || reference.get() == panel);
        if (pendingAppPanelVisibility.size() >= MAX_ROOTS) pendingAppPanelVisibility.remove(0);
        pendingAppPanelVisibility.add(new WeakReference<>(panel));
    }

    private static void forgetPanel(ArrayList<WeakReference<View>> panels, View changed) {
        for (int i = panels.size() - 1; i >= 0; i--) {
            View panel = panels.get(i).get();
            if (panel == null || panel == changed) panels.remove(i);
        }
    }
    private boolean insidePendingPanel(ArrayList<WeakReference<View>> panels, View changed) {
        for (int i = panels.size() - 1; i >= 0; i--) {
            View panel = panels.get(i).get();
            if (panel == null || !panel.isAttachedToWindow() || !panel.isShown()) panels.remove(i);
            else if (changed != panel && withinWindow(changed, panel) && inChat(panel)
                    && (chatEmojiPanelType.isInstance(panel)
                        || panel.getId() == ids.appPanel && chatAppPanelType.isInstance(panel))) return true;
        }
        return false;
    }
    private void observeActivityWindow(String name, String callback, Class<?> parameter) throws Exception {
        Class<?> type = Class.forName(name, false, application.getClassLoader());
        Method method = type.getDeclaredMethod(callback, parameter);
        if (!Activity.class.isAssignableFrom(type) || method.getReturnType() != void.class
                || java.lang.reflect.Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException(name + "." + callback);
        feature.after(method, call -> {
            if (!active() || !onMain() || !(call.receiver() instanceof Activity activity) || !eligible(activity)) return;
            View decor = activity.getWindow().peekDecorView();
            traceWindow(callback, activity);
            requestResourceRefresh();
            // A successful callback for this exact visible native window is authoritative,
            // unlike a background/chrome write elsewhere in the process. No fake lifecycle.
            if (decor != null && decor.isAttachedToWindow() && decor.isShown()) refreshPage(activity, true);
        });
    }

    private boolean consumeWindow(Bars owner, boolean nativeLayout) {
        if (drawingBatch) return false;
        View decor = owner.decor.get();
        ViewGroup chat = owner.layoutChatList == null ? null : owner.layoutChatList.get();
        boolean visible = chat != null && decor != null && chat.getRootView() == decor && chat.isShown();
        boolean changed = visible && chatChildrenChanged(owner, chat);
        boolean admitted = true;
        if (visible && (changed || owner.chatStructureDirty)) {
            if (!canPaintChangedRows(owner, chat) || !enqueueNewChatRows(owner, chat)) {
                // A new mount, reveal or refused incremental root keeps the whole-list path.
                owner.chatStructureDirty = true;
                admitted = enqueue(chat, owner, false);
            }
        }
        if (nativeLayout && (decor == null || chat == null || !hasPendingChatRoot(decor, chat))) {
            // Only removals/reordering: retire without scheduling a color replay.
            if (changed && admitted) recordChatChildren(owner, chat);
            return false;
        }
        owner.boundaryDirty = false;
        boolean success = drawBatch(owner);
        ViewGroup mounted = owner.layoutChatList == null ? null : owner.layoutChatList.get();
        if (success && mounted != null && mounted.getRootView() == decor && mounted.isShown()
                && (mounted != chat || admitted)) {
            if (mounted != chat || changed) recordChatChildren(owner, mounted);
            owner.chatStructureDirty = false;
        }
        return success;
    }

    private void recordChatChildren(Bars owner, ViewGroup list) {
        retireChatChildren(owner, list);
        rememberChatChildren(owner, list);
    }

    private void retireChatChildren(Bars owner, ViewGroup list) {
        for (WeakReference<View> reference : owner.chatChildren) {
            View previous = reference.get();
            if (previous != null && previous.getParent() != list) scheduleRetirement(previous, owner);
        }
    }

    private static boolean adapterParent(ViewGroup view) {
        return view instanceof AdapterView<?> || RECYCLER_VIEW_TYPES.get(view.getClass());
    }
    private void rememberAdapterParent(Bars owner, ViewGroup parent) {
        Object tag = parent.getTag(TAG_ADAPTER_PARENT);
        if (tag instanceof WeakReference<?> reference && reference.get() == owner) return;
        // Once this window's fixed lifetime index is full, overflowing adapters always use the
        // registered-window fallback; do not rescan all 64 weak entries on every recycled row.
        if (owner.adapterParents.size() >= MAX_ADAPTER_PARENTS_PER_WINDOW) return;
        for (var iterator = owner.adapterParents.iterator(); iterator.hasNext();) {
            ViewGroup prior = iterator.next().get();
            if (prior == null) iterator.remove();
            else if (prior == parent) {
                parent.setTag(TAG_ADAPTER_PARENT, new WeakReference<>(owner));
                return;
            }
        }
        if (owner.adapterParents.size() >= MAX_ADAPTER_PARENTS_PER_WINDOW) return;
        parent.setTag(TAG_ADAPTER_PARENT, new WeakReference<>(owner));
        owner.adapterParents.add(new WeakReference<>(parent));
    }
    private Bars adapterParentOwner(ViewGroup parent) {
        Object tag = parent.getTag(TAG_ADAPTER_PARENT);
        if (!(tag instanceof WeakReference<?> reference) || !(reference.get() instanceof Bars owner)) return null;
        View decor = owner.decor.get();
        if (owner.stopped || owner.removed || decor == null || parent.getRootView() != decor
                || !validRegisteredWindow(owner.activity.get(), decor)) {
            parent.setTag(TAG_ADAPTER_PARENT, null);
            return null;
        }
        return owner;
    }
    private static void clearAdapterParents(Bars owner) {
        for (WeakReference<ViewGroup> reference : owner.adapterParents) {
            ViewGroup parent = reference.get();
            if (parent == null) continue;
            Object tag = parent.getTag(TAG_ADAPTER_PARENT);
            if (tag instanceof WeakReference<?> ownerReference && ownerReference.get() == owner)
                parent.setTag(TAG_ADAPTER_PARENT, null);
        }
        owner.adapterParents.clear();
    }
    private static boolean isChatListType(ViewGroup list) {
        for (Class<?> type = list.getClass(); type != null; type = type.getSuperclass())
            if (type.getName().equals(CHAT_RECYCLER)) return true;
        return false;
    }

    private void applyChatLayout(ViewGroup list) {
        if (!list.isAttachedToWindow() || !inChat(list) || foreign(list)) return;
        Bars owner = resolveWindow(list);
        if (owner == null || owner.stopped) return;
        if (owner.layoutChatList == null || owner.layoutChatList.get() != list) {
            owner.layoutChatList = new WeakReference<>(list);
            owner.chatStructureDirty = true;
        }
        boolean shown = list.isShown();
        if (shown && !owner.chatShown) owner.chatStructureDirty = true;
        owner.chatShown = shown;
        if (!shown) return;
        // Consume the same bounded queue as the draw boundary, only if it covers the list.
        if (consumeWindow(owner, true)) {
            // Successful native layout has already bound and prepared this mount's complete
            // window batch. Later native writes carry their own dirty roots; a clean draw
            // must not replay all rows merely because their onViewAdded happened in layout.
            owner.mountDrawPending = false;
            owner.pendingChatMount = null;
            removeDraw(owner);
        }
    }

    private boolean canPaintChangedRows(Bars owner, ViewGroup list) {
        return owner.chatShown && list.isShown() && !owner.chatStructureDirty && !owner.mountDrawPending
                && (owner.pendingChatMount == null || owner.pendingChatMount.get() == null)
                && owner.layoutChatList != null && owner.layoutChatList.get() == list
                && owner.chatList != null && owner.chatList.get() == list
                && owner.chatChildCount >= 0 && owner.chatChildCount <= MAX_VISIBLE_BATCH
                && list.getChildCount() <= MAX_VISIBLE_BATCH;
    }

    private boolean enqueueNewChatRows(Bars owner, ViewGroup list) {
        try {
            for (WeakReference<View> reference : owner.chatChildren) {
                View row = reference.get();
                if (row != null) previousChatRows.put(row, Boolean.TRUE);
            }
            for (int index = 0, count = list.getChildCount(); index < count; index++) {
                View row = list.getChildAt(index);
                if (row != null && !previousChatRows.containsKey(row) && !enqueue(row, owner, false)) return false;
            }
            return true;
        } finally { previousChatRows.clear(); }
    }

    private boolean chatChildrenChanged(Bars owner, ViewGroup list) {
        if (owner.chatList == null || owner.chatList.get() != list || owner.chatChildCount != list.getChildCount()) return true;
        if (owner.chatChildCount > MAX_VISIBLE_BATCH) return true;
        for (int index = 0; index < owner.chatChildCount; index++)
            if (owner.chatChildren.get(index).get() != list.getChildAt(index)) return true;
        return false;
    }

    private void rememberChatChildren(Bars owner, ViewGroup list) {
        if (owner.chatList == null || owner.chatList.get() != list) {
            owner.chatChildren.clear();
            owner.chatList = new WeakReference<>(list);
        }
        int count = list.getChildCount();
        owner.chatChildCount = count;
        if (count > MAX_VISIBLE_BATCH) { owner.chatChildren.clear(); return; }
        for (int index = 0; index < count; index++) {
            View child = list.getChildAt(index);
            if (index == owner.chatChildren.size()) owner.chatChildren.add(new WeakReference<>(child));
            else if (owner.chatChildren.get(index).get() != child) owner.chatChildren.set(index, new WeakReference<>(child));
        }
        while (owner.chatChildren.size() > count) owner.chatChildren.remove(owner.chatChildren.size() - 1);
    }

    private boolean hasPendingChatRoot(View decor, View list) {
        for (Root root : roots) {
            if (root.retiring || root.windowRoot.get() != decor) continue;
            View dirty = root.view.get();
            if (dirty != null && (withinWindow(dirty, list) || withinWindow(list, dirty))) return true;
        }
        return false;
    }


    private void installNativeControlHooks() throws Exception {
        feature.modify(switchOffSetter, call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof View view)) return call.proceed();
            State state = ownedState(view);
            if (state == null) {
                Object result = call.proceed();
                if (view.isAttachedToWindow() && accents && colorCandidate(view)) refresh(view);
                return result;
            }
            if (!ownsWindow(view, state) || foreign(view)) return call.proceed();
            int original = (Integer) call.argument(0);
            int mapped = accents ? palette(view).color(Role.OUTLINE) : original;
            if (mapped != original && !chargeNative(state, NativeColor.SWITCH_OFF)) return call.proceed();
            if (mapped != original) call.argument(0, mapped);
            Object result = call.proceed();
            if (mapped != original) nativeState(state).changes.put(NativeColor.SWITCH_OFF, new NativeChange(original, mapped));
            else discardNative(state, NativeColor.SWITCH_OFF);
            return result;
        });
        feature.modify(switchType.getDeclaredMethod("setEnabled", boolean.class), call -> {
            Object result = call.proceed();
            if (writing == 0 && onMain() && active() && call.receiver() instanceof View view) {
                State state = ownedState(view);
                if (state != null && ownsWindow(view, state) && !foreign(view)) applyNative(view, state, palette(view));
                else if (state == null && view.isAttachedToWindow() && colorCandidate(view)) refresh(view);
            }
            return result;
        });
        feature.modify(iconColorSetter, call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof ImageView view)) return call.proceed();
            State state = ownedState(view);
            if (state == null) {
                Object result = call.proceed();
                if (view.isAttachedToWindow() && colorCandidate(view)) refresh(view);
                return result;
            }
            if (!ownsWindow(view, state) || foreign(view)) return call.proceed();
            int original = (Integer) call.argument(0);
            int mapped = rasterImage(view) ? original : mapNativeColor(original, MonetColorPolicy.Use.ACCENT, palette(view));
            if (mapped != original && !chargeNative(state, NativeColor.ICON)) return call.proceed();
            if (mapped != original) call.argument(0, mapped);
            Object result = call.proceed();
            if (mapped != original) nativeState(state).changes.put(NativeColor.ICON, new NativeChange(original, mapped));
            else discardNative(state, NativeColor.ICON);
            return result;
        });
        feature.modify(neatColorSetter, call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof View view)) return call.proceed();
            State state = ownedState(view);
            if (state == null) {
                Object result = call.proceed();
                if (view.isAttachedToWindow() && textCandidate(readNeat(view), palette(view))) refresh(view);
                return result;
            }
            if (MonetUiTheme.isForegroundProtected(view)) { forgetColor(state, Property.NEAT_TEXT); return call.proceed(); }
            if (!ownsWindow(view, state) || foreign(view)) return call.proceed();
            Object input = call.argument(0);
            Change previous = state.changes.get(Property.NEAT_TEXT);
            ColorStateList original = originalInput(input, previous);
            MonetPalette currentPalette = palette(view);
            MonetColorPolicy.Use currentUse = use(view, state, Property.NEAT_TEXT);
            int background = effectiveBackground(view, currentPalette);
            ColorStateList mapped = reusableMapping(previous, original, currentUse, currentPalette, background)
                    ? previous.applied() : mapForView(original, currentUse, currentPalette, background);
            if (mapped == original || !chargeColor(state, Property.NEAT_TEXT, mapped)) {
                Object result = call.proceed();
                state.changes.remove(Property.NEAT_TEXT); releaseColorCharge(state, Property.NEAT_TEXT);
                return result;
            }
            call.argument(0, mapped.getDefaultColor());
            ColorStateList before = readNeat(view);
            writing++;
            Object result;
            try { result = call.proceed(); }
            catch (Throwable failure) {
                try { rememberColorWrite(view, state, Property.NEAT_TEXT, original, before, currentPalette, currentUse, background); }
                catch (RuntimeException bookkeeping) { failure.addSuppressed(bookkeeping); }
                throw failure;
            } finally { writing--; }
            rememberColorWrite(view, state, Property.NEAT_TEXT, original, before, currentPalette, currentUse, background);
            return result;
        });
        feature.modify(tabIconInit, call -> {
            Object result = call.proceed();
            if (writing == 0 && onMain() && active() && call.receiver() instanceof View view) {
                State state = ownedState(view);
                if (state != null && ownsWindow(view, state) && !foreign(view)) applyNative(view, state, palette(view));
                else if (state == null && view.isAttachedToWindow() && colorCandidate(view)) refresh(view);
            }
            return result;
        });
        // Exact native completion signals; platform background writes use shared success observations.
        feature.after(chatFallback, call -> { if (active() && onMain()) refreshKnownWindows(); });
        feature.after(actionBarColor, call -> { if (active() && onMain()) refreshKnownWindows(); });
        // 3180 routes S()/setStatusBarColor()/ha.H0() through this sole runtime field writer.
        // Observe success without changing its cached request, icon strategy or overlay logic.
        feature.after(statusColorWrite, call -> {
            if (!systemBars || !active() || !onMain() || writing != 0 || !(call.receiver() instanceof View view)
                    || !statusFrame(view)) return;
            State state = ownedState(view);
            if (state != null && ownsWindow(view, state) && !foreign(view)) {
                try { applyStatusFrame(view, state, palette(view)); }
                catch (ReflectiveOperationException failure) { feature.report(failure); }
            } else if (view.isAttachedToWindow()) refresh(view);
        });
        feature.after(navigationColorWrite, call -> {
            if (!systemBars || !active() || !onMain() || writing != 0 || !(call.receiver() instanceof View view)
                    || view.getClass() != edgeStatusFrameType) return;
            State state = ownedState(view);
            if (state != null && ownsWindow(view, state) && !foreign(view)) {
                try {
                    applyNavigationFrame(view, state, palette(view));
                    Activity activity = state.activity.get();
                    if (activity != null) applyBars(activity);
                } catch (ReflectiveOperationException failure) { feature.report(failure); }
            } else if (view.isAttachedToWindow()) refresh(view);
        });
    }

    private void refreshActiveWindows() {
        for (var iterator = activeActivities.iterator(); iterator.hasNext();) {
            Activity activity = iterator.next().get();
            if (activity == null || activity.isDestroyed() || activity.isFinishing()) {
                iterator.remove();
                continue;
            }
            if (!eligible(activity)) continue;
            View decor = activity.getWindow().getDecorView();
            Bars owner = windowFor(decor);
            if (owner == null) owner = registerWindow(activity, decor, activity.getWindow());
            if (owner != null && !owner.stopped) {
                // Only an authoritative lifecycle/window callback can reactivate a page.
                // Native writes in another window must not revive this historical Activity.
                watchWindowSize(owner, decor);
                enqueue(decor, owner);
                for (Bars child : windows) {
                    if (child == owner || child.primary || child.activity.get() != activity || child.stopped) continue;
                    View childDecor = child.decor.get();
                    if (childDecor != null && childDecor.isAttachedToWindow()) enqueue(childDecor, child);
                }
            }
        }
    }
    private void rememberActiveActivity(Activity activity) {
        activeActivities.removeIf(reference -> reference.get() == null || reference.get() == activity);
        if (activeActivities.size() >= 16) activeActivities.remove(0);
        activeActivities.add(new WeakReference<>(activity));
    }
    private void refreshConfiguredWindows() {
        for (Bars window : List.copyOf(windows)) {
            if (window.stopped) continue;
            View decor = window.decor.get();
            if (validRegisteredWindow(window.activity.get(), decor)) enqueue(decor, window);
        }
    }
    private void refreshKnownWindows() {
        if (!activeActivities.isEmpty()) refreshActiveWindows();
        for (Bars window : List.copyOf(windows)) {
            Activity activity = window.activity.get();
            if (!window.stopped && window.primary && validRegisteredWindow(activity, window.decor.get()))
                enqueue(window.decor.get(), window);
        }
    }

    private int mapNativeColor(int color, MonetColorPolicy.Use use, MonetPalette palette) {
        return MonetColorPolicy.map(color, use, palette, surfaces, accents, text, bubbles);
    }
    private Drawable footerPanelDrawable(Drawable background) {
        if (background != null && (background.getClass() == footerPanelType || background.getClass() == footerInputType)) return background;
        if (background == null || background.getClass() != LayerDrawable.class) return null;
        LayerDrawable layers = (LayerDrawable) background;
        if (layers.getNumberOfLayers() != 2 || layers.getDrawable(0) == null
                || layers.getDrawable(0).getClass() != footerPanelType
                || layers.getDrawable(1) == null
                || !layers.getDrawable(1).getClass().getName().equals(ids.modern ? "iu5.j0" : "nt5.j0")) return null;
        return layers.getDrawable(0);
    }
    private boolean isChatFooterPanel(View view, Drawable background) {
        if (view == null || background == null || view.getBackgroundTintList() != null
                || MonetSurfaceHandoff.backgroundSuspended(view)) return false;
        Drawable panel = footerPanelDrawable(background);
        if (panel == null || !(view instanceof android.widget.Button && view.getId() == ids.footerButton && panel.getClass() == footerPanelType
                || view instanceof android.widget.LinearLayout && view.getId() == ids.footerInput && panel.getClass() == footerInputType)) return false;
        try {
            Paint fill = (Paint) (panel.getClass() == footerPanelType ? footerPanelPaint : footerInputPaint).get(panel);
            if (fill == null || fill.getColorFilter() != null) return false;
        } catch (ReflectiveOperationException failure) { return false; }
        View current = view;
        for (int depth = 0; current != null && depth <= MAX_DEPTH; depth++) {
            if (current.getClass().getName().equals(CHAT_FOOTER_HOST)) return true;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    // 3180 nt5.p4 is self-drawn from immutable-design fields on every bounds update.
    // Own only the active fill field(s); preserve its stroke, shadow, alpha and geometry.
    private void applyFooterPanel(View view, State state, MonetPalette palette) {
        Drawable background = view.getBackground();
        Drawable drawable = footerPanelDrawable(background);
        if (!isChatFooterPanel(view, background)) {
            restoreFooterPanel(state);
            return;
        }
        if (drawable.getClass() == footerInputType) {
            if (state.nativeColors != null && state.nativeColors.footerPanel != null) restoreFooterPanel(state);
            applyFooterInput(state, drawable, palette);
            return;
        }
        restoreFooterInput(state);
        try {
            FooterPanelChange previous = state.nativeColors == null ? null : state.nativeColors.footerPanel;
            if (previous != null) {
                if (previous.panel().get() == drawable && previous.palette() == palette
                        && footerPanelD.getInt(drawable) == previous.nd()
                        && footerPanelE.getInt(drawable) == previous.ne()
                        && footerPanelF.getInt(drawable) == previous.nf()
                        && footerPanelO.getInt(drawable) == previous.no()
                        && footerPanelP.getInt(drawable) == previous.np()
                        && previous.rendererReady()) return;
                restoreFooterPanel(state);
            }
            boolean a = footerPanelA.getBoolean(drawable);
            boolean b = footerPanelB.getBoolean(drawable);
            int d = footerPanelD.getInt(drawable), e = footerPanelE.getInt(drawable);
            int f = footerPanelF.getInt(drawable), o = footerPanelO.getInt(drawable);
            int p = footerPanelP.getInt(drawable);
            int nd = d, ne = e, nf = f, no = o, np = p;
            // Same branch and active fill as nt5.p4.onBoundsChange; q and Paint h stay native.
            if (b) {
                if (a) np = footerFill(p, palette, true, false);
                else no = footerFill(o, palette, false, false);
            } else if (a) {
                nf = footerFill(f, palette, true, false);
            } else {
                nd = footerFill(d, palette, false, false);
                ne = footerFill(e, palette, false, true);
            }
            int ownedMask = (nd != d ? 1 : 0) | (ne != e ? 2 : 0) | (nf != f ? 4 : 0)
                    | (no != o ? 8 : 0) | (np != p ? 16 : 0);
            if (ownedMask == 0) return;
            if (!chargeNative(state, NativeColor.FOOTER_PANEL)) return;
            FooterPanelChange change = new FooterPanelChange(new WeakReference<>(drawable),
                    d, e, f, o, p, nd, ne, nf, no, np, ownedMask, palette, false);
            nativeState(state).footerPanel = change;
            writing++;
            try {
                if ((ownedMask & 1) != 0) footerPanelD.setInt(drawable, nd);
                if ((ownedMask & 2) != 0) footerPanelE.setInt(drawable, ne);
                if ((ownedMask & 4) != 0) footerPanelF.setInt(drawable, nf);
                if ((ownedMask & 8) != 0) footerPanelO.setInt(drawable, no);
                if ((ownedMask & 16) != 0) footerPanelP.setInt(drawable, np);
            } finally { writing--; }
            rebuildFooterPanel(drawable);
            nativeState(state).footerPanel = new FooterPanelChange(change.panel(),
                    d, e, f, o, p, nd, ne, nf, no, np, ownedMask, palette, true);
            drawable.invalidateSelf();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IllegalStateException("Native footer panel color contract", failure);
        }
    }

    // Exact 3180 footer fills only: keep a real press state, not the page BACKGROUND.
    // Night p4 press colors are white-alpha overlays; retain that alpha and use ON_SURFACE.
    private int footerFill(int original, MonetPalette palette, boolean pressed, boolean gradientEnd) {
        int alpha = original >>> 24, rgb = original & 0xffffff;
        // p4 aoa/aob/aoc/eu/ev and v1 f1, verified in 3180 values/values-night.
        // e5 in the normal d fixture is historical; it is the real native pressed shade.
        boolean known = rgb == 0xffffff || rgb == 0xf2f2f2 || rgb == 0xe5e5e5
                || rgb == 0x292929 || rgb == 0x222222 || rgb == 0x2c2c2c;
        if (!known || alpha != 255 && !(pressed && rgb == 0xffffff && alpha == 0x1a)) return original;
        int surface = palette.color(Role.SURFACE), foreground = palette.color(Role.ON_SURFACE);
        int mapped;
        if (pressed && alpha < 128) mapped = foreground;
        else {
            int amount = pressed ? 10 : gradientEnd ? 4 : 0;
            mapped = 0;
            for (int shift = 0; shift < 24; shift += 8)
                mapped |= (((100 - amount) * (surface >>> shift & 255) + amount * (foreground >>> shift & 255) + 50) / 100) << shift;
        }
        return alpha << 24 | mapped & 0xffffff;
    }

    private void applyFooterInput(State state, Drawable panel, MonetPalette palette) {
        try {
            Paint fill = (Paint) footerInputPaint.get(panel);
            FooterInputChange previous = state.nativeColors == null ? null : state.nativeColors.footerInput;
            if (previous != null) {
                if (previous.panel().get() == panel && previous.palette() == palette
                        && (fill.getColor() & 0xffffff) == previous.appliedRgb()) return;
                restoreFooterInput(state);
            }
            int current = fill.getColor(), mapped = footerFill(0xff000000 | current & 0xffffff, palette, false, false);
            if ((mapped & 0xffffff) == (current & 0xffffff) || !chargeNative(state, NativeColor.FOOTER_PANEL)) return;
            nativeState(state).footerInput = new FooterInputChange(new WeakReference<>(panel),
                    current & 0xffffff, mapped & 0xffffff, palette);
            int alpha = fill.getAlpha();
            writing++;
            try { fill.setColor(mapped); fill.setAlpha(alpha); panel.invalidateSelf(); }
            finally { writing--; }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IllegalStateException("Native footer input color contract", failure);
        }
    }

    private void restoreFooterInput(State state) {
        FooterInputChange change = state.nativeColors == null ? null : state.nativeColors.footerInput;
        if (change == null) return;
        Drawable panel = change.panel().get();
        try {
            if (panel != null && panel.getClass() == footerInputType) {
                Paint fill = (Paint) footerInputPaint.get(panel);
                if ((fill.getColor() & 0xffffff) == change.appliedRgb()) {
                    int alpha = fill.getAlpha();
                    writing++;
                    try { fill.setColor(alpha << 24 | change.originalRgb()); fill.setAlpha(alpha); panel.invalidateSelf(); }
                    finally { writing--; }
                }
            }
            state.nativeColors.footerInput = null;
            releaseCharge(state, nativeState(state).charges.remove(NativeColor.FOOTER_PANEL));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            throw new IllegalStateException("Native footer input restore contract", failure);
        }
    }

    private void rebuildFooterPanel(Drawable drawable) throws ReflectiveOperationException {
        // Bounds rebuilding calls Paint.setColor(), which replaces Paint alpha on Android.
        // Our unchanged-bounds reconstruction must not reset a native animation's alpha.
        Paint fill = (Paint) footerPanelPaint.get(drawable);
        int alpha = fill.getAlpha();
        try { footerPanelBoundsChanged.invoke(drawable, new Rect(drawable.getBounds())); }
        finally { fill.setAlpha(alpha); }
    }

    private void restoreFooterPanel(State state) {
        restoreFooterInput(state);
        FooterPanelChange change = state.nativeColors == null ? null : state.nativeColors.footerPanel;
        if (change == null) return;
        Drawable panel = change.panel().get();
        if (panel != null && panel.getClass() == footerPanelType) {
            boolean restored = false;
            try {
                writing++;
                try {
                    if ((change.ownedMask() & 1) != 0 && footerPanelD.getInt(panel) == change.nd()) { footerPanelD.setInt(panel, change.d()); restored = true; }
                    if ((change.ownedMask() & 2) != 0 && footerPanelE.getInt(panel) == change.ne()) { footerPanelE.setInt(panel, change.e()); restored = true; }
                    if ((change.ownedMask() & 4) != 0 && footerPanelF.getInt(panel) == change.nf()) { footerPanelF.setInt(panel, change.f()); restored = true; }
                    if ((change.ownedMask() & 8) != 0 && footerPanelO.getInt(panel) == change.no()) { footerPanelO.setInt(panel, change.o()); restored = true; }
                    if ((change.ownedMask() & 16) != 0 && footerPanelP.getInt(panel) == change.np()) { footerPanelP.setInt(panel, change.p()); restored = true; }
                } finally { writing--; }
                if (restored || !change.rendererReady()) {
                    rebuildFooterPanel(panel);
                    panel.invalidateSelf();
                    change = new FooterPanelChange(change.panel(), change.d(), change.e(), change.f(), change.o(), change.p(),
                            change.nd(), change.ne(), change.nf(), change.no(), change.np(), change.ownedMask(), change.palette(), true);
                    state.nativeColors.footerPanel = change;
                }
            } catch (ReflectiveOperationException | RuntimeException failure) {
                if (restored) change = new FooterPanelChange(change.panel(), change.d(), change.e(), change.f(), change.o(), change.p(),
                        change.nd(), change.ne(), change.nf(), change.no(), change.np(), change.ownedMask(), change.palette(), false);
                state.nativeColors.footerPanel = change;
                throw new IllegalStateException("Native footer panel restore contract", failure);
            }
        } else {
            state.nativeColors.footerPanel = null;
            releaseCharge(state, nativeState(state).charges.remove(NativeColor.FOOTER_PANEL));
            return;
        }
        state.nativeColors.footerPanel = null;
        releaseCharge(state, nativeState(state).charges.remove(NativeColor.FOOTER_PANEL));
    }


    private boolean chargeNative(State state, NativeColor key) {
        if (nativeState(state).charges.containsKey(key)) return true;
        Object charge = charge(state, NATIVE_BYTES);
        if (charge == null) return false;
        nativeState(state).charges.put(key, charge);
        return true;
    }

    private void discardNative(State state, NativeColor key) {
        nativeState(state).changes.remove(key);
        releaseCharge(state, nativeState(state).charges.remove(key));
    }

    private void nativeInteger(View view, State state, NativeColor key, Field field, int desired) throws ReflectiveOperationException {
        int current = field.getInt(view);
        NativeChange previous = nativeState(state).changes.get(key);
        if (previous != null && previous.applied() == current) return;
        if (current == desired) { discardNative(state, key); return; }
        if (!chargeNative(state, key)) return;
        field.setInt(view, desired);
        nativeState(state).changes.put(key, new NativeChange(current, desired));
        view.invalidate();
    }

    private boolean statusFrame(View view) {
        return systemBars && (view.getClass() == statusFrameType || view.getClass() == edgeStatusFrameType);
    }

    private boolean opaqueStatusFrame(View view) throws IllegalAccessException {
        // dispatchDraw paints field i only in background mode; foreground mode draws field m instead.
        return !statusForegroundMode.getBoolean(view) && statusSupported.getBoolean(null) && statusHeight.getInt(view) > 0
                && (statusBackground.getInt(view) >>> 24) == 255;
    }

    private void restoreStatusFrame(View view, State state) throws IllegalAccessException {
        if (state == null || state.nativeColors == null) return;
        NativeChange change = state.nativeColors.changes.get(NativeColor.STATUS_BACKGROUND);
        if (change != null && statusBackground.getInt(view) == change.applied()) {
            statusBackground.setInt(view, change.original());
            view.invalidate();
        }
        discardNative(state, NativeColor.STATUS_BACKGROUND);
    }

    private void applyStatusFrame(View view, State state, MonetPalette palette) throws ReflectiveOperationException {
        if (!statusFrame(view)) return;
        Bars owner = windowFor(view);
        if (owner == null || !owner.primary) return;
        if (owner.drawnStatusFrame == null || owner.drawnStatusFrame.get() != view)
            owner.drawnStatusFrame = new WeakReference<>(view);
        if (MonetSurfaceHandoff.barsSuspended(owner.decor.get()) || !opaqueStatusFrame(view)) {
            restoreStatusFrame(view, state);
            return;
        }
        nativeInteger(view, state, NativeColor.STATUS_BACKGROUND, statusBackground, palette.color(Role.STATUS_BAR));
    }

    private void applyNavigationFrame(View view, State state, MonetPalette palette) throws ReflectiveOperationException {
        if (!systemBars || view.getClass() != edgeStatusFrameType) return;
        Bars owner = windowFor(view);
        if (owner == null || !owner.primary) return;
        if (owner.drawnNavigationFrame == null || owner.drawnNavigationFrame.get() != view)
            owner.drawnNavigationFrame = new WeakReference<>(view);
        if (MonetSurfaceHandoff.barsSuspended(owner.decor.get())
                || MonetSurfaceHandoff.navigationBackgroundSuspended(owner.decor.get())
                || (navigationBackground.getInt(view) >>> 24) != 255) {
            NativeChange prior = state.nativeColors == null ? null : state.nativeColors.changes.get(NativeColor.NAVIGATION_BACKGROUND);
            if (prior != null && navigationBackground.getInt(view) == prior.applied()) {
                navigationBackground.setInt(view, prior.original()); view.invalidate();
            }
            discardNative(state, NativeColor.NAVIGATION_BACKGROUND);
            return;
        }
        nativeInteger(view, state, NativeColor.NAVIGATION_BACKGROUND, navigationBackground, palette.color(Role.NAVIGATION_BAR));
    }
    private void applyNative(View view, State state, MonetPalette palette) {
        if (view instanceof ImageView image) applyProfileIcon(image, state, palette);
        try {
            applyStatusFrame(view, state, palette);
            applyNavigationFrame(view, state, palette);
            if (switchType.isInstance(view) && accents) {
                nativeInteger(view, state, NativeColor.SWITCH_OFF, switchOff, palette.color(Role.OUTLINE));
                nativeInteger(view, state, NativeColor.SWITCH_ON, switchOn, palette.color(Role.PRIMARY));
                nativeInteger(view, state, NativeColor.SWITCH_KNOB, switchKnob, palette.color(Role.ON_PRIMARY));
            }
            if (iconType.isInstance(view)) applyIconColor((ImageView) view, state, palette);
            if (tabIconType.isInstance(view)) {
                recolorTabPaint(view, state, tabSelectedPaint, NativeColor.TAB_SELECTED, accents ? palette.color(Role.PRIMARY) : null);
                recolorTabPaint(view, state, tabUnselectedPaint, NativeColor.TAB_UNSELECTED, text ? palette.color(Role.ON_SURFACE_VARIANT) : null);
            }
            if (surfaces && text) applyFooterPanel(view, state, palette);
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Native color contract", failure); }
    }

    private boolean rasterImage(ImageView view) {
        chromeVisits = 0;
        return !pureChromeNode(view.getDrawable(), 0, true);
    }

    private void applyIconColor(ImageView view, State state, MonetPalette palette) throws ReflectiveOperationException {
        NativeChange previous = state.nativeColors == null ? null : state.nativeColors.changes.get(NativeColor.ICON);
        boolean raster = rasterImage(view);
        if (raster && previous == null) return;
        int current = (Integer) iconColorGetter.invoke(view);
        if (raster) {
            if (current == previous.applied()) writeIconColor(view, previous.original());
            discardNative(state, NativeColor.ICON);
            return;
        }
        if (previous != null && current == previous.applied()) return;
        int mapped = mapNativeColor(current, MonetColorPolicy.Use.ACCENT, palette);
        if (mapped != current && chargeNative(state, NativeColor.ICON)) {
            writeIconColor(view, mapped);
            nativeState(state).changes.put(NativeColor.ICON, new NativeChange(current, mapped));
        } else if (previous != null && mapped == current) {
            discardNative(state, NativeColor.ICON);
        }
    }

    private void writeIconColor(View view, int color) throws ReflectiveOperationException {
        writing++;
        try { iconColorSetter.invoke(view, color); }
        finally { writing--; }
    }

    private void recolorTabPaint(View view, State state, Field field, NativeColor key, Integer color) throws IllegalAccessException {
        if (color == null) return;
        Paint paint = (Paint) field.get(view);
        if (paint == null) return;
        ColorFilter current = paint.getColorFilter();
        if (nativeState(state).appliedFilters.get(field) == current && nativeState(state).appliedFilters.containsKey(field)) return;
        if (!chargeNative(state, key)) return;
        ColorFilter applied = new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_ATOP);
        nativeState(state).originalFilters.put(field, current);
        nativeState(state).appliedFilters.put(field, applied);
        paint.setColorFilter(applied);
        view.invalidate();
    }

    private void applyChrome(View view, State state, MonetPalette palette) {
        if (!text || !surfaces || !actionBarContainer.isInstance(view) || MonetSurfaceHandoff.backgroundSuspended(view)) return;
        try {
            for (int i=0; i<chromeFields.length; i++) {
                Field field = chromeFields[i];
                Drawable current = (Drawable) field.get(view);
                NativeSnapshot nativeColors = nativeState(state);
                ChromeChange previous = nativeColors.chrome.get(field);
                if (previous != null && current == previous.applied.get() && backgroundColor(current) == previous.appliedColor) continue;
                nativeColors.chrome.remove(field);
                releaseCharge(state, nativeColors.chromeCharges.get(field));
                nativeColors.chromeCharges.remove(field);
                if (current == null || current.getClass() != ColorDrawable.class || current.getColorFilter() != null) continue;
                int color = ((ColorDrawable) current).getColor();
                int mapped = mapNativeColor(color, MonetColorPolicy.Use.BACKGROUND, palette);
                if (mapped == color) continue;
                Drawable.ConstantState original = current.getConstantState();
                if (original == null) continue;
                if (!nativeColors.chromeCharges.containsKey(field)) {
                    Object charge = charge(state, BACKGROUND_BYTES);
                    if (charge == null) continue;
                    nativeColors.chromeCharges.put(field, charge);
                }
                ColorDrawable applied = new ColorDrawable(mapped);
                ChromeChange change = new ChromeChange(chromeSetters[i], original, applied);
                nativeColors.chrome.put(field, change); // Keep rollback if the setter assigns then throws.
                writing++;
                try { chromeSetters[i].invoke(view, applied); }
                finally { writing--; }
                if (field.get(view) == applied) nativeColors.chrome.put(field, change);
            }
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Native title background", failure); }
    }

    private void releaseChrome(View view, State state) {
        if (state.nativeColors == null) return;
        RuntimeException failure = null;
        for (Field field : List.copyOf(state.nativeColors.chromeCharges.keySet())) {
            try {
                ChromeChange change = state.nativeColors.chrome.get(field);
                if (change != null && field.get(view) == change.applied.get() && backgroundColor((Drawable) field.get(view)) == change.appliedColor) {
                    writing++;
                    try { change.setter.invoke(view, change.original.newDrawable(view.getResources())); }
                    finally { writing--; }
                }
                state.nativeColors.chrome.remove(field);
                Object charge = state.nativeColors.chromeCharges.get(field);
                releaseCharge(state, charge);
                if (!state.weights.containsKey(charge)) state.nativeColors.chromeCharges.remove(field);
            } catch (ReflectiveOperationException | RuntimeException error) {
                if (failure == null) failure = new IllegalStateException("Native title restore", error);
                else failure.addSuppressed(error);
            }
        }
        if (failure != null) throw failure;
    }

    private void restoreNative(View view, State state) {
        restoreProfileIcon(state);
        RuntimeException failure = null;
        try { restoreFooterPanel(state); }
        catch (RuntimeException error) { failure = new IllegalStateException("Footer panel restore", error); }
        if (state.nativeColors == null) {
            if (failure != null) throw failure;
            return;
        }
        for (NativeColor key : List.copyOf(nativeState(state).charges.keySet())) {
            // Keep the footer snapshot and charge if its renderer callback failed, allowing
            // a later lifecycle event to retry restoration safely.
            if (key == NativeColor.FOOTER_PANEL) continue;
            try {
                if (key == NativeColor.TAB_SELECTED || key == NativeColor.TAB_UNSELECTED) {
                    Field field = key == NativeColor.TAB_SELECTED ? tabSelectedPaint : tabUnselectedPaint;
                    Paint paint = (Paint) field.get(view);
                    if (paint != null && nativeState(state).appliedFilters.containsKey(field) && paint.getColorFilter() == nativeState(state).appliedFilters.get(field))
                        paint.setColorFilter((ColorFilter) nativeState(state).originalFilters.get(field));
                    nativeState(state).originalFilters.remove(field); nativeState(state).appliedFilters.remove(field);
                } else {
                    NativeChange change = nativeState(state).changes.get(key);
                    if (change != null && key == NativeColor.ICON) {
                        if ((Integer) iconColorGetter.invoke(view) == change.applied()) iconColorSetter.invoke(view, change.original());
                    } else if (change != null) {
                        Field field = key == NativeColor.NAVIGATION_BACKGROUND ? navigationBackground
                                : key == NativeColor.STATUS_BACKGROUND ? statusBackground
                                : key == NativeColor.SWITCH_OFF ? switchOff : key == NativeColor.SWITCH_ON ? switchOn : switchKnob;
                        if (field.getInt(view) == change.applied()) field.setInt(view, change.original());
                    }
                }
                discardNative(state, key);
            } catch (ReflectiveOperationException | RuntimeException error) {
                if (failure == null) failure = new IllegalStateException("Native color restore", error);
                else failure.addSuppressed(error);
            }
        }
        view.invalidate();
        if (failure != null) throw failure;
    }

    private void installTabSelectionObservation() throws Exception {
        Class<?> tab = Class.forName("com.tencent.mm.ui.LauncherUIBottomTabView", false, application.getClassLoader());
        Method selected = tab.getDeclaredMethod("setTo", int.class);
        if (selected.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(selected.getModifiers()))
            throw new NoSuchMethodException("Native tab selection signature");
        feature.after(selected, call -> {
            if (!active() || !onMain() || !(call.argument(0) instanceof Integer index) || index < 0 || index > 3) return;
            // The native observation retains no receiver. Only previously admitted windows can be scheduled.
            for (Bars bars : windows) {
                Activity activity = bars.activity.get();
                if (activity != null && activity.getClass().getName().equals("com.tencent.mm.ui.LauncherUI"))
                    refreshPage(activity);
            }
        });
    }

    private static boolean vectorIcon(Drawable drawable) {
        if (drawable == null) return false;
        String type = drawable.getClass().getName();
        return type.equals("android.graphics.drawable.VectorDrawable") || type.equals("android.graphics.drawable.AnimatedVectorDrawable");
    }

    private static boolean textProperty(Property property) {
        return property == Property.TEXT || property == Property.HINT || property == Property.LINK || property == Property.NEAT_TEXT
                || property == Property.COMPOUND_TINT;
    }

    private static boolean ordinaryTintMode(PorterDuff.Mode mode) {
        return mode == null || mode == PorterDuff.Mode.SRC_IN || mode == PorterDuff.Mode.SRC_ATOP;
    }

    private boolean propertyAllowed(View view, Property property) {
        if (textProperty(property) && MonetUiTheme.isForegroundProtected(view)) return false;
        if (property == Property.IMAGE && view instanceof ImageView image)
            return !rasterImage(image);
        if (property == Property.BACKGROUND_TINT) return ordinaryTintMode(view.getBackgroundTintMode()) && pureChrome(view.getBackground(), 0);
        if (property == Property.FOREGROUND_TINT) return ordinaryTintMode(view.getForegroundTintMode()) && pureChrome(view.getForeground(), 0);
        return true;
    }

    private boolean pureChrome(Drawable drawable, int depth) {
        chromeVisits = 0;
        return pureChromeNode(drawable, depth, false);
    }

    private boolean pureChromeNode(Drawable drawable, int depth, boolean vectors) {
        if (drawable == null) return true;
        if (++chromeVisits > 64 || depth > 8 || drawable.getColorFilter() != null) return false;
        if (vectors && vectorIcon(drawable)) return true;
        Class<?> type = drawable.getClass();
        if (type == ColorDrawable.class || type == GradientDrawable.class) return true;
        if (type == StateListDrawable.class || type == android.graphics.drawable.AnimatedStateListDrawable.class) {
            StateListDrawable selector = (StateListDrawable) drawable;
            if (Build.VERSION.SDK_INT >= 29) {
                if (selector.getStateCount() > 16) return false;
                for (int i=0; i<selector.getStateCount(); i++) if (!pureChromeNode(selector.getStateDrawable(i), depth+1, vectors)) return false;
            } else {
                if (!(drawable.getConstantState() instanceof DrawableContainerState state) || state.getChildCount() > 16) return false;
                for (int i=0; i<state.getChildCount(); i++) if (!pureChromeNode(state.getChild(i), depth+1, vectors)) return false;
            }
            return true;
        }
        if (type == LayerDrawable.class || type == android.graphics.drawable.RippleDrawable.class) {
            LayerDrawable layers = (LayerDrawable) drawable;
            if (layers.getNumberOfLayers() > 16) return false;
            for (int i=0; i<layers.getNumberOfLayers(); i++) if (!pureChromeNode(layers.getDrawable(i), depth+1, vectors)) return false;
            return true;
        }
        if (type == InsetDrawable.class || type == ScaleDrawable.class || type == ClipDrawable.class || type == RotateDrawable.class)
            return pureChromeNode(((DrawableWrapper) drawable).getDrawable(), depth+1, vectors);
        return false;
    }

    private void forgetColor(State state, Property property) {
        if (state == null) return;
        state.changes.remove(property);
        releaseColorCharge(state, property);
    }

    private MonetDrawableTheme.Plan shapePlan(Drawable root, MonetDrawableTheme.Journal previous, MonetPalette palette) {
        return !text || (!surfaces && !accents && !bubbles) ? null : drawableTheme.plan(root, shapeMapper(palette), previous);
    }

    private void drawableInvalidated(Drawable drawable) {
        // Ignore animation/media invalidation at its origin. Propagating wrapper callbacks are
        // coalesced by invalidating, so bitmap frames never become subtree color scans.
        if (drawable instanceof AnimationDrawable
                || !(drawable instanceof NinePatchDrawable || drawable instanceof BitmapDrawable
                || drawable instanceof ColorDrawable || drawable instanceof GradientDrawable
                || drawable instanceof StateListDrawable || drawable instanceof LayerDrawable
                || drawable instanceof DrawableWrapper)) return;
        Drawable root = drawable;
        Object callback = root.getCallback();
        for (int depth=0; callback instanceof Drawable parent && depth<8; depth++) {
            root = parent;
            callback = parent.getCallback();
        }
        if (!(callback instanceof View view) || !view.isAttachedToWindow()) return;
        traceView(MonetTrace.NATIVE, "drawable_invalidate", view, null);
        State state = ownedState(view);
        if (state == null || !ownsWindow(view, state)) return;
        if (drawable instanceof BitmapDrawable && (state.background == null || state.background.colors == null)) return;
        boolean changed = root == view.getBackground() && (state.shapeBackground != null
                && state.shapeBackground.isFor(root) && !state.shapeBackground.stillApplied()
                || state.background != null && !backgroundStillOwned(root, state.background));
        changed |= root == view.getForeground() && state.shapeForeground != null
                && state.shapeForeground.isFor(root) && !state.shapeForeground.stillApplied();
        changed |= view instanceof ImageView image && isChatCanvas(image)
                && root == image.getDrawable() && state.chatImage != null
                && !backgroundStillOwned(root, state.chatImage);
        changed |= state.changes.containsKey(Property.BACKGROUND_TINT) && !propertyAllowed(view, Property.BACKGROUND_TINT)
                || state.changes.containsKey(Property.FOREGROUND_TINT) && !propertyAllowed(view, Property.FOREGROUND_TINT);
        if (changed) refresh(view);
    }

    private void applyShape(View view, State state, boolean foreground, MonetPalette palette) {
        Drawable root = foreground ? view.getForeground() : view.getBackground();
        MonetDrawableTheme.Journal previous = foreground ? state.shapeForeground : state.shapeBackground;
        if (previous != null && (previous.restoring() || !previous.isFor(root))) {
            restoreShape(state, foreground);
            previous = null;
            batchShapePlans.remove(view); // A failed/pending restore cannot hand its obligations to a replan.
        }
        ShapePlans cached = batchShapePlans.get(view);
        MonetDrawableTheme.Plan plan = cached == null ? shapePlan(root, previous, palette)
                : foreground ? cached.foreground() : cached.background();
        if (plan == null) {
            if (previous != null && !previous.stillApplied()) restoreShape(state, foreground);
            return;
        }
        Object oldCharge = foreground ? state.shapeForegroundCharge : state.shapeBackgroundCharge;
        int capacity = shapeCapacity(plan.weight());
        int paid = oldCharge == null ? 0 : state.weights.getOrDefault(oldCharge, 0);
        Object charge = paid >= capacity ? oldCharge : charge(state, capacity);
        if (charge == null) return;
        // Publish before any native setter: a setter may write its leaf and then throw.
        if (foreground) { state.shapeForeground = plan.journal(); state.shapeForegroundCharge = charge; }
        else { state.shapeBackground = plan.journal(); state.shapeBackgroundCharge = charge; }
        if (oldCharge != charge) releaseCharge(state, oldCharge);
        writing++;
        try { plan.apply(); } finally { writing--; }
    }

    private void restoreShape(State state, boolean foreground) {
        MonetDrawableTheme.Journal snapshot = foreground ? state.shapeForeground : state.shapeBackground;
        if (snapshot == null) return;
        writing++;
        try { snapshot.restore(); } finally { writing--; }
        Object charge = foreground ? state.shapeForegroundCharge : state.shapeBackgroundCharge;
        releaseCharge(state, charge);
        if (foreground) { state.shapeForeground = null; state.shapeForegroundCharge = null; }
        else { state.shapeBackground = null; state.shapeBackgroundCharge = null; }
    }

    private void installSetter(Class<?> type, String name, Class<?> argument, Property property) throws Exception {
        feature.modify(type.getMethod(name, argument), call -> {
            if (writing != 0 || !onMain() || !active() || !(call.receiver() instanceof View view)) return call.proceed();
            ColorStateList priorTint = surfaceTint(property) ? read(view, property) : null;
            try {
                State state = ownedState(view);
                if (!propertyAllowed(view, property)) {
                    // Explicit host/user foreground writes supersede our temporary baseline.
                    forgetColor(state, property);
                    return call.proceed();
                }
                if (state == null) {
                    Object result = call.proceed();
                    if (!view.isAttachedToWindow()) return result;
                    ColorStateList colors = read(view, property);
                    MonetPalette palette = palette(view);
                    if (property == Property.TEXT ? textCandidate(colors, palette)
                            : mayMap(colors, property == Property.LINK ? MonetColorPolicy.Use.LINK : property == Property.HINT ? MonetColorPolicy.Use.HINT
                             : property == Property.BACKGROUND_TINT || property == Property.FOREGROUND_TINT ? MonetColorPolicy.Use.BACKGROUND : MonetColorPolicy.Use.ACCENT, palette)) refresh(view);
                    return result;
                }
                if (!ownsWindow(view, state) || foreign(view)) return call.proceed();
                Object input = call.argument(0);
                Change previous = state.changes.get(property);
                ColorStateList original = originalInput(input, previous);
                if (original == null) { Object result = call.proceed(); state.changes.remove(property); releaseColorCharge(state, property); return result; }
                MonetPalette currentPalette = palette(view);
                MonetColorPolicy.Use currentUse = use(view, state, property);
                int background = effectiveBackground(view, currentPalette);
                ColorStateList mapped = reusableMapping(previous, original, currentUse, currentPalette, background)
                        ? previous.applied() : mapForView(original, currentUse, currentPalette, background);
                if (mapped == original) { Object result = call.proceed(); state.changes.remove(property); releaseColorCharge(state, property); return result; }
                if (state.colorCharges.get(property) == null && !chargeColor(state, property, mapped)) return call.proceed();
                call.argument(0, input instanceof Integer ? mapped.getDefaultColor() : mapped);
                ColorStateList before = read(view, property);
                writing++;
                Object result;
                try { result = call.proceed(); }
                catch (Throwable failure) {
                    try { rememberColorWrite(view, state, property, original, before, currentPalette, currentUse, background); }
                    catch (RuntimeException bookkeeping) { failure.addSuppressed(bookkeeping); }
                    throw failure;
                }
                finally { writing--; }
                rememberColorWrite(view, state, property, original, before, currentPalette, currentUse, background);
                return result;
            } finally {
                if (trace != null) traceSurfaceProperty(view, property);
                // A tint can take over an already themed leaf, or expose the underlying
                // shape when cleared. Include native partial writes without changing its error.
                if (surfaceTint(property) && read(view, property) != priorTint) {
                    try { refresh(view); } catch (RuntimeException failure) { feature.report(failure); }
                }
            }
        });
    }

    private static boolean surfaceTint(Property property) {
        return property == Property.BACKGROUND_TINT || property == Property.FOREGROUND_TINT;
    }

    private ColorStateList originalInput(Object input, Change previous) {
        if (input instanceof ColorStateList colors) return colors;
        if (!(input instanceof Integer color)) return null;
        if (previous != null && previous.original().getDefaultColor() == color) {
            try {
                int[][] specs = (int[][]) stateSpecs.get(previous.original());
                if (specs.length == 1 && specs[0].length == 0) return previous.original();
            } catch (IllegalAccessException failure) { feature.report(failure); }
        }
        return ColorStateList.valueOf(color);
    }

    private static boolean reusableMapping(Change previous, ColorStateList original,
                                           MonetColorPolicy.Use use, MonetPalette palette, int background) {
        return previous != null && previous.applied() != null && previous.original() == original
                && previous.palette() == palette && previous.use() == use && previous.effectiveBackground() == background;
    }

    private void activatePage(Activity activity) {
        refreshPage(activity, true);
    }

    private void refreshPage(Activity activity) {
        refreshPage(activity, false);
    }

    private void refreshPage(Activity activity, boolean lifecycle) {
        retryDeferredExits();
        if (!active() || !onMain() || !eligible(activity)) return;
        View decor = activity.getWindow().getDecorView();
        Bars owner = windowFor(decor);
        if (owner == null) {
            // Preserve stopped state across Decor replacement; unregistering the obsolete
            // owner is not evidence that its Activity started or became visible again.
            boolean stopped = false;
            for (Bars old : List.copyOf(windows))
                if (old.activity.get() == activity && old.primary && old.decor.get() != decor) {
                    stopped |= old.stopped;
                    unregisterWindow(old);
                }
            owner = registerWindow(activity, decor, activity.getWindow(), stopped && !lifecycle);
        }
        if (owner == null) return;
        if (lifecycle) {
            for (Bars window : List.copyOf(windows)) if (window.activity.get() == activity && !window.removed) {
                window.stopped = false;
                View root = window.decor.get();
                if (root != null) {
                    watchWindowSize(window, root);
                    enqueue(root, window);
                }
            }
        } else enqueue(decor, owner);
    }

    private void resolveWindowDiscovery() {
        try {
            Class<?> type = Class.forName("android.view.WindowManagerGlobal", false, View.class.getClassLoader());
            Method instance = type.getDeclaredMethod("getInstance");
            Method views = type.getDeclaredMethod("getWindowViews");
            if (!java.lang.reflect.Modifier.isStatic(instance.getModifiers()) || instance.getReturnType() != type
                    || !List.class.isAssignableFrom(views.getReturnType())) return;
            instance.setAccessible(true); views.setAccessible(true);
            globalWindowInstance = instance; globalWindowViews = views;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // Older/vendor runtimes still register future windows through successful addView.
        }
        try {
            Class<?> type = Class.forName("com.android.internal.policy.DecorView", false, View.class.getClassLoader());
            Field window = field(type, "mWindow");
            if (Window.class.isAssignableFrom(window.getType())) { decorWindowType = type; decorWindowField = window; }
        } catch (ReflectiveOperationException | RuntimeException unavailable) { }
    }

    /** One-shot enable recovery for windows that were added before our lifecycle/hooks existed. */
    private void discoverRegisteredWindows() {
        if (!active() || !onMain() || globalWindowInstance == null || globalWindowViews == null) return;
        try {
            Object result = globalWindowViews.invoke(globalWindowInstance.invoke(null));
            if (!(result instanceof List<?> roots)) return;
            if (roots.size() > MAX_ROOTS) { reportLimit(Limit.WINDOWS); return; }
            for (Object item : roots) {
                if (!(item instanceof View root) || root.getRootView() != root) continue;
                Window window = decorWindowType != null && decorWindowType.isInstance(root)
                        ? (Window) decorWindowField.get(root) : null;
                Activity activity = contextActivity(window == null ? root.getContext() : window.getContext());
                if (activity == null) {
                    Bars parent = tokenOwner(root, root.getLayoutParams());
                    if (parent != null) activity = parent.activity.get();
                }
                if (activity == null || !eligible(activity) || foreignNode(root)) continue;
                Bars owner = registerWindow(activity, root, window);
                if (owner != null) enqueue(root, owner);
            }
        } catch (ReflectiveOperationException | RuntimeException failure) { feature.report(failure); }
    }

    private void finishNotifiedExit(View decor) {
        ExitWatch watch = exitWatch(decor);
        if (watch == null || !watch.detached) return;
        try {
            Activity activity = watch.bars.activity.get();
            if (watch.bars.applied) releaseWindowBars(activity, watch.bars);
            removeExitWatch(watch, decor);
            windows.removeIf(bars -> bars == watch.bars && bars.removed);
        } catch (RuntimeException failure) { feature.report(failure); exitWatchRefused = true; }
    }

    private void installWindowHooks() throws Exception {
        Method add = windowManagerType.getDeclaredMethod("addView", View.class, ViewGroup.LayoutParams.class);
        feature.modify(add, call -> {
            Object result = call.proceed();
            if (active() && onMain() && writing == 0 && call.argument(0) instanceof View root) {
                finishNotifiedExit(root); // A real successful re-add, unlike discovery of a dying root.
                try {
                    Window parent = (Window) managerParentWindow.get(call.receiver());
                    Activity activity = parent == null ? null : contextActivity(parent.getContext());
                    Activity childActivity = contextActivity(root.getContext());
                    // Successful WindowManager.addView precedes dispatchAttachedToWindow on
                    // the first traversal. Register now so that first draw cannot escape ownership.
                    if (activity != null && eligible(activity) && root.getRootView() == root
                            && (childActivity == activity || childActivity == null && parent.peekDecorView() == root
                            && root.getContext().getApplicationContext() == application)) {
                        Bars owner = registerWindow(activity, root, parent);
                        if (owner != null) enqueue(root, owner);
                    } else if (root.getRootView() == root && !foreignNode(root)) {
                        Bars parentOwner = tokenOwner(root, call.argument(1) instanceof ViewGroup.LayoutParams params ? params : null);
                        if (parentOwner != null) {
                            Bars owner = registerWindow(parentOwner.activity.get(), root, null);
                            if (owner != null) enqueue(root, owner);
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException failure) { feature.report(failure); }
            }
            return result;
        });
        for (String name : new String[]{"removeView", "removeViewImmediate"})
            feature.modify(windowManagerType.getDeclaredMethod(name, View.class), call -> {
                Object result = call.proceed();
                if (active() && onMain() && call.argument(0) instanceof View root)
                    for (Bars owner : List.copyOf(windows)) if (owner.decor.get() == root) unregisterWindow(owner);
                return result;
            });
    }

    /** Subwindow tokens refer to one exact existing window; application tokens do not. */
    private Bars tokenOwner(View root, ViewGroup.LayoutParams layout) {
        if (!(layout instanceof android.view.WindowManager.LayoutParams params) || params.token == null
                || params.type < android.view.WindowManager.LayoutParams.FIRST_SUB_WINDOW
                || params.type > android.view.WindowManager.LayoutParams.LAST_SUB_WINDOW
                || root.getContext().getApplicationContext() != application) return null;
        Activity contextOwner = contextActivity(root.getContext());
        Bars match = null;
        for (Bars owner : windows) {
            View decor = owner.decor.get();
            Activity activity = owner.activity.get();
            if (decor == null || !decor.isAttachedToWindow() || !validRegisteredWindow(activity, decor)
                    || params.token != decor.getWindowToken()
                    || contextOwner != null && contextOwner != activity
                    || root.getDisplay() != null && (decor.getDisplay() == null
                    || root.getDisplay().getDisplayId() != decor.getDisplay().getDisplayId())) continue;
            if (match != null) return null;
            match = owner;
        }
        return match;
    }

    private static Activity contextActivity(Context context) {
        for (int depth = 0; context != null && depth < 12; depth++) {
            if (context instanceof Activity activity) return activity;
            if (!(context instanceof ContextWrapper wrapper)) break;
            Context next = wrapper.getBaseContext();
            if (next == context) break;
            context = next;
        }
        return null;
    }

    private Bars registerWindow(Activity activity, View decor, Window window) {
        return registerWindow(activity, decor, window, false);
    }

    private Bars registerWindow(Activity activity, View decor, Window window, boolean stopped) {
        retryDeferredExits();
        // WindowManagerGlobal still lists a dying root until doRemoveView. Discovery is not addView.
        if (exitWatch(decor) != null) return null;
        for (Bars owner : List.copyOf(windows)) {
            Activity oldActivity = owner.activity.get();
            View oldDecor = owner.decor.get();
            if (oldDecor == null || oldActivity == null
                    || owner.removed && !oldDecor.isAttachedToWindow()
                    || (oldActivity.isDestroyed() || oldActivity.isFinishing()) && !oldDecor.isAttachedToWindow())
                unregisterWindow(owner);
        }
        for (Bars owner : windows) if (owner.decor.get() == decor && owner.activity.get() == activity)
            return owner.removed ? null : owner;
        if (windows.size() >= 16) { reportLimit(Limit.WINDOWS); return null; }
        Bars owner = new Bars(activity, decor, window);
        owner.stopped = stopped;
        for (Bars prior : windows) if (prior.primary && prior.activity.get() == activity) owner.stopped |= prior.stopped;
        windows.add(owner);
        traceWindow("registered", activity);
        if (!owner.stopped) {
            watchWindowSize(owner, decor);
            requestPalette(false);
        }
        return owner;
    }

    // Multi-window bounds can be reported only to the Activity, not the Application.
    // Watch the verified decor's own size, never the list or descendants' layouts.
    private void watchWindowSize(Bars owner, View decor) {
        if (owner.resizeListener != null) return;
        owner.resizeListener = (view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if ((r - l != oldR - oldL || b - t != oldB - oldT)
                    && active() && onMain() && validRegisteredWindow(owner.activity.get(), view)) enqueue(view, owner);
        };
        decor.addOnLayoutChangeListener(owner.resizeListener);
    }
    private static void unwatchWindowSize(Bars owner) {
        View decor = owner.decor.get();
        if (decor != null && owner.resizeListener != null) decor.removeOnLayoutChangeListener(owner.resizeListener);
        owner.resizeListener = null;
    }
    private ExitWatch exitWatch(View decor) {
        for (ExitWatch watch : exitWatches) if (watch.bars.decor.get() == decor) return watch;
        return null;
    }

    private boolean watchExit(Bars bars, View decor) {
        if (exitWatch(decor) != null) return true;
        // A detach event replaces the same window's queued retirement root, not an extra root.
        if (roots.removeIf(root -> root.retiring && root.windowRoot.get() == decor)) retirementDirty = true;
        if (retiringRoot != null && retiringRoot.windowRoot.get() == decor) {
            clearRetiredRoot(); retirementDirty = true;
        }
        if (rootCount() >= MAX_ROOTS) compactPendingRoots(decor);
        if (rootCount() >= MAX_ROOTS) {
            reportLimit(Limit.WINDOWS); bars.exitDeferred = true; exitWatchRefused = true; return false;
        }
        ExitWatch watch = new ExitWatch(this, bars);
        if (decor.isAttachedToWindow()) {
            try { decor.addOnAttachStateChangeListener(watch); watch.listening = true; }
            catch (RuntimeException failure) { feature.report(failure); bars.exitDeferred = true; exitWatchRefused = true; return false; }
        } else watch.detached = true;
        bars.exitDeferred = false;
        exitWatches.add(watch);
        return true;
    }

    private void removeExitWatch(ExitWatch watch, View decor) {
        if (watch.listening && decor != null) decor.removeOnAttachStateChangeListener(watch);
        watch.listening = false;
        exitWatches.remove(watch);
    }

    private void exitDetached(ExitWatch watch, View decor) {
        watch.detached = true;
        try {
            if (watch.listening) decor.removeOnAttachStateChangeListener(watch);
            watch.listening = false;
        } catch (RuntimeException failure) { feature.report(failure); exitWatchRefused = true; }
        // AOSP notifies listeners before clearing AttachInfo. The existing posted retirement
        // runs after that native dispatch, never compare-restores in the detach callback itself.
        if (active()) scheduleRetirement(decor, watch.bars);
    }

    private void drainExitWatches() {
        for (ExitWatch watch : List.copyOf(exitWatches)) {
            View decor = watch.bars.decor.get();
            if (decor != null && decor.isAttachedToWindow()) continue;
            try {
                Activity activity = watch.bars.activity.get();
                if (watch.bars.applied) releaseWindowBars(activity, watch.bars);
                removeExitWatch(watch, decor);
                if (decor != null) scheduleRetirement(decor, watch.bars);
                windows.removeIf(bars -> bars == watch.bars && bars.removed);
            } catch (RuntimeException failure) { feature.report(failure); exitWatchRefused = true; }
        }
        boolean unresolved = false;
        for (Bars bars : windows) if (bars.removed || bars.exitDeferred) unresolved = true;
        for (ExitWatch watch : exitWatches) if (watch.detached) unresolved = true;
        exitWatchRefused = unresolved; // A recovered refusal must not tax every later control event.
    }

    private void retryDeferredExits() {
        if (!exitWatchRefused || !active() || !onMain()) return;
        for (Bars bars : List.copyOf(windows)) {
            View decor = bars.decor.get();
            if ((bars.removed || bars.exitDeferred) && (decor == null || !decor.isAttachedToWindow())) unregisterWindow(bars);
        }
        retirementDirty = true;
        enqueueRetirement();
    }

    private void unregisterWindow(Bars owner) {
        owner.stopped = true;
        owner.removed = true;
        owner.hiddenBranches = false;
        owner.waitingViewSlots = 0;
        clearAdapterParents(owner);
        unwatchWindowSize(owner);
        removeDraw(owner);
        removeVisibilityWatch(owner);
        View decor = owner.decor.get();
        roots.removeIf(root -> !root.retiring && root.windowRoot.get() == decor);
        if (decor != null && decor.isAttachedToWindow()) {
            if (watchExit(owner, decor)) windows.remove(owner);
            // Capacity refusal retains this stopped metadata; it cannot be rediscovered as live.
            else retryDeferredExits();
            return;
        }
        try {
            Activity activity = owner.activity.get();
            if (owner.applied) releaseWindowBars(activity, owner);
        } catch (RuntimeException failure) {
            feature.report(failure);
            if (!watchExit(owner, decor)) return;
        }
        if (decor != null) scheduleRetirement(decor, owner);
        windows.remove(owner);
    }

    private boolean validRegisteredWindow(Activity activity, View root) {
        if (activity == null || root == null || !eligible(activity)) return false;
        for (Bars owner : windows)
            if (owner.activity.get() == activity && owner.decor.get() == root && validRegisteredWindow(owner, activity, root))
                return true;
        return false;
    }
    private boolean validRegisteredWindow(Bars owner, Activity activity, View decor) {
        return !owner.stopped && !owner.removed && activity != null && decor != null && eligible(activity)
                && (!owner.primary || activity.getWindow().peekDecorView() == decor);
    }

    private void backgroundWritten(View view) {
        if (writing != 0 || !onMain() || !active()) return;
        traceView(MonetTrace.NATIVE, "background_write", view, null);
        traceSurfaceColor("native_background_write", view, 1);
        // Immersive writes the marker through this same setter. Its explicit handoff
        // refreshes the list on release. Native chat entry outside a claim is unchanged.
        if (!view.isAttachedToWindow() || MonetSurfaceHandoff.backgroundSuspended(view)) return;
        if (view instanceof ViewGroup list && isChatListType(list) && !foreign(list)) refreshActiveWindows();
        if (!text || (!surfaces && !accents && !bubbles)) return;
        Drawable background = view.getBackground();
        if (ownedState(view) == null && !backgroundChanges(view, background, palette(view))) return;
        refresh(view);
    }

    @Override public void refresh(View view) {
        if (trace != null) traceSurfaceColor("refresh_request", view,
                (active() ? 1 : 0) | (onMain() ? 2 : 0) | (view.isAttachedToWindow() ? 4 : 0));
        if (!active() || !onMain() || !view.isAttachedToWindow() || foreign(view)) return;
        Bars owner = resolveWindow(view);
        if (owner != null) {
            markFooterSurfaceWrite(view, owner);
            enqueue(surfaces && isMeList(view) && view.getParent() instanceof View host
                    && isMeListHost(host) ? host : view, owner);
        }
    }

    private Bars windowFor(View view) {
        View decor = view.getRootView();
        for (Bars bars : windows) {
            Activity activity = bars.activity.get();
            if (bars.decor.get() == decor && validRegisteredWindow(activity, decor)) return bars;
        }
        return null;
    }

    private Bars retirementWindowFor(View parent) {
        // A stopped or exiting window cannot paint, but native removals from it still
        // own cleanup. The child may already be absent from the scheduled Decor walk.
        View decor = parent.getRootView();
        for (Bars owner : windows) if (owner.decor.get() == decor) return owner;
        ExitWatch watch = exitWatch(decor);
        return watch == null ? null : watch.bars;
    }

    private Bars resolveWindow(View view) {
        Bars existing = windowFor(view);
        if (existing != null) return existing;
        View decor = view.getRootView();
        Context context = view.getContext();
        Activity activity = null;
        for (int depth = 0; context != null && depth < 12; depth++) {
            if (context instanceof Activity candidate) { activity = candidate; break; }
            if (!(context instanceof ContextWrapper wrapper)) break;
            Context next = wrapper.getBaseContext();
            if (next == context) break;
            context = next;
        }
        if (activity == null) {
            // DecorContext can expose only Application. The accessor is a pre-resolved, in-memory
            // native getter; its window must match exactly before it can supply ownership.
            try {
                Object current = launcherAccessor.invoke(null);
                if (current instanceof Activity candidate) activity = candidate;
            } catch (ReflectiveOperationException failure) { feature.report(failure); }
        }
        if (activity == null || !eligible(activity) || activity.getWindow().getDecorView() != decor) return null;
        // Lifecycle registration may happen after this Activity's resume during a cold install.
        // Bind the verified window synchronously; do not wait for the posted launcher bootstrap.
        refreshPage(activity);
        return windowFor(view);
    }

    private int rootCount() { return roots.size() + exitWatches.size() + (retiringRoot == null ? 0 : 1); }

    private static View commonRoot(View first, View second, View decor) {
        for (int depth = 0; first != null && depth <= MAX_DEPTH; depth++) {
            if (withinWindow(second, first)) return first;
            first = first.getParent() instanceof View parent ? parent : null;
        }
        return decor;
    }

    private boolean enqueue(View view, Bars owner) {
        return enqueue(view, owner, true);
    }

    private boolean enqueue(View view, Bars owner, boolean requestDraw) {
        View decor = owner.decor.get();
        Activity activity = owner.activity.get();
        if (trace != null) traceSurfaceColor("enqueue_request", view,
                (decor != null ? 1 : 0) | (activity != null ? 2 : 0) | (!owner.stopped ? 4 : 0) | (!owner.removed ? 8 : 0));
        if (trace != null && activity != null && view == decor && (owner.stopped || !owner.boundaryDirty))
            traceWindow(owner.stopped ? "enqueue_stopped" : "enqueue", activity);
        if (decor == null || activity == null || owner.stopped || owner.removed) return false;
        owner.boundaryDirty = true;
        for (Root root : roots) {
            if (root.retiring) continue;
            View queued = root.view.get();
            if (root.windowRoot.get() == decor && queued != null && withinWindow(view, queued)) {
                if (requestDraw) scheduleDraw(owner, decor);
                return true;
            }
        }
        View requested = view;
        roots.removeIf(root -> root.view.get() == null || root.activity.get() == null
                || !root.retiring && root.windowRoot.get() == decor && withinWindow(root.view.get(), requested));
        if (rootCount() >= MAX_ROOTS) {
            View merged = view;
            for (Root root : roots) if (!root.retiring && root.windowRoot.get() == decor) {
                View queued = root.view.get();
                if (queued != null) merged = commonRoot(merged, queued, decor);
            }
            roots.removeIf(root -> !root.retiring && root.windowRoot.get() == decor);
            view = merged;
            if (rootCount() >= MAX_ROOTS) compactPendingRoots(decor);
            if (rootCount() >= MAX_ROOTS) { reportLimit(Limit.WINDOWS); return false; }
        }
        roots.addLast(new Root(view, activity, decor));
        if (requestDraw) scheduleDraw(owner, decor);
        return true;
    }

    private void compactPendingRoots(View requestedDecor) {
        // At most 16 registered windows can contribute paint work. Collapse each to
        // one decor and let the already scheduled bounded journal sweep retire old roots.
        if (retiringRoot != null) { clearRetiredRoot(); retirementDirty = true; }
        roots.removeIf(root -> {
            if (!root.retiring) return false;
            retirementDirty = true;
            return true;
        });
        for (Bars owner : windows) {
            View decor = owner.decor.get();
            if (decor == null || decor == requestedDecor || owner.stopped) continue;
            if (roots.removeIf(root -> root.windowRoot.get() == decor)) {
                roots.addLast(new Root(decor, owner.activity.get(), decor));
                scheduleDraw(owner, decor);
            }
        }
    }
    private void scheduleDraw(Bars owner, View decor) {
        if (owner.completingPreDraw) return; // This batch is painted before the current draw.
        ViewTreeObserver observer = decor.getViewTreeObserver();
        if (owner.beforeDraw != null && owner.drawObserver.get() == observer && observer.isAlive()) return;
        removeDraw(owner);
        if (!observer.isAlive()) return;
        owner.beforeDraw = () -> {
            removeDraw(owner);
            if (active() && onMain() && !owner.stopped) {
                try {
                    // A later listener may reveal this list in the same dispatch, even when
                    // there was no intervening hidden frame or another native layout.
                    ViewGroup chat = owner.layoutChatList == null ? null : owner.layoutChatList.get();
                    View windowRoot = owner.decor.get();
                    boolean shown = chat != null && windowRoot != null
                            && chat.getRootView() == windowRoot && chat.isShown();
                    if (shown && !owner.chatShown) owner.chatStructureDirty = true;
                    owner.chatShown = shown;
                    owner.boundaryDirty = false;
                    if (trace != null) for (Root root : roots) {
                        View pending = root.view.get();
                        if (!root.retiring && root.windowRoot.get() == windowRoot && pending != null)
                            traceSurfaceColor("predraw_pending", pending, 1);
                    }
                    consumeWindow(owner, false);
                }
                catch (RuntimeException failure) { feature.report(failure); }
            }
            return true;
        };
        owner.drawObserver = new WeakReference<>(observer);
        observer.addOnPreDrawListener(owner.beforeDraw);
        decor.postInvalidateOnAnimation();
    }

    private static void removeDraw(Bars owner) {
        if (owner.beforeDraw == null) return;
        ViewTreeObserver registered = owner.drawObserver.get();
        if (registered != null && registered.isAlive()) registered.removeOnPreDrawListener(owner.beforeDraw);
        View decor = owner.decor.get();
        if (decor != null) {
            ViewTreeObserver current = decor.getViewTreeObserver();
            if (current != registered && current.isAlive()) current.removeOnPreDrawListener(owner.beforeDraw);
        }
        owner.beforeDraw = null;
        owner.drawObserver = null;
    }

    private void updateVisibilityWatch(Bars owner, View decor) {
        if (owner.clipped.isEmpty() && !owner.clippedOverflow) {
            removeVisibilityWatch(owner);
            return;
        }
        ViewTreeObserver observer = decor.getViewTreeObserver();
        if (owner.scrollObserver != null && owner.scrollObserver.get() == observer) return;
        detachVisibilityWatch(owner);
        if (!observer.isAlive()) return;
        owner.scrollObserver = new WeakReference<>(observer);
        owner.onScroll = () -> refreshVisibleClips(owner, true);
        owner.onLayout = () -> refreshVisibleClips(owner, false);
        observer.addOnScrollChangedListener(owner.onScroll);
        observer.addOnGlobalLayoutListener(owner.onLayout);
    }

    private void refreshVisibleClips(Bars owner, boolean scrolled) {
        if (!active() || owner.stopped || !onMain()) return;
        View decor = owner.decor.get();
        if (decor == null) return;
        if (owner.clippedOverflow) {
            if (scrolled && !owner.clippedForScroll) return;
            View affected = owner.clippedRoot == null ? null : owner.clippedRoot.get();
            if (affected != null && withinWindow(affected, decor)) enqueue(affected, owner);
            else { removeVisibilityWatch(owner); enqueue(decor, owner); }
            return;
        }
        Rect bounds = owner.clipBounds;
        for (int i = owner.clipped.size() - 1; i >= 0; i--) {
            WeakReference<View> reference = owner.clipped.get(i);
            View view = reference.get();
            if (view == null || !withinWindow(view, decor)) owner.clipped.remove(i);
            else if (reference instanceof ClippedRun run && view instanceof ViewGroup parent) {
                int count = parent.getChildCount();
                for (long bits = run.pending; bits != 0; bits &= bits - 1) {
                    int slot = Long.numberOfTrailingZeros(bits);
                    int index = run.first + slot;
                    View child = index < count ? parent.getChildAt(index) : null;
                    if (child == null || System.identityHashCode(child) != run.identities[slot]) {
                        if (enqueue(parent, owner)) run.pending = 0;
                        break;
                    }
                    if (child.isShown() && child.getGlobalVisibleRect(bounds) && enqueue(child, owner))
                        run.pending &= ~(1L << slot);
                }
                if (run.pending == 0) owner.clipped.remove(i);
            } else if (view.isShown() && view.getGlobalVisibleRect(bounds) && enqueue(view, owner)) {
                owner.clipped.remove(i);
            }
        }
        if (owner.clipped.isEmpty() && !owner.clippedOverflow) removeVisibilityWatch(owner);
    }

    private static void detachVisibilityWatch(Bars owner) {
        if (owner.scrollObserver == null) return;
        ViewTreeObserver observer = owner.scrollObserver.get();
        if (observer != null && observer.isAlive()) {
            observer.removeOnScrollChangedListener(owner.onScroll);
            observer.removeOnGlobalLayoutListener(owner.onLayout);
        }
        View decor = owner.decor.get();
        if (decor != null) {
            ViewTreeObserver current = decor.getViewTreeObserver();
            if (current != observer && current.isAlive()) {
                current.removeOnScrollChangedListener(owner.onScroll);
                current.removeOnGlobalLayoutListener(owner.onLayout);
            }
        }
        owner.scrollObserver = null;
        owner.onScroll = null;
        owner.onLayout = null;
    }

    private static void removeVisibilityWatch(Bars owner) {
        detachVisibilityWatch(owner);
        owner.clipped.clear();
        owner.clippedOverflow = false;
        owner.clippedRoot = null;
        owner.clippedForScroll = false;
    }

    private void cancelDraw(Activity activity) {
        roots.removeIf(root -> !root.retiring && root.activity.get() == activity);
        for (Bars owner : windows) if (owner.activity.get() == activity) {
            owner.stopped = true;
            owner.waitingViewSlots = 0;
            unwatchWindowSize(owner);
            View decor = owner.decor.get();
            if (decor != null) {
                if ((activity.isDestroyed() || activity.isFinishing()) && decor.isAttachedToWindow()) {
                    if (!watchExit(owner, decor)) retryDeferredExits();
                } else scheduleRetirement(decor, owner);
            }
            removeDraw(owner);
            removeVisibilityWatch(owner);
            owner.hiddenBranches = false;
            owner.chatChildren.clear();
            owner.chatList = null;
            owner.chatChildCount = -1;
            // Keep the weak verified list across an ordinary stop. A returning Activity
            // can record/reveal this same attached list by translation without onLayout.
            if (activity.isDestroyed() || activity.isFinishing()) owner.layoutChatList = null;
            owner.pendingChatMount = null;
            owner.mountDrawPending = false;
            owner.chatShown = false;
        }
    }

    private static boolean withinWindow(View view, View root) {
        for (int depth = 0; view != null && depth <= MAX_DEPTH; depth++) {
            if (view == root) return true;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private boolean batchChatList(View view, View decor) {
        return bubbles && text && view instanceof ViewGroup group && isChatListType(group)
                && group.isAttachedToWindow() && group.getRootView() == decor && group.isShown() && inChat(group);
    }

    private boolean addChatPath(View chat, View decor) {
        for (int depth = 0; chat != null && depth < MAX_DEPTH; depth++) {
            if (!batchChatPath.containsKey(chat) && batchChatPath.size() == MAX_DEPTH) return false;
            batchChatPath.put(chat, Boolean.TRUE);
            if (chat == decor) return true;
            chat = chat.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private boolean chatFooterSurfaceRoot(View view) {
        return surfaces && text && view != null && view.getClass() == chatFooterType && inChat(view);
    }

    /** Probe only the coalesced mount event, before clipping can hide its cached list/footer. */
    private int prepareMountedChats(Bars owner, View decor) {
        View mounted = owner.pendingChatMount == null ? null : owner.pendingChatMount.get();
        if (mounted == null || !withinWindow(mounted, decor) || foreign(mounted)) return 0;
        if (chatFooterSurfaceRoot(mounted) && mounted.isAttachedToWindow() && mounted.isShown())
            return addPanelPath(mounted, decor, 0);
        if (batchChatList(mounted, decor)) {
            if (!addChatPath(mounted, decor)) return -1;
            owner.layoutChatList = new WeakReference<>((ViewGroup) mounted);
            owner.chatShown = true;
            owner.chatStructureDirty = true;
            return 1; // Direct cached-list mounts never walk their rows twice.
        }
        int depth = 1, inspected = 0;
        traversal[0].set(mounted, false);
        while (depth > 0) {
            Node node = traversal[depth - 1];
            if (node.child == -1) {
                if (++inspected > MAX_TRAVERSAL) return -1;
                if (!node.view.isAttachedToWindow() || !node.view.isShown() || foreignNode(node.view)) {
                    node.view = null; depth--; continue;
                }
                if (chatFooterSurfaceRoot(node.view)) {
                    inspected = addPanelPath(node.view, decor, inspected);
                    if (inspected < 0) return -1;
                    // The exact shown footer owns the reveal rule, not its clipped wrapper.
                    // Its descendants are visited once by the normal all-or-nothing color walk.
                    node.view = null; depth--; continue;
                }
                if (batchChatList(node.view, decor)) {
                    if (!addChatPath(node.view, decor)) return -1;
                    owner.layoutChatList = new WeakReference<>((ViewGroup) node.view);
                    owner.chatShown = true;
                    owner.chatStructureDirty = true;
                    // Identity/scope are established; the color walk owns all row traversal.
                    node.view = null; depth--; continue;
                }
                if (node.view instanceof ViewGroup group && isChatListType(group)) {
                    // Footer chrome is a sibling of the native message list, never one of its rows.
                    // When bubbles are off, its arbitrary row count cannot spend the footer probe.
                    node.view = null; depth--; continue;
                }
                node.child = 0;
            }
            if (node.view instanceof ViewGroup group && node.child < group.getChildCount()) {
                View child = group.getChildAt(node.child++);
                if (child == null) continue;
                if (depth == MAX_DEPTH) return -1;
                traversal[depth++].set(child, false);
            } else { node.view = null; depth--; }
        }
        return inspected;
    }

    /**
     * These exact host panels animate from outside their final window bounds. Their native
     * visibility/mount callback already owns a bounded subtree scan; color shown descendants even
     * while the known panel is clipped by its entrance transform, before its first visible frame.
     * Hidden descendants and unrelated scrolling content retain normal clipping rules.
     */
    private boolean revealSurfaceRoot(View view) {
        if (!surfaces || !text || view == null || !view.isAttachedToWindow()) return false;
        // p6x/d9e can also be dirtied directly by a native background write after mounting.
        boolean footerFill = (view.getId() == ids.footerButton || view.getId() == ids.footerInput)
                && isChatFooterPanel(view, view.getBackground());
        return (view.getId() == ids.appPanel && chatAppPanelType.isInstance(view)
                || chatEmojiPanelType.isInstance(view) || view.getClass() == chatFooterType || footerFill) && inChat(view)
                || walletKeyboardType != null && walletKeyboardType.isInstance(view);
    }

    /** Preserve the route to a shown panel when its dirty root merges into a clipped ancestor. */
    private int preparePanelPaths(View decor) {
        int inspected = addPanelPaths(pendingEmojiVisibility, decor, 0);
        return inspected < 0 ? -1 : addPanelPaths(pendingAppPanelVisibility, decor, inspected);
    }
    private int addPanelPaths(ArrayList<WeakReference<View>> panels, View decor, int inspected) {
        for (var iterator = panels.iterator(); iterator.hasNext();) {
            View panel = iterator.next().get();
            if (panel == null || !panel.isAttachedToWindow() || !panel.isShown()) { iterator.remove(); continue; }
            if (panel.getRootView() != decor || !revealSurfaceRoot(panel) || foreign(panel)) continue;
            boolean queued = false;
            for (Root root : roots) {
                View first = root.view.get();
                if (!root.retiring && root.windowRoot.get() == decor && first != null
                        && withinWindow(panel, first)) { queued = true; break; }
            }
            if (!queued) continue;
            inspected = addPanelPath(panel, decor, inspected);
            if (inspected < 0) return -1;
        }
        return inspected;
    }
    private int addPanelPath(View panel, View decor, int inspected) {
        for (int depth = 0; panel != null && depth < MAX_DEPTH; depth++) {
            if (++inspected > MAX_TRAVERSAL) return -1;
            if (batchPanelPath.containsKey(panel)) return inspected;
            if (batchPanelPath.size() == MAX_DEPTH) return -1;
            batchPanelPath.put(panel, Boolean.TRUE);
            if (panel == decor) return inspected;
            panel = panel.getParent() instanceof View parent ? parent : null;
        }
        return -1;
    }
    private boolean revealedPanelAncestor(View view, View decor) {
        if (pendingEmojiVisibility.isEmpty() && pendingAppPanelVisibility.isEmpty()) return revealSurfaceRoot(view);
        // A reused adapter child can be queued directly, without walking through its panel root.
        for (int depth = 0; view != null && depth < MAX_DEPTH; depth++) {
            if (revealSurfaceRoot(view)) return true;
            if (view == decor) break;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }
    private boolean drawBatch(Bars owner) {
        if (drawingBatch) return false;
        Activity activity = owner.activity.get();
        View decor = owner.decor.get();
        if (!validRegisteredWindow(activity, decor)) {
            traceBatch("invalid_owner", owner, 0, 0);
            return false;
        }
        owner.waitingViewSlots = 0;
        drawingBatch = true;
        batchWindow = owner;
        try {
            int inspected = prepareMountedChats(owner, decor);
            int panelInspected = preparePanelPaths(decor);
            boolean overflow = inspected < 0 || panelInspected < 0;
            if (!overflow) {
                inspected += panelInspected;
                overflow = inspected > MAX_TRAVERSAL;
            }
            ViewGroup chat = bubbles && text && owner.layoutChatList != null ? owner.layoutChatList.get() : null;
            if (chat != null && (!chat.isAttachedToWindow() || chat.getRootView() != decor || !chat.isShown() || foreign(chat))) chat = null;
            if (chat != null && !addChatPath(chat, decor)) overflow = true;
            for (Root root : roots) {
                if (root.retiring || root.windowRoot.get() != decor) continue;
                batchRoots.add(root);
                View first = root.view.get();
                if (first == null || !withinWindow(first, decor) || foreign(first) || overflow) continue;
                if (first == decor) {
                    owner.clipped.clear();
                    owner.hiddenBranches = false;
                    owner.clippedOverflow = false;
                    owner.clippedRoot = null;
                    owner.clippedForScroll = false;
                } else if (owner.clippedOverflow) {
                    View affected = owner.clippedRoot == null ? null : owner.clippedRoot.get();
                    if (affected != null && withinWindow(affected, first)) owner.clipRootScan = true;
                }
                // enqueue keeps live paint roots disjoint. A fixed depth stack therefore needs
                // neither one Node allocation per view nor a per-batch identity hash table.
                int depth = 1;
                boolean chatRoot = chat != null && withinWindow(first, chat);
                State retained = ownedState(first);
                boolean recordedRoot = retained != null && ownsWindow(first, retained);
                for (View ancestor = first; !chatRoot && ancestor != null;) {
                    chatRoot = (batchChatPath.containsKey(ancestor) || recordedRoot) && batchChatList(ancestor, decor);
                    if (ancestor == decor) break;
                    ancestor = ancestor.getParent() instanceof View parent ? parent : null;
                }
                traversal[0].set(first, chatRoot, revealedPanelAncestor(first, decor));
                while (depth > 0) {
                    Node node = traversal[depth - 1];
                    if (node.child == -1) {
                        if (++inspected > MAX_TRAVERSAL) { overflow = true; break; }
                        if (foreignNode(node.view)) {
                            traceView(MonetTrace.BATCH, "target_foreign", node.view, null);
                            node.view = null; depth--; continue;
                        }
                        boolean shown = node.view.isShown();
                        // Reuse this parent's decision for its children within this read-only traversal.
                        node.revealSurface = node.revealSurface || revealSurfaceRoot(node.view);
                        boolean visible = shown && (node.chat || node.revealSurface || node.view.getGlobalVisibleRect(batchBounds));
                        if (trace != null) traceSurfaceColor("batch_visibility", node.view,
                                (shown ? 1 : 0) | (visible ? 2 : 0));
                        // 3180 records TestTimeForChatting while its entry translation keeps the
                        // chat outside the window, then reveals that same RenderNode without a
                        // layout/scroll event. Prepare attached, shown rows before that recording.
                        // Only traverse clipped ancestors on the exact path to this verified list;
                        // their backgrounds and unrelated clipped branches retain normal clipping.
                        boolean chatPath = shown && !visible && batchChatPath.containsKey(node.view);
                        boolean panelPath = shown && !visible && batchPanelPath.containsKey(node.view);
                        if (!shown || !visible && !node.chat && !chatPath && !panelPath) {
                            traceView(MonetTrace.BATCH, shown ? "target_clipped" : "target_hidden", node.view, null);
                            rememberClipped(owner, node.view, shown, depth > 1 ? traversal[depth - 2].child - 1 : -1);
                            node.view = null; depth--; continue;
                        }
                        if (visible && node.view instanceof ViewGroup group && adapterParent(group))
                            rememberAdapterParent(owner, group);
                        boolean candidate = visible && colorCandidate(node.view);
                        if (trace != null) traceSurfaceColor("batch_candidate", node.view,
                                (visible ? 1 : 0) | (candidate ? 2 : 0));
                        if (visible && !candidate) traceView(MonetTrace.BATCH, "target_not_candidate", node.view, null);
                        if (candidate) {
                            if (visibleBatch.size() >= MAX_VISIBLE_BATCH) { overflow = true; break; }
                            visibleBatch.add(node.view);
                        }
                        node.child = 0;
                    }
                    if (node.view instanceof ViewGroup group && node.child < group.getChildCount()) {
                        View child = group.getChildAt(node.child++);
                        if (child == null) continue;
                        if (depth == MAX_DEPTH) { overflow = true; break; }
                        traversal[depth++].set(child, node.chat || batchChatPath.containsKey(child) && batchChatList(child, decor),
                                node.revealSurface);
                    } else { node.view = null; depth--; }
                }
            }
            if (!overflow && owner.clipRootScan) owner.clippedForScroll = owner.clipScrollSeen;
            if (!overflow && owner.clipRootScan && !owner.clipRootSeen) removeVisibilityWatch(owner);
            else updateVisibilityWatch(owner, decor);
            if (overflow) {
                traceBatch("overflow", owner, inspected, visibleBatch.size());
                reportLimit(Limit.DRAW);
                return false;
            }
            prune();
            if (!admitBatch(owner, visibleBatch)) {
                traceBatch("rejected", owner, inspected, visibleBatch.size());
                return false;
            }
            traceBatch("admitted", owner, inspected, visibleBatch.size());
            roots.removeIf(batchRoots::contains);
            if (!owner.mountDrawPending) owner.pendingChatMount = null; // Success after native draw consumes the hint.
            for (View view : visibleBatch) {
                if (!active() || !withinWindow(view, decor)) continue;
                try {
                    State state = bind(view, activity, decor);
                    if (state != null) {
                        traceView(MonetTrace.APPLY, "before_apply", view, state);
                        if (trace != null) traceSurfaceColor("before_apply", view, 1);
                        apply(view, state);
                        if (trace != null) traceSurfaceColor("after_apply", view, 1);
                        traceView(MonetTrace.APPLY, "after_apply", view, state);
                    } else {
                        if (trace != null) traceSurfaceColor("bind_failed", view, 0);
                        traceView(MonetTrace.APPLY, "bind_failed", view, null);
                    }
                } catch (RuntimeException failure) { feature.report(failure); }
            }
            // Pair icons after the admitted native status fill is known, including transparent Windows.
            try { if (owner.primary) applyBars(activity); }
            catch (RuntimeException failure) { feature.report(failure); }
            return true;
        } finally {
            visibleBatch.clear();
            batchRoots.clear();
            batchShapePlans.clear();
            batchChatPath.clear();
            batchPanelPath.clear();
            for (Node node : traversal) node.view = null;
            owner.clipRootScan = false;
            owner.clipRootSeen = false;
            owner.clipScrollSeen = false;
            batchWindow = null;
            drawingBatch = false;
        }
    }

    private boolean admitBatch(Bars owner, List<View> batch) {
        long bytes = 0;
        int views = 0;
        for (View view : batch) {
            State state = ownedState(view);
            if (state == null) { views++; bytes += STATE_BYTES; }
            // Reserve a temporary conservative envelope before changing any visible view. This
            // includes all supported properties; normal retained billing still uses actual writes.
            if ((view.getBackground() != null || surfaces && isMeListHost(view))
                    && (state == null || state.backgroundCharge == null && state.shapeBackgroundCharge == null)) bytes += BACKGROUND_BYTES;
            if (view instanceof TextView) bytes += missingProperty(state, Property.TEXT) + missingProperty(state, Property.HINT)
                    + missingProperty(state, Property.LINK)
                    + (((TextView) view).getCompoundDrawableTintList() == null ? 0 : missingProperty(state, Property.COMPOUND_TINT));
            if (view.getBackgroundTintList() != null) bytes += missingProperty(state, Property.BACKGROUND_TINT);
            if (view.getForegroundTintList() != null) bytes += missingProperty(state, Property.FOREGROUND_TINT);
            MonetPalette palette = palette(view);
            MonetDrawableTheme.Plan background = MonetSurfaceHandoff.backgroundSuspended(view) || view.getBackgroundTintList() != null ? null
                    : shapePlan(view.getBackground(), state == null ? null : state.shapeBackground, palette);
            MonetDrawableTheme.Plan foreground = view.getForegroundTintList() != null ? null
                    : shapePlan(view.getForeground(), state == null ? null : state.shapeForeground, palette);
            batchShapePlans.put(view, new ShapePlans(background, foreground));
            if (background != null) bytes += shapeAdmission(state, state == null ? null : state.shapeBackgroundCharge, background.weight());
            if (foreground != null) bytes += shapeAdmission(state, state == null ? null : state.shapeForegroundCharge, foreground.weight());
            if (neatType.isInstance(view)) bytes += missingProperty(state, Property.NEAT_TEXT);
            if (view instanceof ImageView image) {
                if (image.getImageTintList() != null) bytes += missingProperty(state, Property.IMAGE);
                if ((profileIconCandidate(image) || voiceCursorCandidate(image)) && (state == null || state.profileIconCharge == null)) bytes += BACKGROUND_BYTES;
            }
            if (view instanceof CompoundButton) bytes += missingProperty(state, Property.BUTTON);
            if (view instanceof ProgressBar) {
                bytes += missingProperty(state, Property.PROGRESS) + missingProperty(state, Property.PROGRESS_BACKGROUND);
                if (((ProgressBar) view).getIndeterminateTintList() != null) bytes += missingProperty(state, Property.INDETERMINATE);
            }
            if (view instanceof SeekBar || view instanceof Switch) bytes += missingProperty(state, Property.THUMB);
            if (view instanceof Switch) bytes += missingProperty(state, Property.TRACK);
            if (statusFrame(view)) bytes += missingNative(state, NativeColor.STATUS_BACKGROUND);
            if (systemBars && view.getClass() == edgeStatusFrameType) bytes += missingNative(state, NativeColor.NAVIGATION_BACKGROUND);
            if (switchType.isInstance(view)) bytes += missingNative(state, NativeColor.SWITCH_OFF)
                    + missingNative(state, NativeColor.SWITCH_ON) + missingNative(state, NativeColor.SWITCH_KNOB);
            if (iconType.isInstance(view)) bytes += missingNative(state, NativeColor.ICON);
            if (tabIconType.isInstance(view)) bytes += missingNative(state, NativeColor.TAB_SELECTED) + missingNative(state, NativeColor.TAB_UNSELECTED);
            if (actionBarContainer.isInstance(view)) for (Field field : chromeFields)
                if (state == null || state.nativeColors == null || !state.nativeColors.chromeCharges.containsKey(field)) bytes += BACKGROUND_BYTES;
            if (view.getId() == ids.chatBackground && (state == null || state.chatImageCharge == null)) bytes += BACKGROUND_BYTES;
            if (surfaces && text && isChatFooterPanel(view, view.getBackground()))
                bytes += missingNative(state, NativeColor.FOOTER_PANEL);
        }
        if (views > MAX_VIEWS - journal.size()) {
            owner.waitingViewSlots = views;
            // A queued retirement already owns these slots until restore succeeds.
            // Report exhaustion only if that bounded work cannot provide the space.
            if (!retirementPending) reportLimit(Limit.VIEWS);
            return false;
        }
        if (retainedBytes + bytes > JOURNAL_BYTES) { reportLimit(Limit.BYTES); return false; }
        if (bytes == 0) return true;
        Object probe = new Object();
        try {
            journalBudget.put(probe, Boolean.TRUE, bytes);
            journalBudget.remove(probe);
            return true;
        } catch (Exception failure) {
            try { journalBudget.remove(probe); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            reportLimit(Limit.CACHE);
            return false;
        }
    }

    private static int shapeCapacity(int weight) {
        // Include one bounded rewrite envelope, avoiding a new reservation for every same-size
        // native recolour. Larger graphs still pay their full conservative plan capacity.
        return ((weight + BACKGROUND_BYTES - 1) / BACKGROUND_BYTES) * BACKGROUND_BYTES;
    }

    private static int shapeAdmission(State state, Object charge, int weight) {
        int capacity = shapeCapacity(weight);
        return state != null && charge != null && state.weights.getOrDefault(charge, 0) >= capacity ? 0 : capacity;
    }

    private static int missingProperty(State state, Property property) {
        return state != null && state.colorCharges.containsKey(property) ? 0 : 1536;
    }

    private static int missingNative(State state, NativeColor property) {
        return state != null && state.nativeColors != null && state.nativeColors.charges.containsKey(property) ? 0 : NATIVE_BYTES;
    }

    private boolean colorCandidate(View view) {
        if (ownedState(view) != null) return true;
        if (surfaces && text && isChatFooterPanel(view, view.getBackground())) return true;
        // Suspension needs a weak owner even before any write, so immersive-first resume can
        // hand the surface back. This small paid record is released once the handoff ends.
        if (MonetSurfaceHandoff.backgroundSuspended(view) || MonetSurfaceHandoff.imageSuspended(view)) return true;
        MonetPalette palette = palette(view);
        if (statusFrame(view)) return true;
        if (surfaces && text && (isMeList(view) || isMeListHost(view))) return true;
        if (backgroundChanges(view, view.getBackground(), palette)) return true;
        if (view.getForegroundTintList() == null && shapePlan(view.getForeground(), null, palette) != null) return true;
        if (propertyAllowed(view, Property.BACKGROUND_TINT) && mayMap(view.getBackgroundTintList(), MonetColorPolicy.Use.BACKGROUND, palette)
                || propertyAllowed(view, Property.FOREGROUND_TINT) && mayMap(view.getForegroundTintList(), MonetColorPolicy.Use.BACKGROUND, palette)) return true;
        if (view instanceof TextView label && !MonetUiTheme.isForegroundProtected(view) && (textCandidate(label.getTextColors(), palette)
                || view.getId() == ids.actionLabel && profileAction(view) && linkCandidate(label.getTextColors(), palette)
                || mayMap(label.getHintTextColors(), MonetColorPolicy.Use.HINT, palette)
                || label.getMovementMethod() != null && linkCandidate(label.getLinkTextColors(), palette)
                || mayMap(label.getCompoundDrawableTintList(), MonetColorPolicy.Use.ACCENT, palette))) return true;
        if (neatType.isInstance(view) && !MonetUiTheme.isForegroundProtected(view) && textCandidate(readNeat(view), palette)) return true;
        if (view instanceof ImageView image) {
            if (profileIconCandidate(image) || voiceCursorCandidate(image)) return true;
            if (propertyAllowed(view, Property.IMAGE) && mayMap(image.getImageTintList(), MonetColorPolicy.Use.ACCENT, palette)) return true;
            if (surfaces && text && view.getId() == ids.chatBackground
                    && !MonetSurfaceHandoff.imageSuspended(view) && image.getDrawable() instanceof ColorDrawable color
                    && mapNativeColor(color.getColor(), MonetColorPolicy.Use.BACKGROUND, palette) != color.getColor()) return true;
        }
        if (view instanceof CompoundButton button && mayMap(button.getButtonTintList(), MonetColorPolicy.Use.ACCENT, palette)) return true;
        if (view instanceof ProgressBar progress && (mayMap(progress.getProgressTintList(), MonetColorPolicy.Use.ACCENT, palette)
                || mayMap(progress.getIndeterminateTintList(), MonetColorPolicy.Use.ACCENT, palette)
                || mayMap(progress.getProgressBackgroundTintList(), MonetColorPolicy.Use.ACCENT, palette))) return true;
        if (view instanceof SeekBar seek && mayMap(seek.getThumbTintList(), MonetColorPolicy.Use.ACCENT, palette)) return true;
        if (view instanceof Switch control && (mayMap(control.getThumbTintList(), MonetColorPolicy.Use.ACCENT, palette)
                || mayMap(control.getTrackTintList(), MonetColorPolicy.Use.ACCENT, palette))) return true;
        try {
            if (switchType.isInstance(view) && accents && (switchOff.getInt(view) != palette.color(Role.OUTLINE)
                    || switchOn.getInt(view) != palette.color(Role.PRIMARY) || switchKnob.getInt(view) != palette.color(Role.ON_PRIMARY))) return true;
            if (iconType.isInstance(view) && !rasterImage((ImageView) view)) {
                int original = (Integer) iconColorGetter.invoke(view);
                if (mapNativeColor(original, MonetColorPolicy.Use.ACCENT, palette) != original) return true;
            }
        } catch (ReflectiveOperationException failure) { feature.report(failure); }
        return tabIconType.isInstance(view) && (accents || text)
                || actionBarContainer.isInstance(view) && surfaces && text;
    }

    private boolean linkCandidate(ColorStateList colors, MonetPalette palette) {
        if (!mayMap(colors, MonetColorPolicy.Use.LINK, palette)) return false;
        try {
            for (int value : (int[]) stateColors.get(colors)) {
                int rgb = value & 0xffffff;
                if (MonetColorPolicy.linkBlue(rgb) || rgb == 0x07c160 || rgb == 0x06ae56 || rgb == 0x1aad19 || rgb == 0x1aad16)
                    return true;
            }
        } catch (IllegalAccessException failure) { feature.report(failure); }
        // Every TextView carries a default link table, even when it contains no links.
        // Neutral defaults alone must not claim otherwise semantic/unmapped message content.
        return false;
    }

    private boolean textCandidate(ColorStateList colors, MonetPalette palette) {
        // Conservative foreground roles also cover a parent which will be recolored earlier in
        // this batch. Semantic colors still fail this allocation-free gate in every role.
        return mayMap(colors, MonetColorPolicy.Use.TEXT, palette)
                || mayMap(colors, MonetColorPolicy.Use.TEXT_ON_PRIMARY, palette)
                || mayMap(colors, MonetColorPolicy.Use.TEXT_ON_INCOMING, palette)
                || mayMap(colors, MonetColorPolicy.Use.TEXT_ON_OUTGOING, palette);
    }

    private boolean mayMap(ColorStateList colors, MonetColorPolicy.Use use, MonetPalette palette) {
        if (colors == null) return false;
        try {
            int[] values = (int[]) stateColors.get(colors);
            int[][] specs = (int[][]) stateSpecs.get(colors);
            if (values == null || specs == null || values.length != specs.length || values.length > MAX_COLOR_STATES) return false;
            int count = 0;
            for (int[] spec : specs) { if (spec == null) return false; count += spec.length; }
            if (count > 64) return false;
            for (int value : values) if (mapNativeColor(value, use, palette) != value) return true;
        } catch (IllegalAccessException failure) { feature.report(failure); }
        return false;
    }

    private boolean backgroundChanges(View view, Drawable original, MonetPalette palette) {
        if (surfaces && text && isChatFooterPanel(view, original)) return true;
        if (!text || (!surfaces && !accents && !bubbles) || view.getBackgroundTintList() != null
                || MonetSurfaceHandoff.backgroundSuspended(view)) return false;
        if (original == null) return surfaces && isMeListHost(view);
        if (backgroundColors.filter(original) != null || original.getConstantState() == null) return false;
        Templates templates = templates(view);
        if (surfaces && menuPatch(view, original, templates) != null) return true;
        if (mallHeaderRole(view, original, palette) != null) return true;
        Role role = trustedBackgroundRole(view, original, templates);
        if (role == null) role = roundedTextBubbleRole(view, original);
        if (role == Role.BUBBLE_INCOMING || role == Role.BUBBLE_OUTGOING) return bubbles && inChat(view);
        if (role == Role.BACKGROUND) return surfaces && isStoryList(view);
        if (role == Role.SURFACE) return surfaces;
        if (surfaces && original.getClass() == NinePatchDrawable.class && isStoryList(view)
                && storyTop(original.getConstantState(), templates) != null) return true;
        if (chatSkin(view, original, templates) != null) return true;
        return shapePlan(original, ownedState(view) == null ? null : ownedState(view).shapeBackground, palette) != null;
    }

    private boolean shapeChanges(Drawable drawable, MonetPalette palette, int depth) {
        if (depth > 3 || drawable == null) return false;
        if (drawable.getClass() == ColorDrawable.class) {
            int color = ((ColorDrawable) drawable).getColor();
            return mapNativeColor(color, MonetColorPolicy.Use.BACKGROUND, palette) != color;
        }
        if (drawable.getClass() == GradientDrawable.class) {
            GradientDrawable shape = (GradientDrawable) drawable;
            return shape.getColors() == null && mayMap(shape.getColor(), MonetColorPolicy.Use.BACKGROUND, palette);
        }
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null || selector.getChildCount() > MAX_SELECTOR_STATES) return false;
        for (int i = 0; i < selector.getChildCount(); i++) if (shapeChanges(selector.getChild(i), palette, depth + 1)) return true;
        return false;
    }

    private void rememberClipped(Bars owner, View view, boolean shown, int index) {
        // The existing native success callback covers hidden branches, including nested
        // reveals. Never add them to the scroll queue when that callback is installed.
        if (!shown && (surfaces || accents || text || bubbles)) {
            owner.hiddenBranches = true;
            return;
        }
        owner.clippedForScroll |= shown;
        owner.clipScrollSeen |= shown;
        View decor = owner.decor.get();
        if (owner.clippedOverflow) {
            owner.clipRootSeen = true;
            View previous = owner.clippedRoot == null ? null : owner.clippedRoot.get();
            View merged = previous == null ? decor : commonRoot(previous, view, decor);
            if (merged != previous) owner.clippedRoot = new WeakReference<>(merged);
            return;
        }
        for (int i = owner.clipped.size() - 1; i >= 0; i--) {
            WeakReference<View> reference = owner.clipped.get(i);
            View previous = reference.get();
            if (previous == null) { owner.clipped.remove(i); continue; }
            if (reference instanceof ClippedRun run) {
                if (index >= 0 && previous == view.getParent() && run.remember(view, index)) return;
            } else if (previous == view) return;
        }
        if (owner.clipped.size() < MAX_ROOTS) {
            owner.clipped.add(index >= 0 && view.getParent() instanceof ViewGroup parent
                    ? new ClippedRun(parent, index, view) : new WeakReference<>(view));
        } else {
            View affected = view;
            for (WeakReference<View> reference : owner.clipped) {
                View previous = reference.get();
                if (previous != null) affected = commonRoot(affected, previous, decor);
            }
            owner.clippedRoot = new WeakReference<>(affected);
            owner.clipped.clear(); // The aggregate replaces the 32 leaves; it is not a 33rd root.
            owner.clippedOverflow = true;
        }
    }

    private void scheduleRetirement(View view, Bars owner) {
        View decor = owner.decor.get();
        if (decor == null) return;
        Activity activity = owner.activity.get();
        if (activity == null) {
            // Token-owned windows can outlive their weak Activity. Both child removal
            // and Decor detach still use the existing bounded compare-restore sweep.
            retirementDirty = true;
            enqueueRetirement();
            return;
        }
        boolean queued = false;
        for (Root root : roots) if (root.retiring && root.windowRoot.get() == decor) {
            View previous = root.view.get();
            if (previous != null && withinWindow(view, previous)) { queued = true; break; }
        }
        if (!queued) {
            roots.removeIf(root -> root.view.get() == null || root.activity.get() == null
                    || root.retiring && root.windowRoot.get() == decor && withinWindow(root.view.get(), view));
            if (rootCount() < MAX_ROOTS) roots.addLast(new Root(view, activity, decor, true));
            else retirementDirty = true; // Rare queue overflow retains one event-driven fallback sweep.
        }
        enqueueRetirement();
    }

    private void enqueueRetirement() {
        if (!retirementPending) {
            retirementPending = true;
            retirementPass++;
            main.post(retirement);
        }
    }

    private void retireOffWindow() {
        if (!active()) { retirementPending = false; clearRetiredRoot(); return; }
        drainExitWatches();
        int remaining = NODES_PER_FRAME;
        while (remaining > 0) {
            if (retiringRoot == null) {
                for (var iterator = roots.iterator(); iterator.hasNext();) {
                    Root root = iterator.next();
                    if (root.retiring) { retiringRoot = root; iterator.remove(); break; }
                }
            }
            if (retiringRoot == null) {
                if (retirementCursor < 0 && retirementDirty) {
                    retirementDirty = false;
                    retirementCursor = journal.size() - 1;
                }
                if (retirementCursor < 0) break;
                remaining--;
                int index = Math.min(retirementCursor--, journal.size() - 1);
                if (index >= 0) retireState(journal.get(index));
                continue;
            }
            View first = retiringRoot.view.get();
            Activity activity = retiringRoot.activity.get();
            View decor = retiringRoot.windowRoot.get();
            if (first == null || first.isAttachedToWindow() && validRegisteredWindow(activity, decor)
                    && first.getRootView() == decor && !foreign(first)
                    || attachedExit(first, activity, decor)) {
                // Same-operation reattach needs no recovery. A finishing/destroyed native
                // window can still supply exit frames while removeView is deferred; leave
                // its weak journal until the existing successful removal signal arrives.
                clearRetiredRoot();
                continue;
            }
            if (retiredDepth == 0) {
                retiredTraversal[0].view = retiringRoot.view;
                retiredTraversal[0].child = -1;
                retiredDepth = 1;
            }
            RetiredNode node = retiredTraversal[retiredDepth - 1];
            View view = node.view.get();
            if (view == null) { node.view = null; retiredDepth--; }
            else {
                if (node.child == -1) {
                    remaining--;
                    State state = ownedState(view);
                    if (state != null && state.windowRoot.get() == decor) retireState(state);
                    node.child = 0;
                }
                if (view instanceof ViewGroup group && node.child < group.getChildCount()) {
                    View child = group.getChildAt(node.child++);
                    if (child != null) {
                        if (retiredDepth == MAX_DEPTH) {
                            retirementDirty = true;
                            clearRetiredRoot();
                        } else {
                            RetiredNode next = retiredTraversal[retiredDepth++];
                            next.view = new WeakReference<>(child);
                            next.child = -1;
                        }
                    }
                } else { node.view = null; retiredDepth--; }
            }
            if (retiredDepth == 0) clearRetiredRoot();
        }
        boolean queued = roots.stream().anyMatch(root -> root.retiring);
        if (retiringRoot != null || queued || retirementCursor >= 0 || retirementDirty) main.postDelayed(retirement, 16);
        else retirementPending = false;
        resumeViewAdmissions();
    }

    private void resumeViewAdmissions() {
        int available = MAX_VIEWS - journal.size();
        for (Bars owner : windows) {
            if (owner.waitingViewSlots == 0 || owner.stopped || owner.removed) continue;
            View decor = owner.decor.get();
            if (!validRegisteredWindow(owner, owner.activity.get(), decor) || !decor.isAttachedToWindow()) continue;
            if (owner.waitingViewSlots > available) {
                if (!retirementPending) reportLimit(Limit.VIEWS);
                continue;
            }
            // Re-arm the existing dirty batch once after room is actually available.
            // No polling, eviction of live records or bypass of the admission check.
            owner.waitingViewSlots = 0;
            owner.boundaryDirty = true;
            scheduleDraw(owner, decor);
        }
    }

    private boolean attachedExit(View view, Activity activity, View decor) {
        if (view == null || !view.isAttachedToWindow() || view.getRootView() != decor) return false;
        if (exitWatch(decor) != null) return true;
        if (activity == null) {
            for (Bars bars : windows) if (bars.decor.get() == decor && bars.removed) return true;
            return false;
        }
        if (activity.isFinishing() || activity.isDestroyed()) return true;
        for (Bars bars : windows) if (bars.activity.get() == activity && bars.decor.get() == decor) return bars.removed;
        return true; // Successful remove/replacement revoked ownership, not AttachInfo.
    }

    private void retireState(State state) {
        if (state.retirementPass == retirementPass) return;
        View view = state.view.get();
        if (view != null && view.isAttachedToWindow() && ownsWindow(view, state) && !foreign(view)
                || attachedExit(view, state.activity.get(), state.windowRoot.get())) return;
        state.retirementPass = retirementPass;
        try {
            if (view == null || restoreForRetirement(view, state)) dropState(state, view);
        } catch (RuntimeException failure) { feature.report(failure); }
    }

    private void clearRetiredRoot() {
        for (RetiredNode node : retiredTraversal) node.view = null;
        retiredDepth = 0;
        retiringRoot = null;
    }

    private State bind(View view, Activity activity, View windowRoot) {
        State state = ownedState(view);
        if (state != null) {
            if (state.activity.get() == activity && state.windowRoot.get() == windowRoot) return state;
            if (!restoreForRetirement(view, state)) return null;
            dropState(state, view);
            if (state.index >= 0) return null;
        }
        if (journal.size() >= MAX_VIEWS) { reportLimit(Limit.VIEWS); return null; }
        state = new State(this, view, activity, windowRoot);
        if (!chargeEntry(state)) return null;
        view.setTag(TAG, state);
        state.index = journal.size();
        journal.add(state);
        return state;
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private boolean ownsWindow(View view, State state) {
        Activity activity = state.activity.get();
        View root = state.windowRoot.get();
        return validRegisteredWindow(activity, root) && withinWindow(view, root);
    }

    private State ownedState(View view) {
        return view.getTag(TAG) instanceof State state && state.owner.get() == this ? state : null;
    }

    private void apply(View view, State state) {
        if (!active()) return;
        MonetPalette palette = palette(view);
        // A native tint owns the underlying shape, including colors visible through its alpha.
        // Restore detached leaves too, before a host reuses them outside the current view.
        if (state.shapeBackground != null && (!state.shapeBackground.isFor(view.getBackground())
                || view.getBackgroundTintList() != null)) {
            restoreShape(state, false);
            batchShapePlans.remove(view);
        }
        if (state.shapeForeground != null && (!state.shapeForeground.isFor(view.getForeground())
                || view.getForegroundTintList() != null)) {
            restoreShape(state, true);
            batchShapePlans.remove(view);
        }
        if (state.background != null && view.getBackgroundTintList() != null) {
            releaseBackground(view);
            batchShapePlans.remove(view);
        }
        if (state.palette != null && state.palette != palette) {
            // Drawable plans and ColorStateList mappings were admitted against the current
            // applied values. Their journals carry the native baseline into a new palette;
            // restoring them here would invalidate that plan before its first write.
            writing++;
            try {
                if (state.background != null) { releaseBackground(view); batchShapePlans.remove(view); }
                if (state.chatImage != null) releaseImage(view);
                releaseChrome(view, state);
                restoreNative(view, state);
            } finally { writing--; }
        }
        state.palette = palette;
        if (MonetSurfaceHandoff.bind(view, this)) applyBackground(view, state);
        if (view.getForegroundTintList() == null) applyShape(view, state, true, palette);
        applyProperty(view, state, Property.BACKGROUND_TINT, palette);
        applyProperty(view, state, Property.FOREGROUND_TINT, palette);
        applyChatImage(view, state, palette);
        applyChrome(view, state, palette);
        applyNative(view, state, palette);
        if (neatType.isInstance(view)) applyProperty(view, state, Property.NEAT_TEXT, palette);
        if (view instanceof TextView) {
            applyProperty(view, state, Property.TEXT, palette);
            applyProperty(view, state, Property.HINT, palette);
            applyProperty(view, state, Property.LINK, palette);
            applyProperty(view, state, Property.COMPOUND_TINT, palette);
        }
        if (view instanceof ImageView image && image.getImageTintList() != null)
            applyProperty(view, state, Property.IMAGE, palette);
        if (view instanceof CompoundButton) applyProperty(view, state, Property.BUTTON, palette);
        if (view instanceof ProgressBar) {
            applyProperty(view, state, Property.PROGRESS, palette);
            applyProperty(view, state, Property.INDETERMINATE, palette);
            applyProperty(view, state, Property.PROGRESS_BACKGROUND, palette);
        }
        if (view instanceof SeekBar || view instanceof Switch) applyProperty(view, state, Property.THUMB, palette);
        if (view instanceof Switch) applyProperty(view, state, Property.TRACK, palette);
        releaseUnused(view, state);
    }

    private boolean hasWrites(State state) {
        return state.profileIcon != null || state.background != null || state.shapeBackground != null || state.shapeForeground != null || state.chatImage != null || !state.changes.isEmpty()
                || state.nativeColors != null && (!nativeState(state).changes.isEmpty()
                || !nativeState(state).appliedFilters.isEmpty() || !nativeState(state).chrome.isEmpty()
                || nativeState(state).footerPanel != null || nativeState(state).footerInput != null);
    }

    private boolean restoreForRetirement(View view, State state) {
        try { restore(view, state); return true; }
        catch (RuntimeException failure) { feature.report(failure); return false; }
    }

    private void dropState(State state, View view) {
        restoreProfileIcon(state); // A cached Drawable can outlive its weak ImageView.
        for (Object charge : List.copyOf(state.weights.keySet())) releaseCharge(state, charge);
        if (view != null) {
            if (view.getTag(TAG) == state) view.setTag(TAG, null);
            MonetSurfaceHandoff.unbind(view, this);
        }
        state.view.clear();
        int index = state.index;
        if (index >= 0) {
            State last = journal.remove(journal.size() - 1);
            if (last != state) { journal.set(index, last); last.index = index; }
            state.index = -1;
        }
    }

    private void releaseUnused(View view, State state) {
        // Even with a null background the list coordinates handoff of its parent's fill.
        if (surfaces && text && isMeList(view) && view.getParent() instanceof View parent
                && isMeListHost(parent)) return;
        if (!hasWrites(state) && !MonetSurfaceHandoff.imageSuspended(view)
                && !MonetSurfaceHandoff.backgroundSuspended(view)) dropState(state, view);
    }

    private void applyProperty(View view, State state, Property property, MonetPalette palette) {
        if (!propertyAllowed(view, property)) {
            Change previous = state.changes.get(property);
            if (previous != null && read(view, property) == previous.applied()) {
                writing++;
                try { write(view, property, previous.original()); } finally { writing--; }
            }
            forgetColor(state, property);
            return;
        }
        ColorStateList current = read(view, property);
        if (current == null) return;
        Change previous = state.changes.get(property);
        ColorStateList original = previous != null && current == previous.applied() ? previous.original() : current;
        MonetColorPolicy.Use currentUse = use(view, state, property);
        int background = effectiveBackground(view, palette);
        if (previous != null && current == previous.applied() && previous.original() == original
                && previous.palette() == palette && previous.use() == currentUse
                && previous.effectiveBackground() == background) return;
        ColorStateList mapped = mapForView(original, currentUse, palette, background);
        if (mapped == original) {
            if (previous != null && current == previous.applied()) {
                writing++;
                try { write(view, property, original); } finally { writing--; }
            }
            state.changes.remove(property);
            releaseColorCharge(state, property);
            return;
        }
        if (previous != null && current == previous.applied() && sameColors(current, mapped)) {
            state.changes.put(property, new Change(original, current, palette, currentUse, background));
            return;
        }
        if (!chargeColor(state, property, mapped)) return;
        writing++;
        try {
            write(view, property, mapped);
        } finally {
            try { rememberColorWrite(view, state, property, original, current, palette, currentUse, background); }
            catch (RuntimeException failure) { feature.report(failure); }
            finally { writing--; }
        }
    }

    private void rememberColorWrite(View view, State state, Property property, ColorStateList original,
                                    ColorStateList before, MonetPalette palette, MonetColorPolicy.Use use, int background) {
        ColorStateList applied = read(view, property);
        if (applied != before) state.changes.put(property, new Change(original, applied, palette, use, background));
    }

    private boolean sameColors(ColorStateList a, ColorStateList b) {
        try {
            return java.util.Arrays.equals((int[]) stateColors.get(a), (int[]) stateColors.get(b));
        } catch (IllegalAccessException failure) { throw new IllegalStateException("State color comparison", failure); }
    }

    private ColorStateList mapForView(ColorStateList original, MonetColorPolicy.Use use,
                                     MonetPalette palette, int background) {
        if (use == MonetColorPolicy.Use.BACKGROUND) return map(original, use, palette);
        // Foreground colours require a known composited background; surface tints themselves
        // are the background write and must not be gated on the old, tinted background.
        if ((background >>> 24) != 255) return original;
        ColorStateList mapped = map(original, use, palette);
        if (mapped == original) return original;
        try {
            int[] before = (int[]) stateColors.get(original), after = (int[]) stateColors.get(mapped);
            for (int i = 0; i < before.length; i++) {
                double oldContrast = MonetPalette.contrast(composite(before[i], background), background);
                double newContrast = MonetPalette.contrast(composite(after[i], background), background);
                if (newContrast < 4.5 && newContrast + 0.05 < oldContrast) return original;
            }
            return mapped;
        } catch (IllegalAccessException failure) { feature.report(failure); return original; }
    }

    private int effectiveBackground(View view, MonetPalette palette) {
        int overlay = 0;
        View current = view;
        for (int depth=0; current!=null && depth<MAX_DEPTH; depth++) {
            if (MonetSurfaceHandoff.backgroundSuspended(current)) return 0;
            State state = ownedState(current);
            Integer color;
            if (state != null && state.background != null && state.background.applied.get() == current.getBackground()
                    && state.background.surfaceRole != null && state.background.surfaceRole != Role.BACKGROUND)
                color = palette.color(state.background.surfaceRole);
            else if (current == view && editMenuLabel(view)
                    && current.getBackground() != null
                    && current.getBackground().getClass() == android.graphics.drawable.RippleDrawable.class)
                color = editMenuRippleSurface(current);
            else color = surfaceColor(current.getBackground(), current.getDrawableState(), 0);
            ColorStateList tint = current.getBackgroundTintList();
            if (tint != null) {
                PorterDuff.Mode tintMode = current.getBackgroundTintMode();
                if (color == null || !pureChrome(current.getBackground(), 0)
                        || tintMode != null && tintMode != PorterDuff.Mode.SRC_IN && tintMode != PorterDuff.Mode.SRC_ATOP)
                    return 0;
                int tinted = tint.getColorForState(current.getDrawableState(), tint.getDefaultColor());
                if (tintMode == PorterDuff.Mode.SRC_ATOP) {
                    if ((color >>> 24) != 255) return 0;
                    color = compositeAlpha(tinted, color);
                } else color = (((tinted >>> 24) * (color >>> 24) + 127) / 255) << 24 | tinted & 0xffffff;
            }
            if (color == null) return 0; // A texture/filter/custom drawable is not a deterministic fill.
            overlay = compositeAlpha(overlay, color);
            if ((overlay >>> 24) == 255) return overlay;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return 0;
    }

    /** 3180 bon/boo: both au5.s and ut5.g put jh0 menu labels directly in m8z. */
    private boolean editMenuLabel(View view) {
        return view instanceof TextView && view.getId() == ids.menuLabel
                && view.getParent() instanceof ViewGroup parent && parent.getId() == ids.menuList
                && RECYCLER_VIEW_TYPES.get(parent.getClass());
    }

    private Integer editMenuRippleSurface(View view) {
        // boo uses selectableItemBackground over fh's opaque black shape; na supplies white
        // text. After fh follows a light palette, the label must see that new surface through
        // its feedback drawable. Ripple ink and its mask are not a static background fill.
        var ripple = (android.graphics.drawable.RippleDrawable) view.getBackground();
        if (ripple.getColorFilter() != null || view.getBackgroundTintList() != null
                || ripple.getNumberOfLayers() > 16) return null;
        int color = 0;
        Drawable mask = ripple.findDrawableByLayerId(android.R.id.mask);
        for (int index = ripple.getNumberOfLayers() - 1; index >= 0; index--) {
            Drawable child = ripple.getDrawable(index);
            if (child == null || ripple.getId(index) == android.R.id.mask || child == mask) continue;
            // Only exact static fills whose native tint/filter can be proved absent.
            // Wrapper/selector descendants cannot borrow their leaf's base-fill colour.
            if (child.getClass() != ColorDrawable.class && child.getClass() != GradientDrawable.class
                    || backgroundColors.nativeColors(child)) return null;
            Integer fill = surfaceColor(child, view.getDrawableState(), 1);
            if (fill == null) return null;
            color = compositeAlpha(color, fill);
            if ((color >>> 24) == 255) return color;
        }
        return color;
    }

    private Integer surfaceColor(Drawable drawable, int[] state, int depth) {
        if (drawable == null) return 0;
        if (depth > 8 || drawable.getColorFilter() != null) return null;
        Class<?> type = drawable.getClass();
        if (type == ColorDrawable.class) return ((ColorDrawable) drawable).getColor();
        if (type == GradientDrawable.class) {
            GradientDrawable gradient = (GradientDrawable) drawable;
            ColorStateList fill = gradient.getColor();
            if (gradient.getColors() != null || fill == null) return null;
            int color = fill.getColorForState(state, fill.getDefaultColor());
            return ((color >>> 24) * gradient.getAlpha() + 127) / 255 << 24 | color & 0xffffff;
        }
        if (type == StateListDrawable.class || type == android.graphics.drawable.AnimatedStateListDrawable.class) {
            Drawable child = drawable.getCurrent();
            return child == drawable ? null : surfaceColor(child, state, depth+1);
        }
        if (type == LayerDrawable.class) {
            LayerDrawable layers = (LayerDrawable) drawable;
            if (layers.getNumberOfLayers() > 16) return null;
            int color = 0;
            for (int index=layers.getNumberOfLayers()-1; index>=0; index--) {
                Integer layer = surfaceColor(layers.getDrawable(index), state, depth+1);
                if (layer == null) return null;
                color = compositeAlpha(color, layer);
                if ((color >>> 24) == 255) return color;
            }
            return color;
        }
        if (type == InsetDrawable.class || type == ScaleDrawable.class || type == ClipDrawable.class || type == RotateDrawable.class) {
            Drawable child = ((DrawableWrapper) drawable).getDrawable();
            // Only a proven full-bounds wrapper can provide the text's contrast surface.
            Rect bounds = drawable.getBounds();
            if (child == null || bounds.right <= bounds.left || bounds.bottom <= bounds.top || !bounds.equals(child.getBounds())) return null;
            return surfaceColor(child, state, depth+1);
        }
        return null;
    }

    private static int compositeAlpha(int foreground, int background) {
        int alpha = foreground >>> 24, backAlpha = background >>> 24;
        if (alpha == 0) return background; // Transparent RGB carries no visible color.
        if (alpha == 255 || backAlpha == 0) return foreground;
        int out = alpha + (backAlpha * (255-alpha) + 127) / 255;
        int rgb = 0;
        for (int shift=0; shift<=16; shift+=8) {
            long numerator = (long) (foreground >>> shift & 255) * alpha * 255
                    + (long) (background >>> shift & 255) * backAlpha * (255-alpha);
            rgb |= (int) ((numerator + (long) out * 127) / ((long) out * 255)) << shift;
        }
        return out << 24 | rgb;
    }

    private static int composite(int foreground, int background) {
        int alpha = foreground >>> 24, inverse = 255 - alpha;
        int red = (((foreground >>> 16) & 255) * alpha + ((background >>> 16) & 255) * inverse + 127) / 255;
        int green = (((foreground >>> 8) & 255) * alpha + ((background >>> 8) & 255) * inverse + 127) / 255;
        int blue = ((foreground & 255) * alpha + (background & 255) * inverse + 127) / 255;
        return 0xff000000 | red << 16 | green << 8 | blue;
    }

    private ColorStateList map(ColorStateList original, MonetColorPolicy.Use use, MonetPalette palette) {
        try {
            int[] colors = (int[]) stateColors.get(original);
            int[][] states = (int[][]) stateSpecs.get(original);
            if (colors == null || states == null || colors.length != states.length
                    || colors.length > MAX_COLOR_STATES) return original;
            int entries = 0;
            for (int[] state : states) entries += state.length;
            if (entries > 64) return original;
            int[] mapped = null;
            for (int i = 0; i < colors.length; i++) {
                int next = MonetColorPolicy.map(colors[i], use, palette, surfaces, accents, text, bubbles);
                if (next != colors[i]) {
                    if (mapped == null) mapped = colors.clone();
                    mapped[i] = next;
                }
            }
            return mapped == null ? original : new ColorStateList(states, mapped);
        } catch (IllegalAccessException failure) {
            feature.report(failure);
            return original;
        }
    }

    private void applyBackground(View view, State state) {
        if (!text || (!surfaces && !accents && !bubbles) || foreign(view) || MonetSurfaceHandoff.backgroundSuspended(view)) return;
        Drawable original = view.getBackground();
        Templates templates = templates(view);
        if (sourceConflict(original, templates)) {
            releaseBackground(view);
            return;
        }
        if (state.background != null) {
            if (backgroundStillOwned(original, state.background)) return;
            releaseBackground(view);
        }
        if (view.getBackgroundTintList() != null) return;
        Drawable.ConstantState constant = original == null ? null : original.getConstantState();
        if (original != null && (constant == null || backgroundColors.filter(original) != null)) return;
        MonetPalette palette = palette(view);
        Role role = null;
        Drawable copy;
        MonetBackgroundColors.Journal colors = null;
        if (original == null) {
            if (!surfaces || !isMeListHost(view)) return;
            View list = ((ViewGroup) view).getChildAt(0);
            if (MonetSurfaceHandoff.backgroundSuspended(list) || MonetSurfaceHandoff.imageSuspended(list)) return;
            copy = new ColorDrawable(palette.color(Role.BACKGROUND));
            colors = backgroundColors.capture(copy);
            if (colors == null) return;
        } else {
            role = mallHeaderRole(view, original, palette);
            if (role == null) role = trustedBackgroundRole(view, original, templates);
            Integer storyTop = original.getClass() == NinePatchDrawable.class && isStoryList(view)
                    ? storyTop(constant, templates) : null;
            if (storyTop != null && !surfaces) return;
            if (role == null) role = roundedTextBubbleRole(view, original);
            if ((role == Role.BUBBLE_INCOMING || role == Role.BUBBLE_OUTGOING) && (!bubbles || !inChat(view))) return;
            if (role == Role.BACKGROUND && (!surfaces || !isStoryList(view))) return;
            if (role == Role.SURFACE && !surfaces) return;
            MenuPatch menu = surfaces && role == null && storyTop == null ? menuPatch(view, original, templates) : null;
            MonetChatSkins.Skin skin = role == null && storyTop == null && menu == null
                    ? chatSkin(view, original, templates) : null;
            if (role == null && storyTop == null && menu == null && skin == null) {
                applyShape(view, state, false, palette);
                return;
            }
            if (backgroundColors.nativeColors(original)) return;
            copy = copyPresentation(constant.newDrawable(view.getResources()).mutate(), original);
            colors = backgroundColors.capture(copy);
            if (colors == null) return;
            if (storyTop != null) {
                copy.setColorFilter(storyFilter(storyTop, palette));
                // These exact two-band patches are opaque. Both band endpoints use the
                // palette's paired on-surface colors; transparent story patches stay unknown.
                role = Role.SURFACE;
            } else if (menu != null) {
                copy.setColorFilter(menuFilter(menu.fill(), palette.color(Role.SURFACE)));
                role = Role.SURFACE;
            } else if (skin != null) {
                MonetChatSkins.recolor(copy, skin, palette);
                role = MonetChatSkins.foregroundSurface(skin);
            } else if (role != null) {
                if (copy instanceof GradientDrawable shape) shape.setColor(palette.color(role));
                else MonetBackgroundColors.tint(copy, ColorStateList.valueOf(palette.color(role)));
            } else if (surfaces && view.getId() == ids.storyBackdrop && original instanceof ColorDrawable gray
                    && (gray.getColor() == 0xffededed || gray.getColor() == 0xff111111)
                    && view.getParent() instanceof View root && root.getId() == ids.meRoot
                    && root.getClass().getName().equals(HOST_ME_ROOT)) {
                ((ColorDrawable) copy).setColor(palette.color(Role.BACKGROUND));
            } else if (!recolorShape(copy, palette, 0)) return;
        }
        if (!chargeBackground(state)) return;
        if (view instanceof TextView && (!chargeColor(state, Property.TEXT, ((TextView)view).getTextColors())
                || !chargeColor(state, Property.HINT, ((TextView)view).getHintTextColors()))) return;
        if (neatType.isInstance(view) && !chargeColor(state, Property.NEAT_TEXT, readNeat(view))) return;
        int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
        // Native setters can assign the drawable before a later callback throws. Capture the
        // proposed write first; restoration still requires the actual current value to match.
        if (colors != null) colors.seal(copy);
        state.background = new Background(constant, copy, backgroundColor(original), role, colors);
        writing++;
        try {
            view.setBackground(copy); view.setPadding(l,t,r,b);
            copy.setState(view.getDrawableState());
            if (view.getBackground() != copy) state.background = null;
        } finally { writing--; }
    }

    private Role mallHeaderRole(View view, Drawable drawable, MonetPalette palette) {
        // 3180 bw5/gyc: anm and the accessibility variant ann share this opaque brand fill.
        if (!surfaces || !accents || view.getId() != ids.mallBanner
                || drawable.getClass() != GradientDrawable.class) return null;
        GradientDrawable shape = (GradientDrawable) drawable;
        ColorStateList fill = shape.getColor();
        if (shape.getAlpha() != 255 || shape.getColors() != null || fill == null || fill.isStateful()
                || fill.getDefaultColor() != 0xff2aae67) return null;
        Bars owner = batchWindow != null ? batchWindow : windowFor(view);
        Activity activity = owner == null ? null : owner.activity.get();
        if (activity == null || !activity.getClass().getName().equals("com.tencent.mm.plugin.mall.ui.MallIndexUIv2"))
            return null;
        // In dark mode PRIMARY is light; keep contrast with the native white labels and icons.
        Role role = palette.isDark() ? Role.PRIMARY_CONTAINER : Role.PRIMARY;
        return MonetPalette.contrast(0xffffffff, palette.color(role)) >= 4.5 ? role : null;
    }

    private Role trustedBackgroundRole(View view, Drawable drawable, Templates templates) {
        SourceKind remembered = rememberedBackground(drawable, templates);
        if (remembered == SourceKind.UNKNOWN) return null;
        Role role = templates == null ? null : trustedRole(drawable, templates.backgrounds());
        Templates appTemplates = applicationTemplates;
        if (role == null && appTemplates != null && templates != appTemplates)
            role = trustedRole(drawable, appTemplates.backgrounds());
        if (role != null) {
            rememberBackgroundSource(view, drawable, role);
            // Registration can discover a conflicting resource semantic in this very call.
            // Do not tint once and reject only on the next frame.
            return rememberedBackground(drawable, templates) == SourceKind.UNKNOWN ? null : role;
        }
        return remembered != null && remembered.role != null
                && (!bubbleRole(remembered.role) || isTextBubble(view)) ? remembered.role : null;
    }
    private Integer storyTop(Drawable.ConstantState state, Templates templates) {
        Object key = patchKey(state);
        SourceKind remembered = checkedSource(key, templates);
        if (remembered == SourceKind.UNKNOWN) return null;
        Integer top = templates == null ? null : templates.stories().get(key);
        Templates appTemplates = applicationTemplates;
        if (top == null && appTemplates != null && templates != appTemplates) top = appTemplates.stories().get(key);
        if (top != null) {
            rememberSource(key, top == 255 ? SourceKind.STORY_LIGHT : SourceKind.STORY_DARK);
            return rememberedSource(key) == SourceKind.UNKNOWN ? null : top;
        }
        return remembered == null ? null : remembered.storyTop;
    }
    private MonetChatSkins.Skin chatSkin(View view, Drawable drawable, Templates templates) {
        if (templates == null) return null;
        MonetChatSkins skins = templates.skins();
        if (skins == null) return null;
        int id = view.getId();
        boolean packet = id == ids.packetBack || id == ids.packetFront;
        if (!packet && !(view instanceof ViewGroup) && id != ids.textBubble) return null;
        MonetChatSkins.Skin skin = id == ids.packetFront && packetArtwork.containsKey(drawable)
                ? MonetChatSkins.Skin.PACKET_ART : skins.match(drawable, cachedSkin);
        Templates appTemplates = applicationTemplates;
        if (skin == null && appTemplates != null && templates != appTemplates && appTemplates.skins() != null)
            skin = appTemplates.skins().match(drawable, cachedSkin);
        if (skin == null || !inChat(view)) return null;
        MonetChatSkins.Skin accepted = switch (skin) {
            case PACKET_SHELL -> id == ids.packetBack && packetLayer(view) ? skin : null;
            case PACKET_ART -> id == ids.packetFront && packetLayer(view) ? skin : null;
            case TRANSFER_ACTIVE, TRANSFER_DONE, TRANSFER_EXPIRED -> id == ids.card
                    && ((view.findViewById(ids.transferTitle) != null && view.findViewById(ids.transferDetail) != null)
                    || (view.findViewById(ids.packetTitle) != null && view.findViewById(ids.packetDetail) != null)) ? skin : null;
            default -> packet ? null : skin;
        };
        if (accepted != null && accepted != MonetChatSkins.Skin.PACKET_ART) {
            rememberCard(drawable, accepted, skins);
            DrawableContainerState selector = selectorState(drawable);
            if (selector == null) {
                if (rememberedSource(skins.sourceKey(drawable)) == SourceKind.UNKNOWN) return null;
            } else for (int i = 0; i < selector.getChildCount(); i++)
                if (rememberedSource(skins.sourceKey(selector.getChild(i))) == SourceKind.UNKNOWN) return null;
        }
        return accepted;
    }

    private boolean packetLayer(View view) {
        return view instanceof ImageView && view.getParent() instanceof View parent
                && parent.getId() == ids.packet;
    }

    private MenuPatch loadMenuPatch(TemplateSource source) {
        // eu5.s0.p uses getDrawable(int) for cfs in its regular PopupWindow branch.
        Drawable drawable;
        try { drawable = source.resources().getDrawable(ids.menuPatch, null); }
        catch (Resources.NotFoundException missing) { return null; }
        if (drawable.getClass() != NinePatchDrawable.class) return null;
        Drawable.ConstantState state = drawable.getConstantState();
        if (state == null) return null;
        boolean night = (source.resources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return new MenuPatch(state, patchKey(state), night ? 44 : 255);
    }

    private MenuPatch menuPatch(View view, Drawable drawable, Templates templates) {
        if (drawable.getClass() != NinePatchDrawable.class
                || !view.getClass().getName().equals("android.widget.PopupWindow$PopupBackgroundView")) return null;
        Drawable.ConstantState state = drawable.getConstantState();
        if (state == null) return null;
        Object key = patchKey(state);
        MenuPatch menu = templates == null ? null : templates.menu();
        if (menu != null && menu.matches(state, key)) return menu;
        Templates app = applicationTemplates;
        menu = app == null || app == templates ? null : app.menu();
        return menu != null && menu.matches(state, key) ? menu : null;
    }

    private static ColorFilter menuFilter(int fill, int surface) {
        // Preserve black and alpha in the patch's shadow while mapping the neutral fill.
        float[] matrix = new float[20];
        matrix[0] = (surface >>> 16 & 255) / (float) fill;
        matrix[6] = (surface >>> 8 & 255) / (float) fill;
        matrix[12] = (surface & 255) / (float) fill;
        matrix[18] = 1;
        return new ColorMatrixColorFilter(matrix);
    }

    private Map<Object, Integer> loadStoryPatches(TemplateSource source) {
        Map<Object, Integer> result = new IdentityHashMap<>();
        for (int id : new int[]{ids.storyLight, ids.storyDark}) {
            Drawable patch;
            try { patch = source.resources().getDrawable(id, source.theme()); }
            catch (android.content.res.Resources.NotFoundException ignored) { continue; }
            if (patch.getClass() != NinePatchDrawable.class) continue;
            var state = patch.getConstantState();
            Object key = patchKey(state);
            int top = id == ids.storyLight ? 255 : 25;
            if (key != null) result.put(key, top);
            if (state != null) result.put(state, top);
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    private static ColorFilter storyFilter(int top, MonetPalette palette) {
        int bottom = top == 255 ? 237 : 17;
        int surface = palette.color(Role.SURFACE), background = palette.color(Role.BACKGROUND);
        float[] matrix = new float[20];
        for (int channel = 0; channel < 3; channel++) {
            int shift = 16 - channel * 8;
            int low = background >>> shift & 255, high = surface >>> shift & 255;
            float scale = (high - low) / (float) (top - bottom);
            matrix[channel * 6] = scale;
            matrix[channel * 5 + 4] = low - scale * bottom;
        }
        matrix[18] = 1;
        return new ColorMatrixColorFilter(matrix);
    }

    private Field resolveNinePatchField() {
        try {
            Class<?> state = Class.forName("android.graphics.drawable.NinePatchDrawable$NinePatchState",
                    false, NinePatchDrawable.class.getClassLoader());
            Field patch = field(state, "mNinePatch");
            if (patch.getType() != NinePatch.class) throw new NoSuchFieldException("NinePatchState.mNinePatch");
            return patch;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // A different Android implementation can still match direct resource states.
            feature.report(unavailable);
            return null;
        }
    }

    private Map<Object, Role> loadTrustedBackgrounds(TemplateSource source) {
        IdentityHashMap<Object, Role> result = new IdentityHashMap<>();
        // The 3180 mh/o_ selectors each contain one of the verified bzp/bzu leaves. Preload both
        // the selectors and their direct IDs to cover the host's layout and programmatic writes.
        registerPatch(result, source, ids.incoming, Role.BUBBLE_INCOMING);
        registerPatch(result, source, ids.outgoing, Role.BUBBLE_OUTGOING);
        registerPatch(result, source, ids.incomingLight, Role.BUBBLE_INCOMING);
        registerPatch(result, source, ids.outgoingLight, Role.BUBBLE_OUTGOING);
        registerPatch(result, source, ids.incomingDark, Role.BUBBLE_INCOMING);
        registerPatch(result, source, ids.outgoingDark, Role.BUBBLE_OUTGOING);
        registerPatch(result, source, ids.backgroundLight, Role.BACKGROUND);
        registerPatch(result, source, ids.backgroundDark, Role.BACKGROUND);
        registerPatch(result, source, ids.surfaceLight, Role.SURFACE);
        registerPatch(result, source, ids.surfaceDark, Role.SURFACE);
        // The generated chat layouts also call Resources.getDrawable(id) without a theme.
        if (source.theme() != null) {
            TemplateSource unthemed = new TemplateSource(source.resources(), null);
            registerPatch(result, unthemed, ids.incoming, Role.BUBBLE_INCOMING);
            registerPatch(result, unthemed, ids.outgoing, Role.BUBBLE_OUTGOING);
            registerPatch(result, unthemed, ids.incomingLight, Role.BUBBLE_INCOMING);
            registerPatch(result, unthemed, ids.outgoingLight, Role.BUBBLE_OUTGOING);
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    private void registerPatch(Map<Object, Role> result, TemplateSource source, int id, Role role) {
        Drawable drawable;
        try { drawable = source.resources().getDrawable(id, source.theme()); }
        catch (Resources.NotFoundException missing) {
            if (source.resources() == application.getResources()) throw missing;
            return; // A window-only resource set may omit a host variant.
        }
        DrawableContainerState selector = selectorState(drawable);
        if (selector != null && selector.getChildCount() == 1) drawable = selector.getChild(0);
        if (drawable.getClass() != NinePatchDrawable.class) return;
        Drawable.ConstantState state = drawable.getConstantState();
        Object key = patchKey(state);
        if (key != null) result.put(key, role);
        // Android's drawable cache keeps the ConstantState weakly, not the decoded patch.
        // Keep the exact resource state alive for this generation, including before first use.
        if (state != null) result.put(state, role);
    }

    private Object patchKey(Drawable.ConstantState state) {
        if (state == null || ninePatch == null || state.getClass() != ninePatch.getDeclaringClass()) return state;
        try {
            return ninePatch.get(state);
        } catch (IllegalAccessException inaccessible) {
            return state;
        }
    }

    private Role trustedRole(Drawable drawable, Map<Object, Role> trusted) {
        if (drawable.getClass() == NinePatchDrawable.class) return trusted.get(patchKey(drawable.getConstantState()));
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null) return null;
        int count = selector.getChildCount();
        if (count < 1 || count > MAX_SELECTOR_STATES) return null;
        // AOSP gives each selector a separate state and mutates cloned children. The decoded
        // NinePatch object survives those copies. Verify every leaf before tinting a whole selector.
        Role role = null;
        for (int i = 0; i < count; i++) {
            Drawable child = selector.getChild(i);
            if (child == null || child.getClass() != NinePatchDrawable.class || backgroundColors.filter(child) != null) return null;
            Role childRole = trusted.get(patchKey(child.getConstantState()));
            if (childRole == null || role != null && role != childRole) return null;
            role = childRole;
        }
        return role;
    }

    private static DrawableContainerState selectorState(Drawable drawable) {
        if (drawable.getClass() == StateListDrawable.class
                && drawable.getConstantState() instanceof DrawableContainerState state) return state;
        return null;
    }

    private boolean profileAction(View view) {
        int id = view.getId();
        if (id != ids.actionIcon && id != ids.actionLabel
                || !(view.getParent() instanceof android.widget.LinearLayout content)
                || !(content.getParent() instanceof android.widget.LinearLayout button)
                || button.getId() != ids.profileButton && button.getId() != ids.profileAltButton) return false;
        View ancestor = button;
        for (int depth = 0; ancestor != null && depth < MAX_DEPTH; depth++) {
            if (isProfileList(ancestor)) return true;
            ancestor = ancestor.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private ProfileSvgAccess resolveProfileSvg() {
        try {
            Class<?> type = Class.forName(ids.modern ? "ji5.d" : "th5.d", false, application.getClassLoader());
            Class<?> base = type.getSuperclass();
            if (base == null || !base.getName().equals(ids.modern ? "ji5.b" : "th5.b") || !Drawable.class.isAssignableFrom(base))
                throw new NoSuchFieldException("Native profile SVG base");
            Field paint = field(base, "d");
            if (paint.getType() != Paint.class || java.lang.reflect.Modifier.isStatic(paint.getModifiers()))
                throw new NoSuchFieldException("Native profile SVG paint");
            return new ProfileSvgAccess(type, paint);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            feature.report(unavailable);
            return null; // Optional action icon, never guess an unknown drawable or block surfaces.
        }
    }

    private Paint profilePaint(Drawable image) {
        if (profileSvg == null || image == null || image.getClass() != profileSvg.type()) return null;
        try { return (Paint) profileSvg.paint().get(image); }
        catch (IllegalAccessException unavailable) { throw new IllegalStateException("Profile SVG paint", unavailable); }
    }

    private ColorFilter profileFilter(Drawable image) {
        Paint paint = profilePaint(image);
        return paint == null ? null : paint.getColorFilter();
    }

    private boolean profileIconCandidate(ImageView view) {
        if (!accents || !text || view.getId() != ids.actionIcon
                || MonetUiTheme.isForegroundProtected(view) || !profileAction(view)) return false;
        return profileFilterColor(profileFilter(view.getDrawable())) != 0;
    }

    private int profileFilterColor(ColorFilter filter) {
        for (int index = 0; index < profileLinkFilters.length; index++) {
            if (profileLinkFilters[index].equals(filter)) return switch (index) {
                case 0 -> 0xff576b95;
                case 1 -> 0xff7d90a9;
                default -> 0xff4c6590;
            };
        }
        return 0;
    }

    /** 3180 e10: k_b and k_g are siblings in k_l, below k_r / ka6. */
    private boolean voiceCursor(ImageView view) {
        if (view.getId() != ids.cursor || view.getClass() != ImageView.class
                || !(view.getParent() instanceof android.widget.RelativeLayout body) || body.getId() != ids.voiceBody
                || !(body.getParent() instanceof android.widget.RelativeLayout panel) || panel.getId() != ids.voicePanel
                || !(panel.getParent() instanceof android.widget.FrameLayout root) || root.getId() != ids.voiceRoot) return false;
        for (int i = 0; i < body.getChildCount(); i++) {
            View sibling = body.getChildAt(i);
            if (sibling instanceof android.widget.RelativeLayout && sibling.getId() == ids.cursorSibling) return true;
        }
        return false;
    }
    private boolean voiceCursorCandidate(ImageView view) {
        return text && bubbles && voiceCursor(view) && !MonetUiTheme.isForegroundProtected(view)
                && view.getImageTintList() == null && profilePaint(view.getDrawable()) != null
                && voiceCursorFilter.equals(profileFilter(view.getDrawable()));
    }
    private void applyVoiceCursor(ImageView view, State state, MonetPalette palette) {
        Drawable image = view.getDrawable();
        ProfileIcon previous = state.profileIcon;
        boolean owned = previous != null && previous.image().get() == image && profileFilter(image) == previous.applied();
        if (owned && previous.palette() == palette && text && bubbles
                && view.getImageTintList() == null && !MonetUiTheme.isForegroundProtected(view)) return;
        if (previous != null) restoreProfileIcon(state);
        if (!voiceCursorCandidate(view)) return;
        if (state.profileIconCharge == null) state.profileIconCharge = charge(state, BACKGROUND_BYTES);
        if (state.profileIconCharge == null) return;
        PorterDuffColorFilter applied = new PorterDuffColorFilter(palette.color(Role.BUBBLE_OUTGOING), PorterDuff.Mode.SRC_ATOP);
        state.profileIcon = new ProfileIcon(new WeakReference<>(image), profileFilter(image), applied, palette);
        writing++;
        try { image.setColorFilter(applied); }
        finally { writing--; view.invalidate(); }
    }
    private void applyProfileIcon(ImageView view, State state, MonetPalette palette) {
        if (state.profileIcon == null && !profileIconCandidate(view) && !voiceCursorCandidate(view)) return;
        if (voiceCursor(view)) { applyVoiceCursor(view, state, palette); return; }
        Drawable image = view.getDrawable();
        Paint paint = profilePaint(image);
        ColorFilter current = paint == null ? null : paint.getColorFilter();
        ProfileIcon previous = state.profileIcon;
        boolean owned = previous != null && previous.image().get() == image && current == previous.applied();
        int originalColor = profileFilterColor(owned ? previous.original() : current);
        int background = effectiveBackground(view, palette);
        boolean readable = accents && text && !MonetUiTheme.isForegroundProtected(view)
                && originalColor != 0 && (background >>> 24) == 255 && paint != null;
        if (readable) {
            int alpha = paint.getAlpha() << 24;
            double originalContrast = MonetPalette.contrast(composite(alpha | originalColor & 0xffffff, background), background);
            double mappedContrast = MonetPalette.contrast(composite(alpha | palette.color(Role.PRIMARY) & 0xffffff, background), background);
            readable = mappedContrast >= 4.5 || mappedContrast + 0.05 >= originalContrast;
        }
        if (previous != null) {
            if (owned && previous.palette() == palette && readable
                    && view.getImageTintList() == null && profileAction(view)) return;
            restoreProfileIcon(state);
        }
        if (!readable || !profileIconCandidate(view) || view.getImageTintList() != null) return;
        if (state.profileIconCharge == null) state.profileIconCharge = charge(state, BACKGROUND_BYTES);
        if (state.profileIconCharge == null) return;
        PorterDuffColorFilter applied = new PorterDuffColorFilter(palette.color(Role.PRIMARY), PorterDuff.Mode.SRC_ATOP);
        state.profileIcon = new ProfileIcon(new WeakReference<>(image), profileFilter(image), applied, palette);
        writing++;
        try { image.setColorFilter(applied); }
        finally { writing--; view.invalidate(); }
    }

    private void restoreProfileIcon(State state) {
        ProfileIcon previous = state.profileIcon;
        if (previous == null) return;
        Drawable image = previous.image().get();
        if (image != null && profileFilter(image) == previous.applied()) {
            writing++;
            try { image.setColorFilter(previous.original()); }
            finally {
                writing--;
                if (state.view.get() instanceof ImageView view && view.getDrawable() == image) view.invalidate();
            }
        }
        state.profileIcon = null;
        releaseCharge(state, state.profileIconCharge);
        state.profileIconCharge = null;
    }

    private boolean isStoryList(View view) {
        return isMeList(view) || isProfileList(view);
    }

    private boolean isProfileList(View view) {
        // ContactInfoUI can run through VAS. Identify its exact 3180 dpx hierarchy instead
        // of assuming that every View context unwraps to a ContactInfoUI Activity.
        return view.getId() == android.R.id.list
                && view.getClass().getName().equals("com.tencent.mm.ui.widget.listview.PullDownListView")
                && view.getParent() instanceof android.widget.RelativeLayout container
                && container.getParent() instanceof android.widget.LinearLayout body && body.getId() == ids.profileBody
                && body.getParent() instanceof View root && root.getId() == ids.profileRoot
                && root.getClass().getName().equals(HOST_ME_ROOT);
    }

    private boolean isMeList(View view) {
        return view.getId() == android.R.id.list
                && view.getClass().getName().equals("com.tencent.mm.ui.widget.listview.PullDownListView")
                && view.getParent() instanceof View parent
                && parent.getClass().getName().equals("com.tencent.mm.view.TouchableLayout")
                && parent.getParent() instanceof View root && root.getId() == ids.meRoot
                && root.getClass().getName().equals(HOST_ME_ROOT);
    }

    private boolean isMeListHost(View view) {
        return view.getId() == ids.meList && view instanceof ViewGroup host && host.getChildCount() == 1
                && isMeList(host.getChildAt(0));
    }

    private Role roundedTextBubbleRole(View view, Drawable drawable) {
        // The 3180 type-1 binders replace the layout selector with czs/d0a, a solid 4dp round.
        if (drawable.getClass() != GradientDrawable.class || view.getId() != ids.textBubble
                || !view.getClass().getName().equals("com.tencent.mm.ui.widget.MMNeat7extView")) return null;
        GradientDrawable shape = (GradientDrawable) drawable;
        ColorStateList fill = shape.getColor();
        if (fill == null || fill.isStateful() || shape.getShape() != GradientDrawable.RECTANGLE
                || shape.getColors() != null || shape.getCornerRadii() != null
                || shape.getCornerRadius() != Math.round(4f * view.getResources().getDisplayMetrics().density))
            return null;
        return switch (fill.getDefaultColor()) {
            case 0xffffffff, 0xff2c2c2c -> Role.BUBBLE_INCOMING;
            case 0xff95ec69, 0xff3eb575 -> Role.BUBBLE_OUTGOING;
            default -> null;
        };
    }

    private boolean chatPanelHost(View view) {
        for (int depth = 0; view != null && depth < MAX_DEPTH; depth++) {
            if (view.getId() == ids.appPanel && chatAppPanelType.isInstance(view)
                    || chatEmojiPanelType.isInstance(view)) return true;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private boolean inChat(View view) {
        for (int depth=0; view!=null && depth<MAX_DEPTH; depth++) {
            String name = view.getClass().getName();
            if (view.getId() == ids.layoutRoot || view.getId() == ids.chatBody
                    || name.equals("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")) return true;
            view = view.getParent() instanceof View parent ? parent : null;
        }
        return false;
    }

    private boolean recolorShape(Drawable drawable, MonetPalette palette, int depth) {
        if (depth > 3) return false;
        if (drawable.getClass() == ColorDrawable.class) {
            ColorDrawable color = (ColorDrawable) drawable;
            int mapped = mapNativeColor(color.getColor(), MonetColorPolicy.Use.BACKGROUND, palette);
            if (mapped == color.getColor()) return false;
            color.setColor(mapped); return true;
        }
        if (drawable.getClass() == GradientDrawable.class) {
            GradientDrawable shape = (GradientDrawable) drawable;
            if (shape.getColors() != null) return false;
            ColorStateList fill = shape.getColor();
            if (fill == null) return false;
            ColorStateList mapped = map(fill, MonetColorPolicy.Use.BACKGROUND, palette);
            if (mapped == fill) return false;
            shape.setColor(mapped); return true;
        }
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null) return false;
        boolean changed = false;
        for (int i = 0; i < selector.getChildCount(); i++) {
            changed |= recolorShape(selector.getChild(i), palette, depth + 1);
        }
        return changed;
    }

    private boolean safeShape(Drawable drawable, int depth) {
        if (depth > 3 || drawable == null || drawable.getColorFilter() != null) return false;
        if (drawable.getClass() == ColorDrawable.class || drawable.getClass() == GradientDrawable.class) return true;
        DrawableContainerState selector = selectorState(drawable);
        if (selector == null || selector.getChildCount() > MAX_SELECTOR_STATES) return false;
        for (int i = 0; i < selector.getChildCount(); i++) {
            if (!safeShape(selector.getChild(i), depth + 1)) return false;
        }
        return true;
    }

    private Drawable copyPresentation(Drawable copy, Drawable current) {
        // NinePatch/Bitmap Paint alpha and Drawable level are instance state, not resource
        // ConstantState. ColorDrawable already carries its base alpha and treats setAlpha
        // multiplicatively, so copying its reported effective alpha would apply it twice.
        if (!(copy instanceof ColorDrawable)) copy.setAlpha(current.getAlpha());
        copy.setLevel(current.getLevel());
        copy.setState(current.getState());
        copy.setLayoutDirection(current.getLayoutDirection());
        copy.setVisible(current.isVisible(), false);
        backgroundColors.copyDensity(copy, current);
        return copy;
    }

    private static boolean backgroundStillOwned(Drawable current, Background snapshot) {
        if (current == null || current != snapshot.applied.get()) return false;
        if (snapshot.colors != null) return snapshot.colors.matches(current);
        if (current.getClass() == ColorDrawable.class || current.getClass() == GradientDrawable.class)
            return backgroundColor(current) == snapshot.appliedColor;
        return true;
    }

    @Override public void releaseBackground(View view) {
        if (MonetSurfaceHandoff.backgroundSuspended(view) && isMeList(view)
                && view.getParent() instanceof View host && isMeListHost(host)) {
            releaseBackground(host);
        }
        State state = ownedState(view);
        if (state == null) return;
        traceView(MonetTrace.RESTORE, "before_release_background", view, state);
        releaseChrome(view, state);
        restoreShape(state, false);
        if (state.background == null) {
            traceView(MonetTrace.RESTORE, "after_release_background", view, state);
            return;
        }
        Background background = state.background;
        Drawable applied = background.applied.get();
        if (background.colors != null && applied != null) {
            // Cached/detached copies also retain our colours. Restore their exact weak leaves,
            // independently of a new live background; never touch the replacement view value.
            writing++;
            try {
                boolean remove = background.original == null && view.getBackground() == applied && background.colors.matches(applied);
                background.colors.restore(applied);
                if (remove) {
                    int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
                    view.setBackground(null); view.setPadding(l, t, r, b);
                }
            } finally { writing--; }
        } else if (backgroundStillOwned(view.getBackground(), background)) {
            writing++;
            try {
                int l = view.getPaddingLeft(), t = view.getPaddingTop(), r = view.getPaddingRight(), b = view.getPaddingBottom();
                view.setBackground(background.original == null ? null
                        : copyPresentation(background.original.newDrawable(view.getResources()).mutate(), view.getBackground()));
                view.setPadding(l, t, r, b);
            } finally { writing--; }
        }
        state.background = null;
        releaseCharge(state, state.backgroundCharge); state.backgroundCharge=null;
        traceView(MonetTrace.RESTORE, "after_release_background", view, state);
    }

    private boolean isChatCanvas(ImageView view) {
        return view.getId() == ids.chatBackground
                && view.getClass().getName().equals("com.tencent.mm.ui.chatting.ChattingImageBGView");
    }

    private void applyChatImage(View view, State state, MonetPalette palette) {
        if (!surfaces || !text || !(view instanceof ImageView image) || !isChatCanvas(image)
                || MonetSurfaceHandoff.imageSuspended(view) || MonetSurfaceHandoff.backgroundSuspended(view) || foreign(view)) return;
        Drawable current=image.getDrawable();
        if (state.chatImage != null) {
            if (backgroundStillOwned(current, state.chatImage)) return;
            restoreChatImage(view, state);
        }
        if(current==null || current.getClass()!=ColorDrawable.class || current.getConstantState()==null) {
            state.chatImage=null;releaseCharge(state,state.chatImageCharge);state.chatImageCharge=null;return;
        }
        if (backgroundColors.nativeColors(current)) return;
        int original=((ColorDrawable)current).getColor();
        int mapped=mapNativeColor(original,MonetColorPolicy.Use.BACKGROUND,palette);
        if(mapped==original)return;
        ColorDrawable applied=(ColorDrawable)copyPresentation(current.getConstantState().newDrawable(view.getResources()).mutate(),current);
        MonetBackgroundColors.Journal colors=backgroundColors.capture(applied);
        if(colors==null)return;
        backgroundColors.fill(applied,mapped);colors.seal(applied);
        if(state.chatImageCharge==null) {state.chatImageCharge=charge(state,BACKGROUND_BYTES);if(state.chatImageCharge==null)return;}
        state.chatImage = new Background(current.getConstantState(), applied, original, Role.BACKGROUND, colors);
        writing++;
        try { image.setImageDrawable(applied); }
        finally { writing--; }
    }

    @Override public void releaseImage(View view) {
        State state=ownedState(view);
        if(state!=null)restoreChatImage(view,state);
    }

    private void restoreChatImage(View view, State state) {
        if(state.chatImage==null)return;
        Drawable applied=state.chatImage.applied.get();
        if(state.chatImage.colors!=null && applied!=null) {
            writing++;
            try { state.chatImage.colors.restore(applied); }
            finally { writing--; }
        } else if(view instanceof ImageView image && backgroundStillOwned(image.getDrawable(), state.chatImage)) {
            writing++;
            try { image.setImageDrawable(state.chatImage.original.newDrawable(view.getResources())); }
            finally { writing--; }
        }
        state.chatImage=null;releaseCharge(state,state.chatImageCharge);state.chatImageCharge=null;
    }

    private void applyBars(Activity activity) {
        Bars bars = windowFor(activity.getWindow().getDecorView());
        if (bars == null) return;
        if (!systemBars || MonetSurfaceHandoff.barsSuspended(activity.getWindow().getDecorView())) return;
        MonetPalette palette = palette(activity.getWindow().getDecorView());
        int lightMask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        boolean drawnStatus = ownsDrawnStatus(bars);
        boolean drawnNavigation = ownsDrawnNavigation(bars);
        if (bars.applied && bars.palette == palette && bars.appliedDrawnStatus == drawnStatus && bars.appliedDrawnNavigation == drawnNavigation
                && activity.getWindow().getStatusBarColor() == bars.appliedStatus
                && activity.getWindow().getNavigationBarColor() == bars.appliedNavigation
                && (activity.getWindow().getDecorView().getSystemUiVisibility() & lightMask) == bars.appliedLightFlags) return;
        if (bars.applied) releaseWindowBars(activity, bars);
        bars.status = activity.getWindow().getStatusBarColor();
        bars.navigation = activity.getWindow().getNavigationBarColor();
        bars.palette = palette;
        View decor = activity.getWindow().getDecorView();
        bars.originalLightFlags = decor.getSystemUiVisibility() & lightMask;
        bars.appliedLightFlags = palette.isDark() ? 0 : lightMask;
        bars.appliedStatus = (bars.status >>> 24) == 255 ? palette.color(Role.STATUS_BAR) : bars.status;
        bars.appliedNavigation = (bars.navigation >>> 24) == 255 ? palette.color(Role.NAVIGATION_BAR) : bars.navigation;
        bars.appliedDrawnStatus = drawnStatus;
        bars.appliedDrawnNavigation = drawnNavigation;
        bars.applied = true; // Mark the captured baseline before the first fallible native write.
        if (bars.status != bars.appliedStatus) activity.getWindow().setStatusBarColor(bars.appliedStatus);
        if (bars.navigation != bars.appliedNavigation) activity.getWindow().setNavigationBarColor(bars.appliedNavigation);
        // Transparent Windows pair icons only when our verified opaque native fill is underneath.
        int mask = ((bars.appliedStatus >>> 24) == 255 || drawnStatus ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0)
                | ((bars.appliedNavigation >>> 24) == 255 || drawnNavigation ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        bars.appliedLightFlags = (bars.originalLightFlags & ~mask) | (bars.appliedLightFlags & mask);
        decor.setSystemUiVisibility((decor.getSystemUiVisibility() & ~lightMask) | bars.appliedLightFlags);
        bars.applied = true;
    }

    // Match the verified dispatchDraw rectangle; an opaque color alone is not a visible bar.
    private boolean navigationRegionDrawn(View frame) throws IllegalAccessException {
        Object insets = navigationInsets.get(frame);
        if (insets == null || statusPaint.get(frame) == null || frame.getMeasuredWidth() <= 0 || frame.getMeasuredHeight() <= 0)
            return false;
        int left = insetLeft.getInt(insets), right = insetRight.getInt(insets);
        return left > right ? navigationLeft.getInt(frame) > 0
                : right > left ? navigationRight.getInt(frame) > 0 : navigationBottom.getInt(frame) > 0;
    }
    private boolean ownsDrawnNavigation(Bars bars) {
        View frame = bars.drawnNavigationFrame == null ? null : bars.drawnNavigationFrame.get();
        if (frame == null || frame.getClass() != edgeStatusFrameType || !frame.isShown()
                || !withinWindow(frame, bars.decor.get())) return false;
        State state = ownedState(frame);
        NativeChange change = state == null || state.nativeColors == null ? null
                : state.nativeColors.changes.get(NativeColor.NAVIGATION_BACKGROUND);
        try { return change != null && navigationRegionDrawn(frame) && (navigationBackground.getInt(frame) >>> 24) == 255
                && navigationBackground.getInt(frame) == change.applied(); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("Native navigation fill", failure); }
    }
    private boolean ownsDrawnStatus(Bars bars) {
        View frame = bars.drawnStatusFrame == null ? null : bars.drawnStatusFrame.get();
        if (frame == null || !frame.isShown() || !withinWindow(frame, bars.decor.get())) return false;
        State state = ownedState(frame);
        NativeChange change = state == null || state.nativeColors == null ? null
                : state.nativeColors.changes.get(NativeColor.STATUS_BACKGROUND);
        try { return change != null && opaqueStatusFrame(frame) && statusBackground.getInt(frame) == change.applied(); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("Native status fill", failure); }
    }

    @Override public void releaseNavigationBackground(Activity activity) {
        RuntimeException failure = null;
        for (State state : List.copyOf(journal)) {
            View view = state.view.get();
            if (view == null || state.activity.get() != activity || view.getClass() != edgeStatusFrameType) continue;
            try {
                NativeChange prior = state.nativeColors == null ? null : state.nativeColors.changes.get(NativeColor.NAVIGATION_BACKGROUND);
                if (prior != null && navigationBackground.getInt(view) == prior.applied()) {
                    navigationBackground.setInt(view, prior.original());
                    view.invalidate();
                }
                discardNative(state, NativeColor.NAVIGATION_BACKGROUND);
            } catch (ReflectiveOperationException | RuntimeException error) {
                if (failure == null) failure = new IllegalStateException("Native navigation background restore", error);
                else failure.addSuppressed(error);
            }
        }
        if (failure != null) throw failure;
    }

    @Override public void releaseBars(Activity activity) {
        RuntimeException failure = null;
        // Handoff is infrequent and bounded by the existing weak journal, never a per-frame scan.
        for (State state : List.copyOf(journal)) {
            View view = state.view.get();
            if (view == null || state.activity.get() != activity || !statusFrame(view)) continue;
            try {
                restoreStatusFrame(view, state);
                NativeChange prior = state.nativeColors == null ? null : state.nativeColors.changes.get(NativeColor.NAVIGATION_BACKGROUND);
                if (prior != null && view.getClass() == edgeStatusFrameType && navigationBackground.getInt(view) == prior.applied()) {
                    navigationBackground.setInt(view, prior.original()); view.invalidate();
                }
                discardNative(state, NativeColor.NAVIGATION_BACKGROUND);
            }
            catch (ReflectiveOperationException | RuntimeException error) {
                if (failure == null) failure = new IllegalStateException("Native status restore", error);
                else failure.addSuppressed(error);
            }
        }
        for (Bars bars : windows) {
            if (!bars.primary || bars.activity.get() != activity || !bars.applied) continue;
            try { releaseWindowBars(activity, bars); }
            catch (RuntimeException error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
        }
        if (failure != null) throw failure;
    }

    private void releaseWindowBars(Activity activity, Bars bars) {
        Window window = bars.window.get();
        View decor = bars.decor.get();
        if (window == null) { bars.applied = false; return; }
        RuntimeException failure = null;
        try {
            if (window.getStatusBarColor() == bars.appliedStatus)
                window.setStatusBarColor(bars.status);
        } catch (RuntimeException error) { failure = error; }
        try {
            if (window.getNavigationBarColor() == bars.appliedNavigation)
                window.setNavigationBarColor(bars.navigation);
        } catch (RuntimeException error) {
            if (failure == null) failure = error; else failure.addSuppressed(error);
        }
        try {
            int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (decor != null && (decor.getSystemUiVisibility() & mask) == bars.appliedLightFlags)
                decor.setSystemUiVisibility((decor.getSystemUiVisibility() & ~mask) | bars.originalLightFlags);
        } catch (RuntimeException error) {
            if (failure == null) failure = error; else failure.addSuppressed(error);
        }
        if (failure != null) throw failure;
        bars.applied = false;
    }

    private MonetPalette palette(View view) {
        boolean night = (view.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        String mode = currentPalette.settings().mode();
        return mode.equals("DARK") || mode.equals("AUTO") && night ? dark : light;
    }

    private ResolvedPalette resolvePalettes(PaletteSettings settings) {
        return new ResolvedPalette(settings, resolvePalette(settings, false), resolvePalette(settings, true));
    }
    private MonetPalette resolvePalette(PaletteSettings settings, boolean night) {
        int seed = settings.seed();
        if (!settings.source().equals("SYSTEM") || Build.VERSION.SDK_INT < 31) return MonetPalette.custom(seed, night);
        EnumMap<Role, Integer> resolved = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            String name = MonetPalette.systemColorName(role, night);
            if (name == null) continue;
            int id = application.getResources().getIdentifier(name, "color", "android");
            if (id != 0) resolved.put(role, application.getResources().getColor(id, application.getTheme()));
        }
        return resolved.containsKey(Role.PRIMARY) && resolved.containsKey(Role.SURFACE)
                ? MonetPalette.fromSystem(night, resolved) : MonetPalette.custom(seed, night);
    }

    private void requestResourceRefresh() {
        retryDeferredExits();
        resourceRevision++;
        refreshConfiguredWindows();
        requestPalette(true);
    }

    private void requestPalette(boolean sampleSystem) {
        if (!active()) return;
        systemSamplePending |= sampleSystem;
        if (palettePending) return;
        sampleSystem = systemSamplePending;
        systemSamplePending = false;
        TemplateSource app = source(application);
        int requestedMode = app.resources().getConfiguration().uiMode;
        boolean hostModeChanged = requestedMode != hostMode;
        long revision = resourceRevision;
        boolean reloadApp = hostModeChanged || revision != loadedResourceRevision;
        ResolvedPalette requested = requestedPalette;
        boolean resolveColors = hostModeChanged || sampleSystem && Build.VERSION.SDK_INT >= 31
                && requested.settings().source().equals(MonetSettings.SYSTEM);
        List<WindowLoad> loads = new ArrayList<>();
        for (Bars owner : windows) {
            Activity activity = owner.activity.get();
            View decor = owner.decor.get();
            if (!validRegisteredWindow(owner, activity, decor)) continue;
            TemplateSource source = windowSource(activity, decor, app);
            if (source.equals(app)) {
                owner.templates = null;
                continue;
            }
            WindowTemplates old = owner.templates;
            if (old == null || !old.matches(source) || old.revision() != revision || hostModeChanged)
                loads.add(new WindowLoad(owner, source));
        }
        if (!resolveColors && !reloadApp && loads.isEmpty()) return;
        palettePending = true;
        try {
            feature.submit(() -> {
                boolean delivered = false;
                try {
                    Templates nextApp = reloadApp ? loadTemplates(app) : null;
                    Map<TemplateSource, Templates> decoded = new HashMap<>();
                    List<LoadedWindow> completed = new ArrayList<>(loads.size());
                    for (WindowLoad load : loads) {
                        if (!active()) return;
                        Templates templates = decoded.computeIfAbsent(load.source(), this::loadTemplates);
                        // Deliver the actual result, never re-query a mutable native key on main.
                        completed.add(new LoadedWindow(load, java.util.Objects.requireNonNull(templates)));
                    }
                    ResolvedPalette next = null;
                    if (resolveColors && active()) {
                        try { MonetUiTheme.refresh(application); }
                        catch (RuntimeException failure) { feature.report(failure); }
                        com.nice.mm.runtime.host.groupbar.GroupBarServices.refreshTheme();
                        com.nice.mm.runtime.host.home.HomeServices.refreshTheme();
                        com.nice.mm.runtime.host.sidepanel.PanelServices.refreshTheme();
                        next = resolvePalettes(requested.settings());
                    }
                    ResolvedPalette resolved = next;
                    postPaletteCompletion(() -> {
                        palettePending = false;
                        // A newer configuration supersedes this entire resource snapshot.
                        if (revision == resourceRevision && requestedMode == application.getResources().getConfiguration().uiMode) {
                            if (nextApp != null) {
                                applicationTemplates = nextApp;
                                loadedResourceRevision = revision;
                            }
                            hostMode = requestedMode;
                            for (LoadedWindow result : completed) {
                                WindowLoad load = result.request();
                                Bars owner = load.owner();
                                Activity activity = owner.activity.get();
                                View decor = owner.decor.get();
                                TemplateSource source = load.source();
                                if (windows.contains(owner) && validRegisteredWindow(owner, activity, decor)
                                        && source.equals(windowSource(activity, decor, app))) {
                                    owner.templates = new WindowTemplates(new WeakReference<>(source.resources()),
                                            new WeakReference<>(source.theme()), source.theme() != null, revision, result.templates());
                                    if (nextApp == null) enqueue(decor, owner);
                                }
                            }
                            synchronized (this) {
                                if (resolved != null && requested == requestedPalette
                                        && (hostModeChanged || !requested.equals(resolved))) publishPalette(resolved);
                            }
                            if (nextApp != null) refreshConfiguredWindows();
                        }
                        requestPalette(false);
                    });
                    delivered = true;
                } finally {
                    if (!delivered) postPaletteCompletion(() -> {
                        palettePending = false;
                        if (revision != resourceRevision) requestPalette(false);
                    });
                }
            });
        } catch (RejectedExecutionException failure) {
            palettePending = false;
            feature.report(failure);
        }
    }

    private synchronized void postPaletteCompletion(Runnable completion) {
        if (active()) main.post(feature.guard(() -> { if (active()) completion.run(); }));
    }

    private MonetColorPolicy.Use use(View view, State state, Property property) {
        if (property == Property.TEXT && view instanceof TextView && view.getId() == ids.actionLabel && profileAction(view))
            return MonetColorPolicy.Use.LINK;
        if (property == Property.LINK) return MonetColorPolicy.Use.LINK;
        if (property == Property.BACKGROUND_TINT || property == Property.FOREGROUND_TINT) return MonetColorPolicy.Use.BACKGROUND;
        if (property == Property.HINT) return MonetColorPolicy.Use.HINT;
        if (property != Property.TEXT && property != Property.NEAT_TEXT) return MonetColorPolicy.Use.ACCENT;
        if (state.background != null && state.background.applied.get() == view.getBackground()) {
            if (state.background.surfaceRole == Role.BUBBLE_INCOMING) return MonetColorPolicy.Use.TEXT_ON_INCOMING;
            if (state.background.surfaceRole == Role.BUBBLE_OUTGOING) return MonetColorPolicy.Use.TEXT_ON_OUTGOING;
        }
        int color = state.background != null && state.background.applied.get() == view.getBackground()
                ? state.background.nativeColor : state.shapeBackground != null && state.shapeBackground.isFor(view.getBackground())
                && state.shapeBackground.sourceColor() != null ? state.shapeBackground.sourceColor() : backgroundColor(view.getBackground());
        ColorStateList tint = view.getBackgroundTintList();
        if (tint != null) {
            Change tinted = state.changes.get(Property.BACKGROUND_TINT);
            ColorStateList nativeTint = tinted != null && tint == tinted.applied() ? tinted.original() : tint;
            color = nativeTint.getColorForState(view.getDrawableState(), nativeTint.getDefaultColor());
        }
        int rgb = color & 0xffffff;
        if (accents && (rgb == 0x07c160 || rgb == 0x06ae56 || rgb == 0x1aad19 || rgb == 0x1aad16))
            return MonetColorPolicy.Use.TEXT_ON_PRIMARY;
        if (bubbles && (rgb == 0x95ec69 || rgb == 0x97ec6a || rgb == 0xa9e97a || rgb == 0x98e165))
            return MonetColorPolicy.Use.TEXT_ON_OUTGOING;
        return MonetColorPolicy.Use.TEXT;
    }

    private static int backgroundColor(Drawable drawable) {
        if (drawable instanceof ColorDrawable color) return color.getColor();
        if (drawable instanceof GradientDrawable gradient && gradient.getColor() != null)
            return gradient.getColor().getDefaultColor();
        return 0;
    }

    private ColorStateList read(View view, Property property) {
        return switch (property) {
            case TEXT -> ((TextView) view).getTextColors();
            case NEAT_TEXT -> readNeat(view);
            case HINT -> ((TextView) view).getHintTextColors();
            case LINK -> ((TextView) view).getLinkTextColors();
            case BACKGROUND_TINT -> view.getBackgroundTintList();
            case FOREGROUND_TINT -> view.getForegroundTintList();
            case COMPOUND_TINT -> ((TextView) view).getCompoundDrawableTintList();
            case IMAGE -> ((ImageView) view).getImageTintList();
            case BUTTON -> ((CompoundButton) view).getButtonTintList();
            case PROGRESS -> ((ProgressBar) view).getProgressTintList();
            case INDETERMINATE -> ((ProgressBar) view).getIndeterminateTintList();
            case PROGRESS_BACKGROUND -> ((ProgressBar) view).getProgressBackgroundTintList();
            case THUMB -> view instanceof SeekBar seek ? seek.getThumbTintList() : ((Switch) view).getThumbTintList();
            case TRACK -> ((Switch) view).getTrackTintList();
        };
    }

    private ColorStateList readNeat(View view) {
        try { return (ColorStateList) neatTextColors.get(view); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("Neat color read", failure); }
    }

    private void write(View view, Property property, ColorStateList value) {
        switch (property) {
            case TEXT -> ((TextView) view).setTextColor(value);
            case NEAT_TEXT -> {
                try {
                    neatTextColors.set(view, value);
                    ((TextView) neatWrapped.invoke(view)).setTextColor(value);
                    neatRefresh.invoke(view);
                } catch (ReflectiveOperationException failure) { throw new IllegalStateException("Neat color write", failure); }
            }
            case HINT -> ((TextView) view).setHintTextColor(value);
            case LINK -> ((TextView) view).setLinkTextColor(value);
            case BACKGROUND_TINT -> view.setBackgroundTintList(value);
            case FOREGROUND_TINT -> view.setForegroundTintList(value);
            case COMPOUND_TINT -> ((TextView) view).setCompoundDrawableTintList(value);
            case IMAGE -> ((ImageView) view).setImageTintList(value);
            case BUTTON -> ((CompoundButton) view).setButtonTintList(value);
            case PROGRESS -> ((ProgressBar) view).setProgressTintList(value);
            case INDETERMINATE -> ((ProgressBar) view).setIndeterminateTintList(value);
            case PROGRESS_BACKGROUND -> ((ProgressBar) view).setProgressBackgroundTintList(value);
            case THUMB -> { if (view instanceof SeekBar seek) seek.setThumbTintList(value); else ((Switch) view).setThumbTintList(value); }
            case TRACK -> ((Switch) view).setTrackTintList(value);
        }
    }

    private boolean foreign(View view) {
        View current = view;
        for (int depth = 0; current != null && depth <= MAX_DEPTH; depth++) {
            if (foreignNode(current)) return true;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return current != null;
    }

    private boolean foreignNode(View view) {
        // 3180 dco / n14.a,c: pu9 is the selected drawing color, pu_ its white ring.
        // They are image-editing content, not chrome. IDs work before Recycler attach
        // too: n14.c mutates the same GradientDrawable during native holder rebinds.
        if ((view.getId() == ids.editorColor && view.getClass() == View.class)
                || (view.getId() == ids.editorRing && view.getClass() == android.widget.FrameLayout.class))
            return true;
        if (view.getId() == ids.backgroundMask && inChat(view)) return true;
        // bk6 owns one media composition: black ght, dark masks and white cdk controls.
        // Its apparent "surfaces" are content backdrops, not independently themeable chrome.
        // Check the instance before the class cache: dialogs outside cn9 still follow Monet.
        if (view.getId() == ids.gallery && view.getClass() == android.widget.RelativeLayout.class)
            return true;
        Class<?> type = view.getClass();
        Boolean cached = foreignTypes.get(type);
        if (cached != null) return cached;
        String name = type.getName();
        // The keyboard layout is native chrome; the XWeb renderer inside is still a boundary.
        boolean webContent = name.contains("WebView")
                && !name.equals("com.tencent.mm.plugin.webview.ui.tools.WebViewKeyboardLinearLayout");
        boolean excluded = name.startsWith("com.nice.") || name.startsWith("android.webkit.") || name.contains("ComposeView")
                || name.contains("AppBrand") || webContent || view instanceof android.view.SurfaceView
                || view instanceof android.view.TextureView
                || view instanceof com.nice.mm.runtime.host.groupbar.GroupBarSurface.Root
                || view instanceof com.nice.mm.runtime.host.home.HomeExtensionSurface.Root
                || view instanceof com.nice.mm.runtime.host.sidepanel.PanelSurface.Root;
        if (foreignTypes.size() < MAX_CACHED_TYPES) foreignTypes.put(type, excluded);
        return excluded;
    }

    private boolean eligible(Activity activity) {
        if (activity.getApplication() != application || activity.isDestroyed() || activity.isFinishing()) return false;
        // Activity names describe the host, not the safety of every chrome descendant.
        // Actual media/Web/Appbrand/Surface leaves remain boundaries in foreignNode.
        String name = activity.getClass().getName();
        return (name.startsWith("com.tencent.mm.") && !MonetColorPolicy.startupPage(name))
                || name.equals("com.tencent.kinda.framework.crossprocess.KindaUseCaseHostActivity")
                || name.equals("com.tencent.kinda.framework.widget.base.KindaWrapBankEditActivity")
                || name.equals("com.tencent.kinda.framework.widget.base.KindaWrapProfessionActivity");
    }

    private boolean chargeEntry(State state) {
        Object charge = charge(state, STATE_BYTES);
        state.entryCharge = charge;
        return charge != null;
    }

    private Object charge(State state, int bytes) {
        if (bytes <= 0 || retainedBytes + (long) bytes > JOURNAL_BYTES) { reportLimit(Limit.BYTES); return null; }
        Object key = new Object();
        try { journalBudget.put(key, Boolean.TRUE, bytes); }
        catch (Exception failure) { reportLimit(Limit.CACHE); return null; }
        state.weights.put(key, bytes);
        state.weight += bytes;
        retainedBytes += bytes;
        return key;
    }

    private boolean chargeColor(State state, Property property, ColorStateList colors) {
        if (colors == null) return true;
        try {
            int[] values = (int[]) stateColors.get(colors);
            int[][] states = (int[][]) stateSpecs.get(colors);
            if (values == null || states == null || values.length != states.length
                    || values.length > MAX_COLOR_STATES) return false;
            int entries = 0;
            for (int[] stateSet : states) entries += stateSet.length;
            if (entries > 64) return false;
            // Only changed properties are billed; each claim covers the largest supported original/applied state pair.
            int bytes = 1536;
            Object charge = state.colorCharges.get(property);
            if (charge == null) {
                charge = charge(state, bytes);
                if (charge == null) return false;
                state.colorCharges.put(property, charge);
            }
            return true;
        } catch (IllegalAccessException failure) {
            feature.report(failure);
            return false;
        }
    }

    private boolean chargeBackground(State state) {
        if (state.backgroundCharge != null) return true;
        state.backgroundCharge = charge(state, BACKGROUND_BYTES);
        return state.backgroundCharge != null;
    }

    private void releaseCharge(State state, Object charge) {
        if (charge == null) return;
        Integer bytes = state.weights.get(charge);
        if (bytes == null) return;
        try { journalBudget.remove(charge); }
        catch (Exception failure) { throw new IllegalStateException("Monet journal release", failure); }
        state.weights.remove(charge);
        state.weight -= bytes;
        retainedBytes -= bytes;
    }

    private void releaseColorCharge(State state, Property property) {
        releaseCharge(state, state.colorCharges.get(property));
        state.colorCharges.remove(property);
    }

    private void prune() {
        // The GC already identifies dead views. A scroll batch must not rescan up to 2048
        // live records merely to find them; swaps remove an entry without shifting the list.
        for (int remaining = NODES_PER_FRAME; remaining > 0; remaining--) {
            CollectedView view = (CollectedView) collectedViews.poll();
            if (view == null) break;
            if (view.state.index >= 0) dropState(view.state, null);
        }
        windows.removeIf(bars -> {
            if (bars.activity.get() != null) return false;
            unwatchWindowSize(bars);
            return true;
        });
    }

    private void forget(Activity activity) {
        // ActivityThread calls onActivityDestroyed before WindowManager removes its decor.
        // Keep the attached window painted through that interval (including its exit
        // transition); the existing bounded retirement pass compare-restores it after
        // detachment. This also keeps detached/recycled rows covered by the journal sweep.
        cancelDraw(activity);
        boolean found = false;
        for (State state : journal) {
            // Do not erase the weak exit identity before native window removal. Destroy
            // makes it ineligible for painting, but does not itself detach the Decor.
            if (state.activity.get() == activity) found = true;
        }
        for (Bars bars : windows) if (bars.activity.get() == activity) found = true;
        if (found) {
            retirementDirty = true;
            // Keep attached stopped owners weakly registered for the existing removeView
            // observer. Detached obsolete windows no longer need that final signal.
            windows.removeIf(bars -> bars.activity.get() == null || bars.activity.get() == activity
                    && (bars.decor.get() == null || !bars.decor.get().isAttachedToWindow()));
            enqueueRetirement();
        }
        prune();
    }
    private void restore(View view, State state) {
        traceView(MonetTrace.RESTORE, "before_restore", view, state);
        RuntimeException failure = null;
        writing++;
        try {
            var iterator = state.changes.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                try {
                    if (read(view, entry.getKey()) == entry.getValue().applied())
                        write(view, entry.getKey(), entry.getValue().original());
                    releaseColorCharge(state, entry.getKey());
                    iterator.remove();
                } catch (RuntimeException error) {
                    if (failure == null) failure = error;
                    else failure.addSuppressed(error);
                }
            }
            try { restoreNative(view, state); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
            try { restoreChatImage(view, state); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
            try { restoreShape(state, true); }
            catch (RuntimeException error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
            try { releaseBackground(view); }
            catch (RuntimeException error) {
                if (failure == null) failure = error;
                else failure.addSuppressed(error);
            }
        } finally { writing--; }
        traceView(MonetTrace.RESTORE, "after_restore", view, state);
        if (failure != null) throw failure;
    }

    private int traceSurfaceKind(View view) {
        if (trace == null || view == null || !trace.accepts(MonetTrace.SURFACE)) return 0;
        View current = view;
        for (int depth = 0; current != null && depth <= MAX_DEPTH; depth++) {
            if (chatAppPanelType.isInstance(current)) return TRACE_SURFACE_APP;
            if (chatEmojiPanelType.isInstance(current)) return TRACE_SURFACE_EMOJI;
            if (current.getClass().getName().equals("com.tencent.mm.wallet_core.keyboard.WcPayKeyboard"))
                return TRACE_SURFACE_WALLET;
            current = current.getParent() instanceof View parent ? parent : null;
        }
        return 0;
    }
    private void traceSurfaceProperty(View view, Property property) {
        if (trace == null) return;
        int kind = traceSurfaceKind(view);
        if (kind == 0) return;
        try { ColorStateList colors = read(view, property); traceSurface("native_property_write", kind, view, colors == null ? 0 : colors.getDefaultColor(), property.ordinal()); }
        catch (RuntimeException ignored) { }
    }
    private void traceSurfaceColor(String event, View view, int flags) {
        if (trace == null || view == null) return;
        traceSurface(event, view, backgroundColor(view.getBackground()), flags);
    }
    private void traceSurface(String event, View view, int value, int flags) {
        int kind = traceSurfaceKind(view);
        if (kind != 0) traceSurface(event, kind, view, value, flags);
    }
    private void traceSurface(String event, int kind, View view, int value, int flags) {
        if (trace == null || view == null || !onMain() || !trace.accepts(MonetTrace.SURFACE)) return;
        Bars owner = windowFor(view);
        Activity activity = owner == null ? null : owner.activity.get();
        View decor = owner == null ? view.getRootView() : owner.decor.get();
        trace.record(MonetTrace.SURFACE, "surface_" + event, activity, decor, view, value,
                (kind << 24) | (flags & 0x00ffffff), view.getBackground());
    }

    private void traceWindow(String event, Activity activity) {
        if (trace == null || !onMain() || !trace.accepts(MonetTrace.WINDOW)) return;
        View decor = activity.getWindow().peekDecorView();
        int flags = decor == null ? 0 : 1 | (decor.isAttachedToWindow() ? 2 : 0) | (decor.isShown() ? 4 : 0);
        for (Bars owner : windows) if (decor != null && owner.activity.get() == activity && owner.decor.get() == decor) {
            flags |= owner.stopped ? 8 : 16;
            break;
        }
        trace.record(MonetTrace.WINDOW, event, activity, decor, null, flags, windows.size());
    }

    private void traceBatch(String event, Bars owner, int inspected, int candidates) {
        if (trace != null) trace.record(MonetTrace.BATCH, event, owner.activity.get(), owner.decor.get(),
                owner.layoutChatList == null ? null : owner.layoutChatList.get(), inspected, candidates);
    }

    private void traceView(int stream, String event, View view, State previous) {
        if (trace == null || !onMain() || !trace.accepts(stream)) return;
        int id = view.getId();
        if (id != ids.textBubble && id != ids.chatBackground && id != ids.layoutRoot
                && id != ids.standaloneChat && id != ids.chatBody && id != ids.profileBody
                && id != ids.profileRoot && id != ids.meRoot && id != ids.meList && id != ids.storyBackdrop
                && (id != android.R.id.list || !isStoryList(view)) && traceSurfaceKind(view) == 0) return;
        State state = previous != null ? previous : ownedState(view);
        Bars owner = state == null ? windowFor(view) : null;
        Activity activity = state != null ? state.activity.get() : owner == null ? null : owner.activity.get();
        Drawable background = view instanceof ImageView image && id == ids.chatBackground
                ? image.getDrawable() : view.getBackground();
        boolean solid = background instanceof ColorDrawable || background instanceof GradientDrawable gradient && gradient.getColor() != null;
        int flags = (state != null ? 1 : 0) | (view.isAttachedToWindow() ? 2 : 0)
                | (state != null && hasWrites(state) ? 4 : 0) | (background != null ? 8 : 0) | (solid ? 16 : 0)
                | (background != null && backgroundColors.filter(background) != null ? 32 : 0)
                | (state != null && state.background != null && backgroundStillOwned(background, state.background) ? 64 : 0)
                | (MonetSurfaceHandoff.backgroundSuspended(view) ? 128 : 0);
        trace.record(stream, event, activity, view.getRootView(), view, backgroundColor(background), flags, background);
    }

    private enum Limit { WINDOWS, DRAW, VIEWS, BYTES, CACHE }

    private void reportLimit(Limit reason) {
        int bit = 1 << reason.ordinal();
        if ((reportedLimits & bit) != 0) return;
        reportedLimits |= bit;
        if (trace != null && onMain()) trace.record(MonetTrace.BATCH, "limit_" + reason.name(), null, null, null, 0, 0);
        RejectedExecutionException failure = switch (reason) {
            case WINDOWS -> new WindowCapacityExceeded();
            case DRAW -> new VisibleBatchExceeded();
            case VIEWS -> new ViewCapacityExceeded();
            case BYTES -> new JournalBytesExceeded();
            case CACHE -> new JournalReservationRejected();
        };
        feature.report(failure);
    }

    private static final class WindowCapacityExceeded extends RejectedExecutionException { }
    private static final class VisibleBatchExceeded extends RejectedExecutionException { }
    private static final class ViewCapacityExceeded extends RejectedExecutionException { }
    private static final class JournalBytesExceeded extends RejectedExecutionException { }
    private static final class JournalReservationRejected extends RejectedExecutionException { }

    private static boolean onMain() { return Looper.myLooper() == Looper.getMainLooper(); }

    @Override public synchronized void close() {
        closed = true;
        synchronized (bubblePatchRoles) { bubblePatchRoles.clear(); }
        if (installed == this) installed = null;
        main.removeCallbacksAndMessages(null);
        if (cleaned) return;
        Throwable previous = cleanupFailure;
        cleanupFailure = null;
        if (onMain()) drainCleanup(); else main.post(cleanupFrame);
        if (previous != null) throw new IllegalStateException("Monet UI cleanup incomplete", previous);
    }

    private void drainCleanup() {
        roots.clear();
        clearRetiredRoot();
        retirementPending = false;
        retirementDirty = false;
        retirementCursor = -1;
        for (ExitWatch watch : List.copyOf(exitWatches)) {
            View decor = watch.bars.decor.get();
            try {
                Activity activity = watch.bars.activity.get();
                if (watch.bars.applied) releaseWindowBars(activity, watch.bars);
                removeExitWatch(watch, decor);
            } catch (RuntimeException failure) { cleanupFailure = failure; }
        }
        for (Bars bars : windows) {
            clearAdapterParents(bars);
            unwatchWindowSize(bars);
            removeDraw(bars);
            removeVisibilityWatch(bars);
            bars.hiddenBranches = false;
        }
        int remaining = NODES_PER_FRAME;
        while (cleanupIndex < journal.size() && remaining-- > 0) {
            State state = journal.get(cleanupIndex);
            View view = state.view.get();
            try {
                if (view != null && view.getTag(TAG) == state) restore(view, state);
                dropState(state, view);
            } catch (RuntimeException failure) {
                cleanupFailure = failure;
                cleanupIndex++;
                // Keep this state, but allow independent views/properties to release in the same pass.
            }
        }
        if (cleanupIndex < journal.size()) { main.postDelayed(cleanupFrame, 16); return; }
        for (Bars bars : windows) {
            Activity activity = bars.activity.get();
            if (activity == null) continue;
            try { releaseBars(activity); }
            catch (RuntimeException failure) { cleanupFailure = failure; }
        }
        cleanupIndex = 0;
        if (cleanupFailure != null) return; // No idle retry loop; the next control event retries retained state.
        if (bubbleSourcesCharge != null) {
            try { journalBudget.remove(bubbleSourcesCharge); bubbleSourcesCharge = null; }
            catch (Exception failure) { cleanupFailure = failure; return; }
        }
        journal.clear();
        packetArtwork.clear();
        foreignTypes.clear();
        while (collectedViews.poll() != null) { }
        retainedBytes = 0;
        windows.clear();
        pendingWalletVisibility.clear();
        pendingEmojiVisibility.clear();
        pendingAppPanelVisibility.clear();
        exitWatchRefused = false;
        cleaned = true;
    }

    @Override public boolean cleanupComplete() { return cleaned; }
}
