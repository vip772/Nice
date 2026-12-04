package com.nice.mm.runtime.features.redpacket.grab;

import android.text.TextUtils;

import com.nice.mm.runtime.host.payment.PaymentSceneTypes;
import com.nice.mm.runtime.host.payment.PaymentNetwork;
import com.nice.mm.runtime.host.payment.PaymentResources;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.features.redpacket.core.RedPacketEffectiveRule;
import com.nice.mm.runtime.features.redpacket.core.RedPacketState;
import com.nice.mm.runtime.host.payment.RedPacketParser;
import com.nice.mm.runtime.host.payment.RedPacketReflector;
import com.nice.mm.runtime.host.payment.PaymentReflection;

import com.nice.mm.core.feature.PaymentRequestInfo;
import java.util.Map;


/**
 * 静默抢红包链路。
 * 负责构造收红包请求、监听收包回调、构造拆包请求、监听拆包回调。
 */
public class RedPacketSilentHandler {
    private final PaymentResources resources;
    private final FeatureContext featureContext;
    public void destroy() {
        resources.close();
        state.clearSilentRequests();
    }
    private static final long RECEIVE_TIMEOUT_MS = 4500L;
    private static final long OPEN_TIMEOUT_MS = 4500L;


    public interface StatsCallback {
        void incrementStats(String nativeUrl);
    }

    public interface NotifyCallback {
        void onReceived(String amount, String talker, String nativeUrl);
    }

    public interface FailureCallback {
        void onFailed(String talker, String nativeUrl, String sendId, String reason);
    }

    private final PaymentSceneTypes scenes;
    private final RedPacketSettings settings;
    private final RedPacketState state;
    private final PaymentNetwork networkDispatcher;
    private final StatsCallback statsCallback;
    private final NotifyCallback notifyCallback;
    private final FailureCallback failureCallback;

    private boolean receiveHooked = false;
    private boolean openHooked = false;

    public RedPacketSilentHandler(
            FeatureContext featureContext,
            PaymentSceneTypes scenes,
            RedPacketSettings settings,
            RedPacketState state,
            PaymentNetwork networkDispatcher,
            StatsCallback statsCallback,
            NotifyCallback notifyCallback,
            FailureCallback failureCallback
    ) throws Exception {
        this.featureContext = featureContext;
        this.resources = new PaymentResources(featureContext, settings.getPaymentHooks());
        this.scenes = scenes;
        this.settings = settings;
        this.state = state;
        this.networkDispatcher = networkDispatcher;
        this.statsCallback = statsCallback;
        this.notifyCallback = notifyCallback;
        this.failureCallback = failureCallback;
    }

    /** Keep the resolved per-packet mode through receive, retry and open callbacks. */
    private boolean usesSilentMode(String nativeUrl) {
        if (!settings.isEnabled()) return false;
        RedPacketEffectiveRule rule = state.ruleMap.get(nativeUrl);
        return rule == null ? settings.isSilentGrabEnabled() : rule.getEnabled() && rule.getGrabMode() == 1;
    }

    public void tryReceive(String content, String talker, String nativeUrl) {
        // Admission has not happened yet. A rejected duplicate must not clear an existing request.
        submitWork(RedPacketParser.getNativeUrlParam(nativeUrl, "sendid"),
                () -> tryReceiveInternal(content, talker, nativeUrl, 0), false);
    }

