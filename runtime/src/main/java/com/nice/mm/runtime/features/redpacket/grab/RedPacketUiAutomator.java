package com.nice.mm.runtime.features.redpacket.grab;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import com.nice.mm.runtime.host.payment.PaymentUiResources;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.TextView;

import com.nice.mm.runtime.host.payment.PaymentResources;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.host.payment.RedPacketParser;
import com.nice.mm.runtime.host.payment.PaymentReflection;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * UI 抢包模式兜底。
 * 负责在红包领取页自动点击、在详情页识别成功金额，并按配置自动关闭页面。
 */
public class RedPacketUiAutomator {
    private final PaymentResources resources;
    private final PaymentUiResources uiResources;
    public void destroy() {
        resources.close();
        uiResources.close();
    }
    public interface FilterCallback {
        boolean shouldSkip(String nativeUrl);
    }

    public interface SuccessCallback {
        void onSuccess(String nativeUrl, String amount, boolean selfSent);
    }

    public interface FailureCallback {
        void onFailure(String nativeUrl, String reason);
    }

    public interface Logger {
        void log(String message);
    }

    private final ClassLoader classLoader;
    private final RedPacketSettings settings;
    private final FilterCallback filterCallback;
    private final SuccessCallback successCallback;
    private final FailureCallback failureCallback;
    private final Logger logger;
    private boolean hooked;

    public RedPacketUiAutomator(
            FeatureContext featureContext,
            ClassLoader classLoader,
            RedPacketSettings settings,
            FilterCallback filterCallback,
            SuccessCallback successCallback,
            FailureCallback failureCallback,
            Logger logger
    ) throws Exception {
        this.resources = new PaymentResources(featureContext, settings.getPaymentHooks());
        this.uiResources = new PaymentUiResources(featureContext);
        this.classLoader = classLoader;
        this.settings = settings;
        this.filterCallback = filterCallback;
        this.successCallback = successCallback;
        this.failureCallback = failureCallback;
        this.logger = logger;
    }

    private java.util.function.ToIntFunction<String> grabMode;

    /** The root supplies the already resolved packet rule; manual pages use the global mode. */
    public void grabMode(java.util.function.ToIntFunction<String> resolver) {
        grabMode = java.util.Objects.requireNonNull(resolver);
    }

    public void install() {
        if (hooked) return;
        hookReceiveActivities();
        hookDetailActivities();
        hooked = true;
    }

    private void hookReceiveActivities() {
        String[] activityClasses = {
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewReceiveUI",
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI",
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyReceiveUI"
        };
        for (String className : activityClasses) {
            try {
                Class<?> clazz = PaymentReflection.loadClass(className, classLoader);
                hookReceiveLifecycle(clazz, className);
            } catch (Throwable e) {
                log("查找领取页类失败: " + className + " | " + e.getMessage());
            }
        }
    }

    private void hookReceiveLifecycle(Class<?> clazz, String className) {
        if (clazz == null) return;
        if (hookDeclaredAfter(clazz, "initView", null, param -> {
                        if (resources.isClosed()) return;
                handleReceivePage(param.receiver(), "initView", true);
            })) {
            log("Hook领取页: " + className + ".initView");
        }

        hookDeclaredAfter(clazz, "onCreate", new Class<?>[]{Bundle.class}, param -> {
                        if (resources.isClosed()) return;
                handleReceivePage(param.receiver(), "onCreate", false);
            });

        hookDeclaredAfter(clazz, "onResume", null, param -> {
                        if (resources.isClosed()) return;
                handleReceivePage(param.receiver(), "onResume", true);
            });

        try {
            for (Method method : PaymentReflection.declaredMethods(clazz)) {
                if (!"onSceneEnd".equals(method.getName())) continue;
                if (method.getParameterTypes().length != 4) continue;
                resources.after(method, param -> {
                        if (resources.isClosed()) return;
                        handleReceivePage(param.receiver(), "onSceneEnd", true);
                    });
                log("Hook领取页: " + className + ".onSceneEnd");
                break;
            }
        } catch (Throwable e) {
            resources.reportStage();
            if (e instanceof java.util.concurrent.RejectedExecutionException rejected) throw rejected;
        }

        try {
            hookDeclaredAfter(clazz, "onDestroy", null, param -> {
                        if (resources.isClosed()) return;
                    if (param.receiver() instanceof Activity) {
                        uiResources.forgetClicked(param.receiver());
                    }
                });
        } catch (Throwable ignored) {}
    }

