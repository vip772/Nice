package com.nice.mm.runtime;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOverlay;
import android.widget.FrameLayout;
import com.nice.mm.runtime.host.floating.FloatingFooterShadow;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Production Drawable ownership and drawing commands; explicit JVM Canvas/View/overlay bodies, not pixels. */
public final class FloatingFooterShadowChecks {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void near(float value, float expected, String message) {
        check(Math.abs(value - expected) < .001f, message + ": " + value + " != " + expected);
    }
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    private static void main(Action action) throws Exception {
        Throwable[] error = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable next) { error[0] = next; } });
        if (error[0] instanceof Exception next) throw next;
        if (error[0] instanceof Error next) throw next;
    }
    private static void rejected(Action action, Class<? extends Throwable> type, String message) throws Exception {
        try { action.run(); }
        catch (Throwable error) { check(type.isInstance(error), message + ": wrong failure " + error); return; }
        throw new AssertionError(message + ": expected failure");
    }
    private static Object field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) try {
            Field value = type.getDeclaredField(name); value.setAccessible(true); return value.get(owner);
        } catch (NoSuchFieldException ignored) { }
        throw new NoSuchFieldException(name);
    }
    private static void flag(ViewOverlay overlay, String name, boolean value) throws Exception {
        Field flag = ViewOverlay.class.getDeclaredField(name); flag.setAccessible(true); flag.setBoolean(overlay, value);
    }
    @SuppressWarnings("unchecked") private static Set<Drawable> contents(ViewGroup parent) throws Exception {
        return (Set<Drawable>) field(parent.getOverlay(), "drawables");
    }
    private static final class Invalidations implements Drawable.Callback {
        int count;
        public void invalidateDrawable(Drawable ignored) { count++; }
        public void scheduleDrawable(Drawable ignored, Runnable action, long at) { throw new AssertionError("Shadow must not schedule work"); }
        public void unscheduleDrawable(Drawable ignored, Runnable action) { }
    }
    private record Ring(float left, float top, float right, float bottom, float rx, float ry, int alpha) {
        boolean contains(float x, float y) {
            if (x < left || x >= right || y < top || y >= bottom) return false;
            float radius = Math.min(rx, Math.min(right - left, bottom - top) / 2f);
            float dx = Math.max(Math.max(left + radius - x, x - (right - radius)), 0f);
            float dy = Math.max(Math.max(top + radius - y, y - (bottom - radius)), 0f);
            return dx * dx + dy * dy <= radius * radius;
        }
    }
    private static final class Commands extends Canvas {
        int saves, restores, clips, rectClips, throwAt = -1;
        float left, top, right, bottom, outerLeft, outerTop, outerRight, outerBottom;
        Rect damage;
        @Override public boolean getClipBounds(Rect out) {
            if (damage == null) return super.getClipBounds(out);
            out.left = damage.left; out.top = damage.top; out.right = damage.right; out.bottom = damage.bottom;
            return out.left < out.right && out.top < out.bottom;
        }
        Ring fill;
        final List<Ring> rings = new ArrayList<>();
        @Override public int save() { saves++; return saves; }
        @Override public boolean clipRect(float l, float t, float r, float b) {
            rectClips++; outerLeft=l; outerTop=t; outerRight=r; outerBottom=b; return l<r && t<b;
        }
        @Override public boolean clipOutPath(Path path) {
            clips++; left = path.rect.left; top = path.rect.top; right = path.rect.right; bottom = path.rect.bottom;
            fill = new Ring(left, top, right, bottom, path.radius, path.radius, 255);
            return true;
        }
        @Override public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {
            check(clips == 1, "The rounded card fill is excluded before every layer");
            if (rings.size() == throwAt) throw new IllegalStateException("Explicit drawing failure fixture");
            rings.add(new Ring(rect.left, rect.top, rect.right, rect.bottom, rx, ry, paint.getAlpha()));
        }
        @Override public void restoreToCount(int count) { restores++; check(count == saves, "Restore exact Canvas save boundary"); }
        int coverage(float x, float y) {
            if (rectClips > 0 && (x < outerLeft || x >= outerRight || y < outerTop || y >= outerBottom)) return 0;
            if (fill != null && fill.contains(x, y)) return 0;
            int value = 0;
            for (Ring ring : rings) if (ring.contains(x, y)) value += ring.alpha;
            return value;
        }
    }
    private static final class GuardedCard extends View {
        boolean refuseReads; int parentReads;
        GuardedCard(Activity activity) { super(activity); }
        private void reading() { if (refuseReads) throw new AssertionError("draw must use cached geometry, not access the View"); }
        @Override public android.view.ViewParent getParent() { reading(); parentReads++; return super.getParent(); }
        @Override public int getWidth() { reading(); return super.getWidth(); }
        @Override public int getHeight() { reading(); return super.getHeight(); }
        @Override public float getAlpha() { reading(); return super.getAlpha(); }
    }
    private static final class Tree {
        final Activity activity = new Activity();
        final FrameLayout host = new FrameLayout(activity);
        final GuardedCard card = new GuardedCard(activity);
        Tree() {
            ((ViewGroup) activity.getWindow().getDecorView()).addView(host, new FrameLayout.LayoutParams(400, 500));
            host.layout(0, 0, 400, 500);
            host.addView(card, new FrameLayout.LayoutParams(200, 100));
            card.layout(20, 40, 220, 140);
        }
    }
    private static Commands draw(FloatingFooterShadow shadow) {
        Commands commands = new Commands(); shadow.draw(commands); return commands;
    }
    private static void clippedInputRedraw() {
        Tree tree = new Tree();
        var shadow = new FloatingFooterShadow();
        shadow.update(tree.card, tree.host, 24f, 8f);
        Commands text = new Commands();
        text.damage = new Rect(53, 59, 185, 118);
        shadow.draw(text);
        Commands outside = new Commands();
        outside.damage = new Rect(5, 180, 200, 195);
        shadow.draw(outside);
        Commands corner = new Commands();
        corner.damage = new Rect(20, 40, 36, 58);
        shadow.draw(corner);
        System.out.printf("Shadow commands for text, outside, rounded edge = %d/%d/%d%n",
            text.rings.size(), outside.rings.size(), corner.rings.size());
        check(text.rings.isEmpty() && outside.rings.isEmpty() && text.saves == 0 && outside.saves == 0,
            "Interior text and disjoint clips require no shadow work");
        check(corner.rings.size() == 8 && corner.clips == 1 && corner.restores == 1,
            "The transparent corners still receive the exterior gradient");
        shadow.close();
    }

    private static void drawingAndSlider() throws Exception {
        for (int api : new int[]{26, 36}) {
            Build.VERSION.SDK_INT = api;
            Tree tree = new Tree(); FloatingFooterShadow shadow = new FloatingFooterShadow();
            shadow.update(tree.card, tree.host, 24f, 4f);
            check(contents(tree.host).contains(shadow), "Nonzero slider owns exactly one host overlay Drawable");
            Commands small = draw(shadow);
            check(small.rings.size() == 8 && small.saves == 1 && small.clips == 1 && small.restores == 1,
                "Fixed eight primitive layers are available on every supported API");
            near(small.left, 20f, "Card clip left"); near(small.top, 40f, "Card clip top");
            near(small.right, 220f, "Card clip right"); near(small.bottom, 140f, "Card clip bottom");
            check(small.coverage(120f, 90f) == 0, "Rounded fill receives no shadow");
            check(small.fill.rx == 24f, "The shadow exclusion uses the actual corner radius");
            for (float[] point : new float[][]{{25f,48f},{214f,48f},{25f,132f},{214f,132f}})
                check(!small.fill.contains(point[0], point[1]), "The exclusion does not cut a rectangular corner");
            check(small.coverage(25f, 48f) > 0 || small.coverage(25f, 132f) > 0, "Shadow can reach the transparent region along a curved edge");
            check(small.coverage(120f, 141f) > 0, "Nonzero slider preserves an actual exterior shadow band");
            float smallLeft = small.rings.get(0).left();
            shadow.update(tree.card, tree.host, 24f, 16f); Commands large = draw(shadow);
            check(large.rings.get(0).left() < smallLeft && large.coverage(120f, 149f) > 0,
                "Larger slider expands the exterior band, not an outline-alpha no-op");
            shadow.update(tree.card, tree.host, 24f, 0f);
            check(draw(shadow).rings.isEmpty(), "Zero slider produces no shadow commands");
            shadow.close(); check(shadow.cleanupComplete() && contents(tree.host).isEmpty(), "Final close releases the sole overlay");
        }
        System.out.println("PASS footer shadow: API26/36 eight cached layers, rounded inner edge, exterior gradient and live slider expansion/zero");
    }
    private static void alphaVisibilityAndGeometry() throws Exception {
        Tree tree = new Tree(); FloatingFooterShadow shadow = new FloatingFooterShadow();
        shadow.update(tree.card, tree.host, 24f, 8f);
        Commands full = draw(shadow);
        int peak = full.rings.get(7).alpha();
        tree.card.setAlpha(.5f); shadow.update(tree.card, tree.host, 24f, 8f);
        check(draw(shadow).rings.get(7).alpha() < peak, "Native card alpha scales the shadow without changing native alpha");
        near(tree.card.getAlpha(), .5f, "Shadow never changes host fade alpha");
        tree.card.setAlpha(0f); shadow.update(tree.card, tree.host, 24f, 8f);
        check(draw(shadow).rings.isEmpty(), "Alpha-zero content never casts an independent shadow");
        tree.card.setAlpha(1f); tree.card.setVisibility(View.GONE); shadow.update(tree.card, tree.host, 24f, 8f);
        check(draw(shadow).rings.isEmpty(), "Hidden native content never casts a shadow");
        tree.card.setVisibility(View.VISIBLE); tree.card.attached=false;
        shadow.update(tree.card, tree.host, 24f, 8f); check(draw(shadow).rings.isEmpty(), "Detached native card never casts a shadow");
        tree.card.attached=true; tree.host.attached=false;
        shadow.update(tree.card, tree.host, 24f, 8f); check(draw(shadow).rings.isEmpty(), "Detached host never casts a shadow");
        tree.host.attached=true; tree.card.setTranslationX(2.5f); tree.card.setTranslationY(-1.5f);
        shadow.update(tree.card, tree.host, 24f, 8f); Commands moved = draw(shadow);
        near(moved.left, 22.5f, "Fractional card X translation is retained"); near(moved.top, 38.5f, "Fractional card Y translation is retained");
        Invalidations listener = new Invalidations(); shadow.setCallback(listener);
        Object layers = field(shadow, "layers"), paints = field(shadow, "paints"), rect = field(shadow, "cardRect");
        for (int frame = 0; frame < 120; frame++) { shadow.update(tree.card, tree.host, 24f, 8f); draw(shadow); }
        check(listener.count == 0, "Unchanged cached geometry/alpha does not invalidate on stable frames");
        check(field(shadow, "layers") == layers && field(shadow, "paints") == paints && field(shadow, "cardRect") == rect,
            "Stable updates and drawing reuse the fixed layer workspace");
        int reads=tree.card.parentReads; tree.card.refuseReads=true;
        for (int frame=0;frame<120;frame++) check(draw(shadow).rings.size()==8,"draw uses only cached commands");
        tree.card.refuseReads=false;
        check(tree.card.parentReads==reads,"Drawing never reads ancestors or other native geometry");
        shadow.hide(); check(draw(shadow).rings.isEmpty() && contents(tree.host).contains(shadow),"Public hide retains its exact overlay owner");
        shadow.update(tree.card,tree.host,24f,8f); check(draw(shadow).rings.size()==8,"Ordinary next event restores a hidden shadow");
        shadow.setAlpha(0); check(draw(shadow).rings.isEmpty(),"Drawable alpha zero suppresses drawing");
        shadow.setAlpha(128); check(draw(shadow).rings.get(7).alpha()<peak,"Drawable alpha scales the cached Paints"); shadow.setAlpha(255);
        Commands failing = new Commands(); failing.throwAt = 3;
        rejected(() -> shadow.draw(failing), IllegalStateException.class, "Drawing failure fixture reaches the production draw boundary");
        check(failing.restores == 1, "Canvas clipping state restores even when platform drawing throws");
        shadow.close(); check(shadow.cleanupComplete(), "Geometry fixture cleanup");
        System.out.println("PASS footer shadow native alpha/visibility, fractional geometry, 120 stable frames, cached workspace and Canvas failure unwind");
    }
    private static void nestedBoundaries() throws Exception {
        Tree tree = new Tree(); tree.host.removeView(tree.card);
        FrameLayout parent = new FrameLayout(tree.activity); tree.host.addView(parent, new FrameLayout.LayoutParams(300, 300));
        parent.layout(10, 12, 310, 312); parent.setTranslationX(1.25f); parent.setTranslationY(2.5f); parent.setAlpha(.4f);
        parent.addView(tree.card, new FrameLayout.LayoutParams(200, 100)); tree.card.layout(20, 40, 220, 140); tree.card.setAlpha(.5f);
        tree.host.setAlpha(.25f); // The overlay itself receives this alpha; helper must not multiply it twice.
        FloatingFooterShadow shadow = new FloatingFooterShadow(); shadow.update(tree.card, tree.host, 24f, 8f);
        Commands nested = draw(shadow); near(nested.left, 31.25f, "Fixed chain X accumulation"); near(nested.top, 54.5f, "Fixed chain Y accumulation");
        check(nested.rings.get(7).alpha() == 2, "Only descendant alpha is multiplied, host alpha remains the overlay renderer's responsibility");
        parent.setVisibility(View.INVISIBLE); shadow.update(tree.card, tree.host, 24f, 8f);
        check(draw(shadow).rings.isEmpty(), "Invisible intermediate parent gates shadow");
        shadow.close();
        for (int depth : new int[]{48, 49}) {
            Tree chain = new Tree(); chain.host.removeView(chain.card); ViewGroup cursor = chain.host;
            for (int index = 1; index < depth; index++) {
                FrameLayout next = new FrameLayout(chain.activity); cursor.addView(next, new FrameLayout.LayoutParams(300, 300));
                next.layout(1, 1, 301, 301); cursor = next;
            }
            cursor.addView(chain.card, new FrameLayout.LayoutParams(200, 100)); chain.card.layout(20, 40, 220, 140);
            FloatingFooterShadow bounded = new FloatingFooterShadow(); bounded.update(chain.card, chain.host, 24f, 8f);
            check(draw(bounded).rings.isEmpty() == (depth == 49), "Exactly 48 descendants accepted, 49 refused without a host search");
            bounded.close(); check(bounded.cleanupComplete(), "Chain cleanup complete");
        }
        Tree foreign = new Tree(); FrameLayout outside = new FrameLayout(foreign.activity);
        FloatingFooterShadow isolated = new FloatingFooterShadow(); isolated.update(foreign.card, outside, 24f, 8f);
        check(draw(isolated).rings.isEmpty() && contents(outside).isEmpty(), "Foreign host is rejected without adding an overlay"); isolated.close();
        System.out.println("PASS footer shadow known-host identity, descendant alpha/visibility, 48/49 ancestor bound and outside-host rejection");
    }
    private static void scrollClipsTransformsAndHeight() throws Exception {
        Tree tree=new Tree();tree.host.removeView(tree.card);
        FrameLayout parent=new FrameLayout(tree.activity);tree.host.addView(parent,new FrameLayout.LayoutParams(300,300));
        parent.layout(10,12,310,312);parent.setTranslationX(1.25f);parent.setTranslationY(2.5f);
        parent.addView(tree.card,new FrameLayout.LayoutParams(200,100));tree.card.layout(20,40,220,140);
        FloatingFooterShadow shadow=new FloatingFooterShadow();shadow.update(tree.card,tree.host,24f,8f);
        parent.scrollTo(7,9);shadow.update(tree.card,tree.host,24f,8f);Commands scrolled=draw(shadow);
        near(scrolled.left,24.25f,"Ancestor scroll X subtracted from fractional translation");
        near(scrolled.top,45.5f,"Ancestor scroll Y subtracted from fractional translation");
        parent.setClipBounds(new Rect(25,30,160,180));shadow.update(tree.card,tree.host,24f,8f);Commands clipped=draw(shadow);
        near(clipped.outerLeft,36.25f,"Ancestor local clip maps to host content coordinates");
        near(clipped.outerRight,171.25f,"Ancestor rectangular clip right is respected");
        check(clipped.coverage(35f,90f)==0,"Shadow cannot escape an ancestor clip");
        parent.setClipBounds(null);parent.setClipChildren(false);parent.setPadding(50,0,150,0);parent.setClipToPadding(true);
        shadow.update(tree.card,tree.host,24f,8f);Commands padded=draw(shadow);
        near(padded.outerLeft,61.25f,"clipToPadding remains effective when clipChildren is false");
        parent.setClipToPadding(false);shadow.update(tree.card,tree.host,24f,8f);
        check(draw(shadow).outerLeft<61.25f,"Disabling clipping restores the exterior band on an ordinary event");
        parent.setClipBounds(new Rect(260,260,280,280));shadow.update(tree.card,tree.host,24f,8f);
        check(draw(shadow).rings.isEmpty(),"Fully clipped native content casts no overlay shadow");parent.setClipBounds(null);
        List<Runnable> unsupported=List.of(()->parent.setScaleX(.8f),()->parent.setScaleY(1.2f),
            ()->parent.setRotation(10f),()->parent.setRotationX(10f),()->parent.setRotationY(10f),()->parent.setClipToOutline(true));
        for(Runnable transform:unsupported){
            transform.run();shadow.update(tree.card,tree.host,24f,8f);check(draw(shadow).rings.isEmpty(),"Unsupported intermediate transform/outline clip fails closed");
            parent.setScaleX(1f);parent.setScaleY(1f);parent.setRotation(0);parent.setRotationX(0);parent.setRotationY(0);parent.setClipToOutline(false);
            shadow.update(tree.card,tree.host,24f,8f);check(draw(shadow).rings.size()==8,"Removing unsupported transform restores from existing events");
        }
        tree.card.setRotation(1f);shadow.update(tree.card,tree.host,24f,8f);check(draw(shadow).rings.isEmpty(),"Card rotation also fails closed");tree.card.setRotation(0);
        tree.host.setScaleX(.75f);tree.host.setRotation(5f);tree.host.scrollTo(25,50);
        shadow.update(tree.card,tree.host,24f,8f);Commands hostScroll=draw(shadow);
        near(hostScroll.left,24.25f,"Host scroll is shared by overlay Canvas and must not be subtracted twice");
        near(hostScroll.outerLeft,25f,"Host clip viewport starts at host scroll in content coordinates");
        near(hostScroll.outerTop,50f,"Host scrolling viewport clips overlay independently of descendants");
        tree.host.setAlpha(0f);shadow.update(tree.card,tree.host,24f,8f);check(draw(shadow).rings.isEmpty(),"Zero host alpha gates the optional drawing");tree.host.setAlpha(1f);
        shadow.close();
        Tree below=new Tree();FloatingFooterShadow cropped=new FloatingFooterShadow();
        cropped.update(below.card,below.host,24f,8f,36);Commands row=draw(cropped);
        near(row.bottom,76f,"Below mode uses actual clipped top-anchored card height");
        near(row.rings.get(0).bottom(),86.8f,"Below shadow follows cropped outline, not full Footer bottom");
        near(row.fill.rx, 18f, "Cropped outline clamps the corner radius to half the visible height");
        check(row.coverage(120f,75.99f)==0 && !row.fill.contains(20.01f,75.99f) && !row.fill.contains(219.99f,75.99f),
            "Clipped row excludes its actual fill, not the transparent corner area");
        check(row.coverage(120f,77f)>0,"Below cropped row retains a real external shadow");
        cropped.update(below.card,below.host,24f,8f,0);check(draw(cropped).rings.isEmpty(),"Zero visible outline height produces no shadow");
        cropped.update(below.card,below.host,24f,8f,1000);near(draw(cropped).bottom,140f,"Oversized explicit height clamps to physical View");
        check(below.card.getHeight()==100 && below.card.getAlpha()==1f && below.card.getBackground()==null && below.card.getOutlineProvider()==null && below.card.getElevation()==0f,
            "Helper never changes native geometry, alpha, background, outline or elevation");
        cropped.close();
        System.out.println("PASS footer shadow ancestor scroll/translation, clipBounds/children/padding, transform fail-closed/recovery, shared host transforms and below clipped height");
    }
    private static void overlayFailures() throws Exception {
        for (String failure : new String[]{"failAddBeforeAdd", "failAddAfterAdd"}) {
            Tree tree = new Tree(); FloatingFooterShadow shadow = new FloatingFooterShadow();
            flag(tree.host.getOverlay(), failure, true);
            rejected(() -> shadow.update(tree.card, tree.host, 24f, 8f), IllegalStateException.class, "Overlay add failure remains visible to owner");
            check(!shadow.cleanupComplete() && draw(shadow).rings.isEmpty(), "Failed add is retained as hidden cleanup debt");
            flag(tree.host.getOverlay(), failure, false);
            shadow.update(tree.card, tree.host, 24f, 8f);
            check(contents(tree.host).size() == 1 && draw(shadow).rings.size() == 8, "Update removes ambiguous old add and retries exactly once");
            flag(tree.host.getOverlay(), "failRemove", true);
            rejected(shadow::close, IllegalStateException.class, "Overlay remove failure retains ownership");
            check(!shadow.cleanupComplete() && contents(tree.host).contains(shadow) && draw(shadow).rings.isEmpty(),
                "Failed close retains exact old host but invalidates drawing immediately");
            flag(tree.host.getOverlay(), "failRemove", false); shadow.close(); shadow.close();
            check(shadow.cleanupComplete() && contents(tree.host).isEmpty(), "Repeated close retries and releases old overlay");
        }
        Tree tree = new Tree(); FrameLayout nextHost = new FrameLayout(tree.activity);
        ((ViewGroup) tree.activity.getWindow().getDecorView()).addView(nextHost, new FrameLayout.LayoutParams(400, 500)); nextHost.layout(0,0,400,500);
        FloatingFooterShadow shadow = new FloatingFooterShadow(); shadow.update(tree.card, tree.host, 24f, 8f);
        tree.host.removeView(tree.card); nextHost.addView(tree.card, new FrameLayout.LayoutParams(200, 100)); tree.card.layout(30,50,230,150);
        flag(tree.host.getOverlay(), "failRemove", true);
        rejected(() -> shadow.update(tree.card, nextHost, 24f, 8f), IllegalStateException.class, "Host replacement respects old removal failure");
        check(contents(tree.host).contains(shadow) && contents(nextHost).isEmpty() && draw(shadow).rings.isEmpty(), "Cannot install a duplicate shadow on a new host while old owner is retained");
        flag(tree.host.getOverlay(), "failRemove", false); shadow.update(tree.card, nextHost, 24f, 8f);
        check(contents(tree.host).isEmpty() && contents(nextHost).contains(shadow), "Next update retires exact old host before the new one");
        shadow.close();
        check(shadow.cleanupComplete() && contents(nextHost).isEmpty(), "Replacement owner final cleanup");
        Tree removed=new Tree();FloatingFooterShadow debt=new FloatingFooterShadow();debt.update(removed.card,removed.host,24f,8f);
        flag(removed.host.getOverlay(),"failRemoveAfterRemove",true);
        rejected(debt::close,IllegalStateException.class,"Remove after platform mutation remains cleanup debt");
        check(contents(removed.host).isEmpty() && !debt.cleanupComplete() && draw(debt).rings.isEmpty(),"Physical absence does not falsely report removal success after exception");
        flag(removed.host.getOverlay(),"failRemoveAfterRemove",false);debt.close();check(debt.cleanupComplete(),"Idempotent retry settles ambiguous old removal");
        Tree retry=new Tree();FloatingFooterShadow pending=new FloatingFooterShadow();flag(retry.host.getOverlay(),"failAddAfterAdd",true);
        rejected(()->pending.update(retry.card,retry.host,24f,8f),IllegalStateException.class,"Partial add is owned");
        flag(retry.host.getOverlay(),"failAddAfterAdd",false);flag(retry.host.getOverlay(),"failRemove",true);
        int adds=retry.host.getOverlay().adds;
        rejected(()->pending.update(retry.card,retry.host,24f,8f),IllegalStateException.class,"Retry cannot bypass failed removal of ambiguous add");
        check(retry.host.getOverlay().adds==adds && draw(pending).rings.isEmpty(),"No duplicate add while old ownership is unsettled");
        flag(retry.host.getOverlay(),"failRemove",false);pending.update(retry.card,retry.host,24f,8f);pending.close();
        check(pending.cleanupComplete() && contents(retry.host).isEmpty(),"Retry and final close settle the partial-add chain");
        System.out.println("PASS footer shadow partial add, before-add failure, close/remove retry and parent replacement without duplicate overlays");
    }
    private static void capacityAndMisuse() throws Exception {
        Tree tree = new Tree(); List<FloatingFooterShadow> owners = new ArrayList<>();
        for (int index = 0; index < 96; index++) {
            FloatingFooterShadow shadow = new FloatingFooterShadow(); owners.add(shadow); shadow.update(tree.card, tree.host, 24f, 8f);
        }
        check(contents(tree.host).size() == 96, "Existing 3*32 card-owner envelope has no hidden extra pool or Drawable");
        for (FloatingFooterShadow shadow : owners) shadow.close();
        check(contents(tree.host).isEmpty() && owners.stream().allMatch(FloatingFooterShadow::cleanupComplete), "All 96 bounded card owners close to zero");
        FloatingFooterShadow invalid = new FloatingFooterShadow();
        rejected(() -> invalid.update(tree.card, tree.host, Float.NaN, 4f), IllegalArgumentException.class, "Nonfinite geometry rejected before mutation");
        rejected(() -> invalid.update(tree.card, tree.host, 4f, -1f), IllegalArgumentException.class, "Negative slider rejected before mutation");
        rejected(() -> invalid.update(tree.card, tree.host, 4f, 1f, -1), IllegalArgumentException.class, "Negative explicit outline height rejected before mutation");
        invalid.close(); rejected(() -> invalid.update(tree.card, tree.host, 4f, 4f), IllegalStateException.class, "Retired owner cannot resurrect");
        System.out.println("PASS footer shadow 96-owner envelope, zero residue, invalid input rejection and retired-generation guard");
    }
    private static void externalAboveCard() throws Exception {
        Tree tree = new Tree(); tree.host.removeView(tree.card);
        FrameLayout footer = new FrameLayout(tree.activity);
        tree.host.addView(footer, new FrameLayout.LayoutParams(200, 100));
        footer.layout(20, 40, 220, 140);
        footer.addView(tree.card, new FrameLayout.LayoutParams(200, 100));
        tree.card.layout(0, 0, 200, 100);
        var shadow = new FloatingFooterShadow();
        shadow.update(tree.card, tree.host, 24f, 4f, 100, footer);
        Commands small = draw(shadow);
        check(small.coverage(18f, 90f) > 0 && small.coverage(120f, 145f) > 0,
            "External input shadow reaches outside native wrapper clipChildren bounds");
        check(small.coverage(120f, 42f) == 0, "Native wrapper bypass never paints over the rounded fill");
        shadow.close();
        check(contents(tree.host).isEmpty(), "Above-card shadow closes to zero overlays");
    }

    public static void main(String[] args) throws Exception {
        check(Looper.myLooper() == null, "Driver starts off main");
        rejected(() -> new FloatingFooterShadow().update(new Tree().card, new Tree().host, 24f, 8f), IllegalStateException.class, "Main-thread-only update");
        main(() -> { clippedInputRedraw(); drawingAndSlider(); alphaVisibilityAndGeometry(); nestedBoundaries(); externalAboveCard(); scrollClipsTransformsAndHeight(); overlayFailures(); capacityAndMisuse(); });
        System.out.println("PASS actual FloatingFooterShadow ownership/drawing-command regressions; explicit JVM Canvas/View/overlay bodies, not Android rasterization/ART/performance acceptance");
    }
}
