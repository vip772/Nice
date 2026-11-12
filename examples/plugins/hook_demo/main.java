import java.util.*;
String hookToken="";
long calls=0;
java.lang.reflect.Method target=null;
void onLoad(){
    Class type=nice.findClass("b41.u1");
    target=nice.method(type,"l",new Class[]{String.class,String.class});
    nice.messageMenu("Hook演示","onMenu");
}
void onMenu(event){nice.ui().choices("名称入口Hook（保持原行为）",new String[]{"before","after","replace","解除","计数"},"onChoice",new HashMap());}
void onChoice(event){
    String phase=String.valueOf(event.get("value"));
    if(phase.equals("计数")){nice.ui().toast("回调次数："+calls);return;}
    if(hookToken.length()>0){nice.unhook(hookToken);hookToken="";}
    if(phase.equals("解除"))return;
    hookToken=nice.hook(target,phase,phase.equals("replace")?"onReplace":"onObserve");
    nice.ui().toast("已安装："+phase);
}
void onObserve(call){calls++;}
void onReplace(call){calls++;call.proceed();}
void onUnload(){hookToken="";target=null;calls=0;}
