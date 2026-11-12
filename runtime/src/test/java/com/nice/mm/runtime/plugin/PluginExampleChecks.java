package com.nice.mm.runtime.plugin;

import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Real BeanShell source execution. Recording API is explicit: no Android UI, network or send claimed. */
public final class PluginExampleChecks {
    public static final class Api {
        public final Data data=new Data();public final Ui ui=new Ui();public final Storage files=new Storage();public final Http http=new Http();public final Messages messages=new Messages();
        final ArrayDeque<Map.Entry<String,Object>> pending=new ArrayDeque<>();int hooks,unhooks,menus;
        public Data data(){return data;}public Ui ui(){return ui;}public Storage files(){return files;}public Http http(){return http;}public Messages messages(){return messages;}
        public String messageMenu(String title,String callback){menus++;return "menu";}
        public String background(String callback,Object value){pending.add(new AbstractMap.SimpleEntry<>(callback,value));return "task";}
        public Class<?> findClass(String name)throws Exception{return Class.forName(name);}
        public java.lang.reflect.Method method(Class<?> type,String name,Class<?>[] parameters)throws Exception{return type.getMethod(name,parameters);}
        public String hook(java.lang.reflect.Method method,String phase,String callback){hooks++;return "hook";}
        public void unhook(String token){unhooks++;}
        public Map<String,Object> status(){return Map.of("active",true);}
        void drain(HostScript script)throws Exception{while(!pending.isEmpty()){var next=pending.removeFirst();script.call(next.getKey(),next.getValue(),true,2000,false);}}
    }
    public static final class Data {
        final List<Map<String,Object>> queries=new ArrayList<>();
        public String account(){return "self";}public String name(String id){return "测试群";}public String memberName(String room,String id){return "测试成员";}
        public List<String> members(String room){return List.of("self","alice");}public List<String> groups(){return List.of("group@chatroom");}
        public List<Map<String,Object>> query(String sql,String[] args,int max){
            queries.add(Map.of("sql",sql,"args",Arrays.asList(args),"max",max));
            if(sql.contains("SUM(CASE"))return List.of(Map.of("total",3L,"texts",2L));
            if(sql.contains(" AS sender"))return List.of(Map.of("sender","self","count",1L),Map.of("sender","alice","count",1L));
            if(sql.contains("SELECT type"))return List.of(Map.of("type",1L,"count",2L));
            if(sql.contains("strftime"))return List.of(Map.of("hour","12","count",2L));
            if(sql.contains("substr(content"))return List.of(Map.of("content","alice:\nhello","isSend",0L,"createTime",1L),Map.of("content","answer","isSend",1L,"createTime",2L));
            throw new IllegalArgumentException("Unknown example SQL");
        }
    }
    public static final class Ui {
        String title="",body="",lastToast="";int reports,images;Map<String,String> context=Map.of();
        public void toast(String value){lastToast=value;}
        public void choices(String title,String[] items,String callback,Map<String,String> context){this.title=title;this.context=new HashMap<>(context);}
        public void input(String title,String value,boolean secret,String callback,Map<String,String> context){this.title=title;this.context=new HashMap<>(context);}
        public void report(String title,String body,String[] actions,String callback,Map<String,String> context){this.title=title;this.body=body;this.context=new HashMap<>(context);reports++;}
        public String image(String relative,String title,String body){images++;return relative;}
    }
    public static final class Storage {
        final Map<String,String> values=new HashMap<>();
        public String get(String key,String fallback){return values.getOrDefault(key,fallback);}public void put(String key,String value){values.put(key,value);}
        public void text(String relative,String content){values.put(relative,content);}
    }
    public static final class Http {
        int requests;boolean fail;
        public Map<String,Object> request(String url,String method,Map<String,String> headers,String body){
            requests++;if(fail)return Map.of("status",500,"body","redacted");
            if(body!=null){JSONObject json=new JSONObject(body);check(!json.getBoolean("stream"));check(json.getJSONArray("messages").length()==2);check(headers.get("Authorization").equals("Bearer test-key"));}
            return Map.of("status",200,"body",body==null?"{\"data\":[{\"id\":\"test-model\"}]}":"{\"choices\":[{\"message\":{\"content\":\"测试AI报告\"}}]}");
        }
    }
    public static final class Messages {int images,files;
        public boolean image(String room,String relative){check(room.equals("group@chatroom"));images++;return true;}
        public boolean file(String room,String relative){check(room.equals("group@chatroom"));files++;return true;}
    }
    static void check(boolean value){if(!value)throw new AssertionError();}
    static Map<String,String> action(Api api,String key,String value){Map<String,String> event=new HashMap<>(api.ui.context);event.put(key,value);return event;}
    public static void main(String[] args)throws Exception {
        Path root=Path.of(args[0]);Api api=new Api();
        HostScript group=new HostScript("group_analysis",PluginExampleChecks.class.getClassLoader(),api,()->true);
        group.load(Files.readString(root.resolve("examples/plugins/group_analysis/main.java")));group.call("onLoad",null,false,2000,false);check(api.menus==1);
        group.call("onAnalyzeMenu",Map.of("talker","private"),true,2000,false);check(api.ui.lastToast.contains("群聊"));
        group.call("onAnalyzeMenu",Map.of("talker","group@chatroom"),true,2000,false);
        group.call("onPeriod",action(api,"index","0"),true,2000,false);api.drain(group);
        check(api.ui.body.contains("消息：3")&&api.ui.body.contains("小时活跃")&&api.ui.reports==1);
        api.files.put("ai.base","https://example.invalid/v1");api.files.put("ai.key","test-key");api.files.put("ai.model","test-model");
        int requests=api.http.requests;
        group.call("onAiConsent",action(api,"index","1"),true,2000,false);api.drain(group);check(api.http.requests==requests);
        group.call("onAiConsent",action(api,"index","0"),true,2000,false);api.drain(group);
        check(api.ui.body.contains("测试AI报告")&&api.http.requests==requests+1);
        group.call("loadModels",null,true,2000,false);group.call("onModel",action(api,"value","test-model"),true,2000,false);
        group.call("testConnection",null,true,2000,false);check(api.ui.lastToast.contains("成功"));
        group.call("onImageConsent",action(api,"index","0"),true,2000,false);api.drain(group);check(api.messages.images>0&&api.ui.images==api.messages.images);
        group.call("onFileConsent",action(api,"index","0"),true,2000,false);api.drain(group);check(api.messages.files==1&&api.files.values.containsKey("reports/analysis.txt"));
        int images=api.messages.images;group.call("onImageConsent",Map.of("index","0","revision","-1"),true,2000,false);api.drain(group);check(api.messages.images==images);
        api.http.fail=true;group.call("testConnection",null,true,2000,false);check(api.ui.lastToast.contains("失败"));
        group.call("onUnload",null,false,200,false);group.clear();
        Api hookApi=new Api();HostScript hook=new HostScript("hook_demo",PluginExampleChecks.class.getClassLoader(),hookApi,()->true);
        hook.load(Files.readString(root.resolve("examples/plugins/hook_demo/main.java")));hook.call("onLoad",null,false,2000,false);
        for(String phase:List.of("before","after","replace"))hook.call("onChoice",Map.of("value",phase),true,2000,false);
        hook.call("onChoice",Map.of("value","解除"),true,2000,false);check(hookApi.hooks==3&&hookApi.unhooks==3);hook.clear();
        Api codeApi=new Api();HostScript code=new HostScript("code_demo",PluginExampleChecks.class.getClassLoader(),codeApi,()->true);
        code.load(Files.readString(root.resolve("examples/plugins/code_demo/main.java")));code.call("onLoad",null,false,2000,false);check(codeApi.menus==1);code.clear();
        Files.writeString(Path.of(args[1]),new JSONArray(api.data.queries).toString());
        System.out.println("PASS actual BeanShell examples: group menu/period/stats/member names/report, explicit AI consent/model-list/test/non2xx, image/file dispatch, stale dialog rejection, unload, three hook registration phases/remove and Dex example load. API effects recorded; no device/UI/HTTP/send/Dex/JNI acceptance");
    }
}