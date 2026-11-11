package com.nice.mm.runtime.features.redpacket.core;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;


import com.nice.mm.runtime.features.redpacket.detect.RedPacketDatabaseHook;
import com.nice.mm.runtime.features.redpacket.detect.RedPacketFilter;
import com.nice.mm.runtime.features.redpacket.detect.RedPacketMessageHook;
import com.nice.mm.runtime.host.payment.RedPacketParser;
import com.nice.mm.runtime.features.redpacket.grab.RedPacketSilentHandler;
import com.nice.mm.runtime.features.redpacket.grab.RedPacketUiAutomator;
import com.nice.mm.runtime.features.redpacket.notify.RedPacketNotificationCenter;
import com.nice.mm.runtime.features.redpacket.notify.RedPacketNotifier;
import com.nice.mm.runtime.features.redpacket.notify.RedPacketTemplateFormatter;
import com.nice.mm.runtime.features.redpacket.reply.RedPacketAutoReply;
import com.nice.mm.runtime.features.redpacket.reply.RedPacketWishSender;
import com.nice.mm.runtime.host.payment.PaymentReflection;

/**
 * RedPacketHooker - 红包抢包核心逻辑
 * 从原始 BeanShell 脚本移植，保留全部功能逻辑
 */
public class RedPacketHooker {

    private final com.nice.mm.runtime.host.payment.PaymentResources resources;
    private final com.nice.mm.core.feature.FeatureContext featureContext;
    private RedPacketNotifier notifier;
    private static final String TAG = "[Hchat:RedPacket]";

    // ---- 全局状态 ----
    private final Context hostContext;
    private final ClassLoader classLoader;
    private final RedPacketSettings settings;
    private final RedPacketRuleResolver ruleResolver;
    private final RedPacketState state;
    private final RedPacketStats stats;
    private final RedPacketNotificationCenter notificationCenter;
    private final RedPacketFilter filter;
    private final RedPacketMessageHook messageHook;
    private final RedPacketDatabaseHook databaseHook;
    private final RedPacketUiAutomator uiAutomator;
    private final RedPacketSilentHandler silentHandler;
    private final RedPacketAutoReply autoReply;
    private final RedPacketWishSender wishSender;
    private final RedPacketNewGroupBlocker newGroupBlocker;

    // ---- 快速设置缓存 ----
    private boolean sFastSkipSelf = false;
    private int sFastListMode = 0;
    private int sFastKwMode = 0;
    private String sFastKeywords = "";
    private String sFastMyWxid = "";

    private boolean mLogEnabled = false;
    private final com.nice.mm.runtime.host.payment.PaymentDirectory directory;
    private volatile boolean destroyed = false;
    private boolean installing;
    private boolean installed;

    /** True once destroy() ran; the scheduler must not install a released generation. */
    public boolean isDestroyed() {
        return destroyed || resources.isClosed();
    }