    private void handleReceivePage(Object thisObject, String source, boolean click) {
        if (!(thisObject instanceof Activity)) return;
        if (resources.isClosed() || !settings.isEnabled()) return;
        Activity activity = (Activity) thisObject;
        String nativeUrl = getNativeUrl(activity);
        int mode = grabMode == null
                ? settings.getInt(RedPacketSettings.KEY_GRAB_MODE, RedPacketSettings.DEFAULT_GRAB_MODE)
                : grabMode.applyAsInt(nativeUrl);
        if (mode == 1) return;
        log("领取页" + source + ": nativeurl=" + nativeUrl);
        if (shouldSkip(nativeUrl)) return;
        if (click && !isActivityClicked(activity)) {
            tryClickButton(activity, thisObject);
        }
        startContinuousCheck(activity, nativeUrl);
    }

    private void hookDetailActivities() {
        String[] detailClasses = {
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewDetailUI",
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyDetailUI",
                "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyBeforeDetailUI"
        };
        for (String className : detailClasses) {
            try {
                Class<?> clazz = PaymentReflection.loadClass(className, classLoader);
                hookDetailLifecycle(clazz, className);
            } catch (Throwable e) {
                log("查找详情页类失败: " + className + " | " + e.getMessage());
            }
        }
    }

    private void hookDetailLifecycle(Class<?> clazz, String className) {
        if (clazz == null) return;
        if (hookDeclaredAfter(clazz, "onCreate", new Class<?>[]{Bundle.class}, param -> {
                        if (resources.isClosed()) return;
                if (param.receiver() instanceof Activity) {
                    scheduleDetailSuccessCheck((Activity) param.receiver());
                }
            })) {
            log("Hook详情页: " + className + ".onCreate");
        }
        if (hookDeclaredAfter(clazz, "onResume", null, param -> {
                        if (resources.isClosed()) return;
                if (param.receiver() instanceof Activity) {
                    scheduleDetailSuccessCheck((Activity) param.receiver());
                }
            })) {
            log("Hook详情页: " + className + ".onResume");
        }
    }

