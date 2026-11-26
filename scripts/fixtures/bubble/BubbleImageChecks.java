package com.nice.mm.runtime.host.bubble;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.io.*;
import java.lang.reflect.*;
import java.nio.*;

/** Runs the production image algorithm with explicit BitmapFactory/NinePatch/Canvas doubles. */
public final class BubbleImageChecks {
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static MessageBubbleImage.Asset decode(File file, Bitmap image) {
        BitmapFactory.fixture = image;
        BitmapFactory.fixtureWidth = image.getWidth();
        BitmapFactory.fixtureHeight = image.getHeight();
        return MessageBubbleImage.decode(file);
    }
    static Bitmap raw() {
        Bitmap bitmap = new Bitmap(5, 5, 0);
        for (int y=1; y<=3; y++) for (int x=1; x<=3; x++) bitmap.fixturePixel(x,y,Color.WHITE);
        for (int n=1; n<=3; n++) { bitmap.fixturePixel(n,0,Color.BLACK); bitmap.fixturePixel(0,n,Color.BLACK); }
        for (int x=2; x<=3; x++) bitmap.fixturePixel(x,4,Color.BLACK);
        for (int y=1; y<=2; y++) bitmap.fixturePixel(4,y,Color.BLACK);
        return bitmap;
    }
    public static void main(String[] args) throws Exception {
        File file = File.createTempFile("nice-bubble-image-", ".image");
        try (var output = new FileOutputStream(file)) { output.write(1); }
        try {
            check(MessageBubbleImage.acceptsDimensions(2000,1000));
            check(!MessageBubbleImage.acceptsDimensions(2000,1001));
            check(MessageBubbleImage.acceptsDimensions(2048,1));
            check(!MessageBubbleImage.acceptsDimensions(2049,1));
            check(!MessageBubbleImage.acceptsDimensions(0,4) && !MessageBubbleImage.acceptsDimensions(4,-1));
            var white = decode(file, new Bitmap(4,4,Color.WHITE));
            var black = decode(file, new Bitmap(4,4,Color.BLACK));
            var transparent = decode(file, new Bitmap(4,4,0));
            check(white.getTextColor() == Color.BLACK && black.getTextColor() == Color.WHITE);
            check(transparent.getTextColor() == Color.WHITE);
            check(white.getNinePatchChunk() == null && white.getPadding() == null);
            Drawable drawable = white.newDrawable();
            Canvas canvas = new Canvas();
            drawable.setAlpha(200); drawable.draw(canvas);
            check(canvas.bitmapDraws == 1 && canvas.patchDraws == 0 && canvas.lastAlpha == 200);
            check(drawable.setState(new int[]{android.R.attr.state_pressed}));
            drawable.draw(canvas); check(canvas.lastAlpha == (int)(200 * .82f));
            check(!drawable.setState(new int[]{android.R.attr.state_pressed}));
            drawable.setState(new int[0]); drawable.draw(canvas); check(canvas.lastAlpha == 200);
            ColorFilter filter = new ColorFilter(); drawable.setColorFilter(filter); drawable.draw(canvas);
            check(canvas.lastFilter == filter && drawable.isStateful());
            drawable.setAlpha(400); check(drawable.getAlpha() == 255);
            drawable.setAlpha(-1); check(drawable.getAlpha() == 0);
            var original = raw();
            var patch = decode(file, original);
            check(original.isRecycled() && patch.getBitmap().getWidth()==3 && patch.getBitmap().getHeight()==3);
            Rect padding = patch.getPadding();
            check(padding.left==1 && padding.top==0 && padding.right==0 && padding.bottom==1);
            byte[] chunk = patch.getNinePatchChunk();
            check(chunk.length==84 && chunk[0]==1 && chunk[1]==2 && chunk[2]==2 && chunk[3]==9);
            ByteBuffer bytes = ByteBuffer.wrap(chunk).order(ByteOrder.nativeOrder());
            check(bytes.getInt(12)==1 && bytes.getInt(16)==0 && bytes.getInt(20)==0 && bytes.getInt(24)==1);
            check(bytes.getInt(32)==0 && bytes.getInt(36)==3 && bytes.getInt(40)==0 && bytes.getInt(44)==3);
            for (int pos=48; pos<84; pos+=4) check(bytes.getInt(pos)==1);
            Drawable patchDrawable = patch.newDrawable(); patchDrawable.draw(canvas);
            check(canvas.patchDraws == 1);
            Rect returnedPadding = new Rect(); check(patchDrawable.getPadding(returnedPadding));
            check(returnedPadding.left==1 && returnedPadding.bottom==1);
            returnedPadding.left=123; patchDrawable.getPadding(returnedPadding); check(returnedPadding.left==1);
            Bitmap invalidBorder = raw(); invalidBorder.fixturePixel(0,0,Color.BLACK);
            var untrimmed = decode(file, invalidBorder);
            check(untrimmed.getBitmap()==invalidBorder && !invalidBorder.isRecycled());
            Bitmap compiled = new Bitmap(4,4,Color.WHITE); compiled.fixtureChunk=chunk;
            var compiledAsset = decode(file, compiled);
            check(compiledAsset.getBitmap()==compiled && compiledAsset.getNinePatchChunk()!=chunk);
            check(!compiled.isRecycled());
            BitmapFactory.fixtureWidth=2049; BitmapFactory.fixtureHeight=1;
            int before = BitmapFactory.calls; check(MessageBubbleImage.decode(file)==null);
            check(BitmapFactory.calls == before+1); // Only bounds; never full decode.
            BitmapFactory.fixture = new Bitmap(2049,1,Color.WHITE);
            BitmapFactory.fixtureWidth=4; BitmapFactory.fixtureHeight=4;
            boolean rejected = false;
            try { MessageBubbleImage.decode(file); } catch (IllegalStateException expected) { rejected=true; }
            check(rejected && BitmapFactory.fixture.isRecycled());
            Bitmap failed = new Bitmap(4,4,Color.WHITE); Bitmap.fixturePixelFailure=true;
            try { decode(file, failed); throw new AssertionError(); } catch (IllegalStateException expected) { }
            Bitmap.fixturePixelFailure=false; check(failed.isRecycled());
            Bitmap failedCrop = raw(); Bitmap.fixtureFailAfterCrop=true;
            try { decode(file, failedCrop); throw new AssertionError(); } catch (IllegalStateException expected) { }
            Bitmap.fixtureFailAfterCrop=false;
            check(failedCrop.isRecycled() && Bitmap.lastCrop.isRecycled());
            try (var sparse = new RandomAccessFile(file,"rw")) { sparse.setLength(32L*1024*1024); }
            check(decode(file,new Bitmap(4,4,Color.BLACK))!=null);
            try (var sparse = new RandomAccessFile(file,"rw")) { sparse.setLength(32L*1024*1024+1); }
            before=BitmapFactory.calls; check(MessageBubbleImage.decode(file)==null && BitmapFactory.calls==before);
            android.os.Looper.fixtureMain=true;
            try { MessageBubbleImage.decode(file); throw new AssertionError(); } catch (IllegalStateException expected) { }
            android.os.Looper.fixtureMain=false;
            white.getBitmap().recycle();
            try { white.newDrawable(); throw new AssertionError(); } catch (IllegalStateException expected) { }
            System.out.println("PASS production image leaf: pixel/edge/file exact limits, white/black/transparent contrast, raw and compiled chunk/padding, ordinary stretch, pressed alpha/filter/state, worker guard and failed decode/crop recycle");
            System.out.println("Boundary: Android bitmap decoding, real NinePatch/Canvas, host attachment, lifecycle aliases, ART/pixels/performance NOT tested");
        } finally { file.delete(); }
    }
}