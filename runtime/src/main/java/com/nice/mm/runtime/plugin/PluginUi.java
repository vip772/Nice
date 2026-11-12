package com.nice.mm.runtime.plugin;

import android.app.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Generation-owned Android UI; all widget creation/dismissal occurs on the main thread. */
public final class PluginUi implements AutoCloseable {
    private final PluginOwner owner;
    private final PluginFiles files;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<DialogHandle> dialogs=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final AtomicInteger pending=new AtomicInteger();
    private volatile boolean closed;
    PluginUi(PluginOwner owner,PluginFiles files){this.owner=owner;this.files=files;}
    public Activity activity() {
        owner.check();
        if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("Activity requires UI callback");
        Activity activity=HostPluginRuntime.activity();
        if(activity==null || activity.isFinishing() || activity.isDestroyed())throw new IllegalStateException("Host page unavailable");
        return activity;
    }
    public void run(String callback,Object data) {
        post(()->owner.uiCallback(callback,new UiEvent(activity(),data)));
    }
    public static final class UiEvent {
        private final java.lang.ref.WeakReference<Activity> activity;
        private final Object data;
        UiEvent(Activity activity,Object data){this.activity=new java.lang.ref.WeakReference<>(activity);this.data=data;}
        public Activity activity(){
            if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("UI thread required");
            Activity value=activity.get();if(value==null || value.isDestroyed() || value.isFinishing())throw new IllegalStateException("UI expired");return value;
        }
        public Object data(){return data;}
    }
    public void toast(String text) {
        if(text==null || text.length()>200)throw new IllegalArgumentException("Notice capacity");
        post(()->Toast.makeText(owner.application,text,Toast.LENGTH_SHORT).show());
    }
    public void report(String title,String body,String[] actions,String callback,Map<String,String> context) {
        validate(title,body,context);
        if(actions==null || actions.length>8)throw new IllegalArgumentException("UI action capacity");
        for(String action:actions)if(action==null || action.length()>64)throw new IllegalArgumentException("UI action title");
        post(()->{
            Activity activity=activity();
            LinearLayout layout=new LinearLayout(activity);layout.setOrientation(LinearLayout.VERTICAL);layout.setPadding(32,16,32,16);
            ScrollView scroll=new ScrollView(activity);TextView text=new TextView(activity);text.setText(body);text.setTextIsSelectable(true);text.setTextSize(15);scroll.addView(text);
            layout.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(title).setView(layout).setNegativeButton("关闭",null).create();
            for(int i=0;i<actions.length;i++) {
                String action=actions[i];Button button=new Button(activity);button.setText(action);layout.addView(button);
                button.setOnClickListener(view->{dialog.dismiss();Map<String,String> event=new HashMap<>(context);event.put("action",action);owner.event(callback,event);});
            }
            show(dialog);
            Window window=dialog.getWindow();if(window!=null)window.setLayout(-1,(int)(activity.getResources().getDisplayMetrics().heightPixels*0.85));
        });
    }
    public void input(String title,String initial,boolean secret,String callback,Map<String,String> context) {
        validate(title,initial,context);
        if(initial.length()>8192)throw new IllegalArgumentException("Input capacity");
        post(()->{
            Activity activity=activity();EditText input=new EditText(activity);input.setText(initial);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8192)});
            if(secret)input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
            AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(title).setView(input).setNegativeButton("取消",null)
                    .setPositiveButton("确定",(ignored,which)->{Map<String,String> event=new HashMap<>(context);event.put("value",input.getText().toString());owner.event(callback,event);}).create();
            show(dialog);
        });
    }
    public void choices(String title,String[] choices,String callback,Map<String,String> context) {
        validate(title,"",context);
        if(choices==null || choices.length>128)throw new IllegalArgumentException("Choice capacity");
        for(String value:choices)if(value==null || value.length()>256)throw new IllegalArgumentException("Choice text");
        post(()->{AlertDialog dialog=new AlertDialog.Builder(activity()).setTitle(title).setItems(choices,(ignored,index)->{
            Map<String,String> event=new HashMap<>(context);event.put("index",Integer.toString(index));event.put("value",choices[index]);owner.event(callback,event);
        }).setNegativeButton("取消",null).create();show(dialog);});
    }
    /** Native plugin dialogs must be explicitly attached; automatic dismissal owns their lifetime. */
    public void attach(Dialog dialog) {
        owner.check();
        if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("Dialog UI thread");
        if(dialogs.size()>=4)throw new IllegalStateException("Plugin dialog capacity");
        if(closed)throw new IllegalStateException("Plugin UI closed");
        DialogHandle handle=new DialogHandle(Objects.requireNonNull(dialog));
        dialog.setOnDismissListener(ignored->{dialogs.remove(handle);handle.dialog=null;owner.cleanupChanged();});
        dialogs.add(handle);
        if(closed || !owner.active())handle.close();
    }
    private void show(Dialog dialog) {
        attach(dialog);
        if(!closed && owner.active())dialog.show();
    }
    /** Worker-rendered report image; no view capture or bitmap allocation on the main thread. */
    public String image(String relative,String title,String body) throws Exception {
        owner.requireWorker();
        if(title==null || title.length()>120 || body==null || body.length()>24000)throw new IllegalArgumentException("Report image capacity");
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setTextSize(30);paint.setTypeface(Typeface.MONOSPACE);
        List<String> lines=new ArrayList<>();
        for(String paragraph:(title+"\n\n"+body).split("\n",-1)) {
            String remaining=paragraph;
            while(!remaining.isEmpty()) {int length=paint.breakText(remaining,true,1000,null);if(length<1)length=1;lines.add(remaining.substring(0,length));if(lines.size()>96)throw new IllegalArgumentException("Report image height capacity");remaining=remaining.substring(length);}
            lines.add("");if(lines.size()>96)throw new IllegalArgumentException("Report image height capacity");
        }
        Bitmap bitmap=Bitmap.createBitmap(1080,Math.max(180,lines.size()*42+80),Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);paint.setColor(Color.rgb(32,38,45));
            int y=60;for(String line:lines){owner.check();canvas.drawText(line,40,y,paint);y+=42;}
            ByteArrayOutputStream output=new ByteArrayOutputStream();
            if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,output))throw new IllegalStateException("Report compression failed");
            files.write(relative,output.toByteArray());return files.path(relative);
        } finally {bitmap.recycle();}
    }
    private void post(Runnable operation) {
        owner.check();
        if(closed)throw new IllegalStateException("Plugin UI closed");
        if(pending.incrementAndGet()>16){pending.decrementAndGet();throw new IllegalStateException("Plugin UI queue capacity");}
        if(!main.post(()->{try{if(!closed && owner.active())operation.run();}catch(Throwable failure){owner.feature.report(failure);}finally{pending.decrementAndGet();owner.cleanupChanged();}})){pending.decrementAndGet();throw new IllegalStateException("UI dispatch rejected");}
    }
    private static void validate(String title,String body,Map<String,String> context) {
        if(title==null || title.length()>120 || body==null || body.length()>65536 || context==null || context.size()>16)
            throw new IllegalArgumentException("UI capacity");
        for(var entry:context.entrySet())if(entry.getKey()==null || entry.getKey().length()>64 || entry.getValue()==null || entry.getValue().length()>1024)throw new IllegalArgumentException("UI context capacity");
    }
    @Override public void close() {closed=true;for(DialogHandle handle:dialogs)handle.close();}
    public boolean complete(){return dialogs.isEmpty() && pending.get()==0;}
    private final class DialogHandle {
        volatile Dialog dialog;
        final java.util.concurrent.atomic.AtomicBoolean dismissQueued=new java.util.concurrent.atomic.AtomicBoolean();
        DialogHandle(Dialog dialog){this.dialog=dialog;}
        void close(){
            if(!dismissQueued.compareAndSet(false,true))return;
            if(!main.post(()->{
                try {Dialog value=dialog;if(value!=null)value.dismiss();dialog=null;dialogs.remove(this);}
                catch(Throwable failure){owner.feature.report(failure);}
                finally {dismissQueued.set(false);owner.cleanupChanged();}
            })) {
                dismissQueued.set(false);
                owner.feature.report(new IllegalStateException("Dialog dispatch rejected"));
            }
        }
    }
}