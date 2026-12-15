package com.nice.mm.runtime;
import static com.nice.mm.runtime.CustomAvatarChecks.*;
import android.app.Notification;
import android.app.NotificationManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.roundavatar.RoundAvatarFeature;
import com.nice.mm.runtime.host.roundavatar.RoundAvatarBitmaps;
import java.lang.ref.Reference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
/** Runs real installers/registry/managers; native chain, pixels and OS notifications are explicit doubles. */
public final class RoundAvatarChecks {
    static final String ROUND = RoundAvatarSettings.ID;
    static final class Both implements AutoCloseable {
        final Run custom = new Run();
        FeatureContext feature;
        final List<RoundAvatarBitmaps> owners = new ArrayList<>();
        Both() throws Exception {
            custom.registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(ROUND)).findFirst().orElseThrow(), c -> {
                feature = c; RoundAvatarFeature.install(c, APP); owners.add((RoundAvatarBitmaps)owned(c, RoundAvatarBitmaps.class));
            });
        }
        void round(boolean on) throws Exception { custom.values.put(RoundAvatarSettings.ENABLED.id(), on); custom.flush(); }
        void releaseAliases() throws Exception {
            for (RoundAvatarBitmaps owner : owners) for (Object ref : (Collection<?>)field(owner,"published")) ((Reference<?>)ref).clear();
            custom.releaseFixtureAliases();
        }
        void healthy() { check("ENABLED".equals(custom.registry.states().get(ROUND)), "round independently enabled"); custom.healthyDisabled(); }
        public void close() throws Exception {
            failAt = -1; failUnhook = null;
            custom.values.put(RoundAvatarSettings.ENABLED.id(),false);custom.values.put(CustomFriendAvatarSettings.ENABLED.id(),false);
            custom.flush(); releaseAliases(); custom.flush(); custom.close();
        }
    }
    static void admission() throws Exception {
        check(!MODERN || !ENV.supports(HostCapability.LEGACY_CONTRACTS), "modern avatar must not borrow legacy admission");
        for (var missing : List.of(HostCapability.DEX, HostCapability.DIRECTORY,
                HostCapability.ROUND_AVATAR, HostCapability.CUSTOM_FRIEND_AVATAR)) {
            try (Both both = new Both()) {
                Run run = both.custom;
                run.values.put(CustomFriendAvatarSettings.ENABLED.id(),true);
                run.values.put(RoundAvatarSettings.ENABLED.id(),true);
                var remaining = EnumSet.copyOf(ENV.capabilities());
                check(remaining.remove(missing), "missing published avatar prerequisite " + PROFILE + ":" + missing);
                run.registry.apply(run.values, new FeatureEnvironment(PROFILE,remaining));
                boolean customBlocked = missing != HostCapability.ROUND_AVATAR;
                boolean roundBlocked = missing == HostCapability.DEX || missing == HostCapability.ROUND_AVATAR;
                check(run.registry.featureStatuses().get(ID).missingRequired().equals(customBlocked ? Set.of(missing) : Set.of()), "exact custom gate");
                check(run.registry.featureStatuses().get(ROUND).missingRequired().equals(roundBlocked ? Set.of(missing) : Set.of()), "exact round gate");
                check(HOOKS.size() == (customBlocked ? (roundBlocked ? 0 : 7) : 12), "only admitted owner may install");
                check((run.feature == null) == customBlocked && (both.feature == null) == roundBlocked, "blocked before installer");
                run.flush(); both.healthy(); run.healthy();
                check(HOOKS.size()==14 && budget(run.services,"cacheBytes")==85L*1024*1024,"real two-owner budget");
                var unknown = new FeatureEnvironment(HostProfile.UNKNOWN, ENV.capabilities());
                for (int pass=0; pass<3; pass++) {run.registry.apply(run.values,unknown); run.settle();}
                check(HOOKS.isEmpty() && budget(run.services,"cacheBytes")==0 && budget(run.services,"capabilityLeases")==0,"identity loss releases both owners");
                check("UNSUPPORTED".equals(run.registry.states().get(ID)) && "UNSUPPORTED".equals(run.registry.states().get(ROUND)),"unknown rejects all grants");
                run.flush(); both.healthy(); run.healthy();
            }
        }
        System.out.println("PASS " + PROFILE + " exact avatar requirements, independent refusal, identity loss and 85MiB recovery");
    }
    static void radius() throws Throwable {
        try (Both both = new Both()) {
            both.custom.flush();check(HOOKS.isEmpty(),"default off");both.round(true);both.healthy();check(HOOKS.size()==7,"three native and four notification targets");
            for (int percent : new int[]{10,25,50}) {
                both.custom.values.put(RoundAvatarSettings.RADIUS_PERCENT.id(),percent);both.custom.flush();both.healthy();
                float desired=percent/100f;
                invoke(legacy(),null,new Object[]{image(),"friend",.06f,false},true,1,a->{check(a[2].equals(desired)&&a[3].equals(false),"legacy radius/force");return null;});
                var scope=new com.tencent.mm.sdk.coroutines.LifecycleScope();var d=constructor().newInstance(scope,"friend",.06f,false,null,15,null);
                invoke(constructor(),d,new Object[]{scope,"friend",.06f,false,null,15,null},true,1,a->{check(a[2].equals(desired)&&a[5].equals(11),"constructor mask clears only bit 4");return null;});
                invoke(rebind(),null,new Object[]{d,scope,"friend",.06f,false,null,15,null},false,1,a->{check(a[3].equals(desired)&&a[6].equals(11),"modify argument and last int mask");return null;});
            }
            RuntimeException failure=new RuntimeException("native marker");
            try { invoke(legacy(),null,new Object[]{image(),"x",.1f,false},true,1,a->{throw failure;}); throw new AssertionError("native exception swallowed"); }
            catch(RuntimeException expected){check(expected==failure,"host exception identity");}
            both.round(false);check(HOOKS.isEmpty(),"physical hooks released");
            invoke(legacy(),null,new Object[]{image(),"friend",.06f,false},true,1,a->{check(a[2].equals(.06f),"disabled preserves native argument");return null;});
        }
        System.out.println("PASS round source: 10/25/50 percent, both worker argument/mask paths, main/worker thread, native once/exception and default-off close");
    }
    static void notifications() throws Throwable {
        try(Both both=new Both()) {
            both.round(true);Method bitmap=Notification.Builder.class.getMethod("setLargeIcon",Bitmap.class);
            Method icon=Notification.Builder.class.getMethod("setLargeIcon",Icon.class);Bitmap source=new Bitmap(120,80,0);Bitmap[] shaped={null};
            int count=Canvas.radii.size();
            invoke(bitmap,new Notification.Builder(APP),new Object[]{source},true,1,a->{shaped[0]=(Bitmap)a[0];return null;});
            check(shaped[0]!=source&&!source.isRecycled()&&Canvas.radii.get(count).equals(40f),"min dimension shader radius and no source recycle");
            invoke(bitmap,new Notification.Builder(APP),new Object[]{shaped[0]},true,1,a->{check(a[0]==shaped[0],"repeat builder original/cache hit");return null;});
            invoke(icon,new Notification.Builder(APP),new Object[]{Icon.createWithBitmap(source)},false,1,a->{check(((Icon)a[0]).getBitmap()==shaped[0],"Icon source cache reuse");return null;});
            Icon resource=new Icon();invoke(icon,new Notification.Builder(APP),new Object[]{resource},false,1,a->{check(a[0]==resource,"nonbitmap icon unchanged");return null;});
            for(Method post:List.of(NotificationManager.class.getMethod("notify",int.class,Notification.class),NotificationManager.class.getMethod("notify",String.class,int.class,Notification.class))) {
                Notification n=new Notification();n.largeIcon=source;n.mLargeIcon=Icon.createWithBitmap(source);n.extras.putParcelable(Notification.EXTRA_LARGE_ICON,n.mLargeIcon);
                Object[] args=post.getParameterCount()==2?new Object[]{1,n}:new Object[]{"tag",1,n};
                invoke(post,new NotificationManager(),args,false,1,a->{Notification sent=(Notification)a[a.length-1];check(sent==n&&sent.largeIcon==shaped[0],"source synchronous notification identity");check(sent.mLargeIcon.getBitmap()==shaped[0]&&sent.extras.get(Notification.EXTRA_LARGE_ICON)==sent.mLargeIcon,"proven primary/extras alias consistency");return null;});
            }
            Bitmap other=new Bitmap(60,60,0);Notification distinct=new Notification();distinct.largeIcon=source;distinct.mLargeIcon=Icon.createWithBitmap(other);
            invoke(NotificationManager.class.getMethod("notify",int.class,Notification.class),new NotificationManager(),new Object[]{1,distinct},false,1,a->{check(distinct.mLargeIcon.getBitmap()==other,"unrelated primary icon not overwritten");return null;});
            both.round(false);check(budget(both.custom.services,"cacheBytes")>=RoundAvatarSettings.STATE_BYTES,"live host outputs remain charged on close");
            both.round(true);check(!"ENABLED".equals(both.custom.registry.states().get(ROUND)),"retired bitmap debt cannot be bypassed");
            both.round(false);both.releaseAliases();both.custom.flush();both.custom.errors.clear();both.round(true);both.healthy();
        }
        System.out.println("PASS bitmap/Icon and both notify signatures, cache reuse, original non-recycle, exact alias consistency/unrelated protection, retired output debt and reopen");
    }
    static void coexist() throws Throwable {
        for(boolean roundFirst:new boolean[]{false,true})for(boolean roundClosesFirst:new boolean[]{false,true})try(Both both=new Both()) {
            if(roundFirst){both.round(true);both.custom.enable(true);}else{both.custom.enable(true);both.round(true);}
            both.healthy();both.custom.healthy();check(HOOKS.size()==14,"12+7 minus five shared targets");
            for(int cycle=0;cycle<20;cycle++) {
                var view=image();bind(both.custom,view,"friend",.1f,a->{check(a[2].equals(.5f),"shape visible to custom/native");return null;});
                both.custom.settle();check(view.getDrawable()!=view.nativeImage,"custom image remains active");
                Notification n=new Notification();n.largeIcon=new Bitmap(40,40,0);var item=new com.tencent.mm.booter.notification.NotificationItem();item.h="friend";item.f=n;
                invoke(item.getClass().getMethod("a",android.content.Context.class),item,new Object[]{APP},false,1,a->null);
                invoke(NotificationManager.class.getMethod("notify",int.class,Notification.class),new NotificationManager(),new Object[]{1,n},false,1,a->{Notification sent=(Notification)a[1];check(sent!=n&&sent.largeIcon!=n.largeIcon,"custom clone survives final shape");check(sent.mLargeIcon.getBitmap()==sent.largeIcon,"custom final primary icon is rounded");return null;});
                if(roundClosesFirst){both.round(false);check(HOOKS.size()==12,"custom survives round disable");both.custom.enable(false);}else{both.custom.enable(false);check(HOOKS.size()==7,"round survives custom disable");both.round(false);}
                both.releaseAliases();both.custom.flush();both.custom.errors.clear();
                if(cycle<19){if(roundFirst){both.round(true);both.custom.enable(true);}else{both.custom.enable(true);both.round(true);}}
            }
        }
        System.out.println("PASS two real avatar installers, four enable/close orders, 80 cycles, shared five targets/native once, custom image and notification preservation");
    }
    static void configurationTransitions() throws Throwable {
        try (Both both = new Both()) {
            both.custom.enable(true);
            var owner = both.custom.image();
            var customGeneration = both.custom.feature;
            Bitmap nativeShape = owner.bitmap(REFERENCE, .1f, 0, 0);
            check(nativeShape != null, "custom native-radius preparation");
            owner.bitmap(REFERENCE, .1f, 48, 48);
            both.custom.settle();
            Bitmap desktop = owner.bitmap(REFERENCE, .1f, 48, 48);
            check(desktop != null, "desktop native-radius cache ready");
            both.round(true);
            AutoCloseable oldLease = (AutoCloseable) owned(both.feature,
                Class.forName("com.nice.mm.runtime.host.avatar.AvatarShapeState$Lease"));
            owner.bitmap(REFERENCE, .1f, 0, 0);
            both.custom.settle();
            Bitmap circle = owner.bitmap(REFERENCE, .1f, 0, 0);
            check(circle != null && circle != nativeShape, "shape enable chooses a distinct factor cache key");
            for (int percent : new int[]{25, 50}) {
                both.custom.values.put(RoundAvatarSettings.RADIUS_PERCENT.id(), percent);
                both.custom.flush();
                both.healthy(); both.custom.healthy();
                check(both.custom.feature == customGeneration && both.custom.image() == owner,
                    "round configuration does not reinstall or close custom owner");
                owner.bitmap(REFERENCE, .1f, 0, 0);
                both.custom.settle();
                Bitmap current = owner.bitmap(REFERENCE, .1f, 0, 0);
                check(current != null && current != nativeShape, "round configuration cache lookup remains independent");
                check(percent != 25 || current != circle, "changed radius cannot reuse old circle entry");
                check(percent != 50 || current == circle, "same radius returns correct existing entry");
                check(owner.bitmap(REFERENCE, .1f, 48, 48) == desktop, "desktop path is not re-rounded");
            }
            oldLease.close();
            check(owner.bitmap(REFERENCE, .1f, 0, 0) == circle, "old lease close cannot clear current shape generation");
            both.round(false); both.custom.healthy();
            check(owner.bitmap(REFERENCE, .1f, 0, 0) == nativeShape, "shape disable restores native radius key");
            check(owner.bitmap(REFERENCE, .1f, 48, 48) == desktop, "desktop identity preserved through shape toggle");
        }
        System.out.println("PASS actual custom image owner: shape/config cache-key transitions, no peer reinstall, desktop exclusion and late lease close isolation");
    }
    static void reverseFailures() throws Throwable {
        for(boolean existingRound:new boolean[]{false,true})for(int position=1;position<=(existingRound?7:2);position++)try(Both both=new Both()) {
            if(existingRound)both.round(true);else both.custom.enable(true);
            failAt=attempts+position;
            both.custom.values.put(existingRound?CustomFriendAvatarSettings.ENABLED.id():RoundAvatarSettings.ENABLED.id(),true);
            both.custom.registry.apply(both.custom.values,ENV);both.custom.settle();
            failAt=-1;
            check(!both.custom.errors.isEmpty(),"new physical position refused");
            check(HOOKS.size()==(existingRound?7:12),"failed peer never removes healthy owner: round="+existingRound+" pos="+position+" hooks="+HOOKS.size());
            invoke(legacy(),null,new Object[]{image(),"friend",.1f,false},true,1,a->{check(a[2].equals(existingRound?.5f:.1f),"surviving owner still functional");return null;});
            if(existingRound)both.custom.enable(false);else both.round(false);
            both.custom.errors.clear();
        }
        System.out.println("PASS both real-installer directions, 7/2 peer physical-install failures, healthy owner resource and native argument preservation");
    }
    static void refusalAndRollback() throws Throwable {
        for(int position=1;position<=7;position++)try(Both both=new Both()) {
            attempts=0;failAt=position;both.custom.values.put(RoundAvatarSettings.ENABLED.id(),true);
            both.custom.registry.apply(both.custom.values,ENV);both.custom.settle();failAt=-1;
            check(!both.custom.errors.isEmpty()&&HOOKS.isEmpty(),"partial round install rollback "+position);
            both.round(false);both.custom.errors.clear();both.round(true);both.healthy();
        }
        try(Both both=new Both()) {
            both.round(true);failUnhook=legacy();both.round(false);check(HOOKS.containsKey(legacy()),"failed shared unhook retained");
            long held=budget(both.custom.services,"handles");check(held>0,"failed cleanup charge");failUnhook=null;both.custom.flush();check(HOOKS.isEmpty(),"explicit cleanup retry");
        }
        try(Both both=new Both()) {
            var bytes=both.custom.services.<String,Object>cache(ROUND);bytes.put("occupied",new Object(),RoundAvatarSettings.STATE_BYTES);
            both.round(true);check(!both.custom.errors.isEmpty()&&HOOKS.isEmpty(),"occupied declared capacity denies before hooks");bytes.close();both.round(false);both.custom.errors.clear();both.round(true);both.healthy();
        }
        try(Both both=new Both()) {
            both.round(true);var owner=both.owners.get(0);Bitmap source=new Bitmap(1024,1024,0);
            // Eight distinct 4MiB outputs reach 32MiB; next output must not evict or recycle any host alias.
            var held = new ArrayList<Bitmap>();
            for(int i=0;i<8;i++){Bitmap s=new Bitmap(1024,1024,0);Bitmap output=owner.round(s,.5f);check(output!=s,"admit exact byte boundary "+i);held.add(output);}
            check(owner.round(source,.5f)==source,"byte over-limit native fallback");
            both.round(false);both.releaseAliases();both.custom.flush();both.custom.errors.clear();both.round(true);both.healthy();owner=both.owners.get(both.owners.size()-1);
            for(int i=0;i<256;i++){Bitmap s=new Bitmap(1,1,0);Bitmap output=owner.round(s,.5f);check(output!=s,"admit exact count boundary");held.add(output);}
            Bitmap extra=new Bitmap(1,1,0);check(owner.round(extra,.5f)==extra,"257th publication rejected");
            Reference.reachabilityFence(held); // Exact boundary must not depend on JVM GC timing.
            var target=legacy();var stale=HOOKS.get(target);both.round(false);
            check(owner.round(extra,.5f)==extra,"retired processor does no writes");
            HOOKS.put(target,stale); // Retain only to inject a genuinely late native callback after unhook.
            try { invoke(target,null,new Object[]{image(),"late",.08f,false},true,1,a->{check(a[2].equals(.08f),"late generation cannot rewrite native arguments");return null;}); }
            finally { HOOKS.remove(target,stale); }
        }
        check(!SharedAvatarTargets.accepts(legacy(),"script_plugins"),"unreviewed owner denied");
        check(!SharedAvatarTargets.accepts(draw(),ROUND),"unreviewed avatar draw denied");
        System.out.println("PASS seven partial failures, shared unhook charge/retry, weighted refusal, exact32MiB/256 publication limits and retired processor pass-through; no real GC/performance claim");
    }
    public static void main(String[] args) throws Throwable { admission();radius();notifications();coexist();configurationTransitions();reverseFailures();refusalAndRollback(); }
}
