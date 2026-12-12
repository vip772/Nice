package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.graphics.Canvas;
import android.view.View;
import com.tencent.mm.plugin.taskbar.ui.*;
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
    public static void main(String[] args) throws Throwable {
        for (int cycle = 0; cycle < 20; cycle++) {
            try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
                session.values.put("four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
                session.enable(true);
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
                int[] position = {0};
                t scroll = new t() {
                    public View a() { return list; }
                    public int getFirstVisiblePosition() { return position[0]; }
                };
                b0 controller = new b0(activity, scroll, container);
                controller.n = 20;
                container.d = controller;
                call(runtime, "rememberWechatTaskController", controller);
                for (int edge : new int[]{0, 29, 30, 300, 30, 29, 0}) {
                    container.layout(0, edge - 300, 300, edge);
                    boolean visible = edge >= 30;
                    check(call(runtime, "isWechatDesktopVisible", controller).equals(visible),
                            "Uses native bottom/offset visibility boundary, not a guessed drag threshold");
                    check(draw(gradient) == (visible ? 1 : 0), "Shared gradient draws only for expanded desktop");
                    check(draw(bottom) == (visible ? 1 : 0), "Desktop bottom contrast follows native visibility");
                }
                position[0] = 1;
                container.layout(0, 0, 300, 300);
                check(draw(gradient) == 0 && draw(bottom) == 0, "Non-header list position keeps homepage wallpaper");
                position[0] = 0;
                Field visibility = runtime.getClass().getDeclaredField("wechatDesktopVisibleMethod");
                visibility.setAccessible(true);
                visibility.set(runtime, null);
                check(draw(gradient) == 1 && draw(bottom) == 1, "Unavailable visibility never suppresses native contrast");
                session.enable(false);
                check(visibility.get(runtime) == null, "Closing releases cached method metadata");
                check(nativeHooks.isEmpty(), "Draw subscriptions close with the feature");
            }
        }
        System.out.println("PASS immersive desktop draw boundaries: " + checks + " assertions, 20 enable/close cycles; current callbacks, cached owner lookup, native-visible/hidden/list-position and unavailable contract");
        System.out.println("Boundary: no ART, actual gradient pixels, contrast measurement or device performance acceptance.");
    }
}
