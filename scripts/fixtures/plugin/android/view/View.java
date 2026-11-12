package android.view;
public class View {public interface OnClickListener{void onClick(View view);}public void setOnClickListener(OnClickListener listener){}public void setPadding(int a,int b,int c,int d){}private Object tag;public Object getTag(){return tag;}public void setTag(Object tag){this.tag=tag;}}

