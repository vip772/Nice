package kj5;

import android.content.*;
import android.view.*;
import android.graphics.drawable.Drawable;
import java.lang.reflect.Proxy;
import java.util.*;

/** Real 3180 declaration is a concrete ContextMenu; all menu storage/item bodies are JVM doubles. */
public class i4 implements ContextMenu {
    public final List<MenuItem> d=new ArrayList<>();
    public final Map<Integer,Integer> icons=new HashMap<>();
    public int iconCalls;public boolean iconFails;
    public MenuItem c(int group,int id,int order,CharSequence title,int icon){
        iconCalls++;if(iconFails)throw new IllegalStateException("Icon fixture");
        MenuItem item=add(group,id,order,title);icons.put(id,icon);return item;
    }
    public i4(Context context){}
    public MenuItem add(int group,int id,int order,CharSequence title){
        var drawable = new Drawable[1];
        var item=(MenuItem)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{MenuItem.class},(self,m,args)->switch(m.getName()){
            case "getItemId","hashCode"->id;case "getGroupId"->group;case "getOrder"->order;case "getTitle"->title;case "equals"->self==args[0];
            case "getIcon"->drawable[0];
            case "setIcon"->{if(args[0] instanceof Integer icon)icons.put(id,icon);else drawable[0]=(Drawable)args[0];yield self;}
            default->m.getReturnType()==MenuItem.class?self:m.getReturnType()==boolean.class?false:null;});
        d.add(item);return item;
    }
    public MenuItem add(int title){return add(0,title,0,Integer.toString(title));}
    public MenuItem add(CharSequence title){return add(0,d.size()+1,0,title);}
    public MenuItem add(int group,int id,int order,int title){return add(group,id,order,Integer.toString(title));}
    public MenuItem findItem(int id){return d.stream().filter(item->item.getItemId()==id).findFirst().orElse(null);}
    public MenuItem getItem(int index){return d.get(index);}
    public int size(){return d.size();}
    public void clear(){d.clear();}public void close(){}
    public void removeItem(int id){d.removeIf(item->item.getItemId()==id);}
    public void removeGroup(int id){d.removeIf(item->item.getGroupId()==id);}
    public boolean hasVisibleItems(){return !d.isEmpty();}
    public boolean isShortcutKey(int key,KeyEvent event){return false;}
    public boolean performIdentifierAction(int id,int flags){return false;}
    public boolean performShortcut(int key,KeyEvent event,int flags){return false;}
    public void setGroupCheckable(int group,boolean checkable,boolean exclusive){}
    public void setGroupEnabled(int group,boolean enabled){}public void setGroupVisible(int group,boolean visible){}
    public void setQwertyMode(boolean value){}
    public int addIntentOptions(int group,int id,int order,ComponentName caller,Intent[] specifics,Intent intent,int flags,MenuItem[] out){return 0;}
    public SubMenu addSubMenu(int title){return null;}public SubMenu addSubMenu(CharSequence title){return null;}
    public SubMenu addSubMenu(int group,int id,int order,int title){return null;}
    public SubMenu addSubMenu(int group,int id,int order,CharSequence title){return null;}
    public void clearHeader(){}public ContextMenu setHeaderIcon(Drawable icon){return this;}
    public ContextMenu setHeaderIcon(int icon){return this;}public ContextMenu setHeaderTitle(int title){return this;}
    public ContextMenu setHeaderTitle(CharSequence title){return this;}public ContextMenu setHeaderView(View view){return this;}
}