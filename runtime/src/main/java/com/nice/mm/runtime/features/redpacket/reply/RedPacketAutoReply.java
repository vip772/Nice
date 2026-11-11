package com.nice.mm.runtime.features.redpacket.reply;

import android.text.TextUtils;



import com.nice.mm.runtime.host.payment.PaymentTextSender;
import com.nice.mm.runtime.host.payment.PaymentXmlSender;
import com.nice.mm.runtime.features.redpacket.core.RedPacketEffectiveRule;
import com.nice.mm.runtime.features.redpacket.core.RedPacketReplyStep;
import com.nice.mm.runtime.features.redpacket.core.RedPacketRuleConfig;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.features.redpacket.core.RedPacketState;
import com.nice.mm.runtime.features.redpacket.notify.RedPacketTemplateFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 抢到红包后的自动回复。
 */
public final class RedPacketAutoReply {
    private final com.nice.mm.runtime.host.payment.PaymentResources resources;
    private final com.nice.mm.core.feature.FeatureContext featureContext;
    private final com.nice.mm.core.lifecycle.BoundedStateMap<String, Boolean> replies =
            new com.nice.mm.core.lifecycle.BoundedStateMap<>(512,
                    new com.nice.mm.core.lifecycle.StateCapacity(1024L*1024), (key,value)->96L+key.length()*2L);
    private final java.util.Set<ReplyChain> chains = new java.util.HashSet<>();
    private void closeChains() {
        ReplyChain[] copy;
        synchronized(chains){copy=chains.toArray(new ReplyChain[0]);}
        for(ReplyChain chain:copy)chain.close();
    }
    public void destroy() { resources.close(); closeChains(); replies.close(); }
    public interface Logger {
        void log(String message);
    }

    public interface LoginProvider {
        String getLoginWxid();
    }

    private final com.nice.mm.runtime.host.payment.PaymentVideoSender videoSender;
    private final com.nice.mm.runtime.host.payment.PaymentVoiceSender voiceSender;
    private final PaymentTextSender textSender;
    private final PaymentXmlSender xmlSender;
    private final com.nice.mm.runtime.host.payment.PaymentEmojiSender emojiSender;
    private final com.nice.mm.runtime.host.payment.PaymentFavoriteSender favoriteSender;
    private final com.nice.mm.runtime.host.payment.PaymentFileSender fileSender;
    private final com.nice.mm.runtime.host.payment.PaymentImageSender imageSender;
    private com.nice.mm.runtime.host.payment.PaymentMediaFiles mediaFiles;
    public void mediaFiles(com.nice.mm.runtime.host.payment.PaymentMediaFiles files) { this.mediaFiles = java.util.Objects.requireNonNull(files); }
    private final RedPacketSettings settings;
    private final RedPacketState state;
    private final LoginProvider loginProvider;
    private final Logger logger;
    private final RedPacketTemplateFormatter formatter;
    private final Random random = new Random();
    private static final String AT_SENDER_TOKEN = "{@发红包的人}";
    private static final String[] AT_SENDER_TOKENS = new String[] {
            AT_SENDER_TOKEN,
            "{@sender}",
            "{@成员}"
    };

    public RedPacketAutoReply(com.nice.mm.core.feature.FeatureContext featureContext, RedPacketSettings settings,
                              RedPacketState state,
                              LoginProvider loginProvider,
                              Logger logger, RedPacketTemplateFormatter formatter,
                              PaymentTextSender textSender, PaymentXmlSender xmlSender,
                              com.nice.mm.runtime.host.payment.PaymentImageSender imageSender,
                              com.nice.mm.runtime.host.payment.PaymentFileSender fileSender,
                              com.nice.mm.runtime.host.payment.PaymentFavoriteSender favoriteSender,
                              com.nice.mm.runtime.host.payment.PaymentEmojiSender emojiSender,
                              com.nice.mm.runtime.host.payment.PaymentVideoSender videoSender,
                              com.nice.mm.runtime.host.payment.PaymentVoiceSender voiceSender) throws Exception {
        this.voiceSender = java.util.Objects.requireNonNull(voiceSender);
        this.videoSender = java.util.Objects.requireNonNull(videoSender);
        this.emojiSender = java.util.Objects.requireNonNull(emojiSender);
        this.favoriteSender = java.util.Objects.requireNonNull(favoriteSender);
        this.fileSender = java.util.Objects.requireNonNull(fileSender);
        this.imageSender = java.util.Objects.requireNonNull(imageSender);
        this.textSender = java.util.Objects.requireNonNull(textSender);
        this.xmlSender = java.util.Objects.requireNonNull(xmlSender);
        this.featureContext = featureContext;
        this.resources = new com.nice.mm.runtime.host.payment.PaymentResources(featureContext, settings.getPaymentHooks());
        resources.register(replies::close);
        resources.register(this::closeChains);
        this.settings = settings;
        this.state = state;
        this.loginProvider = loginProvider;
        this.logger = logger;
        this.formatter = java.util.Objects.requireNonNull(formatter);
    }

