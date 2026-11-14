package com.nice.mm.runtime;

import android.app.Activity;
import android.content.res.Resources;
import android.view.*;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.runtime.host.forward.*;
import com.tencent.mm.protocal.protobuf.TimeLineObject;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;
import static com.nice.mm.runtime.ForwardOwnershipChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Real menu installation/dispatch/resolver; native bodies and Android menu/resources are JVM doubles. */
public final class ForwardSnsMenuChecks {
    static Method create() throws Exception {
        return com.tencent.mm.plugin.sns.ui.listener.h1.class.getMethod("onCreateContextMenu", ContextMenu.class, View.class, ContextMenu.ContextMenuInfo.class);
    }
    static Method bind() throws Exception {
        return com.tencent.mm.plugin.sns.ui.listener.c.class.getMethod("e", View.class, String.class, TimeLineObject.class);
    }
    static TimeLineObject timeline(String id) {
        var value = new TimeLineObject();
        value.Id = id; value.ContentDesc = "post " + id; value.ContentObj = new pc5.da0(); value.ContentObj.e = 2;
        return value;
    }
    static Map<?, ?> bindings(SnsForwardMenus menus) throws Exception {
        return (Map<?, ?>) field(menus, SnsForwardMenus.class, "bindings");
    }
    static void handed(View view, TimeLineObject value) throws Throwable {
        var listener = new com.tencent.mm.plugin.sns.ui.listener.c();
        dispatch(bind(), listener, new Object[]{view, value.Id, value}, args -> {
            listener.e((View) args[0], (String) args[1], (TimeLineObject) args[2]); return null;
        });
        check(listener.g == value && listener.e == view, "Native handoff arguments preserved");
    }
    static void noScope(SnsForwardMenus menus) throws Exception {
        check(((ThreadLocal<?>) field(menus, SnsForwardMenus.class, "creating")).get() == null, "View/timeline call scope released");
    }
    static final class PlainMenu extends kj5.i4 {
        PlainMenu(android.content.Context context) { super(context); }
    }
    static void paths() throws Throwable {
        for (int mode = 0; mode < 7; mode++) try (var s = new Session(false)) {
            s.enable(); s.healthy();
            var runtime = hooker(s);
            var resolver = new SnsForwardContentResolver(s.host, logger(s)); s.context.own(resolver);
            var menus = new SnsForwardMenus(s.host, resolver, runtime); s.context.own(menus); menus.install();
            var view = new View(new Activity());
            var menu = mode == 6 ? new PlainMenu(view.getContext()) : new kj5.i4(view.getContext());
            var value = timeline("source-" + mode);
            final int route = mode;
            Resources.shareIcon = mode == 2 ? 0 : 718;
            menu.iconFails = mode == 1;
            AtomicInteger creates = new AtomicInteger();
            onUi(() -> dispatch(create(), new com.tencent.mm.plugin.sns.ui.listener.h1(), new Object[]{menu, view, null}, args -> {
                creates.incrementAndGet();
                if (route == 3) {
                    // ImproveOtherClick delegates to another h1 creator using the same menu and view.
                    dispatch(create(), new com.tencent.mm.plugin.sns.ui.listener.h1(), args, inner -> { handed(view, value); return null; });
                } else if (route == 4) {
                    // Existing friend page fallback with a directly exposed native timeline.
                    view.setTag(value);
                } else if (route == 5) {
                    handed(new View(view.getContext()), value);
                } else handed(view, value);
                return null;
            }));
            check(creates.get() == 1, "Outer native menu body once");
            noScope(menus);
            if (mode == 5) {
                check(menu.size() == 0 && bindings(menus).isEmpty(), "Unrelated view cannot bind another post");
            } else {
                check(menu.size() == 1, "Discovery/friend/nested menu has one N forward item");
                MenuItem item = menu.getItem(0);
                var snapshot = (SnsForwardSnapshot) bindings(menus).get(item);
                check(snapshot != null && snapshot.getId().equals(value.Id) && snapshot.getText().equals(value.ContentDesc), "Exact native post retained for click");
                if (mode == 2) check(menu.iconCalls == 0 && menu.icons.isEmpty(), "Missing resource keeps usable plain item");
                else check(menu.icons.get(item.getItemId()) == 718 && menu.iconCalls == (mode == 6 ? 0 : 1), "Native icon or setIcon fallback applied once");
                onUi(() -> {
                    var click = com.tencent.mm.plugin.sns.ui.listener.c.class.getMethod("onMMMenuItemSelected", MenuItem.class, int.class);
                    dispatch(click, new com.tencent.mm.plugin.sns.ui.listener.c(), new Object[]{item, 0}, args -> { throw new AssertionError("Our click entered host"); });
                });
                check(bindings(menus).isEmpty(), "Click consumes its snapshot");
            }
            // A native handoff outside creation must not become the next menu's stale content.
            view.setTag(null); menu.clear();
            onUi(() -> handed(view, timeline("old")));
            onUi(() -> dispatch(create(), new com.tencent.mm.plugin.sns.ui.listener.h1(), new Object[]{menu, view, null}, args -> null));
            check(menu.size() == 0 && bindings(menus).isEmpty(), "No stale handoff outside call scope");
            noScope(menus);
            menus.close();
            onUi(() -> dispatch(create(), new com.tencent.mm.plugin.sns.ui.listener.h1(), new Object[]{menu, view, null}, args -> { handed(view, value); return null; }));
            check(menu.size() == 0, "Closed menu owner preserves host and adds no item");
            noScope(menus);
            Resources.shareIcon = 0;
        }
        System.out.println("PASS production SNS menus: discovery native handoff, friend fallback, nested dedup/binding, native icon/setIcon/missing-resource paths, owned clicks, wrong view, stale handoff and late close");
    }
    static void failures() throws Throwable {
        try (var s = new Session(false)) {
            s.enable(); s.healthy();
            var runtime = hooker(s);
            var resolver = new SnsForwardContentResolver(s.host, logger(s)); s.context.own(resolver);
            var menus = new SnsForwardMenus(s.host, resolver, runtime); s.context.own(menus); menus.install();
            try {
                s.services.modify(bind(), "script_plugins", FeatureInvocation::proceed);
                throw new AssertionError("Cross entry must reject modification");
            } catch (RejectedExecutionException expected) { }
            var view = new View(new Activity()); var menu = new kj5.i4(view.getContext());
            var failure = new IllegalArgumentException("Native menu fixture");
            onUi(() -> {
                try {
                    dispatch(create(), new com.tencent.mm.plugin.sns.ui.listener.h1(), new Object[]{menu, view, null}, args -> { handed(view, timeline("failure")); throw failure; });
                    throw new AssertionError("Expected original native exception");
                } catch (Throwable actual) { check(actual == failure, "Original host exception propagated"); }
                noScope(menus);
                check(bindings(menus).isEmpty(), "Failed menu drops native snapshots");
            });
        }
        System.out.println("PASS SNS handoff cross-entry conflict and host exception propagation with call-scope cleanup; all 29 install failures covered by ForwardChecks");
    }
    public static void main(String[] args) throws Throwable { paths(); failures(); }
}
