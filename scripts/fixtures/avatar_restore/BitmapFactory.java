package android.graphics;

import java.io.*;
/** Explicit deterministic image double: signature + width/height/color, NOT a real PNG decoder. */
public final class BitmapFactory {
    public static Bitmap fixture;
    public static int fixtureWidth=4, fixtureHeight=4, calls;
    public static boolean failCompress;
    public static final class Options {
        public boolean inJustDecodeBounds, inScaled = true;
        public int outWidth,outHeight,inSampleSize=1;
        public String outMimeType;
        public Bitmap.Config inPreferredConfig;
    }
    public static Bitmap decodeFile(String path) { return decodeFile(path,new Options()); }
    public static Bitmap decodeFile(String path,Options options) {
        calls++;
        if (!path.endsWith(".image")) {
            try (DataInputStream input=new DataInputStream(new FileInputStream(path))) {
                byte[] signature=input.readNBytes(8);
                if (!java.util.Arrays.equals(signature,new byte[]{(byte)137,80,78,71,13,10,26,10})) {
                    options.outWidth=options.outHeight=-1;return null;
                }
                int width=input.readInt(),height=input.readInt(),color=input.readInt();
                options.outWidth=width;options.outHeight=height;options.outMimeType="image/png";
                if(options.inJustDecodeBounds)return null;
                if(width<=0||height<=0||width>8192||height>8192)return null;
                int sample=Math.max(1,options.inSampleSize);
                return new Bitmap((width+sample-1)/sample,(height+sample-1)/sample,color);
            } catch(IOException invalid){options.outWidth=options.outHeight=-1;return null;}
        }
        options.outWidth=fixtureWidth;options.outHeight=fixtureHeight;return null;
    }
    public static Bitmap decodeStream(InputStream stream,Rect padding,Options options) {calls++;return fixture;}
    public static boolean encode(Bitmap bitmap,OutputStream stream) {
        if(failCompress)return false;
        try {
            DataOutputStream output=new DataOutputStream(stream);
            output.write(new byte[]{(byte)137,80,78,71,13,10,26,10});
            output.writeInt(bitmap.getWidth());output.writeInt(bitmap.getHeight());output.writeInt(bitmap.getPixel(0,0));
            return true;
        } catch(IOException failure){return false;}
    }
}
