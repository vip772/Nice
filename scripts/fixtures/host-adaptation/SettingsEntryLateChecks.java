package fixture;

import android.app.Application;
import androidx.appcompat.app.AppCompatActivity;
import com.android.dx.stock.ProxyBuilder;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.entry.SettingsEntry;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;

/** Real entry/scope; interception, dex proxy and Android bodies are explicit doubles. */
public final class SettingsEntryLateChecks {
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    private static Method method(String name, Class<?>... args) throws Exception {
        return r94.i.class.getMethod(name, args);
    }
    private static Object invoke(InvocationHandler handler, Object item, String name) throws Throwable {
        return handler.invoke(item, method(name), null);
    }
    public static void main(String[] args) throws Throwable {
        Application app = new Application();
        AppCompatActivity activity = new AppCompatActivity();
        ClassLoader loader = SettingsEntryLateChecks.class.getClassLoader();
        ArrayList<Throwable> errors = new ArrayList<>();
        ResourceScope scope = new ResourceScope(8, errors::add, true);
        SettingsEntry owner = SettingsEntry.prepare(app, loader, scope, errors::add, reply -> { });
        FakeApi api = new FakeApi();
        owner.installNativeItem(api, loader, scope, errors::add);
        check(SettingsEntry.isReady(), "prepared bridge ready");
        check(scope.size() == 7 && api.callbacks.size() == 4, "owner/transports and exact four hooks owned");
        ja4.ProxyItem item = new ja4.ProxyItem(activity);
        InvocationHandler handler = ProxyBuilder.getInvocationHandler(item);
        check(handler != null && ProxyBuilder.setters == 1, "live constructor attaches handler");
        check("com.nice.mm.settings".equals(invoke(handler, item, "M7")), "live key");
        check("Nice".equals(invoke(handler, item, "O7")), "live title");
        check(Integer.valueOf(1).equals(invoke(handler, item, "L7")), "live enabled contract");
        check(Integer.valueOf(1).equals(invoke(handler, item, "X7")), "live visibility contract");
        check(Integer.valueOf(0).equals(invoke(handler, item, "P7")), "live no fake title resource");
        int locations = r94.u.constructions;
        check(invoke(handler, item, "N7") instanceof r94.u && r94.u.constructions == locations + 1, "live placement created");
        check(invoke(handler, item, "Q7") == com.tencent.mm.plugin.setting.ui.setting_new.settings.SettingGroupMain.class, "live group");
        handler.invoke(item, method("c8", android.content.Context.class, android.view.View.class, int.class),
                new Object[]{activity, null, 0});
        check(activity.launches == 1 && r94.i.nativeClicks == 0, "live click launches Nice only");
        Method factory = la4.g.class.getMethod("b", AppCompatActivity.class);
        HashMap<String,Object> original = new HashMap<>();
        original.put("native", new Object());
        Object live = api.fire(factory, new la4.g(), new Object[]{activity}, () -> original);
        check(live != original && ((HashMap<?,?>)live).containsKey("com.nice.mm.settings")
                && !original.containsKey("com.nice.mm.settings"), "live factory copies index");

        scope.close();
        check(!SettingsEntry.isReady(), "scope closes bridge despite unhook failure");
        check(scope.size() == 4 && api.callbacks.size() == 4 && errors.size() == 4,
                "failed hooks remain owned and reported");
        int setters = ProxyBuilder.setters, proceeds = api.proceeds;
        ja4.ProxyItem late = new ja4.ProxyItem(activity);
        check(api.proceeds == proceeds + 1, "retained constructor proceeds exactly once");
        check(ProxyBuilder.setters == setters && ProxyBuilder.getInvocationHandler(late) == null,
                "closed constructor does not attach old handler");
        Object sentinel = new Object();
        Object constructorResult = api.fire(ja4.ProxyItem.class.getConstructor(AppCompatActivity.class), late,
                new Object[0], () -> sentinel);
        check(constructorResult == sentinel && ProxyBuilder.setters == setters, "constructor return preserved");
        // Poison the old location: late abstract N7 must never dereference or construct it.
        var location = SettingsEntry.class.getDeclaredField("location");
        location.setAccessible(true);
        location.set(owner, null);
        locations = r94.u.constructions;
        check(invoke(handler, item, "N7") == null && r94.u.constructions == locations, "closed abstract placement never uses old metadata");
        check(invoke(handler, item, "M7") == null, "closed abstract key neutral");
        check(Integer.valueOf(0).equals(invoke(handler, item, "L7")), "closed abstract enabled neutral");
        check(Integer.valueOf(0).equals(invoke(handler, item, "X7")), "closed abstract visibility neutral");
        check("native-title".equals(invoke(handler, item, "O7")), "closed concrete title calls native super");
        check(invoke(handler, item, "Q7") == r94.i.class, "closed concrete group calls native super");
        int clicks = r94.i.nativeClicks, launches = activity.launches;
        handler.invoke(item, method("c8", android.content.Context.class, android.view.View.class, int.class),
                new Object[]{activity, null, 0});
        check(r94.i.nativeClicks == clicks + 1 && activity.launches == launches, "closed concrete click native only");
        check(Boolean.FALSE.equals(invoke(handler, item, "bool")), "closed abstract boolean boxed false");
        check(Byte.valueOf((byte)0).equals(invoke(handler, item, "octet")), "closed abstract byte boxed zero");
        check(Short.valueOf((short)0).equals(invoke(handler, item, "small")), "closed abstract short boxed zero");
        check(Character.valueOf('\0').equals(invoke(handler, item, "character")), "closed abstract char boxed zero");
        check(Long.valueOf(0).equals(invoke(handler, item, "large")), "closed abstract long boxed zero");
        check(Float.valueOf(0).equals(invoke(handler, item, "single")), "closed abstract float boxed zero");
        check(Double.valueOf(0).equals(invoke(handler, item, "decimal")), "closed abstract double boxed zero");
        check(invoke(handler, item, "nothing") == null, "closed abstract void neutral");
        check("arg".equals(handler.invoke(item, method("echo", String.class), new Object[]{"arg"})), "native args preserved");
        try {
            invoke(handler, item, "fail");
            throw new AssertionError("native failure swallowed");
        } catch (IllegalStateException expected) {
            check("native-failure".equals(expected.getMessage()), "native super failure preserved");
        }
        HashSet<Class<?>> classes = new HashSet<>();
        Method imports = com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI.class
                .getMethod("superImportUIComponents", HashSet.class);
        api.fire(imports, null, new Object[]{classes}, () -> null);
        check(classes.isEmpty(), "closed retained import does not add proxy");
        Object after = api.fire(factory, null, new Object[]{activity}, () -> original);
        check(after == original && ProxyBuilder.setters == setters, "closed retained factory returns native index");
        api.failUnhook = false;
        scope.close();
        check(scope.size() == 0 && api.callbacks.isEmpty() && api.unhookAttempts == 8, "retry releases failed hooks exactly");

        // Close while constructor proceeds: both constructor wrapper and factory must recheck.
        ResourceScope racedScope = new ResourceScope(8, errors::add, true);
        SettingsEntry racedOwner = SettingsEntry.prepare(app, loader, racedScope, errors::add, reply -> { });
        FakeApi racedApi = new FakeApi();
        racedOwner.installNativeItem(racedApi, loader, racedScope, errors::add);
        ja4.ProxyItem reopened = new ja4.ProxyItem(activity);
        InvocationHandler reopenedHandler = ProxyBuilder.getInvocationHandler(reopened);
        check(SettingsEntry.isReady() && "Nice".equals(invoke(reopenedHandler, reopened, "O7")), "new owner activates fresh handler");
        check(invoke(handler, item, "M7") == null, "old handler stays inactive after reopen");
        owner.close();
        check(SettingsEntry.isReady(), "closing old owner again preserves fresh bridge");
        racedApi.duringConstruction = racedOwner::close;
        setters = ProxyBuilder.setters;
        Object raced = racedApi.fire(factory, null, new Object[]{activity}, () -> original);
        check(raced == original && ProxyBuilder.setters == setters, "close during constructor prevents both setters and factory insertion");
        check(!SettingsEntry.isReady(), "raced owner remains inactive");
        racedApi.failUnhook = false;
        racedScope.close();
        check(racedScope.size() == 0 && racedApi.callbacks.isEmpty(), "raced scope releases all owned resources");
        check(errors.size() == 4, "late callbacks introduced no new reported failure");
        System.out.println("PASS " + assertions + " settings-entry late checks: real entry/scope, failed unhook retention/retry, concrete super, abstract neutral, constructor-close race; Android/dex/interception doubles");
    }
}
