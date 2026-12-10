package t.mma.hooks.items.script

import me.hd.wauxv.data.bean.MsgInfoBean
import t.mma.hooks.api.model.WeChatMessage
import t.mma.hooks.api.model.WeChatMessageTypes
import t.mma.hooks.api.model.WeChatQuoteMsg

/** Stored-message branch of PL's callback ABI. The caller supplies any resolved quote as a value. */
class ScriptMessageBean internal constructor(
    private val stored: WeChatMessage,
    private val quote: ScriptQuoteMsgBean?
) : MsgInfoBean() {
    init {
        xml = getXml()
        sender = getSender()
        senderId = getSenderId()
        sendTalker = getSendTalker()
        talker = getTalker()
        talkerId = getTalkerId()
        content = getContent()
        text = getText()
        msgId = getMsgId()
        msgType = getMsgType()
        type = getType()
        createTime = getCreateTime()
        msgSvrId = getMsgSvrId()
        msgSource = getMsgSource()
        selfWxId = getSelfWxId()
        source = getSource()
        kind = getKind()
        nativeUrl = getNativeUrl()
    }

    fun getXml(): String = stored.xml()
    fun getSender(): String = if (stored.isOutgoing() && stored.selfWxId.isNotBlank()) stored.selfWxId else stored.sendTalker()
    fun getTalker(): String = stored.talker
    fun getTalkerId(): String = getTalker()
    fun getContent(): String = stored.bodyContent()
    fun getText(): String = getContent()
    fun getMsgId(): Long = stored.msgId
    fun getMsgType(): String = stored.type.takeIf { it > 0 }?.toString().orEmpty()
    fun getType(): String = getMsgType()
    fun getSendTalker(): String = getSender()
    fun getSenderId(): String = getSendTalker()
    fun getCreateTime(): Long = stored.createTime.takeIf { it > 0L } ?: 0L
    fun getCreateTimeSeconds(): Long = getCreateTime().let { if (it > 100000000000L) it / 1000L else it }
    fun getMsgSvrId(): Long = stored.msgSvrId
    fun getMsgSource(): String = stored.getMsgSource()
    fun getAtUserList(): List<String> = stored.getAtUserList()
    fun getSelfWxId(): String = stored.selfWxId
    fun getSource(): String = "message_db"
    fun getKind(): String = when {
        stored.isRedPacket() -> "red_packet"
        stored.isTransfer() -> "transfer"
        stored.isQuote() -> "quote"
        stored.isFile() -> "file"
        stored.isPat() -> "pat"
        stored.isLink() -> "link"
        stored.isMusic() -> "music"
        stored.isNote() -> "note"
        stored.isVideoNumberVideo() -> "video_number_video"
        else -> WeChatMessageTypes.nameOf(stored.type)
    }
    fun getNativeUrl(): String = stored.nativeUrl()
    fun getMessage(): Any = stored
    fun getStoredMessage(): Any = stored
    fun getImageMsg(): Any? = stored.getImageMsg()?.let { image ->
        ImageMsg(image.md5, image.bigImgUrl, image.midImgUrl, image.thumbUrl, image.key,
            image.bigLength, image.midLength, image.thumbLength)
    }
    fun getVideoMsg(): Any? = stored.getVideoMsg()
    fun getQuoteMsg(): Any? = quote
    fun getFileMsg(): Any? = stored.getFileMsg()
    fun getTransferMsg(): Any? = stored.getTransferMsg()
    fun getPatMsg(): Any? = stored.getPatMsg()
    fun isSend(): Boolean = stored.isSend()
    fun isSelf(): Boolean = isSend()
    fun isGroupChat(): Boolean = stored.isGroupChat()
    fun isChatroom(): Boolean = stored.isChatroom()
    fun isImChatroom(): Boolean = stored.isImChatroom()
    fun isPrivateChat(): Boolean = stored.isPrivateChat()
    fun isOpenIM(): Boolean = stored.isOpenIM()
    fun isOfficialAccount(): Boolean = stored.isOfficialAccount()
    fun isText(): Boolean = stored.isText()
    fun isImage(): Boolean = stored.isImage()
    fun isVoice(): Boolean = stored.isVoice()
    fun isVideo(): Boolean = stored.isVideo() || stored.type == 62
    fun isAppMsg(): Boolean = stored.isApp()
    fun isApp(): Boolean = isAppMsg()
    fun isEmoji(): Boolean = stored.isEmoji()
    fun isLocation(): Boolean = stored.isLocation()
    fun isSystem(): Boolean = stored.isSystem()
    fun isRedPacket(): Boolean = stored.isRedPacket()
    fun isRedBag(): Boolean = isRedPacket()
    fun isTransfer(): Boolean = stored.isTransfer()
    fun isQuote(): Boolean = stored.isQuote()
    fun isFile(): Boolean = stored.isFile()
    fun isLink(): Boolean = stored.isLink()
    fun isMusic(): Boolean = stored.isMusic()
    fun isNote(): Boolean = stored.isNote()
    fun isShareCard(): Boolean = stored.isShareCard()
    fun isVoip(): Boolean = stored.isVoip()
    fun isVoipVoice(): Boolean = stored.isVoipVoice()
    fun isVoipVideo(): Boolean = stored.isVoipVideo()
    fun isVideoNumberVideo(): Boolean = stored.isVideoNumberVideo()
    fun isPat(): Boolean = stored.isPat()
    fun isRecalled(): Boolean = stored.isRecalled()
    fun isAnnounceAll(): Boolean = stored.isAnnounceAll()
    fun isNotifyAll(): Boolean = stored.isNotifyAll()
    fun isAtMe(): Boolean = stored.isAtMe()

    // Do not include account or selected message text if a diagnostic formats this value.
    override fun toString(): String = "ScriptMessageBean(type=${getMsgType()}, send=${isSend()})"
}

class ScriptQuoteMsgBean private constructor(
    private val title: String,
    private val msgSource: String,
    private val sendTalker: String,
    private val displayName: String,
    private val talker: String,
    private val type: Int,
    private val content: String,
    private val svrId: Long,
    private val strId: String,
    private val createTime: Long
) {
    fun getTitle(): String = title
    fun getMsgSource(): String = msgSource
    fun getSendTalker(): String = sendTalker
    fun getSenderId(): String = sendTalker
    fun getDisplayName(): String = displayName
    fun getTalker(): String = talker
    fun getTalkerId(): String = talker
    fun getType(): Int = type
    fun getContent(): String = content
    fun getSvrId(): Long = svrId
    fun getStrId(): String = strId
    fun getCreateTime(): Long = createTime

    companion object {
        fun from(value: WeChatQuoteMsg, resolvedSendTalker: String = value.sendTalker): ScriptQuoteMsgBean {
            return ScriptQuoteMsgBean(
                value.title,
                value.msgSource,
                resolvedSendTalker,
                value.displayName,
                value.talker,
                value.type,
                value.content,
                value.svrId,
                value.strId,
                value.createTime
            )
        }
    }
}
