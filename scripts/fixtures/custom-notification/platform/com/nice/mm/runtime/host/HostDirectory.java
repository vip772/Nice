package com.nice.mm.runtime.host;

/** Only the DB/identity boundary is doubled; notification/read/reply algorithms are real SDK classes. */
public final class HostDirectory implements AutoCloseable {
    public static volatile Db current=new Db();
    public static final java.util.Map<String,Boolean> dnd=new java.util.concurrent.ConcurrentHashMap<>();
    public static java.util.concurrent.CountDownLatch queryEntered,queryRelease;
    public static final class Db {
        public int updateWithOnConflict(String table,android.content.ContentValues values,String where,String[] args,int conflict){
            com.nice.mm.runtime.NotificationActionFixture.databaseWrites.add(table);return 1;
        }
        public android.database.Cursor B(String sql,String[] args)throws Exception {
            if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("notification DB work on UI");
            if(queryEntered!=null){var e=queryEntered;queryEntered=null;e.countDown();if(!queryRelease.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("DB fixture gate timeout");}
            java.util.List<Object[]> rows=new java.util.ArrayList<>();String id=args.length==0?"":args[0];
            if(sql.contains("userinfo"))rows.add(new Object[]{b41.y1.account});
            else if(sql.contains("lvbuff")){
                com.nice.mm.runtime.NotificationActionFixture.dndQueries.add(id);
                com.nice.mm.runtime.NotificationActionFixture.boundary("dnd-query");
                Boolean mute=dnd.get(id);
                if(mute!=null){
                    var bytes=new java.io.ByteArrayOutputStream();var b=new java.io.DataOutputStream(bytes);
                    b.writeByte(123);b.writeInt(0);b.writeInt(0);b.writeShort(0);b.writeLong(0);b.writeInt(0);
                    b.writeShort(0);b.writeShort(0);b.writeInt(0);b.writeInt(0);b.writeShort(0);b.writeShort(0);
                    b.writeInt(mute?0:1);b.writeInt(0);b.writeShort(0);b.writeShort(0);b.writeShort(0);b.writeByte(125);
                    rows.add(new Object[]{bytes.toByteArray()});
                }
            }else if(sql.contains("FROM rconversation WHERE username=?")){
                if(args.length!=1||!sql.endsWith("LIMIT 1"))throw new AssertionError("notification read must target one exact conversation");
                com.nice.mm.runtime.NotificationActionFixture.conversationQueries.add(id);
                com.nice.mm.runtime.NotificationActionFixture.boundary("read-query");
                var voice=com.nice.mm.runtime.NotificationActionFixture.voiceMessage;
                boolean same=voice!=null&&voice.field_talker.equals(id);
                rows.add(new Object[]{id,1,0,0,com.nice.mm.runtime.NotificationActionFixture.redPacketAlert?1:0,0,same?34:1,0,same?voice.field_content:null});
            }else if(sql.startsWith("SELECT msgId,msgSvrId,type,isSend,")){
                var voice=com.nice.mm.runtime.NotificationActionFixture.voiceMessage;
                if(voice!=null&&(args.length==0||voice.field_talker.equals(id)))
                    rows.add(new Object[]{voice.field_msgId,voice.field_msgSvrId,34,0,voice.field_content});
            }else if(sql.contains("msgSvrId")){
                long local=Long.parseLong(args[0]);
                for(var m:com.nice.mm.runtime.NotificationJvmBridge.messages.values())
                    if(m.field_msgId==local&&m.field_talker.equals(args[1])){rows.add(new Object[]{m.field_msgSvrId});break;}
            }else if(sql.contains("rcontact")&&!sql.contains("img_flag")){
                if(args.length==0){rows.add(new Object[]{"friend"});rows.add(new Object[]{"room@chatroom"});}
                else if(!id.equals("missing"))rows.add(new Object[]{id});
            }
            int[] pos={-1};
            return(android.database.Cursor)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{android.database.Cursor.class},(p,m,a)->switch(m.getName()){
                case "moveToFirst"->{pos[0]=0;yield !rows.isEmpty();}case "moveToNext"->++pos[0]<rows.size();
                case "getString"->{Object v=rows.get(pos[0])[(Integer)a[0]];yield v==null?null:v.toString();}
                case "getLong"->((Number)rows.get(pos[0])[(Integer)a[0]]).longValue();case "getInt"->((Number)rows.get(pos[0])[(Integer)a[0]]).intValue();
                case "getBlob"->(byte[])rows.get(pos[0])[(Integer)a[0]];case "isNull"->rows.get(pos[0])[(Integer)a[0]]==null;
                case "getCount"->rows.size();case "getColumnIndexOrThrow","getColumnIndex"->0;case "close"->null;default->throw new AssertionError(m);
            });
        }
    }
    public Object databaseIdentity(){return current;}
    public Object writeDatabaseIdentity(){com.nice.mm.runtime.NotificationActionFixture.boundary("write-identity");return current;}
    public String account(){return b41.y1.account;}public String displayName(String id){return id;}
    public String memberDisplayName(String room,String id){return id;}public String avatarUrl(String id){return "";}public void close(){}
}
