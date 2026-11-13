package com.tencent.mm.plugin.gallery.ui;public class ImagePreviewUI extends android.app.Activity {
 public android.view.View U1=new android.view.View(this);public android.widget.CheckBox V1=new android.widget.CheckBox(this);public boolean T1;
 public java.util.ArrayList<com.tencent.mm.plugin.gallery.model.GalleryItem$MediaItem> n=new java.util.ArrayList<>();public java.util.ArrayList<String> m=new java.util.ArrayList<>();
 public int created;public boolean raw,fail;public void onCreate(android.os.Bundle state){created++;raw=getIntent().getBooleanExtra("key_send_raw_image",false)&&getIntent().getBooleanExtra("send_raw_img",false);if(fail)throw new IllegalArgumentException("Host create fixture");}
 public ImagePreviewUI(){U1.setOnClickListener(v->{T1=!T1;V1.setChecked(T1);});}
}
