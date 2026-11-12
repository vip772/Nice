package com.tencent.mm.pluginsdk.model.app;
public class k0 {public static int calls,result;public static String destination,override;public static Runnable afterAllocate;public static boolean fail;
 public static String k(){return System.getProperty("nice.plugin.test.files")+"/sent";}
 public static String f(String dir,String name,String ext){destination=override!=null?override:dir+"/"+System.nanoTime()+"-"+name;if(afterAllocate!=null)afterAllocate.run();return destination;}
 public static int D(com.tencent.mm.opensdk.modelmsg.WXMediaMessage media,String app,String label,String room,int scene,String key){calls++;if(fail)throw new IllegalStateException("send fault");return result;}}