    private void tryReceiveInternal(String content, String talker, String nativeUrl, int attempt) {
        if (settings.shouldSkipPrivateChat(talker)) {
            return;
        }


        if (resources.isClosed() || !usesSilentMode(nativeUrl)) {

            return;
        }
        if (scenes.receive().type() == null && scenes.unionReceive().type() == null) {

            return;
        }
        if (TextUtils.isEmpty(nativeUrl)) {

            return;
        }

        boolean admitted = false;
        try {
            String sendId = RedPacketParser.getNativeUrlParam(nativeUrl, "sendid");

            if (TextUtils.isEmpty(sendId)) return;

            if (state.silentFinishedSet.contains(sendId)
                    || (attempt == 0 && state.silentReceivingSet.contains(sendId))
                    || state.silentOpeningSet.contains(sendId)) {

                return;
            }
            // State admission occurs after the complete request information has been prepared.

            int msgType = RedPacketParser.safeParseInt(RedPacketParser.getNativeUrlParam(nativeUrl, "msgtype"), 1);
            int channelId = RedPacketParser.safeParseInt(RedPacketParser.getNativeUrlParam(nativeUrl, "channelid"), 1);
            String headImg = RedPacketParser.getXmlParamByTag(content, "headimgurl");
            String nickName = RedPacketParser.getXmlParamByTag(content, "sendertitle");
            String requestNativeUrl = nativeUrl;
            boolean useUnion = RedPacketParser.getLuckyMoneySceneId(content, talker, nativeUrl) == 1005
                    && scenes.unionReceive().type() != null;

            PaymentRequestInfo info = new PaymentRequestInfo(sendId, content, nativeUrl,
                    requestNativeUrl, talker, msgType, channelId, headImg, nickName, useUnion);
            if (!state.beginSilentReceive(sendId, info, attempt)) return;
            admitted = true;
            if (resources.isClosed() || !usesSilentMode(nativeUrl)) {
                cleanup(sendId);
                return;
            }



            int sentCount = 0;
            if (useUnion) {
                Object[] args = {msgType, channelId, sendId, requestNativeUrl, 1, "v1.0"};
                Object request = newReceiveRequest(scenes.unionReceive().type(),
                        scenes.unionReceive().constructor(), args);
                if (request != null && sendReceiveRequest(request, info, talker)) sentCount++;
            } else {
                Object[] args = {msgType, channelId, sendId, requestNativeUrl, 1, "v1.0", talker};
                Object request = newReceiveRequest(scenes.receive().type(),
                        scenes.receive().constructor(), args);
                if (request != null && sendReceiveRequest(request, info, talker)) sentCount++;
            }
            if (sentCount <= 0) {
                if (!retryReceiveLater(sendId, "无法创建或发送请求对象")) {
                    notifyFailure(info, sendId, "无法创建或发送请求对象");
                    cleanup(sendId);

                }
                return;
            }


            if (state.silentReceivingSet.contains(sendId)) scheduleReceiveTimeout(sendId);
        } catch (Throwable e) {
            String sendId = RedPacketParser.getNativeUrlParam(nativeUrl, "sendid");
            if (admitted && !retryReceiveLater(sendId, "收红包请求失败")) {
                notifyFailure(state.silentRedPacketMap.get(sendId), sendId, "收红包请求失败");
                cleanup(sendId);
            }
            resources.reportStage(e);
        }
    }

    private Object newReceiveRequest(Class<?> clazz, java.lang.reflect.Constructor<?> ctor, Object[] args) throws Exception {
        return PaymentReflection.newInstance(ctor, args);
    }
    private boolean sendReceiveRequest(Object request, PaymentRequestInfo info, String requestTalker) throws Exception {
        PaymentRequestInfo requestInfo = info.forTalker(requestTalker);
        if (!state.attachReceiveRequest(request, requestInfo)) return false;
        boolean sent = false;
        try {
            sent = sendRetry(request);
            return sent;
        } finally {
            if (!sent) state.detachReceiveRequest(request);
        }
    }

    public void hookReceiveCallback() {
        if (receiveHooked) return;
        boolean hooked = false;
        hooked = hookOneReceiveCallback(scenes.receive(), "normal") || hooked;
        hooked = hookOneReceiveCallback(scenes.unionReceive(), "union") || hooked;
        receiveHooked = hooked;
    }