    public RedPacketHooker(com.nice.mm.core.feature.FeatureContext featureContext, Context context, ClassLoader classLoader, long hostVersion, com.nice.mm.core.feature.PaymentConfiguration configuration) throws Exception {
        this.featureContext = featureContext;
        this.hostContext = context;
        this.classLoader = classLoader;
        try {
        this.directory = new com.nice.mm.runtime.host.payment.PaymentDirectory(featureContext);
        this.settings = new RedPacketSettings(featureContext, configuration);
        this.resources = new com.nice.mm.runtime.host.payment.PaymentResources(featureContext, settings.getPaymentHooks());
        this.ruleResolver = new RedPacketRuleResolver(settings);
        this.state = new RedPacketState(featureContext);
        this.stats = new RedPacketStats(featureContext, configuration, state);
        RedPacketTemplateFormatter formatter = new RedPacketTemplateFormatter(state, settings, this::logx, directory);
        this.notificationCenter = new RedPacketNotificationCenter(
                settings,
                state,
                stats,
                this.notifier = new RedPacketNotifier(featureContext, context),
                formatter
        );

        this.filter = new RedPacketFilter(settings);
        this.messageHook = new RedPacketMessageHook(
                featureContext,
                new com.nice.mm.runtime.host.payment.PaymentMessagePayload(hostVersion, classLoader),
                settings,
                this::getLoginWxid,
                this::processDetectedRedBag,
                this::logx
        );
        this.databaseHook = new RedPacketDatabaseHook(
                featureContext,
                classLoader,
                settings,
                this::getLoginWxid,
                this::processDetectedRedBag,
                this::logx
        );
        this.databaseHook.directory(directory);
        this.newGroupBlocker = new RedPacketNewGroupBlocker(settings, databaseHook, this::logx);
        this.uiAutomator = new RedPacketUiAutomator(
                featureContext,
                classLoader,
                settings,
                this::shouldFilterRedBag,
                this::handleUiReceived,
                this::handleUiFailed,
                this::logx
        );
        this.uiAutomator.grabMode(nativeUrl -> resolveReceivedRule(nativeUrl).getGrabMode());
        this.autoReply = new RedPacketAutoReply(
                featureContext,
                settings,
                state,
                this::getLoginWxid,
                this::logx,
                formatter,
                new com.nice.mm.runtime.host.payment.PaymentTextSender(featureContext, hostVersion, classLoader),
                new com.nice.mm.runtime.host.payment.PaymentXmlSender(featureContext, hostVersion, classLoader),
                new com.nice.mm.runtime.host.payment.PaymentImageSender(featureContext, context, hostVersion, classLoader),
                new com.nice.mm.runtime.host.payment.PaymentFileSender(featureContext, hostVersion, classLoader),
                new com.nice.mm.runtime.host.payment.PaymentFavoriteSender(featureContext, context, hostVersion, classLoader, directory),
                new com.nice.mm.runtime.host.payment.PaymentEmojiSender(featureContext, hostVersion, classLoader),
                new com.nice.mm.runtime.host.payment.PaymentVideoSender(featureContext, context, hostVersion, classLoader),
                new com.nice.mm.runtime.host.payment.PaymentVoiceSender(featureContext, context, hostVersion, classLoader)
        );
        this.autoReply.mediaFiles(new com.nice.mm.runtime.host.payment.PaymentMediaFiles(featureContext, context));
        this.wishSender = new RedPacketWishSender(
                new com.nice.mm.runtime.host.payment.PaymentSceneTypes(hostVersion, classLoader),
                settings,
                new com.nice.mm.runtime.host.payment.PaymentNetwork(featureContext, hostVersion, classLoader),
                this::logx
        );
        this.silentHandler = new RedPacketSilentHandler(
                featureContext,
                new com.nice.mm.runtime.host.payment.PaymentSceneTypes(hostVersion, classLoader),
                settings,
                state,
                new com.nice.mm.runtime.host.payment.PaymentNetwork(featureContext, hostVersion, classLoader),
                stats::incrementSuccess,
                this::handleSilentReceived,
                this::handleSilentFailed
        );
        featureContext.own(this::destroy);
        } catch (Exception | Error failure) {
            featureContext.abortInstallation();
            throw failure;
        }
    }

    // ==================== 入口 ====================

    public List<Object> hookAll() {
        synchronized (this) {
            if (isDestroyed() || installed) return java.util.Collections.emptyList();
            if (installing) throw new IllegalStateException("Concurrent payment installation");
            installing = true;
        }
        try {
        List<Object> subscriptions = new ArrayList<>();
        mLogEnabled = settings.getBoolean(RedPacketSettings.KEY_LOG_ENABLE, false);
        refreshFastSettingsCache();
        databaseHook.install();
        Object newGroupSubscription = newGroupBlocker.install();
        if (newGroupSubscription == null) throw new IllegalStateException("Payment group subscription unavailable");
        hookAddMsgBeforeDb();
        uiAutomator.install();
        requireHookInstallation();


        // Hook 收红包响应回调 (onGYNetEnd) - 收到响应后自动构造拆红包请求
        silentHandler.hookReceiveCallback();
        requireHookInstallation();

        // Hook 拆红包响庋回调 (onGYNetEnd) - 拆开后获取金额
        silentHandler.hookOpenCallback();
        requireHookInstallation();

        if (sFastSkipSelf) {
            sFastMyWxid = getLoginWxid();
        }

        logx("hookAll 完成");
        synchronized (this) {
            if (isDestroyed()) throw new IllegalStateException("Payment installation closed");
            installed = true;
        }
        return subscriptions;
        } catch (RuntimeException | Error failure) {
            featureContext.abortInstallation();
            destroy();
            throw failure;
        } finally {
            synchronized (this) { installing = false; }
        }
    }

