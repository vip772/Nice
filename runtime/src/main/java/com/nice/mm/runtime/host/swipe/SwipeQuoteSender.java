package com.nice.mm.runtime.host.swipe;

import android.text.TextUtils;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.payment.PaymentXmlSender;

/** Original quote XML assembly and fallback precedence from pl/dev. */
final class SwipeQuoteSender {
    private final SwipeHost host;
    private final HostDirectory directory;
    private final PaymentXmlSender sender;
    SwipeQuoteSender(SwipeHost host, HostDirectory directory) throws Exception {
        this.host = host;
        this.directory = directory;
        sender = new PaymentXmlSender(host.getContext(), host.getContext().requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS).versionCode(), host.getLoader());
    }
    boolean send(String talker, long id, String title) throws Exception {
        if (!host.sameAccount()) return false;
        WeChatMessage source = host.messageById(id, talker);
        if (source == null) return false;
        String xml = buildQuoteXml(talker, source, title);
        return host.sameAccount() && sender.sendXml(talker, xml);
    }
    private String memberName(String group, String member) {
        try { return directory.memberDisplayName(group, member); }
        catch (Exception failure) { host.getContext().report(failure); return ""; }
    }
    private String displayName(String id) {
        try { return directory.displayName(id); }
        catch (Exception failure) { host.getContext().report(failure); return ""; }
    }
    private String buildQuoteXml(String talker, WeChatMessage source, String titleContent) {
        String title = safeTitle(titleContent, source);
        String quoteTalker = safeQuoteTalker(talker, source);
        String quoteSender = safeQuoteSender(source);
        String currentSender = safeCurrentSender(talker);
        String quoteDisplayName = safeQuoteDisplayName(source);
        String quoteMsgSource = safeQuoteMsgSource(source);
        String quoteContent = safeQuoteContent(source);
        long quoteSvrId = safeQuoteSvrId(source);
        long createTimeSeconds = safeQuoteCreateTimeSeconds(source);
        int quoteType = safeQuoteType(source);
        String escapedMsgSource = escapeXml(quoteMsgSource);
        String escapedQuoteContent = escapeXml(quoteContent);
        return "<?xml version=\"1.0\"?>"
                + "<msg>"
                + "<appmsg appid=\"\" sdkver=\"0\">"
                + "<title>" + escapeXml(title) + "</title>"
                + "<type>57</type>"
                + "<appattach><cdnthumbaeskey /><aeskey /></appattach>"
                + "<refermsg>"
                + "<type>" + quoteType + "</type>"
                + "<svrid>" + quoteSvrId + "</svrid>"
                + "<fromusr>" + escapeXml(quoteTalker) + "</fromusr>"
                + "<chatusr>" + escapeXml(quoteSender) + "</chatusr>"
                + "<displayname>" + escapeXml(quoteDisplayName) + "</displayname>"
                + "<msgsource>" + escapedMsgSource + "</msgsource>"
                + "<content>" + escapedQuoteContent + "</content>"
                + "<createtime>" + createTimeSeconds + "</createtime>"
                + "</refermsg>"
                + "</appmsg>"
                + "<fromusername>" + escapeXml(currentSender) + "</fromusername>"
                + "<scene>0</scene>"
                + "<appinfo><version>1</version><appname></appname></appinfo>"
                + "<commenturl></commenturl>"
                + "</msg>";
    }

    private String safeTitle(String titleContent, WeChatMessage source) {
        if (!TextUtils.isEmpty(titleContent)) {
            return titleContent;
        }
        if (source == null) return "";
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && !TextUtils.isEmpty(quote.getTitle())) {
                return quote.getTitle();
            }
        }
        return source.bodyContent();
    }

    private String safeQuoteTalker(String talker, WeChatMessage source) {
        if (source != null && !TextUtils.isEmpty(source.getTalker())) {
            return source.getTalker();
        }
        return talker != null ? talker : "";
    }

    private String safeQuoteSender(WeChatMessage source) {
        if (source == null) return "";
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && !TextUtils.isEmpty(quote.getSendTalker())) {
                return quote.getSendTalker();
            }
        }
        return source.getSendTalker();
    }

    private String safeCurrentSender(String talker) {
        try { String account = directory.account(); if (account != null && !account.isEmpty()) return account; }
        catch (Exception failure) { host.getContext().report(failure); }
        return talker != null && talker.endsWith("@chatroom") ? "" : talker != null ? talker : "";
    }
    private String safeQuoteDisplayName(WeChatMessage source) {
        if (source == null) return "";
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && !TextUtils.isEmpty(quote.getDisplayName())) {
                return quote.getDisplayName();
            }
        }
        String sender = source.getSendTalker();
        if (TextUtils.isEmpty(sender)) return "";
        {
            String value = source.isGroupChat()
                    ? memberName(source.getTalker(), sender)
                    : displayName(sender);
            if (!TextUtils.isEmpty(value)) return value;
        }
        return sender;
    }

    private String safeQuoteMsgSource(WeChatMessage source) {
        if (source == null) return "";
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && !TextUtils.isEmpty(quote.getMsgSource())) {
                return quote.getMsgSource();
            }
        }
        return source.getMsgSource();
    }

    private String safeQuoteContent(WeChatMessage source) {
        if (source == null) return "";
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && !TextUtils.isEmpty(quote.getContent())) {
                return quote.getContent();
            }
        }
        return source.bodyContent();
    }

    private long safeQuoteSvrId(WeChatMessage source) {
        if (source == null) return 0L;
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && quote.getSvrId() > 0L) {
                return quote.getSvrId();
            }
        }
        return source.msgSvrId;
    }

    private long safeQuoteCreateTimeSeconds(WeChatMessage source) {
        if (source == null) return 0L;
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && quote.getCreateTime() > 0L) {
                return quote.getCreateTime();
            }
        }
        long value = source.getCreateTime();
        return value > 1000000000000L ? (value / 1000L) : value;
    }

    private int safeQuoteType(WeChatMessage source) {
        if (source == null) return 0;
        if (source.isQuote()) {
            WeChatQuoteMsg quote = source.getQuoteMsg();
            if (quote != null && quote.getType() > 0) {
                return quote.getType();
            }
        }
        return source.getType();
    }

    private String escapeXml(String value) {
        if (value == null) return "";
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

}