    private boolean hookOneReceiveCallback(PaymentSceneTypes.Scene scene, String label) {
        try {
            java.lang.reflect.Method onGYNetEnd = scene.completion();
            resources.before(onGYNetEnd, param -> {
                        if (resources.isClosed()) return;
                    if (resources.isClosed() || !settings.isEnabled()) return;
                    String activeSendId = null;
                    try {
                        Object jsonObj = param.argument(2);
                        if (jsonObj == null) return;

                        String sendId = RedPacketReflector.readJsonString(jsonObj, "sendId");
                        String timingIdentifier = RedPacketReflector.readJsonString(jsonObj, "timingIdentifier");

                        if (TextUtils.isEmpty(sendId) || TextUtils.isEmpty(timingIdentifier)) return;

                        Map<String, Object> info = state.beginSilentOpen(param.receiver(), sendId);
                        if (info == null) return;
                        activeSendId = sendId;
                        if (settings.shouldSkipPrivateChat((String) info.get("talker"))) {
                            cleanup(sendId);
                            return;
                        }
                        cancelTask(receiveTimeoutKey(sendId));

                        submitWork(sendId, () -> openReceived(info, sendId, timingIdentifier));
                    } catch (Throwable e) {
                        if (activeSendId != null) cleanup(activeSendId);
                        resources.reportStage(e);
                    }
                });

            return true;
        } catch (Throwable e) {
            resources.reportStage(e);
        }
        return false;
    }

    private void openReceived(Map<String, Object> info, String sendId, String timingIdentifier) throws Exception {
        if (resources.isClosed() || !usesSilentMode((String) info.get("nativeurl")) || !state.silentOpeningSet.contains(sendId)) {
            cleanup(sendId);
            return;
        }
        String requestNativeUrl = (String) info.get("requestNativeUrl");
        if (TextUtils.isEmpty(requestNativeUrl)) requestNativeUrl = (String) info.get("nativeurl");
        String requestTalker = (String) info.get("requestTalker");
        if (TextUtils.isEmpty(requestTalker)) requestTalker = (String) info.get("talker");
        boolean useUnionOpen = Boolean.TRUE.equals(info.get("isUnion"))
                && scenes.unionOpen().type() != null;

        int msgType = info.get("msgtype") instanceof Integer ? (int) info.get("msgtype") : 1;
        int channelId = info.get("channelid") instanceof Integer ? (int) info.get("channelid") : 1;
        String headImg = info.get("headimg") != null ? String.valueOf(info.get("headimg")) : "";
        String nickName = info.get("nickname") != null ? String.valueOf(info.get("nickname")) : "";

        Object openRequest = PaymentReflection.newInstance(
                (useUnionOpen ? scenes.unionOpen() : scenes.open()).constructor(),
                msgType, channelId, sendId, requestNativeUrl,
                headImg, nickName, requestTalker, "v1.0", timingIdentifier, "");
        if (openRequest == null) {
            resources.reportStage(new IllegalStateException("Payment open request construction failed"));
            notifyFailure(info, sendId, "拆红包请求构造失败");
            cleanup(sendId);
            return;
        }

        if (!state.attachOpenRequest(sendId, openRequest)) return;
        if (sendRetry(openRequest)) {

            if (state.silentOpeningSet.contains(sendId)) scheduleOpenTimeout(sendId);
        } else {
            resources.reportStage(new IllegalStateException("Payment open request dispatch failed"));
            if (!retryOpenLater(info, sendId, "拆红包发包失败")) {
                notifyFailure(info, sendId, "拆红包发包失败");
                cleanup(sendId);
            }
        }
    }
    @FunctionalInterface private interface Work { void run() throws Exception; }
    private boolean submitWork(String sendId, Work work) {
        return submitWork(sendId, work, true);
    }
    private boolean submitWork(String sendId, Work work, boolean cleanupOnReject) {
        if (resources.isClosed()) return false;
        try {
            featureContext.submit(() -> {
                if (resources.isClosed()) return;
                try { work.run(); }
                catch (Throwable failure) {
                    if (cleanupOnReject) {
                        notifyFailure(state.silentRedPacketMap.get(sendId), sendId, "红包任务执行失败");
                        cleanup(sendId);
                    }
                    resources.reportStage(failure);
                }
            });
            return true;
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            if (cleanupOnReject) {
                notifyFailure(state.silentRedPacketMap.get(sendId), sendId, "红包任务队列拒绝");
                cleanup(sendId);
            }
            resources.reportStage(rejected);
            return false;
        }
    }
    public void hookOpenCallback() {
        if (openHooked) return;
        boolean hooked = false;
        hooked = hookOneOpenCallback(scenes.open(), "normal") || hooked;
        hooked = hookOneOpenCallback(scenes.unionOpen(), "union") || hooked;
        openHooked = hooked;
    }

