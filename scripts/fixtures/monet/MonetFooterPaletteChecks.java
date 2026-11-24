package com.nice.mm.runtime.host.monet;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import java.lang.reflect.Field;
import java.util.List;

/** Actual owner with explicit JVM renderer doubles, not HWUI pixels or ART Hook evidence. */
public final class MonetFooterPaletteChecks {
    private static void check(boolean value, String reason) { MonetRuntimeChecks.check(value, reason); }
    private static void field(Object object, String name, Object value) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); field.set(object, value);
    }
    private static MonetPalette configure(MonetRuntimeChecks.Case c, boolean night) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), night ? MonetSettings.DARK : MonetSettings.LIGHT);
        return MonetPalette.custom(MonetPalette.parseSeed("#6750A4"), night);
    }
    private static View input(com.tencent.mm.pluginsdk.ui.chat.ChatFooter footer, Drawable drawable) {
        View input = new android.widget.LinearLayout(footer.getContext()); input.setId(0x7f0a1c39);
        input.setBackground(drawable); footer.addView(input); return input;
    }
    private static int blend(int base, int foreground, int amount) {
        int rgb=0;
        for(int shift=0;shift<24;shift+=8) rgb|=(((100-amount)*(base>>>shift&255)+amount*(foreground>>>shift&255)+50)/100)<<shift;
        return rgb;
    }
    private static void inputAndPress() throws Throwable {
        for(boolean night:List.of(false,true)) try(var c=new MonetRuntimeChecks.Case()) {
            MonetPalette palette=configure(c,night);
            c.app.resume(c.activity);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity); c.root.addView(footer);
            var inputPanel=new e0.v1(c.activity); inputPanel.c.setColor(night?0xff292929:0xffffffff);
            inputPanel.d.setColor(night?0x0dffffff:0x14000000);
            View input=input(footer,inputPanel);
            int originalStroke=inputPanel.d.getColor(), originalFill=inputPanel.c.getColor();
            for(int cycle=0;cycle<24;cycle++) {
                c.enable();
                check((inputPanel.c.getColor()&0xffffff)==(palette.color(MonetPalette.Role.SURFACE)&0xffffff),"v1 input uses shared SURFACE in light/dark");
                check(inputPanel.d.getColor()==originalStroke,"v1 keeps native stroke, including alpha");
                for(boolean round:List.of(false,true)) for(boolean pressed:List.of(false,true)) {
                    var panel=new nt5.p4(c.activity,pressed,round);
                    if(night) { field(panel,"d",0xff292929); field(panel,"e",0xff222222);field(panel,"f",0x1affffff);field(panel,"o",0xff2c2c2c);field(panel,"p",0x1affffff); }
                    panel.setBounds(new Rect(0,0,240,48));
                    int nativeAlpha=panel.g.getAlpha(),stroke=panel.h.getColor(), shadow=panel.q;
                    Drawable background=!round&&!pressed?new LayerDrawable(new Drawable[]{panel,new nt5.j0(c.activity)}):panel;
                    footer.button.setBackground(background); c.pump();
                    int rgb=pressed&&night?palette.color(MonetPalette.Role.ON_SURFACE)&0xffffff
                            :blend(palette.color(MonetPalette.Role.SURFACE),palette.color(MonetPalette.Role.ON_SURFACE),pressed?10:0);
                    int actual=round?(pressed?panel.p:panel.o):pressed?panel.f:panel.d;
                    check((actual&0xffffff)==rgb,"voice normal/press uses accurate surface pair, round="+round+" pressed="+pressed+" dark="+night);
                    check(panel.g.getAlpha()==nativeAlpha,"rebuilding fill does not override original native alpha");
                    check(panel.h.getColor()==stroke&&panel.q==shadow,"p4 native stroke/shadow unchanged");
                    footer.button.setBackground(new android.graphics.drawable.ColorDrawable(0xff123456)); c.pump();
                    check(panel.d==(night?0xff292929:0xffe5e5e5)&&panel.f==(night?0x1affffff:0xffe5e5e5),"mode replacement restores old self-drawn fields");
                }
                c.disable();
                check(inputPanel.c.getColor()==originalFill&&inputPanel.d.getColor()==originalStroke,"input close restores exact source fill/stroke");
            }
        }
        System.out.println("PASS footer light/dark, 24 enable/close cycles, four native p4 branch modes, input fill/stroke and old background replacement");
    }
    private static void alpha() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new nt5.p4(c.activity,true,true);panel.setBounds(new Rect(0,0,240,48));panel.setAlpha(67);
            var inputPanel=new e0.v1(c.activity);inputPanel.setAlpha(83);input(footer,inputPanel);
            footer.button.setBackground(panel);c.enable();
            check(panel.g.getAlpha()==67&&panel.h.getAlpha()==67,"p4 bounds rebuild preserves native animation alpha");
            check(inputPanel.c.getAlpha()==83&&inputPanel.d.getAlpha()==83,"v1 fill color preserves native animation alpha");
            panel.setAlpha(109);inputPanel.setAlpha(127);c.disable();
            check(panel.g.getAlpha()==109&&panel.h.getAlpha()==109,"p4 close keeps later native alpha");
            check(inputPanel.c.getAlpha()==127&&inputPanel.d.getAlpha()==127,"v1 close keeps later native alpha");
        }
        System.out.println("PASS footer Paint.setColor realistic ARGB, native animation alpha and latest-alpha close");
    }
    private static void unknown() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new nt5.p4(c.activity,true,false);field(panel,"f",0xff345678);panel.setBounds(new Rect(0,0,240,48));footer.button.setBackground(panel);
            var foreign=new e0.v1(c.activity);foreign.c.setColor(0xff345678);input(footer,foreign);
            var gray=new e0.v1(c.activity);gray.c.setColor(0xff555555);input(footer,gray);
            var grayButton=new nt5.p4(c.activity,true,false);field(grayButton,"f",0xff555555);grayButton.setBounds(new Rect(0,0,240,48));View grayView=input(footer,grayButton);grayView.setId(0x7f0a7199);
            var tintPanel=new e0.v1(c.activity);View tinted=input(footer,tintPanel);tinted.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff345678));
            var filtered=new e0.v1(c.activity);var filter=new PorterDuffColorFilter(0xff345678,PorterDuff.Mode.SRC_ATOP);filtered.setColorFilter(filter);input(footer,filtered);
            var wrongId=new e0.v1(c.activity);View other=input(footer,wrongId);other.setId(77);
            var wrongType=new e0.v1(c.activity);View plain=new View(c.activity);plain.setId(0x7f0a1c39);plain.setBackground(wrongType);footer.addView(plain);
            c.enable();
            check(panel.f==0xff345678&&foreign.c.getColor()==0xff345678&&gray.c.getColor()==0xff555555&&grayButton.f==0xff555555,"custom non-neutral and neutral-gray fills unchanged");
            check(tintPanel.c.getColor()==0xffffffff&&filtered.c.getColor()==0xffffffff&&filtered.c.getColorFilter()==filter&&wrongId.c.getColor()==0xffffffff&&wrongType.c.getColor()==0xffffffff,"tint/filter/unknown ID/type remain native");
            c.disable();
        }
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new e0.v1(c.activity);input(footer,panel);c.enable();panel.c.setColor(0xff345678);c.disable();
            check(panel.c.getColor()==0xff345678,"input comparison restore preserves later native/custom writes");
        }
        System.out.println("PASS footer unknown fills/IDs, native tint/filter and compare-restore isolation");
    }
    private static void sameViewModes() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var original=new e0.v1(c.activity);View view=input(footer,original);c.enable();
            for(int cycle=0;cycle<24;cycle++) {
                var voice=new nt5.p4(c.activity,true,false);voice.setBounds(new Rect(0,0,240,48));
                view.setId(0x7f0a7199);view.setBackground(voice);c.pump();
                check(original.c.getColor()==0xffffffff,"same View invalid ID/type switch restores previous input snapshot");
                check(voice.f==0xffe5e5e5,"LinearLayout cannot impersonate p6x Button even with exact ID and p4");
                view.setId(0x7f0a1c39);view.setBackground(original);c.pump();
                check(voice.f==0xffe5e5e5,"same View type switch restores previous p4 snapshot before input owns charge");
                check(original.c.getColor()!=0xffffffff,"same View input mode reclaims its single native charge");
            }
            c.disable();check(original.c.getColor()==0xffffffff,"same View final close restores native fill");
        }
        System.out.println("PASS 24 same-View p4/v1 ID switches, mutually exclusive paid snapshots and final close");
    }
    private static final class FailurePaint extends Paint {
        boolean fail;
        @Override public void setColor(int value) { if(fail) throw new IllegalStateException("footer fill fixture failure"); super.setColor(value); }
    }
    private static void quotaAndFailure() throws Throwable {
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);c.enable();
            long available=c.resources.definition.budget().cacheBytes()-c.resources.cacheBytes.used();
            var pressure=c.resources.cacheBytes.reserve(MonetSettings.ID,available);
            var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new e0.v1(c.activity);View input=input(footer,panel);c.pump();
            check(panel.c.getColor()==0xffffffff&&input.tags()==0,"full shared 4MiB refuses new footer input before native fill ownership");
            pressure.close();input.setBackground(panel);c.pump();
            check(panel.c.getColor()!=0xffffffff,"later genuine background event admits input after budget pressure releases");
            c.disable();check(panel.c.getColor()==0xffffffff,"post-pressure close restores native fill");
        }
        try(var c=new MonetRuntimeChecks.Case()) {
            configure(c,false);c.app.resume(c.activity);var footer=new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);c.root.addView(footer);
            var panel=new e0.v1(c.activity);var fill=new FailurePaint();fill.setColor(0xffffffff);field(panel,"c",fill);input(footer,panel);c.enable();
            check(fill.getColor()!=0xffffffff,"failure case owns input RGB first");
            fill.fail=true;c.disable();
            long retained=c.resources.owned.used();int failedColor=fill.getColor();
            fill.fail=false;c.disable();check(fill.getColor()==0xffffffff,"later lifecycle retries failed input restore");
            check(retained>0&&failedColor!=0xffffffff,"failed input compare-restore retains owner and snapshot: owned="+retained+" color="+Integer.toHexString(failedColor));
        }
        System.out.println("PASS shared 4MiB admission denial, later native retry, failed input close retains paid snapshot and lifecycle recovery");
    }
    public static void main(String[] args) throws Throwable {
        if(args.length==0||args[0].equals("pair"))inputAndPress();
        if(args.length==0||args[0].equals("alpha"))alpha();
        if(args.length==0||args[0].equals("unknown")) { unknown(); sameViewModes(); }
        if(args.length==0||args[0].equals("quota"))quotaAndFailure();
    }
}
