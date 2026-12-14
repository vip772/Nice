package com.nice.mm.runtime.host.customnotification;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.payment.PaymentTextSender;
import com.nice.mm.runtime.host.payment.PaymentXmlSender;
import com.nice.mm.runtime.host.swipe.WeChatMessage;

/** Source quote-first/text-fallback reply, independent of quick-read and swipe feature switches. */
final class CustomNotificationReply {
    private final CustomNotificationAccount account;
    private final CustomNotificationMessageObserver messages;
    private final PaymentTextSender text;
    private final PaymentXmlSender xml;
    CustomNotificationReply(FeatureContext feature, ClassLoader loader, CustomNotificationAccount account,
                            CustomNotificationMessageObserver messages) throws Exception {
        this.account = account; this.messages = messages;
        var profile = feature.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS);
        text = new PaymentTextSender(feature, profile.versionCode(), loader);
        xml = new PaymentXmlSender(feature, profile.versionCode(), loader);
    }
    boolean send(CustomNotificationDelivery.Action action, String reply, java.util.function.BooleanSupplier current) throws Exception {
        account.verify();
        if (!current.getAsBoolean()) return false;
        String talker = action.entry().talker;
        if (action.rule().quoteQuickReply()) {
            var snapshot = account.message(talker, action.localId(), action.serverId(), messages);
            if (snapshot != null) {
                WeChatMessage source = snapshot.model(account.account);
                String payload = quote(talker, source, reply);
                if (payload.length() <= 32768) {
                    account.verify();
                    if (!current.getAsBoolean()) return false;
                    if (xml.sendXml(talker, payload, current)) return true;
                }
            }
        }
        account.verify();
        return current.getAsBoolean() && text.sendText(talker, reply, current);
    }
    private String quote(String talker, WeChatMessage source, String title) throws Exception {
        var reference = source.isQuote() ? source.getQuoteMsg() : null;
        String sender = reference != null && !reference.sendTalker.isBlank() ? reference.sendTalker : source.getSendTalker();
        String display = reference != null && !reference.displayName.isBlank() ? reference.displayName
                : source.isGroupChat() ? account.memberName(source.talker, sender) : account.displayName(sender);
        String msgSource = reference != null && !reference.msgSource.isBlank() ? reference.msgSource : source.getMsgSource();
        String content = reference != null && !reference.content.isBlank() ? reference.content : source.bodyContent();
        long server = reference != null && reference.svrId > 0 ? reference.svrId : source.msgSvrId;
        long when = reference != null && reference.createTime > 0 ? reference.createTime : source.createTime;
        if (when > 1_000_000_000_000L) when /= 1000;
        int type = reference != null && reference.type > 0 ? reference.type : source.type;
        return "<?xml version=\"1.0\"?><msg><appmsg appid=\"\" sdkver=\"0\"><title>" + escape(title)
                + "</title><type>57</type><appattach><cdnthumbaeskey /><aeskey /></appattach><refermsg><type>" + type
                + "</type><svrid>" + server + "</svrid><fromusr>" + escape(source.talker.isBlank() ? talker : source.talker)
                + "</fromusr><chatusr>" + escape(sender) + "</chatusr><displayname>" + escape(display)
                + "</displayname><msgsource>" + escape(msgSource) + "</msgsource><content>" + escape(content)
                + "</content><createtime>" + when + "</createtime></refermsg></appmsg><fromusername>" + escape(account.account)
                + "</fromusername><scene>0</scene><appinfo><version>1</version><appname></appname></appinfo><commenturl></commenturl></msg>";
    }
    private static String escape(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
