package com.nice.mm.runtime.plugin;

import com.nice.mm.runtime.host.ui.NiceDialogStyle;
import android.app.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import bsh.BshMethod;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;

/** Generation-owned Android UI; all widget creation/dismissal occurs on the main thread. */
public final class PluginUi implements AutoCloseable {
    static final int NOTICE_CHARS = 200, PL_INPUT_CHARS = 4000, CHOICE_ITEMS = 128, CHOICE_CHARS = 256;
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
        if(text==null || text.length()>NOTICE_CHARS)throw new IllegalArgumentException("Notice capacity");
        post(()->Toast.makeText(owner.application,text,Toast.LENGTH_SHORT).show());
    }
    String plTalker(PlChatTarget target) throws Exception {
        if (owner.plMainCaller()) {
            String value = target.read();
            owner.check();
            return value;
        }
        // Before the first resume there is no page to inspect and no reason to wait for main.
        if (!target.hasResumed()) return "";
        var result = new FutureTask<>(target::read);
        post(result);
        try {
            String value = result.get(200, TimeUnit.MILLISECONDS);
            owner.check();
            return value;
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof Exception cause) throw cause;
            if (failure.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException("Current chat snapshot failed", failure);
        } catch (TimeoutException timeout) {
            throw new TimeoutException("Current chat snapshot timed out");
        } finally {
            // A timed-out queued task cannot inspect another page later; post keeps its slot until drain.
            result.cancel(false);
        }
    }
    boolean plNotice(String title, String message, int gravity) {
        return plDialog(title, message, gravity, null, null, (page, reply) ->
                new AlertDialog.Builder(page).setTitle(title).setMessage(message).setPositiveButton("确定", null));
    }

    boolean plConfirm(String title, String message, int gravity, BshMethod callback) {
        return plDialog(title, message, gravity, callback, Boolean.FALSE, (page, reply) ->
                new AlertDialog.Builder(page).setTitle(title).setMessage(message).setNegativeButton("取消", null)
                        .setPositiveButton("确定", (dialog, which) -> { if (reply != null) reply.select(Boolean.TRUE); }));
    }

    boolean plInput(String title, String summary, String initial, String hint, int gravity, BshMethod callback) {
        return plDialog(title, summary, gravity, callback, null, (page, reply) -> {
            EditText input = new EditText(page);
            input.setSingleLine(true);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(PL_INPUT_CHARS)});
            input.setText(initial);
            input.setSelection(input.length());
            input.setHint(hint);
            input.requestFocus();
            return new AlertDialog.Builder(page).setTitle(title).setMessage(summary).setView(input).setNegativeButton("取消", null)
                    .setPositiveButton("确定", (dialog, which) -> {
                        if (reply != null) reply.select(PlScriptCompatibility.trimSpaces(input.getText().toString()));
                    });
        });
    }

    boolean plChoice(String title, String summary, String[] choices, int gravity, BshMethod callback) {
        return plDialog(title, summary, gravity, callback, null, (page, reply) ->
                choiceBuilder(page, title, summary).setNegativeButton("取消", null)
                        .setItems(choices, (dialog, index) -> { if (reply != null) reply.select(index); }));
    }

    boolean plMultiChoice(String title, String summary, String[] choices, LinkedHashSet<Integer> selected,
                          int gravity, BshMethod callback) {
        return plDialog(title, summary, gravity, callback, null, (page, reply) -> {
            boolean[] checked = new boolean[choices.length];
            for (int index : selected) checked[index] = true;
            return choiceBuilder(page, title, summary).setNegativeButton("取消", null)
                    .setMultiChoiceItems(choices, checked, (dialog, index, on) -> {
                        if (on) selected.add(index); else selected.remove(index);
                    })
                    .setPositiveButton("确定", (dialog, which) -> {
                        if (reply != null) reply.select(Collections.unmodifiableSet(new LinkedHashSet<>(selected)));
                    });
        });
    }

    private static AlertDialog.Builder choiceBuilder(Activity page, String title, String summary) {
        var builder = new AlertDialog.Builder(page);
        if (summary.isBlank()) return builder.setTitle(title);
        // AlertDialog's message and built-in list share a panel; use a header for both.
        var header = new LinearLayout(page);
        header.setOrientation(LinearLayout.VERTICAL);
        float density = page.getResources().getDisplayMetrics().density;
        int side = Math.round(24 * density);
        header.setPadding(side, Math.round(16 * density), side, Math.round(8 * density));
        if (!title.isBlank()) {
            var heading = new TextView(page);
            heading.setTextAppearance(android.R.style.TextAppearance_Material_Title);
            heading.setText(title);
            header.addView(heading);
        }
        var note = new TextView(page);
        note.setText(summary);
        header.addView(note);
        return builder.setCustomTitle(header);
    }

    private boolean plDialog(String title, String body, int gravity, BshMethod callback, Object dismissed,
                             BiFunction<Activity, DialogReply, AlertDialog.Builder> build) {
        owner.check();
        validate(title, body, Map.of());
        Activity page = HostPluginRuntime.activity();
        if (!dialogPage(page)) return false;
        var target = new java.lang.ref.WeakReference<>(page);
        try {
            post(() -> {
                Activity current = target.get();
                if (current != HostPluginRuntime.activity() || !dialogPage(current)) return;
                DialogReply reply = callback == null ? null : new DialogReply(target, callback, dismissed);
                AlertDialog dialog = build.apply(current, reply).create();
                Window window = dialog.getWindow();
                if (window != null) window.setGravity(gravity);
                show(dialog, reply);
            });
            return true;
        } catch (IllegalStateException rejected) { return false; }
    }

    private static boolean dialogPage(Activity page) {
        return page != null && !page.isFinishing() && !page.isDestroyed();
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
        if(choices==null || choices.length>CHOICE_ITEMS)throw new IllegalArgumentException("Choice capacity");
        for(String value:choices)if(value==null || value.length()>CHOICE_CHARS)throw new IllegalArgumentException("Choice text");
        post(()->{AlertDialog dialog=new AlertDialog.Builder(activity()).setTitle(title).setItems(choices,(ignored,index)->{
            Map<String,String> event=new HashMap<>(context);event.put("index",Integer.toString(index));event.put("value",choices[index]);owner.event(callback,event);
        }).setNegativeButton("取消",null).create();show(dialog);});
    }
    /** Native plugin dialogs must be explicitly attached; automatic dismissal owns their lifetime. */
    public void attach(Dialog dialog) { ownDialog(dialog, null); }
    private DialogHandle ownDialog(Dialog dialog, DialogReply reply) {
        owner.check();
        if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("Dialog UI thread");
        if(dialogs.size()>=4)throw new IllegalStateException("Plugin dialog capacity");
        if(closed)throw new IllegalStateException("Plugin UI closed");
        DialogHandle handle = new DialogHandle(Objects.requireNonNull(dialog), reply);
        dialog.setOnDismissListener(ignored -> {
            dialogs.remove(handle);
            handle.dialog = null;
            try { if (reply != null) reply.deliver(owner); }
            finally { owner.cleanupChanged(); }
        });
        dialogs.add(handle);
        if (closed || !owner.active()) handle.close();
        return handle;
    }
    private void show(Dialog dialog) { show(dialog, null); }
    private void show(Dialog dialog, DialogReply reply) {
        DialogHandle handle = ownDialog(dialog, reply);
        if (closed || !owner.active()) return;
        try {
            dialog.show();
            if (dialog instanceof AlertDialog alert) NiceDialogStyle.alert(alert);
            if (reply != null) reply.shown();
        }
        catch (RuntimeException | Error failure) {
            handle.close();
            throw failure;
        }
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
    // Listener and cleanup can race; consume the result before script code can re-enter.
    private static final class DialogReply {
        private final java.lang.ref.WeakReference<Activity> target;
        private BshMethod callback;
        private Object result;
        private boolean shown, selected;

        DialogReply(java.lang.ref.WeakReference<Activity> target, BshMethod callback, Object fallback) {
            this.target = target;
            this.callback = callback;
            result = fallback;
        }
        synchronized void shown() { shown = true; }
        synchronized void select(Object value) {
            if (callback != null && !selected) {
                selected = true;
                result = value;
            }
        }
        synchronized void discard() { callback = null; result = null; }
        void deliver(PluginOwner owner) {
            BshMethod call;
            Object value;
            synchronized (this) {
                call = shown ? callback : null;
                value = result;
                discard();
            }
            if (call == null || value == null) return;
            Activity page = target.get();
            if (page == HostPluginRuntime.activity() && dialogPage(page)) owner.plDialogCallback(call, value);
        }
    }

    private final class DialogHandle {
        volatile Dialog dialog;
        final java.util.concurrent.atomic.AtomicBoolean dismissQueued=new java.util.concurrent.atomic.AtomicBoolean();
        final DialogReply reply;
        DialogHandle(Dialog dialog, DialogReply reply) { this.dialog=dialog; this.reply=reply; }
        void close(){
            if (reply != null) reply.discard();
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