    // ==================== 工具方法 ====================

    private void logx(Object msg) {
        if (mLogEnabled && isImportantLog(msg)) resources.reportStage();
    }

    private boolean isImportantLog(Object msg) {
        if (msg == null) return false;
        String text = String.valueOf(msg);
        return text.startsWith("ERROR")
                || text.contains("失败")
                || text.contains("未找到")
                || text.contains("不可用")
                || text.contains("无合适方法");
    }

    private boolean getBoolean(String key, boolean def) {
        return settings.getBoolean(key, def);
    }

    private int getInt(String key, int def) {
        return settings.getInt(key, def);
    }

    private String getString(String key, String def) {
        return settings.getString(key, def);
    }

    private String getLoginWxid() { return directory.account(); }
    private void refreshFastSettingsCache() {
        try {
            sFastSkipSelf = getBoolean(RedPacketSettings.KEY_SKIP_SELF, false);
            sFastListMode = getInt(RedPacketSettings.KEY_MODE, 0);
            sFastKwMode = getInt(RedPacketSettings.KEY_KW_MODE, 0);
            sFastKeywords = getString(RedPacketSettings.KEY_KEYWORDS, "");
            sFastMyWxid = "";
        } catch (Throwable ignored) {}
    }

    private String getNativeUrlParam(String url, String key) {
        return RedPacketParser.getNativeUrlParam(url, key);
    }

    // ==================== 过滤逻辑 ====================

    private RedPacketEffectiveRule resolveRule(String sender, String talker, String nativeUrl) {
        if (!TextUtils.isEmpty(nativeUrl)) {
            RedPacketEffectiveRule cached = state.ruleMap.get(nativeUrl);
            if (cached != null) return cached;
        }
        RedPacketEffectiveRule rule = ruleResolver.resolve(talker, sender);
        if (!TextUtils.isEmpty(nativeUrl)) state.ruleMap.put(nativeUrl, rule);
        return rule;
    }

    private String getRedBagRejectReason(String sender, String talker,
                                         String content, String exclusiveRecvUser,
                                         String nativeUrl) {
        refreshFastSettingsCache();
        String my = sFastMyWxid;
        if (TextUtils.isEmpty(my)) my = getLoginWxid();
        RedPacketEffectiveRule rule = resolveRule(sender, talker, nativeUrl);
        return filter.getRejectReason(sender, talker, content, exclusiveRecvUser, my, rule);
    }

    private boolean shouldFilterRedBag(String nativeUrl) {
        if (!TextUtils.isEmpty(nativeUrl)) {
            String sender = state.senderMap.get(nativeUrl);
            String content = state.contentMap.get(nativeUrl);
            String talker = state.talkerMap.get(nativeUrl);
            String exclusiveRecvUser = !TextUtils.isEmpty(content)
                    ? RedPacketParser.getXmlParamByTag(content, "exclusive_recv_username")
                    : null;
            String rejectReason = getRedBagRejectReason(sender, talker, content, exclusiveRecvUser, nativeUrl);
            if (rejectReason != null) {
                logx("实时检查忽略: " + rejectReason);
                return true;
            }
            return false;
        }

        int keywordMode = sFastKwMode;
        String keywords = sFastKeywords;
        if (TextUtils.isEmpty(keywords)) return false;
        java.util.List<String> recent = state.getRecentContents();
        if(recent.isEmpty())return false;
        boolean anyMatch = false;
        for (String content : recent) {
            if (RedPacketParser.containsKeyword(content, keywords)) {
                anyMatch = true;
                break;
            }
        }
        if (keywordMode == 1 && !anyMatch) return true;
        return keywordMode == 2 && anyMatch;
    }

