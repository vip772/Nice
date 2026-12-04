package com.nice.mm.runtime.features.redpacket.detect;
import com.nice.mm.runtime.host.payment.RedPacketParser;

import android.text.TextUtils;

import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
import com.nice.mm.runtime.host.payment.PaymentResources;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;

import java.lang.reflect.Method;


/**
 * AddMsg 消息预监听。
 * 负责从微信 AddMsg 对象中识别红包消息，并把识别结果回调给业务层。
 */
public class RedPacketMessageHook {
    private final PaymentResources resources;
    public void destroy() { resources.close(); }
    public interface Logger {
        void log(String message);
    }

    public interface LoginProvider {
        String getLoginWxid();
    }

    public interface RedPacketDetectedCallback {
        void onDetected(String source, String xml, String sender, String talker,
                        String nativeUrl, String exclusiveRecvUser);
    }

    private final PaymentMessagePayload payloads;
    private final RedPacketSettings settings;
    private final LoginProvider loginProvider;
    private final RedPacketDetectedCallback callback;
    private final Logger logger;
    private boolean hooked = false;

    public RedPacketMessageHook(
            FeatureContext featureContext,
            PaymentMessagePayload payloads,
            RedPacketSettings settings,
            LoginProvider loginProvider,
            RedPacketDetectedCallback callback,
            Logger logger
    ) throws Exception {
        this.resources = new PaymentResources(featureContext, settings.getPaymentHooks());
        this.payloads = java.util.Objects.requireNonNull(payloads);
        this.settings = settings;
        this.loginProvider = loginProvider;
        this.callback = callback;
        this.logger = logger;
    }

    public void install() throws Exception {
        if (hooked) return;
        int count = 0;
        for (Method method : payloads.entryPoints()) {
            resources.before(method, call -> {
                if (resources.isClosed() || !settings.isEnabled() || call.argumentCount() == 0) return;
                handleAddMsgBeforeDb(call.argument(0));
            });
            count++;
        }
        hooked = count > 0;
        log("AddMsg Hook: " + count);
    }

    private void handleAddMsgBeforeDb(Object addMsg) {
        if (!settings.getBoolean(RedPacketSettings.KEY_ENABLE, false)) return;
        if (addMsg == null) return;

        try {
            addMsg = payloads.unwrap(addMsg);
            if (addMsg == null) return;
            String content = payloads.content(addMsg);
            if (TextUtils.isEmpty(content)) return;
            if (content.length() > 262144) {
                settings.getPaymentHooks().invalidateInstallation();
                resources.reportStage(new java.util.concurrent.RejectedExecutionException("Payment payload capacity"));
                return;
            }

            if (!content.contains("<wcpayinfo>")) return;

            String xml = content;
            int index = content.indexOf(":\n");
            if (index > 0 && content.indexOf("<") > index) {
                xml = content.substring(index + 2);
            }

            String nativeUrl = RedPacketParser.getXmlParamByTag(xml, "nativeurl");
            if (TextUtils.isEmpty(nativeUrl)) {
                String altNativeUrl = RedPacketParser.getXmlParamByTag(content, "nativeurl");
                if (!TextUtils.isEmpty(altNativeUrl)) {
                    nativeUrl = altNativeUrl;
                    xml = content;
                }
            }

            if (TextUtils.isEmpty(nativeUrl)) {
                log("  放弃: 无法提取nativeurl");
                return;
            }

            String from = payloads.from(addMsg);
            String to = payloads.to(addMsg);
            String my = loginProvider != null ? loginProvider.getLoginWxid() : "";

            String talker = from;
            if (RedPacketParser.isGroupTalker(to)) {
                talker = to;
            } else if (RedPacketParser.isGroupTalker(from)) {
                talker = from;
            } else if (!TextUtils.isEmpty(my) && my.equals(from) && !TextUtils.isEmpty(to)) {
                talker = to;
            }
            if (TextUtils.isEmpty(talker)) talker = to;

            String sender = RedPacketParser.getXmlParamByTag(xml, "fromusername");
            if (TextUtils.isEmpty(sender) && !TextUtils.isEmpty(content)) {
                int prefixEnd = content.indexOf(":\n");
                if (prefixEnd > 0) sender = content.substring(0, prefixEnd);
            }
            if (TextUtils.isEmpty(sender)) sender = from;
            sender = RedPacketParser.normalizeUsername(sender);
            talker = RedPacketParser.normalizeUsername(talker);
            String exclusiveRecvUser = RedPacketParser.getXmlParamByTag(xml, "exclusive_recv_username");

            if (callback != null) {
                callback.onDetected("AddMsg", xml, sender, talker, nativeUrl, exclusiveRecvUser);
            }
        } catch (Throwable e) {
            resources.reportStage(e);
        }
    }

    private void log(String message) {
        if (logger != null) logger.log(message);
    }
}
