package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.*;
import android.view.*;
import com.nice.mm.core.feature.*;
import com.tencent.mm.ui.widget.MMNeat7extView;
import fixture.XmlBubbleAttributes;
import java.lang.reflect.*;
import java.util.*;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Regression constraints derived from PID25012/PID23503; Android/ART/pixels are not simulated evidence. */
public final class MonetBubbleSourceChecks {
    private static final int BODY = 0x7f0a0f77, IN = 0x7f0804b5, OUT = 0x7f08053c;
    private static void custom(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
    }
    private static StateListDrawable selector(String label) {
        var d = new StateListDrawable();d.addState(new int[0], new NinePatchDrawable(label));return d;
    }
    private static ViewGroup chat(MonetRuntimeChecks.Case c) {
        var chat = new ViewGroup(c.activity);chat.setId(0x7f0a0f67);c.root.addView(chat);return chat;
    }
    private static MMNeat7extView xml(MonetRuntimeChecks.Case c, int id, int bodyId, Drawable drawable) {
        return new MMNeat7extView(c.activity,new XmlBubbleAttributes(id,bodyId,drawable));
    }
    private static void tinted(View v, MonetPalette.Role role, String message) {
        var tint = v.getBackground().getTintList();
        check(tint != null && tint.getDefaultColor() == MonetPalette.custom(0xff6750a4,false).color(role),message);
    }
    public static void main(String[] args) throws Throwable {
        if (args.length == 0 || args[0].equals("xml")) xmlAndBoundaries();
        if (args.length == 0 || args[0].equals("transition")) cachedTransitionAndNativeWrite();
        if (args.length == 0 || args[0].equals("bounds")) boundsAndClose();
        if (args.length == 0 || args[0].equals("templates")) missingTemplatesFailClosed();
        if (args.length == 0 || args[0].equals("theme-key")) mutableThemeKeyRemainsStable();
        if (args.length == 0 || args[0].equals("theme-publish")) mutableThemeBeforePublication();
        System.out.println("PASS bubble-source regressions on real production owner, explicit host/Android doubles; device fix acceptance remains pending");
    }
    private static void xmlAndBoundaries() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);c.enable();
            int loads=c.app.getResources().drawableLoads;
            var incoming=xml(c,IN,BODY,selector("xml-not-preloaded-incoming"));
            var outgoing=xml(c,OUT,BODY,selector("xml-not-preloaded-outgoing"));
            check(c.app.getResources().drawableLoads==loads,"constructor success observation does not decode resources");
            chat.addView(incoming);chat.addView(outgoing);c.pump();
            tinted(incoming,MonetPalette.Role.BUBBLE_INCOMING,"search XML incoming source must authorize its actual patch, not preloaded X2C objects");
            tinted(outgoing,MonetPalette.Role.BUBBLE_OUTGOING,"search XML outgoing source must authorize its actual patch");
            var arbitrary=xml(c,0x7f080999,BODY,selector("unknown-resource"));chat.addView(arbitrary);
            var wrongId=xml(c,IN,123,selector("wrong-id"));chat.addView(wrongId);
            var mixed=selector("known-default");mixed.addState(new int[]{16842919},new NinePatchDrawable("unknown-pressed"));
            var unsafe=xml(c,IN,BODY,mixed);chat.addView(unsafe);
            var outside=xml(c,IN,BODY,selector("outside-chat"));c.root.addView(outside);
            var filteredSource=selector("native-filter");filteredSource.setColorFilter(new android.graphics.PorterDuffColorFilter(0xff123456,android.graphics.PorterDuff.Mode.SRC_IN));
            var filtered=xml(c,IN,BODY,filteredSource);chat.addView(filtered);c.pump();
            for(View v:List.of(arbitrary,wrongId,unsafe,outside,filtered))check(v.getBackground().getTintList()==null,"unknown ID, foreign ancestry, selector states or native filters cannot borrow bubble provenance");
            var conflictingPatch = new NinePatchDrawable("conflicting-resource-semantics");
            var first = xml(c,IN,BODY,conflictingPatch);
            var second = xml(c,OUT,BODY,conflictingPatch.getConstantState().newDrawable(c.app.getResources()));
            chat.addView(first);chat.addView(second);c.pump();
            check(first.getBackground().getTintList()==null && second.getBackground().getTintList()==null,
                    "a patch with conflicting native resource roles stays unknown");
            var nativeReplacement=selector("unrelated-later-write");incoming.setBackground(nativeReplacement);c.pump();
            check(incoming.getBackground()==nativeReplacement,"source registration must not authorize an unrelated later drawable");
            c.disable();check(outgoing.getBackground().getTintList()==null,"close restores XML source without tint");
            c.enable();c.disable();
        }
        System.out.println("PASS XML exact sources, unrelated resource/body/ancestor/selector/filter rejection, late native replacement and close");
    }
    private static void missingTemplatesFailClosed() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);c.enable();
            var owner=MonetServices.class.getDeclaredField("installed");owner.setAccessible(true);
            MonetServices services=(MonetServices)owner.get(null);
            var templates=MonetServices.class.getDeclaredField("applicationTemplates");templates.setAccessible(true);
            Object appSnapshot=templates.get(services);
            try {
                templates.set(services,null);
                var incoming=xml(c,0x7f080999,BODY,selector("no-application-template"));chat.addView(incoming);c.pump();
                check(incoming.getBackground().getTintList()==null,"missing application templates reject unknown source without throwing");
            } finally { templates.set(services,appSnapshot); }
            var bars=MonetServices.class.getDeclaredField("windows");bars.setAccessible(true);
            Object window=((List<?>)bars.get(services)).get(0);
            var windowTemplates=window.getClass().getDeclaredField("templates");windowTemplates.setAccessible(true);
            Class<?> snapshotType = windowTemplates.getType();
            var snapshotConstructor = snapshotType.getDeclaredConstructors()[0];
            snapshotConstructor.setAccessible(true);
            windowTemplates.set(window,snapshotConstructor.newInstance(
                    new java.lang.ref.WeakReference<>(c.activity.getResources()),
                    new java.lang.ref.WeakReference<>(c.activity.getTheme()),true,0L,null));
            var fromApplication=new MMNeat7extView(c.activity);fromApplication.setId(BODY);
            fromApplication.setBackground(c.app.getResources().getDrawable(IN));chat.addView(fromApplication);c.pump();
            tinted(fromApplication,MonetPalette.Role.BUBBLE_INCOMING,"missing window snapshot falls back safely to verified application provenance");
            c.disable();
        }
        System.out.println("PASS missing application/window template snapshots fail closed or use verified application provenance");
    }

    private static void mutableThemeKeyRemainsStable() throws Exception {
        Class<?> sourceType = Class.forName(MonetServices.class.getName() + "$TemplateSource");
        var constructor = sourceType.getDeclaredConstructor(android.content.res.Resources.class,android.content.res.Resources.Theme.class);
        constructor.setAccessible(true);
        var resources = new android.content.res.Resources();
        var theme = new android.content.res.Resources.Theme();
        Object source = constructor.newInstance(resources,theme), value = new Object();
        var cache = new HashMap<Object,Object>();cache.put(source,value);
        int original = source.hashCode();
        check(!source.equals(constructor.newInstance(resources,new android.content.res.Resources.Theme())),
                "distinct themes with equal native style keys remain separate sources");
        theme.applyStyle(0x7f010001,true);
        Object sameSource = constructor.newInstance(resources,theme);
        check(source.hashCode()==original && source.equals(sameSource) && cache.get(sameSource)==value,
                "native theme mutation cannot invalidate the identity-keyed loaded template result");
        System.out.println("PASS mutable Android Theme key keeps identical resource snapshot lookup stable");
    }

    private static void mutableThemeBeforePublication() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var resources = new android.content.res.Resources();
            var theme = new android.content.res.Resources.Theme();
            var activity = new com.tencent.mm.ui.chatting.ChattingUI(c.app);
            activity.windowResources = resources;
            activity.windowTheme = theme;
            var decor = (ViewGroup) activity.getWindow().getDecorView();
            var container = new ViewGroup(activity);container.setId(0x7f0a49c5);decor.addView(container);
            var layout = new ViewGroup(activity);layout.setId(0x7f0a0f67);container.addView(layout);
            var incoming = new MMNeat7extView(activity);incoming.setId(BODY);
            incoming.setBackground(resources.getDrawable(IN));layout.addView(incoming);
            var outgoing = new MMNeat7extView(activity);outgoing.setId(BODY);
            outgoing.setBackground(resources.getDrawable(OUT));layout.addView(outgoing);
            var directLayout = chat(c);
            var direct = new MMNeat7extView(c.activity);direct.setId(BODY);
            direct.setBackground(c.app.getResources().getDrawable(IN));directLayout.addView(direct);
            c.enable();
            c.app.start(activity);
            c.resources.awaitTasks();
            check(android.os.Handler.pending() > 0,"decoded window result awaits main-thread publication");
            check(incoming.getBackground().getTintList() == null,"independent window is native before publication");
            int previousHash = theme.hashCode();
            theme.applyStyle(0x7f010001,true);
            check(theme.hashCode() != previousHash,"native style key changes after decode and before publication");
            c.pump();
            tinted(incoming,MonetPalette.Role.BUBBLE_INCOMING,"decoded incoming template survives theme change before publication");
            tinted(outgoing,MonetPalette.Role.BUBBLE_OUTGOING,"decoded outgoing template survives theme change before publication");
            tinted(direct,MonetPalette.Role.BUBBLE_INCOMING,"application window remains colored beside independent window");
            check(c.resources.errors.isEmpty(),"template publication and shared callbacks complete without errors: " + c.resources.errors);
            c.disable();
            check(incoming.getBackground().getTintList() == null && outgoing.getBackground().getTintList() == null
                    && direct.getBackground().getTintList() == null,"both window scopes restore on disable");
        }
        System.out.println("PASS real owner decodes, native Theme mutates before main publication, both bubbles color, direct route coexists and close releases resources");
    }

    private static void cachedTransitionAndNativeWrite() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);
            var old=c.app.getResources().getDrawable(IN);var cached=new MMNeat7extView(c.activity);
            cached.setId(BODY);cached.setBackground(old);chat.addView(cached);c.enable();
            tinted(cached,MonetPalette.Role.BUBBLE_INCOMING,"normal pre-float control");
            c.app.stop(c.activity);c.pump();
            c.app.getResources().drawable(IN,selector("new-template-after-float"));
            c.app.getResources().drawable(0x7f080460,new NinePatchDrawable("new-direct-after-float"));
            c.activity.nativeWindowChange=()->{};
            c.app.activityMultiWindow(c.activity,true);c.app.start(c.activity);c.app.resume(c.activity);c.pump();
            cached.setBackground(old.getConstantState().newDrawable(c.app.getResources()));c.pump();
            tinted(cached,MonetPalette.Role.BUBBLE_INCOMING,"old cached patch survives resource-template replacement and native ConstantState clone");
            c.app.stop(c.activity);c.pump();c.app.activityMultiWindow(c.activity,false);c.app.start(c.activity);c.app.resume(c.activity);c.pump();
            tinted(cached,MonetPalette.Role.BUBBLE_INCOMING,"fullscreen restore keeps provenance");
            var programmatic=new MMNeat7extView(c.activity);programmatic.setId(BODY);chat.addView(programmatic);
            c.app.getResources().drawable(OUT,selector("late-native-resource-not-in-template"));programmatic.setBackgroundResource(OUT);c.pump();
            tinted(programmatic,MonetPalette.Role.BUBBLE_OUTGOING,"native setBackgroundResource source uses existing success hook");
            c.disable();check(cached.getBackground().getTintList()==null && programmatic.getBackground().getTintList()==null,"both paths restore original untinted backgrounds");
        }
        System.out.println("PASS cached patch provenance across template replacement, native cloning/fullscreen and successful resource writes");
    }
    private static void boundsAndClose() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);c.enable();
            Field installed=MonetServices.class.getDeclaredField("installed");installed.setAccessible(true);
            Object owner=installed.get(null);Field roles=MonetServices.class.getDeclaredField("bubblePatchRoles");roles.setAccessible(true);
            Field bytes=MonetServices.class.getDeclaredField("BUBBLE_SOURCE_BYTES");bytes.setAccessible(true);
            List<MMNeat7extView> held=new ArrayList<>();
            for(int i=0;i<2100;i++)held.add(xml(c,IN,BODY,selector("source-"+i)));
            check(c.resources.cacheBytes.used()>=bytes.getInt(null),"real sources charge fixed weak index reservation inside existing quota");
            check(((Map<?,?>)roles.get(owner)).size()==2048,"weak provenance index hard cap");
            c.disable();check(((Map<?,?>)roles.get(owner)).isEmpty(),"close clears sources");
            check(c.resources.cacheBytes.used()==0,"close releases index reservation");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);var chat=chat(c);
            AutoCloseable budget=c.resources.cacheBytes.reserve("monet_color",c.resources.definition.budget().cacheBytes());
            try {
                c.enable();
                check(c.registry.states().get("monet_color").equals("ENABLED"),"cache pressure cannot fail source hook installation");
                var refused=xml(c,IN,BODY,selector("budget-refused-source"));chat.addView(refused);c.pump();
                check(refused.getBackground().getTintList()==null,"source refusal never colors unowned drawable");
            } finally { budget.close(); }
            c.app.resume(c.activity);c.pump();
            var retry=xml(c,OUT,BODY,selector("fresh-source-after-release"));chat.addView(retry);c.pump();
            tinted(retry,MonetPalette.Role.BUBBLE_OUTGOING,"later native input retries source reservation after pressure releases");
            c.disable();check(c.resources.cacheBytes.used()==0,"retry source charge released on close");
        }
        System.out.println("PASS 2048 weak source bound, declared cache charge, refusal/retry and close release");
    }
}
