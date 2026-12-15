"""Synthetic rows and event counters. No device, server, or user records."""


def local_sources(f, modern):
    model = 'com/tencent/mm/plugin/sns/model/'
    store = 'com/tencent/mm/plugin/sns/storage/'
    proto = 'com/tencent/mm/protocal/protobuf/'
    owner = 'cl4' if modern else 'jk4'
    base = 'lm' if modern else 'im'
    listener = 'zk4' if modern else 'gk4'
    node = 'gd5.mg6' if modern else 'pc5.uf6'
    action = 'ek4' if modern else 'lj4'
    bus = 'cq0' if modern else 'jp0'
    events = 'jg5' if modern else 'tf5'
    live = 'el4' if modern else 'lk4'
    database = 'gg5' if modern else 'qf5'
    db = 'r2' if modern else 'p2'
    refresh = 'yt3.q1' if modern else 'zs3.r1'
    f.pop(('im' if modern else 'lm') + '/t6.java')
    f[base + '/t6.java'] = f'''package {base};public class t6 {{
        public long id;public long {'x0' if modern else 's0'}(){{return id;}}
        public byte[] p0(){{return new byte[]{{8,1}};}}}}'''
    f[owner + '/p.java'] = f[owner + '/p.java'].replace('class p {', f'class p extends {base}.t6 {{')
    f[listener + '/a0.java'] = f'''package {listener};public class a0 {{
        public {owner}.p a=new {owner}.p();public void a(boolean result,String data){{}}}}'''
    f['com/tencent/mm/plugin/sns/ui/listener/w.java'] = '''package com.tencent.mm.plugin.sns.ui.listener;
        public class w {public android.view.View a;public void a(boolean result,String data){}}'''
    if modern:
        f['w41/z1.java'] = f['b41/y1.java'].replace('package b41;', 'package w41;').replace('class y1', 'class z1')
    f[node.replace('.', '/') + '.java'] = f'''package {node.split('.')[0]};public class {node.split('.')[1]} {{
        public byte[] wire;public byte[] toByteArray(){{return wire;}}}}'''
    f[action + '/a.java'] = f'package {action};public class a {{}}'
    f[model + 'h6.java'] = f'''package com.tencent.mm.plugin.sns.model;
        import com.tencent.mm.plugin.sns.storage.SnsInfo;
        public class h6 {{
        public static {node} {'o' if modern else 'm'}(SnsInfo p,int t,String a,long id,String s,boolean b,int k){{return null;}}
        public static {node} {'n' if modern else 'o'}(SnsInfo p,int t,{action}.a a,{node} n,boolean b,int i,int j){{return n;}}
        public static {node} r(SnsInfo p,int t,{action}.a a,{node} n,boolean b,int i,int j){{return n;}}}}'''
    f['android/content/ContentValues.java'] = f['android/content/ContentValues.java'].replace(
        'public boolean containsKey', '''public ContentValues(){}public ContentValues(ContentValues other){super(other);}
        public void put(String key,byte[] b){super.put(key,b);}public void remove(String key){super.remove(key);}
        public boolean containsKey''')
    f['android/content/ContentResolver.java'] = f['android/content/ContentResolver.java'].replace(
        'if(method.equals("transfer-record"))', '''if(method.equals("sns-fake-update")){
            return com.nice.mm.runtime.SnsLocalChecks.persist(data);
        }else if(method.equals("transfer-record"))''')
    f[model + 'p4.java'] = f[model + 'p4.java'].replace('class p4 {',
        'class p4 {public static com.tencent.mm.plugin.sns.storage.f2 store=new com.tencent.mm.plugin.sns.storage.f2();').replace(
        'return new com.tencent.mm.plugin.sns.storage.f2();', 'return store;')
    f[store + 'f2.java'] = f'''package com.tencent.mm.plugin.sns.storage;
        import com.nice.mm.runtime.SnsLocalChecks;
        public class f2 {{
        public final {db} d=new {db}(); public int notifications; public void doNotify(){{notifications++;}}
        public final java.util.Map<Long,SnsInfo> rows=new java.util.concurrent.ConcurrentHashMap<>();
        public boolean failDelete,failInsert;
        public SnsInfo {'V1' if modern else 'L1'}(long id){{return SnsLocalChecks.detached(rows.get(id));}}
        public SnsInfo {'I2' if modern else 'u2'}(String local){{throw new AssertionError("must reuse host lookup");}}
        public boolean {'l5' if modern else 'x4'}(long id,SnsInfo row){{return true;}}
        public boolean delete(long id){{return !failDelete && rows.remove(id)!=null;}}
        public int {'y5' if modern else 'M4'}(SnsInfo row){{
            if(failInsert)return -1;
            if(rows.putIfAbsent(row.field_snsId,row)!=null)throw new AssertionError("collision"); return -2;}}
        public android.database.Cursor {'n2' if modern else 'Q1'}(String who,int start,int count){{
            if(!who.isEmpty()||start!=0||count!=2000)throw new AssertionError("unbounded lookup");
            return SnsLocalChecks.boundaries();}}
        }}'''
    f[store + db + '.java'] = f'''package com.tencent.mm.plugin.sns.storage;
        public class {db} implements {database}.k0 {{public int attempts;public boolean busy;
        public synchronized int {'p' if modern else 'q'}(String table,android.content.ContentValues v,String query,String[] args){{
            attempts++;
            if(!table.equals("SnsInfo")||!query.equals("snsId=? AND hex(attrBuf)=?")||v.size()!=1||args.length!=2)
                throw new AssertionError("unexpected write");
            var row=com.tencent.mm.plugin.sns.model.p4.store.rows.get(Long.parseLong(args[0]));
            if(busy||row==null||!java.util.HexFormat.of().withUpperCase().formatHex(row.field_attrBuf).equals(args[1]))return 0;
            row.field_attrBuf=((byte[])v.get("attrBuf")).clone();return 1;}}}}'''
    f[store + 'SnsInfo.java'] = '''package com.tencent.mm.plugin.sns.storage;
        import android.content.ContentValues;
        import com.tencent.mm.protocal.protobuf.TimeLineObject;
        public class SnsInfo {
            public long field_snsId; public String field_stringSeq,user;
            public int localid,field_createTime,field_sourceType,field_type=1;
            public byte[] field_attrBuf={8,1}; public TimeLineObject timeline=new TimeLineObject();
            public void setSnsId(long id){field_snsId=id;field_stringSeq=Long.toUnsignedString(id);}
            public String getLocalid(){return "sns_table_"+localid;}
            public void convertFrom(android.database.Cursor c){}
            public ContentValues convertFrom(ContentValues cv){var r=(SnsInfo)cv.get("record");
                setSnsId(r.field_snsId);field_attrBuf=r.field_attrBuf.clone();return cv;}
            public ContentValues convertTo(){var cv=new ContentValues();cv.put("record",this);cv.put("rowid",1);return cv;}
            public void setAttrBuf(byte[] b){field_attrBuf=b;}
            public TimeLineObject getTimeLine(){return timeline;}public void setTimeLine(TimeLineObject t){timeline=t;}
            public void removeSourceFlag(int mask){field_sourceType&=~mask;}
            public void setUserName(String u){user=u;} public void setHead(int v){}
            public void setLikeFlag(int i){}public void setLocalFlag(int i){}public void setPravited(int i){}public void unLocalPrivate(){}
        }'''
    f[proto + 'TimeLineObject.java'] = f[proto + 'TimeLineObject.java'].replace('class TimeLineObject {', '''class TimeLineObject {
        public int CreateTime;public String UserName;public byte[] toByteArray(){return new byte[]{8,1};}
        public TimeLineObject parseFrom(byte[] b){return this;}''')
    f[proto + 'SnsObject.java'] = '''package com.tencent.mm.protocal.protobuf;
        import java.util.LinkedList;
        public class SnsObject {
            public long Id;public String Username,Nickname;
            public int CreateTime,LikeFlag,LikeCount,LikeUserListCount,CommentCount,CommentUserListCount,
                    WithUserCount,WithUserListCount,GroupCount,BlackListCount,GroupUserCount,DeleteFlag;
            public LinkedList<Object> LikeUserList,CommentUserList,WithUserList,GroupList,BlackList,GroupUser;
            public SnsObject parseFrom(byte[] b){LikeCount=CommentCount=1;return this;}
            public byte[] toByteArray(){if(LikeCount!=0||CommentCount!=0||!"fixture-account".equals(Username)||Id==0)
                throw new AssertionError("wrong local object");return new byte[]{8,1};}
        }'''
    f[database + '/k0.java'] = f'package {database}; public interface k0 {{}}'
    f['androidx/lifecycle/c1.java'] = 'package androidx.lifecycle; public class c1 {}'
    f['com/tencent/mm/sdk/storage/mvvm/MvvmStorage.java'] = 'package com.tencent.mm.sdk.storage.mvvm;public class MvvmStorage {}'
    f[bus + '/k.java'] = f'''package {bus};public class k extends androidx.lifecycle.c1 {{
        public static final i h=new i(); public {database}.k0 {'N5' if modern else 'z5'}(){{return com.tencent.mm.plugin.sns.model.p4.store.d;}}
        public com.tencent.mm.sdk.storage.mvvm.MvvmStorage {'K7' if modern else 'G7'}(Class<?> c){{return new {live}.g();}}}}'''
    f[bus + '/i.java'] = f'package {bus};public class i {{public androidx.lifecycle.c1 a(Class<?> c){{return new {live}.h();}}}}'
    f[live + '/h.java'] = f'package {live};public class h extends {bus}.k {{}}'
    f[events + '/b.java'] = f'package {events};public class b {{ public static b d=new b();}}'
    f[live + '/g.java'] = f'''package {live};public class g extends com.tencent.mm.sdk.storage.mvvm.MvvmStorage {{
        public boolean {'d8' if modern else 'Z7'}(long id,{events}.b b){{
          if(id==0||b!={events}.b.d)throw new AssertionError("update identity");
          com.nice.mm.runtime.SnsLocalChecks.updates.incrementAndGet();return true;}}}}'''
    f[refresh.replace('.', '/') + '.java'] = f'package {refresh.split(".")[0]};public class {refresh.split(".")[1]} {{}}'
    f['com/tencent/mm/plugin/mvvmlist/MvvmList.java'] = f'''package com.tencent.mm.plugin.mvvmlist;
        public class MvvmList {{public static void w(MvvmList m,{refresh} c,int flags,Object marker){{}}}}'''
    f['com/tencent/mm/ui/component/UIComponentActivity.java'] = '''package com.tencent.mm.ui.component;
        public class UIComponentActivity extends android.app.Activity {public java.util.HashSet<Object> getUiComponents(){return new java.util.HashSet<>();}}'''
    f['com/tencent/mm/plugin/sns/ui/improve/component/data/ImproveDataUIC.java'] = f'''package com.tencent.mm.plugin.sns.ui.improve.component.data;
        public class ImproveDataUIC {{public com.tencent.mm.plugin.mvvmlist.MvvmList {'N7' if modern else 'J7'}(){{return null;}}}}'''
    return f
