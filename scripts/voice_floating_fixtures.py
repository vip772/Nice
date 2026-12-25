"""Android boundaries for the real detached voice player, protocol, decor view and touch code."""


def extend(fixtures):
    def add(name, members):
        key = 'android/' + name + '.java'
        fixtures[key] = fixtures[key].rstrip()[:-1] + '\n' + members + '\n}'

    # The API double constructs ApplicationInfo on getModuleApplicationInfo().
    add('content/pm/ApplicationInfo', """public static boolean unsupportedModulePath;
        public ApplicationInfo(){
            if(unsupportedModulePath)throw new UnsupportedOperationException("Module path unavailable");
        }""")
    add('content/Context', """private boolean nice;
        public Context createPackageContext(String name, int flags){
            if(!name.equals("com.nice.mm") || flags!=0 || android.os.Looper.myLooper()==android.os.Looper.getMainLooper())
                throw new AssertionError("Only Nice resources, no code, on worker");
            var module=new Context(); module.nice=true; return module;
        }
        public android.content.res.AssetManager getAssets(){
            if(!nice)throw new AssertionError("Do not load art from host assets");
            return new android.content.res.AssetManager();
        }""")
    fixtures['android/content/res/AssetManager.java'] = """package android.content.res;
        public class AssetManager {
            public static java.nio.file.Path asset;
            public static int opens;
            public java.io.InputStream open(String name) throws java.io.IOException {
                if(!name.equals("nice/voice/ballet.nvb"))throw new AssertionError(name);
                opens++;
                return java.nio.file.Files.newInputStream(asset);
            }
        }"""
    key = 'android/os/Handler.java'
    fixtures[key] = fixtures[key].replace('final class Handler', 'class Handler').replace(
        'if(callback!=null)callback.handleMessage(value);',
        'if(callback!=null)callback.handleMessage(value);else handleMessage(value);')
    add('os/Handler', 'public void handleMessage(Message message){}')
    add('os/Message', '''public int arg1,arg2;
        public static Message obtain(Handler handler,int what,int a,int b){
            var msg=obtain(handler,what);msg.arg1=a;msg.arg2=b;return msg;}''')
    add('os/BaseBundle', '''public void putFloat(String k,float v){values.put(k,v);}
        public float getFloat(String k){return ((Number)values.get(k)).floatValue();}''')
    key = 'android/os/Messenger.java'
    fixtures[key] = fixtures[key].replace('class Messenger {', 'class Messenger implements Parcelable {')
    fixtures[key] = fixtures[key].replace('target.handler.dispatch(message);',
        'target.handler.post(()->target.handler.dispatch(message));')
    add('os/Messenger', 'public int describeContents(){return 0;} public void writeToParcel(Parcel p,int f){p.value=this;}')
    fixtures['android/view/WindowInsets.java'] = 'package android.view; public final class WindowInsets {}'
    key = 'android/view/View.java'
    fixtures[key] = fixtures[key].replace('class MeasureSpec {', 'class MeasureSpec {public static int getSize(int s){return s&0x3fffffff;}').replace(
        'public void postInvalidateOnAnimation(){}', 'public int frames; public void postInvalidateOnAnimation(){frames++;}')
    fixtures['android/view/accessibility/AccessibilityNodeInfo.java'] = """package android.view.accessibility;
        public class AccessibilityNodeInfo { public static final int ACTION_DISMISS=1048576;
            public static class AccessibilityAction { public static final AccessibilityAction ACTION_DISMISS=new AccessibilityAction(); }
            public void addAction(AccessibilityAction action){} }"""
    fixtures[key] = fixtures[key].replace('boolean removeCallbacks(Runnable callback){',
        'boolean removeCallbacks(Runnable callback){if(callback==floatingFrame)floatingFrame=null;')
    add('view/View', """public Runnable floatingFrame;
        public void postOnAnimationDelayed(Runnable task,long delay){
            if(floatingFrame!=null || delay<=0)throw new AssertionError("Unbounded frame request");
            floatingFrame=task;frames++;}
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){}
        public boolean performAccessibilityAction(int action,android.os.Bundle arguments){return false;}""")
    add('view/View', '''public int getWindowVisibility(){return 0;}
        public float getX(){return translationX;} public float getY(){return translationY;}
        public void setX(float value){translationX=value;} public void setY(float value){translationY=value;}
        public int frameReads; public WindowInsets getRootWindowInsets(){return null;}
        public void getWindowVisibleDisplayFrame(android.graphics.Rect r){frameReads++;r.set(0,24,width,height-32);}
        public void getLocationOnScreen(int[] p){p[0]=p[1]=0;}
        protected void onAttachedToWindow(){} protected void onDetachedFromWindow(){}
        protected void onSizeChanged(int w,int h,int ow,int oh){} protected void onMeasure(int w,int h){}
        protected void setMeasuredDimension(int w,int h){width=w;height=h;}
        public void fixtureLayout(){onMeasure(1080,1920);onSizeChanged(width,height,0,0);}
        protected void onDraw(android.graphics.Canvas c){} public void draw(android.graphics.Canvas c){onDraw(c);}
        public boolean performClick(){return true;}''')
    add('view/ViewGroup', '''public void addView(View v,int w,int h){addView(v);v.onAttachedToWindow();v.fixtureLayout();}''')
    key = 'android/view/ViewGroup.java'
    fixtures[key] = fixtures[key].replace('children.remove(value);value.parent(null);',
        'children.remove(value);value.onDetachedFromWindow();value.parent(null);')
    fixtures['android/view/ViewConfiguration.java'] = '''package android.view; public class ViewConfiguration {
        public static ViewConfiguration get(android.content.Context c){return new ViewConfiguration();}
        public int getScaledTouchSlop(){return 8;}}'''
    key = 'android/graphics/Paint.java'
    fixtures[key] = fixtures[key].replace('void setShader(Shader s){}',
        'Shader shader;public Shader setShader(Shader s){return shader=s;}').replace('getShader(){return null;}', 'getShader(){return shader;}')
    add('graphics/Paint', '''public static final int FILTER_BITMAP_FLAG=2; public enum Align {CENTER} public int alpha;
        public void setAlpha(int a){alpha=a;} public void setTextAlign(Align a){} public void setTextSize(float s){}''')
    add('graphics/Shader', 'public void setLocalMatrix(Matrix m){}')
    add('graphics/Rect', '''public void offset(int x,int y){left+=x;right+=x;top+=y;bottom+=y;}
        public boolean intersect(int l,int t,int r,int b){left=Math.max(l,left);top=Math.max(top,t);
            right=Math.min(r,right);bottom=Math.min(b,bottom);return bottom>top && right>left;}''')
    for name, body in {
        'RectF': 'public void set(float l,float t,float r,float b){}',
        'Path': 'public boolean curved; public void cubicTo(float a,float b,float c,float d,float e,float f){curved=true;}public void rewind(){} public void moveTo(float x,float y){} public void lineTo(float x,float y){} public void close(){}',
        'Matrix': 'public void setRotate(float r,float x,float y){}',
        'SweepGradient extends Shader': 'public SweepGradient(float x,float y,int[] c,float[] p){}',
        'Canvas': '''public int arrows,lines,gradients,curves,crossLines,depth; public String clock;
            public float badgeX,badgeY;public final java.util.List<Float> rotations=new java.util.ArrayList<>();
            public int save(){return ++depth;}public void restore(){if(--depth<0)throw new AssertionError();}
            public void scale(float x,float y){}public void translate(float x,float y){}
            public void rotate(float angle){rotations.add(angle);}public void rotate(float a,float x,float y){rotate(a);}
            public void drawRoundRect(RectF r,float x,float y,Paint p){if(p.getShader()!=null)gradients++;}
            public void drawLine(float x,float y,float u,float v,Paint p){lines++;
                if(Math.abs(u-x)==6 && v-y==6){crossLines++;badgeX=(x+u)/2;badgeY=(y+v)/2;}}
            public final java.util.List<float[]> circles=new java.util.ArrayList<>();
            public void drawCircle(float x,float y,float r,Paint p){circles.add(new float[]{x,y,r});}
            public void drawPath(Path path,Paint p){if(path.curved)curves++;else arrows++;}
            public void drawText(String s,float x,float y,Paint p){clock=s;}''',
    }.items():
        fixtures['android/graphics/' + name.split()[0] + '.java'] = 'package android.graphics;public class ' + name + '{' + body + '}'

    fixtures['android/graphics/Bitmap.java'] = """package android.graphics; public final class Bitmap {
        private final java.awt.image.BufferedImage image;
        public static int samples;
        Bitmap(java.awt.image.BufferedImage image){this.image=image;}
        public int getPixel(int x,int y){
            if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("UI sampling");
            samples++;return image.getRGB(x,y);
        }
    }"""
    add('graphics/BitmapFactory', """public static int decoded;
        public static volatile java.util.concurrent.CountDownLatch entered, release;
        public static Bitmap decodeByteArray(byte[] b, int offset, int len){
            if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("UI decode");
            try {
                if(entered!=null){entered.countDown();if(!release.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("Decode gate");}
                var image=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(b,offset,len));
                if(image==null)return null;
                decoded++;return new Bitmap(image);
            }catch(Exception e){throw new IllegalStateException(e);}
        }""")
    add('graphics/Canvas', """public final java.util.List<float[]> meshes=new java.util.ArrayList<>();
        public void drawBitmapMesh(Bitmap b,int w,int h,float[] xy,int start,int[] colors,int offset,Paint p){
            if(b==null||xy.length!=2*(w+1)*(h+1)||start!=0||offset!=0)throw new AssertionError("Bad mesh");
            for(int i=0;i<xy.length;i++)if(!(xy[i]>=0 && xy[i]<=(i%2==0?104:130)))throw new AssertionError("Clipped mesh");
            meshes.add(xy);
        }""")