    private boolean hookDeclaredAfter(Class<?> clazz, String methodName, Class<?>[] parameterTypes, java.util.function.Consumer<FeatureInvocation> callback) {
        try {
            Method method = parameterTypes == null
                    ? PaymentReflection.findDeclaredMethod(clazz, methodName)
                    : PaymentReflection.findDeclaredMethod(clazz, methodName, parameterTypes);
            if (method == null) return false;
            resources.after(method, callback);
            return true;
        } catch (Throwable e) {
            log("Hook红包页面方法失败: " + clazz.getName() + "." + methodName + " | " + e.getMessage());
            return false;
        }
    }

private void startContinuousCheck(Activity activity, String nativeUrl) {
        int maxChecks = Math.max(0, Math.min(200, settings.getInt(RedPacketSettings.KEY_CHECK_TIMES, 10)));
        final int[] count = {0};
        java.lang.ref.WeakReference<Activity> page = new java.lang.ref.WeakReference<>(activity);
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                Activity activity = page.get();
                if (activity == null || resources.isClosed() || !settings.isEnabled() || activity.isFinishing() || activity.isDestroyed()) return;
                boolean closed = checkAndCloseIfFailed(activity, nativeUrl);
                if (!closed && count[0]++ < maxChecks
                        && !resources.post("failed:" + System.identityHashCode(activity), 300, this)) {
                    // Refused posting ends the polling loop instead of leaving it half-scheduled.
                    log("领取页检查任务投递被拒绝，停止轮询");
                }
            }
        };
        if (!resources.post("failed:" + System.identityHashCode(activity), 300, runnable)) {
            log("领取页检查任务投递被拒绝，未开始轮询");
        }
    }

    private void scheduleDetailSuccessCheck(Activity activity) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        String nativeUrl = getNativeUrl(activity);
        boolean selfSent = false;
        try {
            Intent intent = activity.getIntent();
            selfSent = intent != null && intent.getBooleanExtra("key_is_self_sent", false);
        } catch (Throwable ignored) {}
        boolean finalSelfSent = selfSent;

        int maxChecks = Math.max(3, Math.min(200, settings.getInt(RedPacketSettings.KEY_CHECK_TIMES, 10)));
        final int[] count = {0};
        java.lang.ref.WeakReference<Activity> page = new java.lang.ref.WeakReference<>(activity);
        Runnable runnable = new Runnable() {
            @Override
            public void run() {
                Activity activity = page.get();
                if (activity == null || resources.isClosed() || !settings.isEnabled() || activity.isFinishing() || activity.isDestroyed()) return;
                boolean success = checkAndCloseIfSuccess(activity, nativeUrl, finalSelfSent);
                if (!success && count[0]++ < maxChecks
                        && !resources.post("detail:" + System.identityHashCode(activity), 300, this)) {
                    log("详情页检查任务投递被拒绝，停止轮询");
                }
            }
        };
        if (!resources.post("detail:" + System.identityHashCode(activity), 100, runnable)) {
            log("详情页检查任务投递被拒绝，未开始轮询");
        }
    }

    private boolean checkAndCloseIfFailed(Activity activity, String nativeUrl) {
        try {
            View root = activity.getWindow().getDecorView();
            if (checkSuccessStatus(root)) return false;
            if (checkFailedStatus(root)) {
                log("检测到红包失败状态，关闭页面");
                if (failureCallback != null) failureCallback.onFailure(nativeUrl, "手慢了或红包已领完");
                uiResources.forgetClicked(activity);
                if (settings.getBoolean(RedPacketSettings.KEY_AUTO_CLOSE, false)) activity.finish();
                return true;
            }
        } catch (Throwable e) {
            log("检测红包失败状态异常: " + e.getMessage());
        }
        return false;
    }

    private boolean checkAndCloseIfSuccess(Activity activity, String nativeUrl, boolean selfSent) {
        try {
            View root = activity.getWindow().getDecorView();
            if (!checkSuccessStatus(root)) return false;
            String amount = extractAmountFromView(root);
            log("检测到红包领取成功: amount=" + amount);
            if (successCallback != null) successCallback.onSuccess(nativeUrl, amount, selfSent);
            if (settings.getBoolean(RedPacketSettings.KEY_AUTO_CLOSE, false)) activity.finish();
            return true;
        } catch (Throwable e) {
            log("检测红包成功状态异常: " + e.getMessage());
        }
        return false;
    }

    private void tryClickButton(Activity activity, Object thisObject) {
        if (activity == null || thisObject == null || isActivityClicked(activity)) return;
        String[] fields = {"p","q","r","s","t","u","v","w","x","y","z",
                "a","b","c","d","e","f","g","h","i","j","k","l","m","n","o"};
        for (String fieldName : fields) {
            try {
                Object value = PaymentReflection.readField(thisObject, fieldName);
                if (value instanceof Button && !isViewClicked((View) value)) {
                    clickButton((Button) value);
                    markViewClicked((View) value);
                    markActivityClicked(activity);
                    log("通过字段点击红包按钮: " + fieldName);
                    return;
                }
            } catch (Throwable ignored) {}
        }

        try {
            for (Field field : PaymentReflection.declaredFields(thisObject.getClass())) {
                Object value = PaymentReflection.readField(field, thisObject);
                if (!(value instanceof Button)) continue;
                Button button = (Button) value;
                if (isViewClicked(button)) continue;
                if (isOpenButtonText(getViewText(button), true)) {
                    clickButton(button);
                    markViewClicked(button);
                    markActivityClicked(activity);
                    log("遍历字段点击红包按钮: " + field.getName());
                    return;
                }
            }
        } catch (Throwable ignored) {}

        if (findAndClickButton(activity.getWindow().getDecorView())) {
            markActivityClicked(activity);
        }
    }

    private boolean findAndClickButton(View view) {
        if (view == null || isViewClicked(view)) return false;
        if (view instanceof Button) {
            Button button = (Button) view;
            CharSequence desc = view.getContentDescription();
            if (isOpenButtonText(getViewText(button), false)
                    || (desc != null && desc.toString().contains("開"))) {
                clickButton(button);
                markViewClicked(button);
                return true;
            }
        }
        if (view.isClickable() && view instanceof TextView) {
            TextView tv = (TextView) view;
            if (isOpenButtonText(getViewText(tv), false)) {
                clickView(view);
                markViewClicked(view);
                return true;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (findAndClickButton(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private String extractAmountFromView(View view) {
        TextView deposit = findTextViewContaining(view, "已存入");
        if (deposit == null) return null;
        ViewParent parent = deposit.getParent();
        while (parent instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) parent;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child == deposit) continue;
                String amount = findAmountInSubtree(child);
                if (amount != null) return amount;
            }
            parent = group.getParent();
        }
        return null;
    }

    private String findAmountInSubtree(View view) {
        if (view == null) return null;
        if (view instanceof TextView) {
            String text = getViewText((TextView) view);
            Matcher matcher = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*元").matcher(text);
            if (matcher.find()) return matcher.group(0);
            Matcher number = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(text);
            if (number.find()) {
                String value = number.group(1);
                if (value.length() <= 6 && value.contains(".")) return value + "元";
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                String result = findAmountInSubtree(group.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }

    private boolean checkFailedStatus(View view) {
        if (view == null) return false;
        if (view instanceof TextView) {
            String text = getViewText((TextView) view);
            if (text.contains("手慢了") || text.contains("红包派完了")
                    || text.contains("已被领完") || text.contains("来晚了")
                    || text.contains("已抢完") || text.contains("已领完")
                    || text.contains("红包已被抢完") || text.contains("红包已领完")
                    || text.contains("该红包已超过") || text.contains("已过期")) {
                return true;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (checkFailedStatus(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private boolean checkSuccessStatus(View view) {
        if (view == null) return false;
        if (view instanceof TextView) {
            String text = getViewText((TextView) view);
            if (text.contains("已存入") || text.matches(".*\\d+\\.\\d+元.*")) return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (checkSuccessStatus(group.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private TextView findTextViewContaining(View view, String keyword) {
        if (view == null) return null;
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            if (getViewText(tv).contains(keyword)) return tv;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView result = findTextViewContaining(group.getChildAt(i), keyword);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void clickButton(Button button) {
        clickView(button);
    }

    private void clickView(View view) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        view.setEnabled(true);
        java.lang.ref.WeakReference<View> reference = new java.lang.ref.WeakReference<>(view);
        if (!resources.post("click:" + System.identityHashCode(view), 0L, () -> {
            View current = reference.get();
            if (current == null || resources.isClosed() || !settings.isEnabled()) return;
            uiResources.remove(current);
            ViewTreeObserver.OnGlobalLayoutListener listener = new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    View target = reference.get();
                    if (target == null) return;
                    boolean stopped = resources.isClosed() || !settings.isEnabled();
                    if (stopped || target.isEnabled() && target.getVisibility() == View.VISIBLE) {
                        uiResources.remove(target);
                        if (!stopped) {
                            try { target.performClick(); log("红包按钮已点击"); }
                            catch (Throwable error) { log("红包按钮点击失败: " + error.getMessage()); }
                        }
                    }
                }
            };
            if (current.isEnabled() && current.getVisibility() == View.VISIBLE) {
                try { current.performClick(); } catch (Throwable error) { resources.reportStage(); }
            } else uiResources.listen(current, listener);
        })) {
            // No posting, no layout listener: the button stays untouched instead of half-registered.
            log("红包按钮点击任务投递被拒绝，跳过本次点击");
        }
    }
    private boolean shouldSkip(String nativeUrl) {
        return filterCallback != null && filterCallback.shouldSkip(nativeUrl);
    }

    private String getNativeUrl(Activity activity) {
        try {
            Intent intent = activity.getIntent();
            return intent != null ? intent.getStringExtra("key_native_url") : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean isOpenButtonText(String text, boolean allowEmpty) {
        return text.contains("開") || text.contains("拆") || text.contains("领取")
                || (allowEmpty && text.length() == 0);
    }

    private String getViewText(TextView tv) {
        CharSequence text = tv.getText();
        return text != null ? text.toString() : "";
    }

    private boolean isActivityClicked(Activity activity) {
        return activity != null && uiResources.wasClicked(activity);
    }

    private void markActivityClicked(Activity activity) {
        if (activity != null) uiResources.markClicked(activity);
    }

    private boolean isViewClicked(View view) {
        return view != null && uiResources.wasClicked(view);
    }

    private void markViewClicked(View view) {
        if (view != null) uiResources.markClicked(view);
    }

    private void log(String message) {
        if (logger != null) logger.log(message);
    }
}