    private void handleUiReceived(String nativeUrl, String amount, boolean selfSent) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        try { featureContext.submit(() -> handleUiReceivedWorker(nativeUrl, amount, selfSent)); }
        catch (RuntimeException rejected) { resources.report(rejected); }
    }

    private void handleUiReceivedWorker(String nativeUrl, String amount, boolean selfSent) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        try { directory.verifyAccount(); } catch (Exception changed) { resources.report(changed); return; }
        if (!TextUtils.isEmpty(nativeUrl) && !stats.incrementSuccess(nativeUrl)) return;
        String talker = !TextUtils.isEmpty(nativeUrl) ? state.talkerMap.get(nativeUrl) : null;
        RedPacketEffectiveRule rule = resolveReceivedRule(nativeUrl);
        notificationCenter.notifyReceived(amount, talker, nativeUrl, rule);
        autoReply.replyAfterGrabbed(nativeUrl, talker, amount, selfSent);
        if (!TextUtils.isEmpty(nativeUrl)) {
            state.senderMap.remove(nativeUrl);
            state.contentMap.remove(nativeUrl);
            state.talkerMap.remove(nativeUrl);
            state.ruleMap.remove(nativeUrl);
        }
    }

    private void handleUiFailed(String nativeUrl, String reason) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        String talker = !TextUtils.isEmpty(nativeUrl) ? state.talkerMap.get(nativeUrl) : null;
        notificationCenter.notifyFailed(talker, nativeUrl, reason, resolveReceivedRule(nativeUrl));
        if (!TextUtils.isEmpty(nativeUrl)) {
            state.senderMap.remove(nativeUrl);
            state.contentMap.remove(nativeUrl);
            state.talkerMap.remove(nativeUrl);
            state.ruleMap.remove(nativeUrl);
        }
    }

    // ==================== 自动祝福语 ====================

    private void handleSilentReceived(String amount, String talker,
                                      String nativeUrl, String sendId, Object jsonObj) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        try { featureContext.submit(() -> {
            if (resources.isClosed() || !settings.isEnabled()) return;
            try { directory.verifyAccount(); } catch (Exception changed) { resources.report(changed); return; }
            RedPacketEffectiveRule rule = resolveReceivedRule(nativeUrl);
            notificationCenter.notifyReceived(amount, talker, nativeUrl, rule);
            autoReply.replyAfterGrabbed(nativeUrl, talker, amount, false);
        }); } catch (RuntimeException rejected) { resources.report(rejected); }
        wishSender.sendFromOpenResult(sendId, jsonObj);
    }

    private void handleSilentFailed(String talker, String nativeUrl, String sendId, String reason) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        notificationCenter.notifyFailed(talker, nativeUrl, reason, resolveReceivedRule(nativeUrl));
    }

    private RedPacketEffectiveRule resolveReceivedRule(String nativeUrl) {
        if (!TextUtils.isEmpty(nativeUrl)) {
            RedPacketEffectiveRule cached = state.ruleMap.get(nativeUrl);
            if (cached != null) return cached;
        }
        return RedPacketRuleResolver.legacyRule(settings);
    }

    private long getDelayValue() {
        int v = getInt(RedPacketSettings.KEY_DELAY_VALUE, 0);
        int u = getInt(RedPacketSettings.KEY_DELAY_UNIT, 0);
        return u == 1 ? v * 1000L : v;
    }

    // ==================== 红包处理 ====================

    private void processDetectedRedBag(String source, String xml, String sender,
                                       String talker, String nu, String exUser) {
        if (resources.isClosed() || !settings.isEnabled()) return;
        refreshFastSettingsCache();
        if (!state.markDetected(nu, sender, xml, talker)) {
            logx(source + " 跳过: nu=" + (TextUtils.isEmpty(nu) ? "empty" : "dup"));
            return;
        }

        RedPacketEffectiveRule rule = resolveRule(sender, talker, nu);
        String rej = getRedBagRejectReason(sender, talker, xml, exUser, nu);
        if (rej != null) {
            logx(source + " 忽略: " + rej);
            return;
        }
        long delay = rule.nextDelayMillis();
        int grabMode = rule.getGrabMode();
        logx(source + " 红包: " + nu.substring(0, Math.min(30, nu.length()))
                + " mode=" + grabMode + " delay=" + delay
                + " rule=" + rule.getSourceName());

        if (grabMode == 1) {
            // 静默模式
            logx("进入静默模式, sendid=" + getNativeUrlParam(nu, "sendid"));
            if (delay <= 0) {
                silentHandler.tryReceive(xml, talker, nu);
            } else {
                final String fxml = xml, ft = talker, fn = nu;
                scheduleOnMain("redpacket_receive:" + fn, delay,
                        () -> silentHandler.tryReceive(fxml, ft, fn));
            }
        } else {
            // UI 模式
            logx("进入UI模式");
            // 通知用户有红包来了
            notificationCenter.notifyIncoming(talker, nu, rule);
            final String ft = talker, fn = nu, fs = sender;
            scheduleOnMain("redpacket_ui:" + fn, delay, () -> {
                if (settings.shouldSkipPrivateChat(ft)) return;
                Intent intent = new Intent();
                intent.putExtra("key_native_url", fn);
                intent.putExtra("key_username", ft);
                if (!TextUtils.isEmpty(fs)) intent.putExtra("key_from_username", fs);
                startLuckyMoneyActivity(intent);
            });
        }
    }

    private void scheduleOnMain(String key, long delay, Runnable runnable) {
        if (runnable == null || isDestroyed()) return;
        boolean accepted = resources.post(key, delay, () -> {
            if (!isDestroyed() && settings.isEnabled()) runnable.run();
        });
        if (!accepted) {
            logx("ERROR 红包任务投递被拒绝: " + key);
        }
    }
    private void requireHookInstallation() {
        try { settings.getPaymentHooks().requireHealthy(); }
        catch (RuntimeException failure) { destroy(); throw failure; }
    }
    public void destroy() {
        synchronized (this) {
            destroyed = true;
        }
        // No component cleanup while holding the aggregate monitor.
        try {
            resources.close();
        } catch (Throwable error) {
            resources.report(error);
        }
        for (Runnable release : new Runnable[]{directory::close, newGroupBlocker::destroy, notifier::destroy,
                autoReply::destroy, silentHandler::destroy,
                uiAutomator::destroy, databaseHook::destroy,
                messageHook::destroy}) {
            try { release.run(); } catch (Throwable error) { resources.report(error); }
        }
    }
    private void startLuckyMoneyActivity(Intent intent) {
        String[] cls = {"nk4.l", "oq4.l", "pn4.l", "qm4.l", "rm4.l",
                "sm4.l", "tm4.l", "um4.l", "vm4.l", "wl4.l"};
        String[] mns = {"A", "B", "C", "D"};
        String[] acts = {".ui.LuckyMoneyNewReceiveUI",
                ".ui.LuckyMoneyNotHookReceiveUI",
                ".ui.LuckyMoneyReceiveUI"};
        for (String cn : cls) {
            for (String mn : mns) {
                for (String a : acts) {
                    try {
                        PaymentReflection.invokeStaticMethod(
                                PaymentReflection.loadClass(cn, classLoader),
                                mn, hostContext, "luckymoney", a, intent);
                        logx("启动: " + a);
                        return;
                    } catch (Throwable ignored) {}
                }
            }
        }
        for (String a : acts) {
            try {
                intent.setClassName(hostContext.getPackageName(),
                        "com.tencent.mm.plugin.luckymoney" + a);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                hostContext.startActivity(intent);
                return;
            } catch (Throwable ignored) {}
        }
    }

    // ==================== 静默模式 ====================

    // ==================== AddMsg 预监听 ====================

    private void hookAddMsgBeforeDb() {
        try { messageHook.install(); }
        catch (Exception failure) { throw new IllegalStateException("Payment message observation installation failed", failure); }
    }
}