    public void replyAfterGrabbed(String nativeUrl, String fallbackTalker,
                                  String amount, boolean selfSent) {
        try {
            if (!isReplyEnabled()) return;
            RedPacketEffectiveRule rule = !TextUtils.isEmpty(nativeUrl) ? state.ruleMap.get(nativeUrl) : null;
            if (rule != null && !rule.getEnabled()) return;
            if (selfSent || isSelfSender(nativeUrl)) {
                return;
            }

            String talker = !TextUtils.isEmpty(nativeUrl) ? state.talkerMap.get(nativeUrl) : null;
            if (TextUtils.isEmpty(talker)) talker = fallbackTalker;
            if (TextUtils.isEmpty(talker)) return;

            List<ReplyPlan> plans = buildReplyPlans(
                    replySteps(rule, isGroupTalker(talker)), amount, talker, nativeUrl);
            if (plans.isEmpty()) return;

            final String finalTalker = talker;
            final String sender = formatter.resolveSenderId(nativeUrl);
            final String replyKey = "redpacket_reply:"
                    + (!TextUtils.isEmpty(nativeUrl) ? nativeUrl : finalTalker + ":" + amount);
            if(replyKey.length()>8192 || finalTalker.length()>8192 || (sender!=null&&sender.length()>8192))
                throw new java.util.concurrent.RejectedExecutionException("Reply identity capacity");
            long bytes=512L+(replyKey.length()+finalTalker.length()+(sender==null?0:sender.length()))*2L;
            for(ReplyPlan plan:plans)bytes+=96L+plan.content.length()*2L;
            ReplyChain chain=new ReplyChain(replyKey,finalTalker,sender,plans,
                    com.nice.mm.core.feature.PaymentReplyCapacity.reserve(bytes));
            boolean admitted=false;
            try {
                synchronized(chains){
                    if(!resources.isClosed() && replies.putIfAbsent(replyKey,Boolean.TRUE)==null){chains.add(chain);admitted=true;}
                }
            } finally { if(!admitted)chain.close(); }
            if(admitted)chain.schedule(0);
        } catch (Throwable e) { resources.reportStage(); }
    }

    private final class ReplyChain implements AutoCloseable {
        final String key,talker,sender;
        List<ReplyPlan> plans;
        final AutoCloseable lease;
        boolean closed,running,released;
        ReplyChain(String key,String talker,String sender,List<ReplyPlan> plans,AutoCloseable lease){
            this.key=key;this.talker=talker;this.sender=sender;this.plans=plans;this.lease=lease;
        }
        void schedule(int index){
            ReplyPlan plan;
            synchronized(this){if(closed)return;plan=index<plans.size()?plans.get(index):null;}
            if(plan==null){close();return;}
            try {if(!resources.post(key,plan.delayMs,()->dispatch(index)))close();}
            catch(RuntimeException failure){close();resources.reportStage();}
        }
        void dispatch(int index){
            synchronized(this){if(closed)return;}
            try { featureContext.submit(()->run(index)); }
            catch(RuntimeException failure){close();resources.reportStage();}
        }
        void run(int index){
            ReplyPlan plan;
            synchronized(this){if(closed)return;running=true;plan=plans.get(index);}
            try { if(isReplyEnabled())sendReply(talker,plan.content,sender,plan.atSender,plan.replyMode,plan.delayMs); }
            finally {
                boolean ended;
                synchronized(this){running=false;ended=closed;if(ended)release();}
                if(!ended){if(isReplyEnabled())schedule(index+1);else close();}
            }
        }
        private void release(){
            if(released)return;released=true;plans=java.util.List.of();
            try{lease.close();}catch(Exception failure){resources.reportStage();}
        }
        @Override public void close(){
            synchronized(this){closed=true;if(!running)release();}
            synchronized(chains){chains.remove(this);}
        }
    }
    private void sendReply(String talker, String content, String sender,
                           boolean atSender, int replyMode, long delay) {
        try {
            if (!isReplyEnabled()) {
                return;
            }
            formatter.verifyAccount();
            if (!isReplyEnabled()) return;
            if(!sendByMode(talker, content, sender, atSender, replyMode)) resources.reportStage();
        } catch (Throwable e) { resources.reportStage(); }
    }

    private boolean isReplyEnabled() {
        return !resources.isClosed() && settings.isEnabled() && settings.getBoolean(RedPacketSettings.KEY_REPLY_ENABLE, false);
    }