    private boolean hookOneOpenCallback(PaymentSceneTypes.Scene scene, String label) {
        try {
            java.lang.reflect.Method onGYNetEnd = scene.completion();
            resources.before(onGYNetEnd, param -> {
                        if (resources.isClosed()) return;
                    if (resources.isClosed() || !settings.isEnabled()) return;
                    String activeSendId = null;
                    try {
                        Object jsonObj = (param.argumentCount() > 2) ? param.argument(2) : null;
                        String sendId = null;
                        if (jsonObj != null) {
                            sendId = RedPacketReflector.readJsonString(jsonObj, "sendId");
                            if (TextUtils.isEmpty(sendId)) {
                                sendId = RedPacketReflector.readJsonString(jsonObj, "sendid");
                            }
                        }
                        if (TextUtils.isEmpty(sendId) && state.silentOpeningSet.size() == 1) {
                            try {
                                sendId = state.silentOpeningSet.iterator().next();
                            } catch (Throwable ignored) {}
                        }
                        if (TextUtils.isEmpty(sendId) || !state.silentOpeningSet.contains(sendId)
                                || !state.matchesOpenRequest(sendId, param.receiver())) return;
                        activeSendId = sendId;
                        cancelTask(openTimeoutKey(sendId));

                        int errCode = 0;
                        try {
                            if (param.argumentCount() > 0 && param.argument(0) instanceof Number) {
                                errCode = ((Number) param.argument(0)).intValue();
                            }
                        } catch (Throwable ignored) {}

                        String amount = RedPacketReflector.extractReceivedAmount(jsonObj, errCode);
                        Map<String, Object> info = state.silentRedPacketMap.get(sendId);
                        if (!RedPacketReflector.isPositiveAmount(amount)) {

                            Map<String, Object> failed = state.failSilentOpen(sendId, param.receiver());
                            if (failed != null) {
                                cancelTask(openRetryKey(sendId));
                                notifyFailure(failed, sendId, "未抢到本人实收金额");
                            }
                            return;
                        }

                        String talker = null;
                        if (info != null) talker = (String) info.get("talker");

                        if (!state.finishSilent(sendId, param.receiver())) return;
                        cancelTask(receiveRetryKey(sendId));
                        cancelTask(openRetryKey(sendId));



                        String nativeUrl = info != null ? (String) info.get("nativeurl") : null;
                        if (!TextUtils.isEmpty(nativeUrl) && statsCallback != null) {
                            try { statsCallback.incrementStats(nativeUrl); }
                            catch (Throwable failure) { resources.reportStage(failure); }
                        }

                        if (notifyCallback != null) {
                            notifyCallback.onReceived(
                                    amount,
                                    talker != null ? talker : "",
                                    nativeUrl);
                        }
                    } catch (Throwable e) {
                        if (activeSendId != null) cleanup(activeSendId);
                        resources.reportStage(e);
                    }
                });

            return true;
        } catch (Throwable e) {
            resources.reportStage(e);
        }
        return false;
    }

    private void cleanup(String sendId) {
        cancelTask(receiveTimeoutKey(sendId));
        cancelTask(openTimeoutKey(sendId));
        cancelTask(receiveRetryKey(sendId));
        cancelTask(openRetryKey(sendId));
        state.cleanupSilentPacket(sendId);
    }

    private void notifyFailure(Map<String, Object> info, String sendId, String reason) {
        if (failureCallback == null) return;
        String talker = info != null ? (String) info.get("talker") : "";
        String nativeUrl = info != null ? (String) info.get("nativeurl") : "";
        try { failureCallback.onFailed(talker, nativeUrl, sendId, reason); }
        catch (Throwable failure) { resources.reportStage(failure); }
    }

    private void scheduleReceiveTimeout(String sendId) {
        if (!runDelayed(receiveTimeoutKey(sendId), sendId, RECEIVE_TIMEOUT_MS, () -> {
            if (TextUtils.isEmpty(sendId)
                    || state.silentFinishedSet.contains(sendId)
                    || state.silentOpeningSet.contains(sendId)
                    || !state.silentReceivingSet.contains(sendId)) {
                return;
            }
            if (!retryReceiveLater(sendId, "收红包响应超时")) {
                Map<String, Object> info = state.silentRedPacketMap.get(sendId);
                notifyFailure(info, sendId, "网络超时未收到收红包响应");
                cleanup(sendId);
            }
        })) {
            notifyFailure(state.silentRedPacketMap.get(sendId), sendId, "红包延时任务拒绝");
            cleanup(sendId);
        }
    }

