package com.tencent.mm.ui.widget;
public class MMNeat7extView extends android.view.ViewGroup {
 public android.widget.TextView wrapped;public int textColor,linkColor;public boolean failLink;
 public MMNeat7extView(android.content.Context context,android.widget.TextView text){super(context);wrapped=text;addView(text);}
 public android.widget.TextView getWrappedTextView(){return wrapped;}
 public CharSequence a(){return wrapped.getText();}
 public void setTextColor(int value){textColor=value;}
 public void setLinkTextColor(int value){if(failLink)throw new IllegalStateException("wrapper link restore");linkColor=value;}
}