    private boolean sendByMode(String talker, String content, String sender,
                               boolean atSender, int replyMode) throws Exception {

        if (replyMode >= RedPacketRuleConfig.REPLY_IMAGE && replyMode <= RedPacketRuleConfig.REPLY_FILE
                && content.startsWith(com.nice.mm.runtime.config.PaymentMediaStore.PREFIX)) {
            if (mediaFiles == null) return false;
            content = mediaFiles.resolve(content);
        }
        switch (replyMode) {
            case RedPacketRuleConfig.REPLY_TEXT:
                if (atSender && !TextUtils.isEmpty(sender)) {
                    List<String> atList = new ArrayList<>();
                    atList.add(sender);
                    return textSender.sendTextWithAtList(talker, content, atList);
                }
                return textSender.sendText(talker, content);
            case RedPacketRuleConfig.REPLY_IMAGE:
                return imageSender.send(talker, content);
            case RedPacketRuleConfig.REPLY_VOICE:
                return voiceSender.send(talker, content);
            case RedPacketRuleConfig.REPLY_VIDEO:
                return videoSender.send(talker, content);
            case RedPacketRuleConfig.REPLY_EMOJI:
                return emojiSender.send(talker, content);
            case RedPacketRuleConfig.REPLY_FILE:
                return fileSender.send(talker, content);
            case RedPacketRuleConfig.REPLY_XML:
                return xmlSender.sendXml(talker, content);
            case RedPacketRuleConfig.REPLY_FAVORITE:
                return favoriteSender.send(talker, content);
            default:
                return false;
        }
    }

    private List<RedPacketReplyStep> replySteps(RedPacketEffectiveRule rule, boolean group) {
        if (rule != null) {
            List<RedPacketReplyStep> steps = group
                    ? rule.getGroupReplySteps()
                    : rule.getReplySteps();
            return steps != null ? steps : new ArrayList<>();
        }
        if (!settings.getBoolean(RedPacketSettings.KEY_REPLY_ENABLE, false)) return new ArrayList<>();
        if (group && settings.contains(RedPacketSettings.KEY_REPLY_GROUP_ITEMS)) {
            return RedPacketRuleConfig.parseReplySteps(
                    settings.getString(RedPacketSettings.KEY_REPLY_GROUP_ITEMS, ""));
        }
        String stored = settings.getString(RedPacketSettings.KEY_REPLY_ITEMS, "");
        if (!TextUtils.isEmpty(stored)) return RedPacketRuleConfig.parseReplySteps(stored);
        int replyMode = settings.getInt(RedPacketSettings.KEY_REPLY_TYPE, RedPacketRuleConfig.REPLY_TEXT);
        String content = isMediaReply(replyMode)
                ? settings.getString(RedPacketSettings.KEY_REPLY_MEDIA_PATHS, "")
                : settings.getString(
                        RedPacketSettings.KEY_REPLY_TEMPLATES,
                        settings.getString(RedPacketSettings.KEY_REPLY_TEXT, "谢谢老板"));
        return RedPacketRuleConfig.legacyReplySteps(
                replyMode,
                content,
                getReplyDelayMillis(),
                settings.getBoolean(RedPacketSettings.KEY_REPLY_RANDOM, false));
    }