    private boolean retryReceiveLater(String sendId, String reason) {
        RedPacketState.ReceiveRetry retry = state.prepareReceiveRetry(sendId);
        if (retry == null) return false;
        PaymentRequestInfo info = retry.getInfo();
        String content = (String) info.get("content");
        String talker = (String) info.get("talker");
        String nativeUrl = (String) info.get("nativeurl");
        int nextAttempt = retry.getAttempt();
        return runDelayed(receiveRetryKey(sendId), sendId, 900L * nextAttempt,
                () -> tryReceiveInternal(content, talker, nativeUrl, nextAttempt));
    }

    private void scheduleOpenTimeout(String sendId) {
        if (!runDelayed(openTimeoutKey(sendId), sendId, OPEN_TIMEOUT_MS, () -> {
            if (TextUtils.isEmpty(sendId)
                    || state.silentFinishedSet.contains(sendId)
                    || !state.silentOpeningSet.contains(sendId)) {
                return;
            }
            Map<String, Object> info = state.silentRedPacketMap.get(sendId);
            if (!retryOpenLater(info, sendId, "拆红包响应超时")) {
                notifyFailure(info, sendId, "网络超时未收到拆红包响应");
                cleanup(sendId);
            }
        })) {
            notifyFailure(state.silentRedPacketMap.get(sendId), sendId, "红包延时任务拒绝");
            cleanup(sendId);
        }
    }

    private boolean retryOpenLater(Map<String, Object> info, String sendId, String reason) {
        if (info == null || TextUtils.isEmpty(sendId)) return false;
        Object openRequest = state.openRequest(sendId);
        if (openRequest == null) return false;
        int nextAttempt = state.reserveOpenRetry(sendId, openRequest);
        if (nextAttempt == 0) return false;
        return runDelayed(openRetryKey(sendId), sendId, 1200L * nextAttempt, () -> {
            if (!state.matchesOpenRequest(sendId, openRequest) || state.silentFinishedSet.contains(sendId)) return;
            if (settings.shouldSkipPrivateChat((String) info.get("talker"))) {
                cleanup(sendId);
                return;
            }
            if (sendRetry(openRequest)) {
                if (state.matchesOpenRequest(sendId, openRequest)) scheduleOpenTimeout(sendId);
            } else if (!retryOpenLater(info, sendId, "拆红包重试发包失败")) {
                notifyFailure(info, sendId, "拆红包重试发包失败");
                cleanup(sendId);
            }
        });
    }

    private boolean sendRetry(Object request) {
        if (resources.isClosed() || !settings.isEnabled()) return false;
        try { return networkDispatcher.send(request); }
        catch (Throwable failure) { resources.reportStage(failure); return false; }
    }
    private boolean runDelayed(String key, String sendId, long delayMs, Runnable runnable) {
        if (runnable == null) return false;
        boolean accepted = resources.post(key, delayMs, () -> {
            Map<String, Object> info = state.silentRedPacketMap.get(sendId);
            if (!resources.isClosed() && info != null && usesSilentMode((String) info.get("nativeurl"))) {
                submitWork(sendId, runnable::run);
            } else cleanup(sendId);
        });
        if (!accepted) resources.reportStage(new java.util.concurrent.RejectedExecutionException("Payment delayed queue capacity"));
        return accepted;
    }
    private void cancelTask(String key) { resources.cancel(key); }
    private String receiveTimeoutKey(String sendId) {
        return "redpacket_receive_timeout:" + sendId;
    }

    private String receiveRetryKey(String sendId) {
        return "redpacket_receive_retry:" + sendId;
    }

    private String openTimeoutKey(String sendId) {
        return "redpacket_open_timeout:" + sendId;
    }

    private String openRetryKey(String sendId) {
        return "redpacket_open_retry:" + sendId;
    }

}
