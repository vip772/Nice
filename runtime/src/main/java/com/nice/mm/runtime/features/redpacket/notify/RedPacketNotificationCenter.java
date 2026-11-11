package com.nice.mm.runtime.features.redpacket.notify;

import android.text.TextUtils;
import com.nice.mm.core.feature.PaymentNoticeDelivery;
import com.nice.mm.runtime.host.payment.PaymentMainQueue;

import com.nice.mm.runtime.features.redpacket.core.RedPacketEffectiveRule;
import com.nice.mm.runtime.features.redpacket.core.RedPacketRuleResolver;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.features.redpacket.core.RedPacketState;
import com.nice.mm.runtime.features.redpacket.core.RedPacketStats;

/**
 * 红包通知协调层。
 */
public final class RedPacketNotificationCenter {
    private final RedPacketSettings settings;
    private final RedPacketState state;
    private final RedPacketStats stats;
    private final RedPacketNotifier notifier;
    private final RedPacketTemplateFormatter formatter;
    private final PaymentNoticeDelivery delivery;

    public RedPacketNotificationCenter(RedPacketSettings settings,
                                       RedPacketState state,
                                       RedPacketStats stats,
                                       RedPacketNotifier notifier,
                                       RedPacketTemplateFormatter formatter) throws Exception {
        this.settings = settings;
        this.state = state;
        this.stats = stats;
        this.notifier = notifier;
        this.formatter = formatter;
        PaymentMainQueue retries = PaymentMainQueue.open(settings.getFeatureContext());
        this.delivery = new PaymentNoticeDelivery(this::deliver,
                (delay, action) -> retries.post("notification-replay", delay, action));
        settings.getFeatureContext().own(delivery);

    }

    public void notifyIncoming(String talker, String nativeUrl) {
        notifyIncoming(talker, nativeUrl, null);
    }

    public void notifyIncoming(String talker, String nativeUrl, RedPacketEffectiveRule rule) {
        final String resolvedTalker = resolveTalker(talker, nativeUrl);
        final RedPacketEffectiveRule resolvedRule = resolveRule(nativeUrl, rule);
        if (!resolvedRule.getNotifySystemEnabled() && !resolvedRule.getNotifyToastEnabled()) return;
        try { settings.getFeatureContext().submit(() -> notifyIncomingWorker(resolvedTalker, nativeUrl, resolvedRule)); }
        catch (RuntimeException rejected) { settings.getFeatureContext().report(rejected); }
    }

    private void notifyIncomingWorker(String talker, String nativeUrl, RedPacketEffectiveRule rule) {
        talker = resolveTalker(talker, nativeUrl);
        rule = resolveRule(nativeUrl, rule);
        boolean system = rule.getNotifySystemEnabled();
        boolean toast = rule.getNotifyToastEnabled();
        if (!system && !toast) return;
        boolean sound = rule.getNotifySoundEnabled();
        boolean vibrate = rule.getNotifyVibrateEnabled();
        String soundUri = resolveSoundUri(rule);
        delivery.replay();
        notifier.sendNotice(
                format(settings.getString(RedPacketSettings.KEY_NOTIFY_TITLE, "自动抢红包"),
                        "", talker, nativeUrl, ""),
                format("收到红包，点击打开",
                        "", talker, nativeUrl, ""),
                format("收到红包，点击打开",
                        "", talker, nativeUrl, ""),
                talker,
                nativeUrl,
                200000,
                system,
                toast,
                sound,
                vibrate,
                soundUri);
    }

    public void notifyReceived(String amount, String talker, String nativeUrl) {
        notifyReceived(amount, talker, nativeUrl, null);
    }

    public void notifyReceived(String amount, String talker, String nativeUrl, RedPacketEffectiveRule rule) {
        talker = resolveTalker(talker, nativeUrl);
        rule = resolveRule(nativeUrl, rule);
        if (!TextUtils.isEmpty(nativeUrl) && !delivery.suppress("failed:" + nativeUrl))
            settings.getFeatureContext().report(new java.util.concurrent.RejectedExecutionException("Payment notification suppression capacity"));
        stats.recordAmount(amount, nativeUrl);
        boolean system = rule.getNotifySystemEnabled();
        boolean toast = rule.getNotifyToastEnabled();
        if (!system && !toast) return;
        boolean sound = rule.getNotifySoundEnabled();
        boolean vibrate = rule.getNotifyVibrateEnabled();
        String soundUri = resolveSoundUri(rule);
        String key = TextUtils.isEmpty(nativeUrl) ? ("t_" + talker + "_" + amount) : nativeUrl;
        String safeAmount = TextUtils.isEmpty(amount) ? "未知" : amount.replace("元", "");
        offer("received:" + key, new PaymentNoticeDelivery.Notice(
                format(settings.getString(RedPacketSettings.KEY_NOTIFY_TITLE, "自动抢红包"),
                        safeAmount, talker, nativeUrl, ""),
                format(nonEmpty(rule.getNotifyText(), "抢到红包 {amount} 元"),
                        safeAmount, talker, nativeUrl, ""),
                format(nonEmpty(rule.getNotifyToastText(), "抢到红包 {amount} 元"),
                        safeAmount, talker, nativeUrl, ""),
                talker,
                nativeUrl,
                0,
                system,
                toast,
                sound,
                vibrate,
                soundUri));
    }

