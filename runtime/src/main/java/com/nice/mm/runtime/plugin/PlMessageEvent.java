package com.nice.mm.runtime.plugin;

import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;

/** Read-only projection of the same bounded values already dispatched to Nice scripts. */
public class PlMessageEvent extends AbstractMap<String, String> {
    public final String talker, talkerId, sender, content, text;
    public final long createTime;
    private final Map<String, String> values;

    PlMessageEvent(String talker, String sender, String content, String time, long createTime) {
        this.talker = this.talkerId = talker;
        this.sender = sender;
        this.content = this.text = content;
        this.createTime = createTime;
        values = Map.of("talker", talker, "sender", sender, "content", content, "createTime", time);
    }

    static PlMessageEvent from(Map<String, String> snapshot) {
        String talker = snapshot.get("talker"), sender = snapshot.get("sender");
        String content = snapshot.get("content"), time = snapshot.get("createTime");
        if (talker == null || sender == null || content == null || time == null
                || talker.length() > 512 || sender.length() > 512 || content.length() > 16384 || time.length() > 19)
            return null;
        try { return new PlMessageEvent(talker, sender, content, time, Long.parseLong(time)); }
        catch (NumberFormatException malformed) { return null; }
    }

    public String getTalker() { return talker; }
    public String getTalkerId() { return talkerId; }
    public String getSender() { return sender; }
    public String getContent() { return content; }
    public String getText() { return text; }
    public long getCreateTime() { return createTime; }
    public long getCreateTimeSeconds() { return createTime > 100000000000L ? createTime / 1000L : createTime; }
    @Override public String get(Object key) { return values.get(key); }
    @Override public Set<Entry<String, String>> entrySet() { return values.entrySet(); }
}
