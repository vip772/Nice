package com.nice.mm.runtime.plugin;

/** Immutable persisted-row projection; no media objects or native database handles are exposed. */
public final class PlStoredMessageEvent extends PlMessageEvent {
    private final long msgId, msgSvrId;
    private final int type;
    private final boolean sent;
    private final String self;

    private PlStoredMessageEvent(long msgId, long msgSvrId, String talker, String sender, String self,
                                 String content, long createTime, int type, boolean sent) {
        super(talker, sender, content, Long.toString(createTime), createTime);
        this.msgId = msgId;
        this.msgSvrId = msgSvrId;
        this.self = self;
        this.type = type;
        this.sent = sent;
    }

    static PlStoredMessageEvent fromRow(long id, long serverId, String talker, String self,
                                        String raw, long created, int type, boolean sent) {
        int prefix = groupTalker(talker) ? raw.indexOf(":\n") : -1;
        if (!sent && prefix > 512) return null;
        String sender = sent ? self : prefix > 0 ? username(raw.substring(0, prefix)) : talker;
        String body = prefix > 0 ? raw.substring(prefix + 2) : raw;
        return new PlStoredMessageEvent(id, serverId, talker, sender, self, body, created, type, sent);
    }

    private static boolean groupTalker(String talker) {
        return talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom") || talker.endsWith("@openim");
    }

    private static String username(String raw) {
        String value = PlScriptCompatibility.trimSpaces(raw);
        while (!value.isEmpty() && "]),;".indexOf(value.charAt(value.length() - 1)) >= 0)
            value = PlScriptCompatibility.trimSpaces(value.substring(0, value.length() - 1));
        int newline = value.indexOf('\n');
        return newline > 0 ? PlScriptCompatibility.trimSpaces(value.substring(0, newline)) : value;
    }

    public long getMsgId() { return msgId; }
    public long getMsgSvrId() { return msgSvrId; }
    public String getMsgType() { return Integer.toString(type); }
    public String getType() { return getMsgType(); }
    public String getSelfWxId() { return self; }
    public String getSource() { return "message_db"; }
    public String getSendTalker() { return sender; }
    public String getSenderId() { return sender; }
    public boolean isSend() { return sent; }
    public boolean isSelf() { return sent; }
    public boolean isGroupChat() { return groupTalker(talker); }
    public boolean isChatroom() { return talker.endsWith("@chatroom"); }
    public boolean isImChatroom() { return talker.endsWith("@im.chatroom"); }
    public boolean isText() { return type > 0 && (type & 0xFFFF) == 1; }
    public boolean isOpenIM() { return talker.endsWith("@openim"); }
    public boolean isOfficialAccount() {
        return talker.endsWith("@app") || talker.startsWith("gh_") || talker.equals("newsapp");
    }
    public boolean isPrivateChat() {
        return !PlScriptSettings.isBlank(talker) && !isGroupChat() && !isOfficialAccount();
    }
}
