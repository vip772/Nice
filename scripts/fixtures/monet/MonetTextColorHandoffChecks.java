package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.os.Looper;
import android.widget.TextView;
import java.lang.reflect.InvocationTargetException;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.*;

/** Production Monet handoff endpoints with an explicit text owner; not a device/pixel test. */
public final class MonetTextColorHandoffChecks {
    private static void onMain(Runnable action) {
        check(Looper.myLooper()==Looper.getMainLooper(),"test on main looper");action.run();
    }
    private static final int CUSTOM = 0xff315579;
    private static void endpoint(String name, TextView view) {
        try { MonetServices.class.getMethod(name, android.view.View.class).invoke(null, view); }
        catch (InvocationTargetException e) { throw new AssertionError(e.getCause()); }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    public static void run() throws Throwable {
        for (boolean monetFirst : new boolean[]{false,true})
            for (boolean monetClosesFirst : new boolean[]{false,true})
                for (int cycle=0;cycle<20;cycle++) try (Case c = new Case()) {
                    TextView view = new TextView(c.activity);
                    view.setTextColor(0xff000000); view.setLinkTextColor(0xff576b95);
                    c.root.addView(view); c.app.resume(c.activity);
                    if (monetFirst) { c.enable(); check(text(view)!=0xff000000,"normal Monet control is mapped"); }
                    ColorStateList[] baseline = new ColorStateList[2];
                    onMain(() -> {
                        endpoint("releaseForeground",view);
                        baseline[0]=view.getTextColors(); baseline[1]=view.getLinkTextColors();
                        check(baseline[0].getDefaultColor()==0xff000000,"handoff captures native, not Monet baseline");
                        MonetUiTheme.protectForeground(view,true);
                        view.setTextColor(CUSTOM); view.setLinkTextColor(CUSTOM);
                    });
                    if (!monetFirst) c.enable();
                    c.pump(); check(text(view)==CUSTOM && view.getLinkTextColors().getDefaultColor()==CUSTOM,
                            "Monet enable/repaint cannot overwrite explicit text/link");
                    if(monetClosesFirst) { c.disable();check(text(view)==CUSTOM,"Monet close preserves explicit owner"); }
                    onMain(() -> {
                        view.setTextColor(baseline[0]); view.setLinkTextColor(baseline[1]);
                        MonetUiTheme.protectForeground(view,false); endpoint("refreshForeground",view);
                    });
                    c.pump();
                    if(!monetClosesFirst) {
                        check(text(view)!=0xff000000,"explicit close rejoins existing Monet queue");c.disable();
                    }
                    check(text(view)==0xff000000,"last close restores native text baseline");
                    check(view.getLinkTextColors().getDefaultColor()==0xff576b95,"native link baseline restored");
                    check(c.resources.errors.isEmpty(),"handoff has no errors");
                }
        try(Case c=new Case()) {
            TextView view=new TextView(c.activity);view.setTextColor(0xff000000);c.root.addView(view);
            c.app.resume(c.activity);c.enable();
            onMain(() -> {
                view.failText=true;
                try { endpoint("releaseForeground",view);throw new AssertionError("restore must fail"); }
                catch(AssertionError expected){check(expected.getCause() instanceof IllegalStateException,"actual setter failure surfaced");}
                finally{view.failText=false;}
                endpoint("releaseForeground",view);
                check(text(view)==0xff000000,"failed handoff retains debt for retry");
                endpoint("refreshForeground",view);
            });
            c.pump();c.disable();check(text(view)==0xff000000,"retry and close preserve original");
        }
        System.out.println("PASS production Monet foreground handoff: 80 enable/close order cycles, explicit text/link protection, rejoin and failed setter retry; renderer tested separately");
    }
    public static void main(String[] args) throws Throwable { run(); }
}
