"""The exact 3220 source/descriptor contracts, with native storage and decode bodies replaced."""
from quote_xiaowei_runtime_fixtures import fixtures


def source_fixtures():
    values = fixtures()
    values.pop('com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java')
    values.pop('com/nice/mm/runtime/host/quotexiaowei/QuoteImageSender.java')
    values.pop('com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiBridge.java')
    values['com/nice/mm/core/feature/FeatureContext.java'] = values[
        'com/nice/mm/core/feature/FeatureContext.java'].replace('public boolean isActive()', '''
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return cache(null);}
public <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
com.nice.mm.core.host.CapabilityKey<T> key,com.nice.mm.core.lifecycle.DeferredCleanup owner){
return new com.nice.mm.core.host.CapabilityLease<T>() {
@SuppressWarnings("unchecked") public T get(){return (T)new com.nice.mm.runtime.host.HostDirectory();}public void close(){}};}
public boolean isActive()''')
    values.update({
        'android/view/View.java': '''package android.view;public class View {
public Object tag;public boolean shown=true;public Object getTag(){return tag;}public boolean isShown(){return shown;}}''',
        'android/graphics/BitmapFactory.java': '''package android.graphics;public class BitmapFactory {
public static int width=100,height=50;public static class Options {public boolean inJustDecodeBounds;public int outWidth,outHeight;}
public static Object decodeFile(String p,Options o){if(!o.inJustDecodeBounds)throw new AssertionError("full decode");o.outWidth=width;o.outHeight=height;return null;}}''',
        'com/nice/mm/runtime/host/HostDirectory.java': '''package com.nice.mm.runtime.host;public class HostDirectory implements AutoCloseable {
public static Object DB=new Object();public static String account="account-a";
public String account(){return account;}public Object databaseIdentity(){return DB;}public void close(){}}''',
        'com/nice/mm/runtime/host/HostDomains.java': '''package com.nice.mm.runtime.host;public final class HostDomains {
public static final com.nice.mm.core.host.CapabilityKey<HostDirectory> DIRECTORY=new com.nice.mm.core.host.CapabilityKey<>("host.directory",HostDirectory.class);}''',
        'com/nice/mm/runtime/platform/MessageStorage.java': '''package com.nice.mm.runtime.platform;public class MessageStorage {
public MessageStorage(ClassLoader l,com.nice.mm.core.host.HostProfile p){}public Object get(){return new com.tencent.mm.storage.g9();}}''',
        'zp0/j1.java': '''package zp0;public class j1 {public static boolean mediaReady=true;
public static class Storage {public Object f=com.nice.mm.runtime.host.HostDirectory.DB;public boolean m(){return mediaReady;}}
public static Storage x(){return new Storage();}public static boolean a(){return true;}}''',
        'w41/z1.java': '''package w41;public class z1 {public static String u(){return com.nice.mm.runtime.host.HostDirectory.account;}}''',
        'com/tencent/mm/storage/f9.java': '''package com.tencent.mm.storage;public class f9 {
public long field_msgId=10,field_msgSvrId=20;public int field_type=3,field_isSend=0,F;
public String field_talker="fixed@chatroom",field_content="sender:\\n<msg><img /></msg>";}''',
        'com/tencent/mm/storage/g9.java': '''package com.tencent.mm.storage;public class g9 {
public static f9 row;public f9 U3(String talker,long server){return row;}
public f9 O3(String talker,long sequence){throw new AssertionError("8080 O3 is sequence, not server-ID");}}''',
        'com/tencent/mm/storage/ca.java': '''package com.tencent.mm.storage;public class ca {public f9 a;}''',
        'com/tencent/mm/pluginsdk/ui/chat/f5.java': '''package com.tencent.mm.pluginsdk.ui.chat;public interface f5 {String c();}''',
        'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java': '''package com.tencent.mm.pluginsdk.ui.chat;public class ChatFooter {
public android.view.View N=new android.view.View();public f5 A3=()->"fixed@chatroom";
public boolean Q0(String text,Integer flags,java.util.HashMap<?,?> source){return true;}}''',
        'g61/a1.java': '''package g61;public class a1 {public static boolean available=true;public static k0 Hj(){return available?new k0():null;}}''',
        'g61/k0.java': '''package g61;public class k0 {public static String path;public static Runnable read=()->{};
public String M2(com.tencent.mm.storage.f9 row){read.run();return path;}}''',
        'com/tencent/mm/vfs/z6.java': '''package com.tencent.mm.vfs;public class z6 {
public static java.io.InputStream E(String path)throws Exception {return new java.io.FileInputStream(path);}}''',
        'y95/a.java': '''package y95;public class a {
public static String big="big-file",mid="mid-file",key="aes-key",md5="0123456789abcdef0123456789abcdef";
public static String seen;public a(){}public a fromXml(String raw){seen=raw;return this;}
public String j(){return big;}public String k(){return mid;}public String getAeskey(){return key;}public String getMd5(){return md5;}}''',
    })
    return values
