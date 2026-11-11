package com.nice.mm.runtime.features.redpacket.reply;

import android.text.TextUtils;

import com.nice.mm.runtime.host.payment.PaymentSceneTypes;
import com.nice.mm.runtime.host.payment.PaymentNetwork;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.host.payment.RedPacketReflector;
import com.nice.mm.runtime.host.payment.PaymentReflection;

/**
 * 抢到红包后的祝福语网络请求。
 */
public final class RedPacketWishSender {
    public interface Logger {
        void log(String message);
    }

    private final com.nice.mm.core.feature.FeatureContext featureContext;
    private final PaymentSceneTypes scenes;
    private final RedPacketSettings settings;
    private final PaymentNetwork networkDispatcher;

    public RedPacketWishSender(PaymentSceneTypes scenes,
                               RedPacketSettings settings,
                               PaymentNetwork networkDispatcher,
                               Logger logger) {
        this.featureContext = settings.getFeatureContext();
        this.scenes = scenes;
        this.settings = settings;
        this.networkDispatcher = networkDispatcher;
    }

    public void sendFromOpenResult(String fallbackSendId, Object jsonObj) {
        if (!featureContext.isActive()) return;
        String sendId = readJson(jsonObj, "sendId");
        if (TextUtils.isEmpty(sendId)) sendId = readJson(jsonObj, "sendid");
        if (TextUtils.isEmpty(sendId)) sendId = fallbackSendId;

        String receiveId = readJson(jsonObj, "receiveId");
        if (TextUtils.isEmpty(receiveId)) receiveId = readJson(jsonObj, "receiveid");
        if (TextUtils.isEmpty(receiveId)) receiveId = readJson(jsonObj, "receive_id");

        String ver = readJson(jsonObj, "ver");
        if (TextUtils.isEmpty(ver)) ver = readJson(jsonObj, "hbVer");
        send(sendId, receiveId, ver);
    }

    private void send(String sendId, String receiveId, String ver) {
        if (!featureContext.isActive() || !settings.getBoolean(RedPacketSettings.KEY_WISH_ENABLE, false)) return;
        if (TextUtils.isEmpty(sendId)) return;

        String wishText = chooseWishText();
        if (TextUtils.isEmpty(wishText)) return;

        // Capture immutable strings only; JSONObject and host request stay on the callback/worker respectively.
        try {
            featureContext.submit(() -> {
                if (!featureContext.isActive()) return;
                try {
                    Object request = PaymentReflection.newInstance(scenes.wish().constructor(),
                            sendId, wishText, TextUtils.isEmpty(receiveId) ? "" : receiveId,
                            TextUtils.isEmpty(ver) ? "v1.0" : ver);
                    if (featureContext.isActive() && !networkDispatcher.send(request)) reportStage();
                } catch (Throwable failure) { reportStage(); }
            });
        } catch (java.util.concurrent.RejectedExecutionException rejected) { reportStage(); }
    }
    private void reportStage() {
        featureContext.report(new IllegalStateException("Payment wish operation failed"));
    }
    private String chooseWishText() {
        String wishText = settings.getString(RedPacketSettings.KEY_WISH_TEXT, "谢谢老板");
        if (!settings.getBoolean(RedPacketSettings.KEY_WISH_RANDOM, false)) return wishText;
        String templates = settings.getString(RedPacketSettings.KEY_WISH_TEMPLATES, "");
        if (TextUtils.isEmpty(templates)) return wishText;
        String[] parts = templates.split("\\|");
        if (parts.length == 0) return wishText;
        String picked = parts[(int) (Math.random() * parts.length)].trim();
        return TextUtils.isEmpty(picked) ? wishText : picked;
    }

    private String readJson(Object jsonObj, String key) {
        return jsonObj != null ? RedPacketReflector.readJsonString(jsonObj, key) : null;
    }

}
