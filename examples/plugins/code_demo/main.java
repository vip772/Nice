import java.util.*;
ClassLoader helper=null;
void onLoad(){nice.messageMenu("代码加载演示","onMenu");}
void onMenu(event){nice.ui().choices("加载可信示例（So驻留至重启）",new String[]{"加载Dex","初始化JNI"},"onChoice",new HashMap());}
void onChoice(event){
    try {
        String action=String.valueOf(event.get("index"));
        if(action.equals("0")){
            helper=nice.code().load("code/helper.dex",null);
            Class type=helper.loadClass("sample.nice.plugin.Helper");
            Object result=nice.invoke(nice.method(type,"message",new Class[0]),null,new Object[0]);
            nice.ui().toast(String.valueOf(result));
        }else{
            String abi=android.os.Process.is64Bit()?android.os.Build.SUPPORTED_64_BIT_ABIS[0]:android.os.Build.SUPPORTED_32_BIT_ABIS[0];
            ClassLoader nativeLoader=nice.code().load("code/helper.dex","native/"+abi);
            nice.code().initializeJni(nativeLoader,"sample.nice.plugin.NativeBridge","initialize");
            Class bridge=nativeLoader.loadClass("sample.nice.plugin.NativeBridge");
            Object result=nice.invoke(nice.method(bridge,"value",new Class[0]),null,new Object[0]);
            nice.ui().toast("JNI结果："+result);
        }
    }catch(Throwable failure){nice.ui().toast("加载失败：请检查Dex、ABI、依赖库与JNI条件");}
}
void onUnload(){helper=null;}
