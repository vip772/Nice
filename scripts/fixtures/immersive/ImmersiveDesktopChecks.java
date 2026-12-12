package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.graphics.Canvas;
import android.view.View;
import com.tencent.mm.plugin.taskbar.ui.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Current production draw callbacks; native visibility and Android rendering are explicit doubles. */
public final class ImmersiveDesktopChecks {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static Object call(Object owner, String name, Object... args) throws Exception {
        Method method = Arrays.stream(owner.getClass().getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && m.getParameterCount() == args.length)
                .findFirst().orElseThrow();
        method.setAccessible(true);
        return method.invoke(owner, args);
    }
    private static int draw(View view) throws Throwable {
        Method method = view.getClass().getDeclaredMethod("onDraw", Canvas.class);
        XposedInterface.Hooker hook = nativeHooks.get(method);
        check(hook != null, "Current installer owns exact draw target " + method);
        int[] executed = {0};
        XposedInterface.Chain chain = (XposedInterface.Chain) Proxy.newProxyInstance(
                ImmersiveDesktopChecks.class.getClassLoader(), new Class<?>[]{XposedInterface.Chain.class},
                (proxy, event, values) -> switch (event.getName()) {
                    case "getThisObject" -> view;
                    case "getArgs" -> Collections.singletonList(new Canvas());
                    case "proceed", "proceedWith" -> {
                        check(++executed[0] == 1, "Native drawing executes at most once");
                        yield null;
                    }
                    default -> throw new AssertionError(event);
                });
        hook.intercept(chain);
        return executed[0];
    }
    private static void dispatch(b0 controller, String name, Class<?>[] types, Object[] args, Runnable body) throws Throwable {
        Method target = b0.class.getDeclaredMethod(name, types);
        XposedInterface.Hooker hook = nativeHooks.get(target);
        check(hook != null, "Installs the exact native transition " + name);
        XposedInterface.Chain chain = (XposedInterface.Chain) Proxy.newProxyInstance(
                ImmersiveDesktopChecks.class.getClassLoader(), new Class<?>[]{XposedInterface.Chain.class},
                (proxy, event, values) -> switch (event.getName()) {
                    case "getThisObject" -> controller;
                    case "getArgs" -> Arrays.asList(args);
                    case "getExecutable" -> target;
                    case "proceed", "proceedWith" -> { body.run(); yield null; }
                    default -> throw new AssertionError(event);
                });
        hook.intercept(chain);
    }
    private static void drawing(View gradient, View bottom, boolean expected, String state) throws Throwable {
        check(draw(gradient) == (expected ? 1 : 0), state + ": shared gradient");
        check(draw(bottom) == (expected ? 1 : 0), state + ": bottom contrast");
    }
    private static void releaseFailed(SideOwnerChecks.Session session) throws Exception {
        // Deferred UI cleanup keeps its reservation until a subsequent explicit lifecycle drain.
        for(int i=0;i<200;i++) {
            session.registry.close(); android.os.Handler.drain();
            if(nativeHooks.isEmpty() && budget(session.services,RuntimeServices.class,"handles")==0) return;
            Thread.sleep(2);
        }
        throw new AssertionError("Failed transition cleanup did not settle: hooks="+nativeHooks.size()
                +", handles="+budget(session.services,RuntimeServices.class,"handles"));
    }
    private static void transitionFailures() throws Exception {
        for (Method target : new Method[]{
                b0.class.getDeclaredMethod("onScrollStateChanged",android.widget.AbsListView.class,int.class),
                b0.class.getDeclaredMethod("b",int.class)}) {
            try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
                session.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
                failTarget=target;
                session.values.put("four_page_immersive.enable",true);
                session.registry.apply(session.values,3180);
                android.os.Handler.drain();
                check("FAILED".equals(session.registry.states().get(session.id)),"new transition failure aborts " + target);
                check(!session.errors.isEmpty(),"transition failure reported");
                check(!session.context.isActive(),"failed callbacks become inactive before deferred cleanup");
                releaseFailed(session);
                check(nativeHooks.isEmpty() && budget(session.services,RuntimeServices.class,"handles")==0,
                        "partial transition installation releases all hooks/handles");
                failTarget=null; session.errors.clear();
                session.enable(true);
                check(nativeHooks.containsKey(target),"same-setting retry installs transition");
                check(session.errors.isEmpty(),"retry without hidden failure");
            } finally {failTarget=null;}
        }
        long exact;
        try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
            session.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
            session.enable(true);
            exact=budget(session.services,RuntimeServices.class,"afterSubscriptions");
        }
        for (long limit : new long[]{exact-1,exact}) {
            try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
                session.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
                var partitions = new HashMap<>(new FeatureResourcePlan(FeatureDefinitions.all()).partitions(FeatureBudget::afterTargets));
                partitions.put(session.id,limit);
                Field quota=RuntimeServices.class.getDeclaredField("afterSubscriptions");quota.setAccessible(true);
                quota.set(session.services,new ResourceBudget(partitions));
                session.values.put("four_page_immersive.enable",true);
                session.registry.apply(session.values,3180);android.os.Handler.drain();
                if(limit<exact) {
                    check("FAILED".equals(session.registry.states().get(session.id)),"one-below actual observers refused");
                    releaseFailed(session);
                    check(nativeHooks.isEmpty() && budget(session.services,RuntimeServices.class,"handles")==0,
                            "observer capacity refusal rolls back all resources");
                } else {
                    check("ENABLED".equals(session.registry.states().get(session.id)),"exact observer budget accepted");
                    check(budget(session.services,RuntimeServices.class,"afterSubscriptions")==exact,"no uncharged observer");
                }
            }
        }
        System.out.println("PASS native desktop transition install failures/retry and exact/one-below observer capacity; observed " + exact + "/96 after targets");
    }
    public static void main(String[] args) throws Throwable {
        long maxAfter=0,maxHandles=0;
        transitionFailures();
        for (int cycle = 0; cycle < 20; cycle++) {
            try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
                session.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
                session.enable(true);
                long after=budget(session.services,RuntimeServices.class,"afterSubscriptions");
                long handles=budget(session.services,RuntimeServices.class,"handles");
                check(after<=96 && handles<=160,"all native observers and handles fit unchanged declaration");
                maxAfter=Math.max(maxAfter,after);maxHandles=Math.max(maxHandles,handles);
                Object runtime = field(session.owner, session.owner.getClass(), "runtime");
                var activity = new com.tencent.mm.ui.LauncherUI();
                var root = new com.tencent.mm.ui.conversation.MainUIView(activity, null);
                var list = new android.widget.ListView(activity);
                var gradient = new com.tencent.mm.dynamicbackground.view.GradientColorBackgroundView(activity);
                root.addView(list);
                root.addView(gradient);
                var container = new TaskBarContainer(activity);
                var bottom = new TaskBarBottomView(activity);
                container.addView(bottom);
                container.y = bottom;

                int[] position = {0};
                t scroll = new t() {
                    public View a() { return list; }
                    public int getFirstVisiblePosition() { return position[0]; }
                };
                b0 controller = new b0(activity, scroll, container);
                controller.n = 20;
                container.d = controller;
                call(runtime, "rememberWechatTaskController", controller);
                controller.u = gradient;
                // A cancelled pull can expose even the full header without committing open.
                for (int edge : new int[]{0, 29, 30, 160, 300, 160, 30, 0}) {
                    container.layout(0, edge - 300, 300, edge);
                    check(!((Boolean) call(runtime, "isWechatDesktopVisible", controller)),
                            "Uncommitted pull/rebound must not expose contrast at " + edge);
                    drawing(gradient,bottom,false,"uncommitted pull/rebound");
                }
                controller.P = true;
                controller.x0 = true;
                for (int edge : new int[]{30,160,299,300}) {
                    container.layout(0,edge-300,300,edge);
                    drawing(gradient,bottom,false,"P is set but opening animation is still running");
                }
                dispatch(controller,"onScrollStateChanged",new Class<?>[]{android.widget.AbsListView.class,int.class},
                        new Object[]{list,0},()->controller.onScrollStateChanged(list,0));
                drawing(gradient,bottom,true,"native idle plus committed full header");
                container.layout(0,-1,300,299);
                drawing(gradient,bottom,false,"early idle without aligned header");
                container.layout(0,0,300,300);
                position[0] = 1;
                drawing(gradient,bottom,false,"not the native header list position");
                position[0] = 0;
                dispatch(controller,"b",new Class<?>[]{int.class},new Object[]{4},()->controller.b(4));
                drawing(gradient,bottom,false,"native close request hides contrast before collapse");
                controller.P = false; controller.x0 = false;
                drawing(gradient,bottom,false,"closed");
                controller.I = false; controller.P = true;
                drawing(gradient,bottom,true,"reopened full header");
                Field state = runtime.getClass().getDeclaredField("wechatDesktopStateFields");
                state.setAccessible(true);
                Object metadata = state.get(runtime);
                check(metadata != null,"state metadata resolved before drawing");
                state.set(runtime,null);
                drawing(gradient,bottom,true,"unavailable state fails open to native contrast");
                state.set(runtime,metadata);
                Field visibility = runtime.getClass().getDeclaredField("wechatDesktopVisibleMethod");
                visibility.setAccessible(true);
                visibility.set(runtime, null);
                check(draw(gradient) == 1 && draw(bottom) == 1, "Unavailable visibility never suppresses native contrast");
                session.enable(false);
                check(visibility.get(runtime) == null && state.get(runtime) == null, "Closing releases cached method and state metadata");
                check(nativeHooks.isEmpty(), "Draw subscriptions close with the feature");
            }
        }
        System.out.println("PASS immersive desktop draw boundaries: " + checks + " assertions, 20 enable/close cycles; current callbacks, cancelled pull/rebound, committed-but-moving, idle/aligned, closing/reopening and unavailable contracts");
        System.out.println("Observed desktop harness peak: " + maxAfter + "/96 after, " + maxHandles + "/160 handles; not RAM or all device dynamic paths");
        System.out.println("Boundary: no ART, actual gradient pixels, contrast measurement or device performance acceptance.");
    }
}
