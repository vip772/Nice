package com.nice.mm.host.homebar;

import android.view.View;
import android.view.ViewGroup;
import androidx.compose.runtime.CompositionContext;
import androidx.compose.ui.platform.AbstractComposeView;
import androidx.compose.ui.platform.ComposeView;
import androidx.compose.ui.platform.WindowRecomposerPolicy;
import androidx.compose.ui.platform.WindowRecomposerFactory;
import androidx.compose.ui.platform.WindowRecomposer_androidKt;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewTreeLifecycleOwner;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import kotlin.coroutines.CoroutineContext;
import sun.misc.Unsafe;

/** Actual Compose AAR parent resolver; only Android view bodies are doubles. */
public final class ParentContextChecks {
    private static final Method RESOLVE;
    static {
        try {
            RESOLVE=AbstractComposeView.class.getDeclaredMethod("resolveParentCompositionContext");
            RESOLVE.setAccessible(true);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static CompositionContext resolve(ComposeView view) throws Exception {
        try { return (CompositionContext)RESOLVE.invoke(view); }
        catch(InvocationTargetException failure) {
            if(failure.getCause() instanceof Exception exception) throw exception;
            throw failure;
        }
    }
    private static ComposeView view(ViewGroup parent) throws Exception {
        var field=Unsafe.class.getDeclaredField("theUnsafe");field.setAccessible(true);
        // Real AbstractComposeView/ComposeView methods run on an unconstructed instance so
        // Android UI drawing and default detach-strategy installation are outside this check.
        var view=(ComposeView)((Unsafe)field.get(null)).allocateInstance(ComposeView.class);
        view.parent(parent);
        // Unsafe bypasses field initialization; set the initial attached case explicitly.
        view.fixtureAttached = true;
        ViewTreeLifecycleOwner.set(view,new LifecycleOwner() {
            final Lifecycle lifecycle=new Lifecycle() {
                public void addObserver(LifecycleObserver observer){}
                public void removeObserver(LifecycleObserver observer){}
                public State getCurrentState(){return State.CREATED;}
            };
            public Lifecycle getLifecycle(){return lifecycle;}
        });
        return view;
    }
    public static void check(CoroutineContext context,CompositionContext parentContext) throws Exception {
        var decor=new ViewGroup();var content=new ViewGroup();content.setId(16908290);content.parent(decor);
        var floating=new ViewGroup();floating.parent(content);
        var normal=new ViewGroup();normal.parent(content);
        var view=view(floating);
        int[] windowFactoryCalls={0};
        WindowRecomposerFactory factory=root -> {
            windowFactoryCalls[0]++;
            if(root!=floating)throw new AssertionError("windowRecomposer did not select contentChild");
            // Original Compose lifecycle-aware creation, with an explicit test frame/dispatcher
            // to avoid native Choreographer/Settings; owner lookup and its exception are real.
            return WindowRecomposer_androidKt.createLifecycleAwareWindowRecomposer(root,context,null);
        };
        var original=WindowRecomposerPolicy.INSTANCE.getAndSetFactory(factory);
        try {
            try {resolve(view);throw new AssertionError("Old local-only owner unexpectedly passed");}
            catch(IllegalStateException expected) {
                if(!expected.getMessage().contains("ViewTreeLifecycleOwner"))throw expected;
            }
            if(windowFactoryCalls[0]!=1)throw new AssertionError("Old path did not use window factory");
            view.fixtureAttached = false;
            view.setParentCompositionContext(parentContext);
            if (resolve(view) != parentContext || view.isAttachedToWindow())
                throw new AssertionError("Explicit parent did not resolve before window attachment");
            view.fixtureAttached = true;
            if(resolve(view)!=parentContext)throw new AssertionError("Explicit parentContext unused");
            for(int i=0;i<20;i++) {
                view.parent(null);view.parent(normal);
                if(resolve(view)!=parentContext)throw new AssertionError("Normal reparent changed engine");
                view.parent(null);view.parent(floating);
                if(resolve(view)!=parentContext)throw new AssertionError("Floating reparent changed engine");
            }
            if(windowFactoryCalls[0]!=1)throw new AssertionError("Explicit parent still looked up window engine");
            if(decor.tagCount()!=0||content.tagCount()!=0||floating.tagCount()!=0||normal.tagCount()!=0)
                throw new AssertionError("Host root/container tags were changed");
            System.out.println("PASS original Compose1.12.1 default parent resolver fails without contentChild owner; explicit session Recomposer selected through 20 reparent pairs, zero host root tag changes");
        } finally {WindowRecomposerPolicy.INSTANCE.setFactory(original);}
    }
}
