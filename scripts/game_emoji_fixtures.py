"""Exact 3180 declarations; host sending and Android/Binder bodies are explicit JVM doubles."""

def extend(fixtures):
    result = dict(fixtures)
    key = 'com/tencent/mm/storage/emotion/EmojiInfo.java'
    result[key] = result[key].replace('public String field_md5,',
        'public String field_svrid,field_designerID,field_thumbUrl;public int field_reserved3,field_source;public String field_md5,')
    result[key] = result[key].replace('throw new AssertionError();', '')
    result['com/tencent/mm/feature/emoji/b0.java'] = '''package com.tencent.mm.feature.emoji;
public class b0 {
 public static int sends;public static boolean failing;public static com.tencent.mm.storage.emotion.EmojiInfo last;
 public static java.util.function.BiConsumer<Object,Object[]> entry;
 public void sj(String talker,com.tencent.mm.storage.emotion.EmojiInfo emoji,com.tencent.mm.storage.e9 message,
    com.tencent.mm.plugin.msg.MsgIdTalker identity,p95.d callback,int flags) {
   Object[] args={talker,emoji,message,identity,callback,flags};
   if(entry!=null)entry.accept(this,args);else original(args);
 }
 public static void original(Object[] args){sends++;last=(com.tencent.mm.storage.emotion.EmojiInfo)args[1];
   if(failing)throw new IllegalStateException("host fixture");}
 public b72.h fj(){return new b72.h();}
}'''
    key = 'android/app/Activity.java'
    result[key] = result[key].replace('private CharSequence title=',
        'public Application application;public Application getApplication(){return application;}private CharSequence title=')
    result[key] = result[key].replace('public boolean isFinishing(){return false;}',
        'public boolean finishing,destroyed;public boolean isFinishing(){return finishing;}')
    result[key] = result[key].replace('public boolean isDestroyed(){return false;}',
        'public boolean isDestroyed(){return destroyed;}')
    key = 'android/content/Context.java'
    result[key] = result[key].replace('public void startActivity(android.content.Intent value){launched=value;}',
        'public static int launches;public static boolean failLaunch;public void startActivity(android.content.Intent value){if(failLaunch)throw new IllegalStateException("launch fixture");launches++;launched=value;}')
    return result
