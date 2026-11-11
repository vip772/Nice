"""Execute real PaymentUiResources against fault-injectable JVM platform doubles.
Not Android View/Looper or device verification.
"""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
fixtures = {
'android/os/Looper.java': '''package android.os;
public final class Looper {
    private static final Looper MAIN=new Looper();
    public static boolean main=true;
    public static Looper myLooper() { return main ? MAIN : null; }
    public static Looper getMainLooper() { return MAIN; }
}''',
'android/os/Handler.java': '''package android.os;
import java.util.ArrayDeque;
public final class Handler {
    public static final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
    public static boolean reject;
    public Handler(Looper looper) { }
    public boolean post(Runnable work) { if (reject) return false; tasks.add(work); return true; }
    public static void drain() { Looper.main=true; while (!tasks.isEmpty()) tasks.remove().run(); }
}''',
'android/view/ViewTreeObserver.java': '''package android.view;
import java.util.ArrayList;
import java.util.List;
public final class ViewTreeObserver {
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public final List<OnGlobalLayoutListener> listeners=new ArrayList<>();
    public boolean alive=true, failAdd, failRemove;
    public boolean isAlive() { return alive; }
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener listener) {
        listeners.add(listener); if (failAdd) throw new IllegalStateException("add failure after attach");
    }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener listener) {
        if (failRemove) throw new IllegalStateException("remove failure"); listeners.remove(listener);
    }
}''',
'android/view/View.java': '''package android.view;
import java.util.ArrayList;
import java.util.List;
public final class View {
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View target);
        void onViewDetachedFromWindow(View target);
    }
    public final List<OnAttachStateChangeListener> attachments=new ArrayList<>();
    public ViewTreeObserver observer=new ViewTreeObserver();
    public boolean failAttach, failDetach;
    public Runnable onAttach;
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener) {
        attachments.add(listener);
        if (onAttach!=null) onAttach.run();
        if (failAttach) throw new IllegalStateException("attach failure");
    }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener listener) {
        if (failDetach) throw new IllegalStateException("detach failure"); attachments.remove(listener);
    }
    public void detach() {
        for (OnAttachStateChangeListener listener : List.copyOf(attachments)) listener.onViewDetachedFromWindow(this);
    }
}''',
'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
import java.util.ArrayList;
import java.util.List;
/** Test owner only: production FeatureContext has independent core lifecycle regressions. */
public final class FeatureContext {
    private final String id;
    public boolean active=true;
    public final List<AutoCloseable> handles=new ArrayList<>();
    public final List<Throwable> errors=new ArrayList<>();
    public FeatureContext(String id) { this.id=id; }
    public String id() { return id; }
    public boolean isActive() { return active; }
    public void own(AutoCloseable handle) { handles.add(handle); }
    public void report(Throwable error) { errors.add(error); }
}''',
'PaymentUiChecks.java': '''import android.os.*;
import android.view.*;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.payment.PaymentUiResources;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
public final class PaymentUiChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void rejected(Runnable task) {
        try { task.run(); throw new AssertionError("accepted"); }
        catch (RejectedExecutionException expected) { }
    }
    private static void failed(Runnable task) {
        try { task.run(); throw new AssertionError("no failure"); }
        catch (IllegalStateException expected) { }
    }
    public static void main(String[] args) throws Exception {
        int[] invocations={0};
        ViewTreeObserver.OnGlobalLayoutListener listener=() -> invocations[0]++;
        FeatureContext context=new FeatureContext("normal");
        PaymentUiResources ui=new PaymentUiResources(context);
        View view=new View();
        check(ui.listen(view,listener));
        check(view.observer.listeners.size()==1 && view.attachments.size()==1);
        check(ui.listen(view,listener));
        check(view.observer.listeners.size()==1 && view.attachments.size()==1);
        ui.markClicked(view); check(ui.wasClicked(view));
        view.detach(); check(view.observer.listeners.isEmpty() && view.attachments.isEmpty());
        check(!ui.wasClicked(view));
        check(ui.listen(view,listener));
        ViewTreeObserver old=view.observer;
        view.observer=new ViewTreeObserver(); view.observer.listeners.addAll(old.listeners);
        ui.remove(view); check(old.listeners.isEmpty() && view.observer.listeners.isEmpty());
        List<View> views=new ArrayList<>();
        for (int i=0;i<32;i++) { View next=new View(); views.add(next); check(ui.listen(next,listener)); }
        rejected(() -> ui.listen(new View(),listener));
        ui.remove(views.get(0)); check(ui.listen(views.get(0),listener));
        List<Object> targets=new ArrayList<>();
        for (int i=0;i<128;i++) { Object target=new Object(); targets.add(target); ui.markClicked(target); }
        rejected(() -> ui.markClicked(new Object()));
        ui.forgetClicked(targets.get(0)); ui.markClicked(new Object());
        Looper.main=false; failed(() -> ui.listen(view,listener));
        ViewTreeObserver.OnGlobalLayoutListener late=views.get(0).observer.listeners.get(0);
        late.onGlobalLayout(); check(invocations[0]==1);
        context.active=false; ui.close(); check(!views.get(0).attachments.isEmpty());
        late.onGlobalLayout(); check(invocations[0]==1);
        Handler.drain();
        for (View target:views) check(target.attachments.isEmpty() && target.observer.listeners.isEmpty());
        check(!ui.listen(view,listener)); ui.close();
        // Platform failure after attach: cleanup is isolated and ownership survives failed rollback.
        FeatureContext failedContext=new FeatureContext("rollback");
        PaymentUiResources rollback=new PaymentUiResources(failedContext);
        View broken=new View(); broken.observer.failAdd=true; broken.observer.failRemove=true;
        failed(() -> rollback.listen(broken,listener));
        check(broken.observer.listeners.size()==1);
        broken.observer.failAdd=false; broken.observer.failRemove=false;
        rollback.close(); check(broken.observer.listeners.isEmpty());
        FeatureContext detachContext=new FeatureContext("detach");
        PaymentUiResources detaching=new PaymentUiResources(detachContext);
        View first=new View(), second=new View();
        check(detaching.listen(first,listener)); check(detaching.listen(second,listener));
        first.observer.failRemove=true;
        detaching.close();
        check(first.attachments.isEmpty()); check(second.attachments.isEmpty());
        check(second.observer.listeners.isEmpty() && !detachContext.errors.isEmpty());
        first.observer.failRemove=false; detaching.close();
        check(first.observer.listeners.isEmpty());
        // Closing during registration must undo the late attachment and not install a new listener.
        FeatureContext raceContext=new FeatureContext("race");
        PaymentUiResources racing=new PaymentUiResources(raceContext);
        View race=new View();
        race.onAttach=() -> { Looper.main=false; raceContext.active=false; racing.close(); Looper.main=true; };
        check(!racing.listen(race,listener)); Handler.drain();
        check(race.attachments.isEmpty() && race.observer.listeners.isEmpty());
        FeatureContext reentrantContext=new FeatureContext("reentrant");
        PaymentUiResources reentrant=new PaymentUiResources(reentrantContext);
        View reentrantView=new View();
        reentrantView.onAttach=() -> {
            reentrant.close();
            check(!reentrantView.attachments.isEmpty());
        };
        check(!reentrant.listen(reentrantView,listener));
        check(reentrantView.attachments.isEmpty() && reentrantView.observer.listeners.isEmpty());
        // Two closed-but-not-cleaned generations consume the same owner budget.
        FeatureContext owner=new FeatureContext("budget");
        PaymentUiResources one=new PaymentUiResources(owner), two=new PaymentUiResources(owner);
        Looper.main=false; one.close(); two.close();
        try { new PaymentUiResources(owner); throw new AssertionError("budget released before detach"); }
        catch (RejectedExecutionException expected) { }
        Handler.drain(); PaymentUiResources three=new PaymentUiResources(owner); three.close();
        // A refused cleanup post must not make the reservation reusable.
        FeatureContext refused=new FeatureContext("refused");
        PaymentUiResources refusedOne=new PaymentUiResources(refused), refusedTwo=new PaymentUiResources(refused);
        Handler.reject=true; Looper.main=false; refusedOne.close(); refusedTwo.close();
        try { new PaymentUiResources(refused); throw new AssertionError("refused cleanup released budget"); }
        catch (RejectedExecutionException expected) { }
        check(refused.errors.size()==2);
        Handler.reject=false; refusedOne.close(); refusedTwo.close();
        check(Handler.tasks.size()==2); refusedOne.close(); check(Handler.tasks.size()==2);
        Handler.drain();
        PaymentUiResources recovered=new PaymentUiResources(refused); recovered.close();
        System.out.println("PASS: actual UI adapter registration/replacement, detach, observer replacement, capacities, worker rejection, late registration/close, rollback failures, isolated detach and cross-generation cleanup budgets");
    }
}'''
}
with tempfile.TemporaryDirectory(prefix='nice-payment-ui-') as directory:
    work=Path(directory)
    for name, content in fixtures.items():
        path=work/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    sources=list(work.rglob('*.java'))
    sources += [root/'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java',root/'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java',
                root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentUiResources.java']
    subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',str(work/'classes'),*map(str,sources)],check=True)
    subprocess.run(['java','-cp',str(work/'classes'),'PaymentUiChecks'],check=True)
print('JVM platform doubles only; actual Android behavior and feature UI integration remain pending.')