    private boolean isGroupTalker(String talker) {
        return !TextUtils.isEmpty(talker)
                && (talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom"));
    }

    private List<ReplyPlan> buildReplyPlans(List<RedPacketReplyStep> steps, String amount,
                                            String talker, String nativeUrl) {
        List<ReplyPlan> plans = new ArrayList<>();
        if (steps == null || steps.isEmpty()) return plans;
        if(steps.size()>64)throw new java.util.concurrent.RejectedExecutionException("Reply step capacity");
        long characters=0;
        for (RedPacketReplyStep step : steps) {
            if(step.getContent().length()>32768)throw new java.util.concurrent.RejectedExecutionException("Reply template capacity");
            ReplyPayload payload = buildReplyPayload(step.getContent(), amount, talker, nativeUrl, step.getMode());
            if (payload == null || TextUtils.isEmpty(payload.content)) continue;
            characters+=payload.content.length();
            if(payload.content.length()>32768 || characters>262144)throw new java.util.concurrent.RejectedExecutionException("Reply plan capacity");
            plans.add(new ReplyPlan(
                    normalizeReplyMode(step.getMode()),
                    payload.content,
                    payload.atSender,
                    step.nextDelayMillis()));
        }
        return plans;
    }

    private ReplyPayload buildReplyPayload(String templates, String amount,
                                           String talker, String nativeUrl,
                                           int replyMode) {
        String chosen = chooseReplyValue(templates);
        if (TextUtils.isEmpty(chosen)) return null;
        boolean legacyAtMode = replyMode == RedPacketRuleConfig.REPLY_AT_SENDER;
        if (legacyAtMode && !containsAtSenderVariable(chosen)) {
            chosen = AT_SENDER_TOKEN + chosen;
        }
        boolean atSender = (replyMode == RedPacketRuleConfig.REPLY_TEXT || legacyAtMode)
                && containsAtSenderVariable(chosen);
        String content = shouldFormatReply(replyMode)
                ? formatter.format(chosen, amount, talker, nativeUrl, "")
                : chosen;
        return new ReplyPayload(content, atSender);
    }

    private String chooseReplyValue(String text) {
        if (TextUtils.isEmpty(text)) return "";
        try {
            String[] parts = text.split("\\|");
            List<String> valid = new ArrayList<>();
            for (String part : parts) {
                if (!TextUtils.isEmpty(part) && !TextUtils.isEmpty(part.trim())) {
                    valid.add(part.trim());
                }
            }
            if (valid.isEmpty()) return text.trim();
            return valid.get(random.nextInt(valid.size()));
        } catch (Throwable ignored) {
            return text;
        }
    }

    private boolean shouldFormatReply(int replyMode) {
        return replyMode == RedPacketRuleConfig.REPLY_TEXT
                || replyMode == RedPacketRuleConfig.REPLY_AT_SENDER
                || replyMode == RedPacketRuleConfig.REPLY_XML;
    }

    private int normalizeReplyMode(int replyMode) {
        return replyMode == RedPacketRuleConfig.REPLY_AT_SENDER
                ? RedPacketRuleConfig.REPLY_TEXT
                : replyMode;
    }

    private boolean containsAtSenderVariable(String value) {
        if (TextUtils.isEmpty(value)) return false;
        for (String token : AT_SENDER_TOKENS) {
            if (value.contains(token)) return true;
        }
        return false;
    }

    private boolean isMediaReply(int replyMode) {
        return replyMode == RedPacketRuleConfig.REPLY_IMAGE
                || replyMode == RedPacketRuleConfig.REPLY_VOICE
                || replyMode == RedPacketRuleConfig.REPLY_VIDEO
                || replyMode == RedPacketRuleConfig.REPLY_EMOJI
                || replyMode == RedPacketRuleConfig.REPLY_FILE
                || replyMode == RedPacketRuleConfig.REPLY_XML
                || replyMode == RedPacketRuleConfig.REPLY_FAVORITE;
    }

    private String replyModeName(int replyMode) {
        switch (replyMode) {
            case RedPacketRuleConfig.REPLY_IMAGE:
                return "图片";
            case RedPacketRuleConfig.REPLY_VOICE:
                return "语音";
            case RedPacketRuleConfig.REPLY_VIDEO:
                return "视频";
            case RedPacketRuleConfig.REPLY_EMOJI:
                return "表情";
            case RedPacketRuleConfig.REPLY_FILE:
                return "文件";
            case RedPacketRuleConfig.REPLY_XML:
                return "XML";
            case RedPacketRuleConfig.REPLY_FAVORITE:
                return "收藏";
            default:
                return "文本";
        }
    }

    private static final class ReplyPayload {
        final String content;
        final boolean atSender;

        ReplyPayload(String content, boolean atSender) {
            this.content = content;
            this.atSender = atSender;
        }
    }

    private static final class ReplyPlan {
        final int replyMode;
        final String content;
        final boolean atSender;
        final long delayMs;

        ReplyPlan(int replyMode, String content, boolean atSender, long delayMs) {
            this.replyMode = replyMode;
            this.content = content;
            this.atSender = atSender;
            this.delayMs = delayMs;
        }
    }

    private long getReplyDelayMillis() {
        long delay = 0L;
        if (settings.getBoolean(RedPacketSettings.KEY_REPLY_CUSTOM_ENABLE, false)) {
            int value = Math.max(0, settings.getInt(RedPacketSettings.KEY_REPLY_DELAY_VALUE, 1));
            int unit = settings.getInt(RedPacketSettings.KEY_REPLY_DELAY_UNIT, 1);
            delay += unit == 1 ? value * 1000L : value;
        }
        if (settings.getBoolean(RedPacketSettings.KEY_REPLY_RANDOM, false)) {
            delay += random.nextInt(2000);
        }
        return delay;
    }

    private boolean isSelfSender(String nativeUrl) {
        if (TextUtils.isEmpty(nativeUrl)) return false;
        String sender = state.senderMap.get(nativeUrl);
        String my = loginProvider != null ? loginProvider.getLoginWxid() : "";
        return !TextUtils.isEmpty(sender) && !TextUtils.isEmpty(my) && sender.equals(my);
    }

    private void log(String message) { /* Legacy formatter diagnostics are deliberately not forwarded. */ }
}