    public void notifyFailed(String talker, String nativeUrl, String reason) {
        notifyFailed(talker, nativeUrl, reason, null);
    }

    public void notifyFailed(String talker, String nativeUrl, String reason, RedPacketEffectiveRule rule) {
        final String resolvedTalker = resolveTalker(talker, nativeUrl);
        final RedPacketEffectiveRule resolvedRule = resolveRule(nativeUrl, rule);
        // Admit notification data before the worker/persistent lookup can be rejected.
        if (resolvedRule.getNotifyFailedSystemEnabled() || resolvedRule.getNotifyFailedToastEnabled()) {
            notifyFailedAfterLookup(resolvedTalker, nativeUrl, reason, resolvedRule);
            return;
        }
        // The statistics owner admits before scheduling its persistent success lookup.
        String key = TextUtils.isEmpty(nativeUrl) ? ("f_" + resolvedTalker + "_" + reason) : nativeUrl;
        stats.incrementFailure(nativeUrl, key);
    }
    private void notifyFailedAfterLookup(String talker, String nativeUrl, String reason, RedPacketEffectiveRule rule) {
        String key = TextUtils.isEmpty(nativeUrl) ? ("f_" + talker + "_" + reason) : nativeUrl;
        boolean system = rule.getNotifyFailedSystemEnabled();
        boolean toast = rule.getNotifyFailedToastEnabled();
        if (!system && !toast) return;
        boolean sound = rule.getNotifySoundEnabled();
        boolean vibrate = rule.getNotifyVibrateEnabled();
        String soundUri = resolveSoundUri(rule);
        offer("failed:" + key, new PaymentNoticeDelivery.Notice(
                settings.getString(RedPacketSettings.KEY_NOTIFY_FAILED_TITLE, "未抢到红包"),
                nonEmpty(rule.getNotifyFailedText(), "未抢到红包"),
                nonEmpty(rule.getNotifyFailedToastText(), "未抢到红包"),
                talker,
                nativeUrl,
                100000,
                system,
                toast,
                sound,
                vibrate,
                soundUri, key));
    }

    private void deliver(PaymentNoticeDelivery.Notice notice, boolean system, boolean toast,
                         PaymentNoticeDelivery.Completion completion) {
        Runnable send = () -> notifier.deliverNotice(notice.title, notice.text, notice.toastText,
                notice.talker, notice.nativeUrl, notice.salt, system, toast, notice.sound,
                notice.vibrate, notice.soundUri, completion);
        if (notice.salt != 100000) { send.run(); return; }
        try {
            settings.getFeatureContext().submit(() -> {
                try {
                    if (!completion.isActive() || stats.hasSuccessRecorded(notice.nativeUrl)) {
                        if (system) completion.complete(true, true);
                        if (toast) completion.complete(false, true);
                        return;
                    }
                    String key = notice.failureKey;
                    stats.incrementFailure(notice.nativeUrl, key);
                    notifier.deliverNotice(format(notice.title, "", notice.talker, notice.nativeUrl, ""),
                            format(notice.text, "", notice.talker, notice.nativeUrl, ""),
                            format(notice.toastText, "", notice.talker, notice.nativeUrl, ""),
                            notice.talker, notice.nativeUrl, notice.salt, system, toast,
                            notice.sound, notice.vibrate, notice.soundUri, completion);
                } catch (RuntimeException failure) {
                    if (system) completion.complete(true, false);
                    if (toast) completion.complete(false, false);
                    settings.getFeatureContext().report(new IllegalStateException("Payment notification lookup failed"));
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            if (system) completion.complete(true, false);
            if (toast) completion.complete(false, false);
            settings.getFeatureContext().report(rejected);
        }
    }
    private void offer(String key, PaymentNoticeDelivery.Notice notice) {
        if (!delivery.offer(key, notice)) settings.getFeatureContext().report(
                new java.util.concurrent.RejectedExecutionException("Payment notification outbox capacity"));
    }
    private String format(String template, String amount,
                          String talker, String nativeUrl, String reason) {
        return formatter.format(template, amount, talker, nativeUrl, reason);
    }

    private String resolveTalker(String talker, String nativeUrl) {
        if (!TextUtils.isEmpty(talker)) return talker;
        return !TextUtils.isEmpty(nativeUrl) ? state.talkerMap.get(nativeUrl) : talker;
    }

    private RedPacketEffectiveRule resolveRule(String nativeUrl, RedPacketEffectiveRule rule) {
        if (rule != null) return rule;
        if (!TextUtils.isEmpty(nativeUrl)) {
            RedPacketEffectiveRule cached = state.ruleMap.get(nativeUrl);
            if (cached != null) return cached;
        }
        return RedPacketRuleResolver.legacyRule(settings);
    }

    private String resolveSoundUri(RedPacketEffectiveRule rule) {
        return rule != null ? rule.getNotifySoundUri() : "";
    }

    private String nonEmpty(String value, String fallback) {
        return TextUtils.isEmpty(value) ? fallback : value;
    }
}
