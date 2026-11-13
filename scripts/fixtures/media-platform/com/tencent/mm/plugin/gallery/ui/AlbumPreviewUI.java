package com.tencent.mm.plugin.gallery.ui;public class AlbumPreviewUI extends android.app.Activity {
 public l93.b0 m=new l93.b0();public android.view.View j2=new android.view.View(this);public android.widget.CheckBox k2=new android.widget.CheckBox(this);public boolean i2;
 public int created;public boolean raw,fail;public void onCreate(android.os.Bundle state){created++;raw=getIntent().getBooleanExtra("key_send_raw_image",false)&&getIntent().getBooleanExtra("send_raw_img",false);if(fail)throw new IllegalArgumentException("Host create fixture");}
 public AlbumPreviewUI(){j2.setOnClickListener(v->{i2=!i2;k2.setChecked(i2);});}
}
