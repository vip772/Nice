package com.tencent.mm.ui.mogic;public class WxViewPager extends android.view.ViewGroup {
 public WxViewPager(){super(new android.content.Context());}public int current;public boolean failRemove,failAdd;
 public final java.util.List<androidx.viewpager.widget.ViewPager.OnPageChangeListener> listeners=new java.util.ArrayList<>();
 public int getCurrentItem(){return current;}public void addOnPageChangeListener(androidx.viewpager.widget.ViewPager.OnPageChangeListener listener){if(failAdd)throw new IllegalStateException("Add fixture");listeners.add(listener);}
 public void removeOnPageChangeListener(androidx.viewpager.widget.ViewPager.OnPageChangeListener listener){if(failRemove)throw new IllegalStateException("Remove fixture");listeners.remove(listener);}
 public void select(int position){current=position;for(var l:new java.util.ArrayList<>(listeners))l.onPageSelected(position);}
}
