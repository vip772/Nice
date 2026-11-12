package com.tencent.mm.opensdk.modelmsg;
public class SendMessageToWX$Req {
 public WXMediaMessage message;
 public void toBundle(android.os.Bundle b){b.putString("file",((WXFileObject)message.mediaObject).path);b.putString("title",message.title);}
}
