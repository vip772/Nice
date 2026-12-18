package com.nice.mm.runtime.host.home

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import kotlin.math.*

/** Decoration is procedural. Text, portrait, spectrum and controls are separate live layers. */
internal open class HomeMusicPaintedView(c:Context,private val style:Int,private val full:Boolean,
    private val state:()->MusicPaintState,private val action:(String)->Unit,private val seek:(Float)->Unit):View(c){
    private val services = HomeServices.of(c)
    private val music = services.music
    private val worker = HomeServices.of(c).worker
    private val covers = HomeServices.of(c).covers
    private val meteorPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {strokeCap=Paint.Cap.ROUND}
    private val meteorMatrix=Matrix()
    private var meteorShader=LinearGradient(0f,0f,1f,0f,0x00FF7A1A,0xFFFFB02E.toInt(),Shader.TileMode.CLAMP)
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var theme: MonetUiTheme.Colors? = null
    private var opaqueChrome = true

    private fun role(role: Role, original: Int): Int = theme?.color(role, original) ?: original

    private fun surface(role: Role, original: Int): Int =
        if (opaqueChrome) role(role, original) else original

    private fun originalShell(): Int = if (style == 2) 0xff303331.toInt() else 0xff111313.toInt()

    private fun label(original: Int, muted: Boolean = false, inControls: Boolean = false): Int {
        if (!opaqueChrome || theme == null) return original
        val base = originalShell()
        val changed = surface(Role.SURFACE, base)
        val originalPanel = if (style == 2) 0xaab3bbb3.toInt() else 0x773e4140
        val panel = if (inControls) surface(Role.SURFACE_VARIANT, originalPanel) else 0
        val before = if (inControls) composite(originalPanel, base) else base
        val after = if (inControls) composite(panel, changed) else changed
        val ink = role(if (muted) Role.ON_SURFACE_VARIANT else Role.ON_SURFACE, original)
        return MonetUiTheme.readable(ink, original, after, before)
    }

    private fun composite(foreground: Int, background: Int): Int {
        val alpha = foreground ushr 24
        var output = 0xff000000.toInt()
        for (shift in 0..16 step 8) {
            val above = foreground ushr shift and 255
            val below = background ushr shift and 255
            output = output or (((above * alpha + below * (255 - alpha) + 127) / 255) shl shift)
        }
        return output
    }

    private fun updateTheme(palette: MonetUiTheme.Colors?, hasOpaqueChrome: Boolean) {
        if (theme === palette && opaqueChrome == hasOpaqueChrome) return
        theme = palette
        opaqueChrome = hasOpaqueChrome
        // Keep one decoration per view. The custom photo and cover use their own caches.
        decoration = null
        barGradient = null
        spectrumGradient = null
        orbitShader = null
        meteorShader = LinearGradient(0f, 0f, 1f, 0f,
            role(Role.PRIMARY, 0x00ff7a1a), role(Role.PRIMARY, 0xffffb02e.toInt()), Shader.TileMode.CLAMP)
    }
    private val portraitClip=Path()
    private val portraitSource=Rect()
    private val portraitTarget=RectF()
    private val progressTrack=RectF()
    private var barGradient:LinearGradient?=null
    private var barGradientLeft=Float.NaN
    private var barGradientRight=Float.NaN
    private val icons=mutableMapOf<String,MusicIcon>()
    private val hits=mutableListOf<Pair<RectF,String>>()
    private val hitPool=mutableListOf<Pair<RectF,String>>()
    private var progress=RectF();private var tracking=false;private var downX=0f;private var downY=0f
    private var decoration:Bitmap?=null;private var decorationStyle=0;private var cardBackground:Bitmap?=null;private var backgroundRevision=-1L;private var backgroundGeneration=0;private var portrait:Bitmap?=null;private var custom=false;private var coverKey="";private var generation=0
    private var animationPhase=0f
    private var animationFrameAt=0L
    internal var homeCompact=false
    private var lastPlaying=false
        private var backgroundLoading=false
    private var backgroundDrawable:CalendarBackgroundDrawable?=null
    private var backgroundTransform:PhotoTransformController?=null
    private var backgroundTouch=false
    private var lyricSource="";private var lines=emptyList<Pair<Int,String>>();private var scroll=-1f;private var lastPosition=-1
    private var sx=1f;private var sy=1f
    private val visibleRect=Rect()
    private var portraitAngle=0f
    private var rotationFrameAt=0L
    private var scheduled=false
    private var needsRefresh=true
    private var customGeneration=0
    private var customLoading=false
    private var customReference:String?=null
    private var coverRequested=false
    private var cachedState:MusicPaintState?=null
    private val textPaint=android.text.TextPaint()
    private val boldTypeface=Typeface.create("sans-serif",Typeface.BOLD)
    private val changed:()->Unit={
        needsRefresh=true
        if(!state().playing){portraitAngle=0f;rotationFrameAt=0L;animationFrameAt=0L;animationPhase=0f;removeCallbacks(frame);scheduled=false;invalidate()}
        resumeFrames()
    }
    private val scrollListener=android.view.ViewTreeObserver.OnScrollChangedListener{resumeFrames()}
    private var observer:android.view.ViewTreeObserver?=null
    private fun visibleForFrames()=isAttachedToWindow&&isShown&&windowVisibility==VISIBLE&&hasWindowFocus()&&getGlobalVisibleRect(visibleRect)
    private val frame=object:Runnable{
        override fun run(){
            scheduled=false
            if(!visibleForFrames()){rotationFrameAt=0L;animationFrameAt=0L;return}
            val snapshot=state();cachedState=snapshot
            val now=android.os.SystemClock.uptimeMillis()
            if(style in 2..3&&!snapshot.playing){portraitAngle=0f;rotationFrameAt=0L;animationPhase=0f;animationFrameAt=0L}
            else if(style in 2..3){
                if(rotationFrameAt!=0L)portraitAngle=advancePortraitAngle(portraitAngle,now-rotationFrameAt,true)
                if(animationFrameAt!=0L)animationPhase=(animationPhase+(now-animationFrameAt)/1800f).mod(1f)
                rotationFrameAt=now;animationFrameAt=now
            }else rotationFrameAt=0L
            if(lastPlaying&&!snapshot.playing){portraitAngle=0f;animationPhase=0f;rotationFrameAt=0L;animationFrameAt=0L}
            lastPlaying=snapshot.playing
            invalidate();needsRefresh=false
            if(snapshot.playing){scheduled=true;postDelayed(this,33)}
        }
    }
    private fun resumeFrames(){
        if(!visibleForFrames()){removeCallbacks(frame);scheduled=false;rotationFrameAt=0L;animationFrameAt=0L;return}
        if(!scheduled){scheduled=true;postOnAnimation(frame)}
    }
    init{isClickable=true;isFocusable=true;contentDescription="样式${style}音乐播放器"}
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        music.setListener(changed)
        loadStyleTwoBackground()
        observer=viewTreeObserver.also{it.addOnScrollChangedListener(scrollListener)}
        loadCustomPortrait()
        resumeFrames()
    }
    private fun loadStyleTwoBackground(){
        if(full||style!=2||backgroundLoading)return
        val revision=HomeMusicStyleTwoBackground.revision(context)
        if(revision==backgroundRevision)return
        val request=++backgroundGeneration
        backgroundLoading=true
        worker.execute{
            val bitmap=HomeMusicStyleTwoBackground.load(context)
            services.main.post{
                if(!isAttachedToWindow||backgroundGeneration!=request)return@post
                backgroundTransform?.detach();backgroundTransform=null
                cardBackground=bitmap;backgroundRevision=revision;backgroundLoading=false
                backgroundDrawable=bitmap?.let{CalendarBackgroundDrawable(it,14*resources.displayMetrics.density,255)}
                if(bitmap!=null&&!full){
                    backgroundTransform=PhotoTransformController(this,"music_style2_$revision",{bitmap.width to bitmap.height},{backgroundDrawable?.setTransform(it);invalidate()})
                    backgroundTransform?.updateMatrix()
                }
                needsRefresh=true;invalidate()
                if(HomeMusicStyleTwoBackground.revision(context)!=revision)loadStyleTwoBackground()
            }
        }
    }
    private fun loadCustomPortrait(attempt:Int=0){
        val slot=if(style==2)HomeExtensionSettings.MUSIC_AVATAR_SLOT else HomeExtensionSettings.MUSIC_THREE_AVATAR_SLOT
        val reference=HomeImages.reference(context,slot)
        if(customLoading||reference==customReference)return
        customLoading=true
        val request=++customGeneration
        try { worker.execute{
            val exists=reference.isNotBlank()
            val bitmap=runCatching{HomeImages.load(context,slot)}.getOrNull()
            services.main.post{
                if(!isAttachedToWindow||customGeneration!=request)return@post
                customLoading=false
                if(reference!=HomeImages.reference(context,slot)){loadCustomPortrait();return@post}
                if(bitmap!=null){generation++;portrait=bitmap;custom=true;coverKey="";coverRequested=false}
                else if(!exists&&custom){generation++;custom=false;portrait=null;coverKey="";coverRequested=false}
                if(bitmap!=null||!exists)customReference=reference
                needsRefresh=true;resumeFrames()
                if(exists&&bitmap==null&&attempt<2)services.main.postDelayed({if(isAttachedToWindow&&customGeneration==request)loadCustomPortrait(attempt+1)},1000L*(attempt+1))
            }
        } } catch(failure:java.util.concurrent.RejectedExecutionException){customLoading=false;services.feature.report(failure)}
    }
    override fun onDetachedFromWindow(){
        backgroundTransform?.detach();backgroundTransform=null;backgroundDrawable=null
        music.removeListener(changed)
        observer?.takeIf{it.isAlive}?.removeOnScrollChangedListener(scrollListener);observer=null
        removeCallbacks(frame);scheduled=false;rotationFrameAt=0L;animationFrameAt=0L;generation++;customGeneration++;backgroundGeneration++;customLoading=false;customReference=null;backgroundLoading=false;coverKey="";coverRequested=false;cachedState=null;decoration=null;cardBackground=null;portrait=null;custom=false;backgroundRevision=-1L
        super.onDetachedFromWindow()
    }
    override fun onLayout(changed:Boolean,left:Int,top:Int,right:Int,bottom:Int){super.onLayout(changed,left,top,right,bottom);resumeFrames()}
    override fun onWindowFocusChanged(hasWindowFocus:Boolean){super.onWindowFocusChanged(hasWindowFocus);if(hasWindowFocus&&isAttachedToWindow){if(!customLoading)loadCustomPortrait();loadStyleTwoBackground()};resumeFrames()}
    override fun onWindowVisibilityChanged(visibility:Int){super.onWindowVisibilityChanged(visibility);resumeFrames()}
    override fun onVisibilityChanged(changedView:View,visibility:Int){super.onVisibilityChanged(changedView,visibility);if(isAttachedToWindow)post{resumeFrames()}}
    override fun onMeasure(w:Int,h:Int){val width=MeasureSpec.getSize(w);val desired=if(style==2&&!full)(HomeExtensionSettings.preferences(context).getInt(HomeExtensionSettings.MUSIC_STYLE_TWO_HEIGHT,if(homeCompact)123 else HomeExtensionSettings.MUSIC_STYLE_TWO_HEIGHT_DP).coerceIn(80,500)*resources.displayMetrics.density).toInt() else (width*0.58f).toInt();setMeasuredDimension(width,if(full)MeasureSpec.getSize(h)else resolveSize(desired,h))}
    private fun fill(canvas:Canvas,rect:RectF,color:Int,r:Float=0f){p.shader=null;p.style=Paint.Style.FILL;p.color=color;if(r>0)canvas.drawRoundRect(rect,r,r,p)else canvas.drawRect(rect,p)}
    private fun stroke(canvas:Canvas,path:Path,color:Int,width:Float){p.shader=null;p.style=Paint.Style.STROKE;p.strokeCap=Paint.Cap.ROUND;p.strokeJoin=Paint.Join.ROUND;p.strokeWidth=width;p.color=color;canvas.drawPath(path,p);p.style=Paint.Style.FILL}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas);val w=width.toFloat();val h=height.toFloat();if(w<=0||h<=0)return
        // Normalised layout only positions components. Glyphs, discs and portraits always use one scale.
        sx=w/360f;sy=h/(if(full)720f else 209f);hits.clear();val s=cachedState?.takeUnless{needsRefresh}?:state().also{cachedState=it};loadCover(s.coverUrl)
        if(style in 2..3&&!s.playing){portraitAngle=0f;rotationFrameAt=0L}
        val alpha=HomeExtensionSettings.preferences(context).getInt(HomeExtensionSettings.MUSIC_ALPHA,100).coerceIn(0,100)*255/100
        updateTheme(MonetUiTheme.current(context), full || (alpha == 255 && cardBackground == null))
        if(!full&&style==2){
            val rect=RectF(0f,0f,w,h)
            val image=cardBackground
            if(image!=null){backgroundDrawable?.let{it.bounds=Rect(0,0,width,height);it.alpha=alpha;it.draw(canvas)}}
            else fill(canvas,rect,surface(Role.SURFACE,Color.argb(alpha,48,51,49)),14*sx)
            styleTwoHome(canvas,s)
            return
        }
        if(decoration?.width!=width||decoration?.height!=height||decorationStyle!=style){decoration=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also{val bg=Canvas(it);if(style==2)graffiti(bg,w,h)else vinylBackground(bg,w,h)};decorationStyle=style};bitmapPaint.alpha=alpha;decoration?.let{canvas.drawBitmap(it,0f,0f,bitmapPaint)};bitmapPaint.alpha=255
        if(full){
            val positionText = time(s.position)
            val durationText = time(s.duration)
            if(style==2){drawPortrait(canvas,112*sx,187*sy,51*sx);text(canvas,s.title,50*sx,524*sy,23*sx,83*sx,label(Color.BLACK, inControls = true));text(canvas,"$positionText / $durationText",50*sx,546*sy,12*sx,105*sx,label(Color.BLACK, muted = true, inControls = true));spectrum(canvas,s,RectF(159*sx,501*sy,289*sx,546*sy));tools(canvas,s,384*sy,label(Color.BLACK))}
            else{drawPortrait(canvas,180*sx,204*sy,vinylPortraitRadius());text(canvas,s.title,180*sx,408*sy,29*sx,290*sx,label(Color.WHITE, inControls = true),true);text(canvas,"$positionText / $durationText",180*sx,438*sy,15*sx,290*sx,label(Color.WHITE, muted = true, inControls = true),true);lyrics(canvas,s);tools(canvas,s,682*sy,label(Color.WHITE))}
            icon(canvas,"⌕","search",326*sx,if(style==3)57*sy else 35*sy,23*sx,label(Color.WHITE))
            if(style==3)spectrum(canvas,s,RectF(18*sx,9*sy,342*sx,29*sy))
            val py = if (style == 2) 568 * sy else 582 * sy
            val left = 43 * sx
            val right = 317 * sx
            drawProgress(canvas, s, left, right, py, style == 2)
            text(canvas, positionText, left, py + 16*sx, 9*sx, 70*sx, label(Color.LTGRAY, muted = true, inControls = style == 2))
            text(canvas, durationText, right - 35*sx, py + 16*sx, 9*sx, 45*sx, label(Color.LTGRAY, muted = true, inControls = style == 2))
            val cy=if(style==2)605*sy else 634*sy;controls(canvas,s,cy,style==2)
        }else{
            drawPortrait(canvas,if(style==2)89*sx else 93*sx,if(style==2)105*sy else 116*sy,if(style==2)32*sx else vinylPortraitRadius())
            val left=if(style==2)143*sx else 171*sx;val top=if(style==2)86*sy else 87*sy
            text(canvas,s.title,left,top,if(style==2)15*sx else 17*sx,if(style==2)53*sx else 134*sx,label(Color.WHITE))
            text(canvas,"${time(s.position)} / ${time(s.duration)}",left,top+15*sx,9*sx,136*sx,label(Color.WHITE, muted = true))
            spectrum(canvas,s,if(style==2)RectF(202*sx,68*sy,292*sx,99*sy)else RectF(31*sx,22*sy,329*sx,36*sy))
            drawProgress(canvas,s,left,317*sx,if(style==2)109*sy else 116*sy,style==2)
            val y=if(style==2)133*sy else 145*sy;val color=label(Color.WHITE)
            icon(canvas,"|◀","previous",if(style==2)187*sx else 204*sx,y,19*sx,color)
            val x=if(style==2)220*sx else 246*sx;playIcon(canvas,s,x,y,if(style==2)20*sx else 18*sx,style==2)
            icon(canvas,"▶|","next",if(style==2)253*sx else 288*sx,y,19*sx,color)
            if(style==2)icon(canvas,"☰","favorites",281*sx,y,15*sx,color)
            else {
                icon(canvas,"▤","lyrics",204*sx,184*sy,17*sx,color)
                favoriteIcon(canvas,s,246*sx,184*sy,17*sx,color)
                icon(canvas,"☰","favorites",288*sx,184*sy,17*sx,color)
            }
        }
    }
    private fun styleTwoHome(canvas:Canvas,s:MusicPaintState){
        val density=resources.displayMetrics.density
        val coverCx=64*sx-4*density;val coverCy=height*0.40f+3*density;val radius=31*sx
        drawPortrait(canvas,coverCx,coverCy,radius)
        drawCoverOrbit(canvas,coverCx,coverCy,radius)
        val infoLeft=108*sx;val infoRight=width-112*sx
        text(canvas,s.title,infoLeft,coverCy-14*sy,15*sx,(infoRight-infoLeft).coerceAtLeast(20f),label(Color.WHITE))
        val positionText = time(s.position)
        val total = time(s.duration)
        text(canvas,s.artist.ifBlank{"$positionText / $total"},infoLeft,coverCy+17*sy,11*sx,(infoRight-infoLeft).coerceAtLeast(20f),label(0xFFE2E6E4.toInt(), muted = true))
        val controlX=width-82*sx+15*resources.displayMetrics.density;val gap=25*sx;val controlY=coverCy
        icon(canvas,"|◀","previous",controlX-gap,controlY,15*sx,label(Color.WHITE))
        playIcon(canvas,s,controlX,controlY,15*sx,false)
        icon(canvas,"▶|","next",controlX+gap,controlY,15*sx,label(Color.WHITE))
        val py=height-22*sy
        val singerBottom=coverCy+17*sy+3*sx
        val spectrumTop=maxOf(singerBottom,controlY+18*sx)+3*density
        val spectrumBottom=py-7*density
        drawMirroredSpectrum(canvas,s,infoLeft,controlX,spectrumTop,spectrumBottom)
        val left=65*sx;val right=width-65*sx
        drawProgress(canvas,s,left,right,py,true)
        text(canvas,positionText,15*sx,py+3*sx,9*sx,42*sx,label(Color.WHITE))
        p.textSize=9*sx;p.typeface=boldTypeface
        val totalWidth = p.measureText(total)
        text(canvas, total, width - 15*sx - totalWidth, py + 3*sx, 9*sx, totalWidth + sx, label(Color.WHITE))
        if(s.playing){
            val x=left+(right-left)*(if(s.duration>0)s.position.toFloat()/s.duration else 0f).coerceIn(0f,1f)
            val tail=(18+6*sin(animationPhase*2*PI).toFloat())*sx
            meteorMatrix.setScale(tail+3*sx,1f);meteorMatrix.postTranslate(x-tail,py);meteorShader.setLocalMatrix(meteorMatrix)
            meteorPaint.shader=meteorShader;meteorPaint.strokeWidth=5*sx;meteorPaint.alpha=(180+75*sin(animationPhase*2*PI)).toInt().coerceIn(0,255)
            canvas.save();canvas.clipRect(left,py-8*sx,right,py+8*sx);canvas.drawLine(x-tail,py,x+3*sx,py,meteorPaint);canvas.restore()
        }
    }
    private val orbitOutline=Path()
    private val orbitTrail=Path()
    private val orbitMeasure=PathMeasure()
    private val orbitPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
    private val orbitMatrix=Matrix()
    private var orbitShader:SweepGradient?=null
    private var orbitX=-1f;private var orbitY=-1f;private var orbitRadius=-1f
    private fun drawCoverOrbit(c:Canvas,x:Float,y:Float,radius:Float){
        val d=resources.displayMetrics.density
        // The core stroke's inner edge sits 1dp outside the image.
        val ringRadius=radius+2.5f*d
        if(orbitShader==null||orbitX!=x||orbitY!=y||orbitRadius!=ringRadius){
            orbitX=x;orbitY=y;orbitRadius=ringRadius
            orbitOutline.reset();orbitOutline.addCircle(x,y,ringRadius,Path.Direction.CW);orbitMeasure.setPath(orbitOutline,true)
            orbitShader=SweepGradient(x,y,intArrayOf(role(Role.PRIMARY, 0xffff304f.toInt()), role(Role.SECONDARY, 0xffba40ff.toInt()), role(Role.PRIMARY_CONTAINER, 0xff357cff.toInt()), role(Role.PRIMARY, 0xffff304f.toInt())),floatArrayOf(0f,1f/3f,2f/3f,1f))
        }
        val phase=animationPhase
        orbitMatrix.setRotate(phase*360f,x,y);orbitShader?.setLocalMatrix(orbitMatrix);orbitPaint.shader=orbitShader
        GradientOrbitStroke.draw(c,orbitOutline,orbitTrail,orbitMeasure,orbitPaint,orbitMeasure.length,phase,3*d,d)
        orbitPaint.shader=null
    }
    private val spectrumGlow=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND}
    private val spectrumCore=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND}
    private var spectrumGradient:LinearGradient?=null
    private var spectrumLeft=-1f;private var spectrumRight=-1f
    private fun drawMirroredSpectrum(c:Canvas,s:MusicPaintState,left:Float,right:Float,top:Float,bottom:Float){
        if(!s.playing||bottom<=top||right<=left)return
        if(spectrumGradient==null||spectrumLeft!=left||spectrumRight!=right){
            spectrumLeft=left;spectrumRight=right
            spectrumGradient=LinearGradient(left,0f,right,0f,intArrayOf(role(Role.PRIMARY, 0xff12caff.toInt()), role(Role.SECONDARY_CONTAINER, 0xffb7f2ff.toInt()), role(Role.ON_SURFACE, 0xffe8eeff.toInt()), role(Role.PRIMARY_CONTAINER, 0xffce70ff.toInt()), role(Role.SECONDARY, 0xffff69dc.toInt())),floatArrayOf(0f,.3f,.5f,.75f,1f),Shader.TileMode.CLAMP)
        }
        val center=(top+bottom)/2;val maxHeight=(bottom-top)/2
        val count=48;val step=(right-left)/count
        spectrumGlow.shader=spectrumGradient;spectrumCore.shader=spectrumGradient
        spectrumGlow.strokeWidth=step*.95f;spectrumGlow.alpha=65
        spectrumCore.strokeWidth=step*.43f;spectrumCore.alpha=255
        // Mirror real FFT magnitudes around one horizontal axis. No synthetic noise/beat.
        for(i in 0 until count){
            val amplitude=s.spectrum.getOrElse(i*s.spectrum.size/count){0f}.coerceIn(0f,1f)
            if(amplitude<=.01f)continue
            val h=(sqrt(amplitude)*maxHeight).coerceAtMost(maxHeight-spectrumGlow.strokeWidth/2).coerceAtLeast(0f)
            val x=left+(i+.5f)*step
            c.drawLine(x,center-h,x,center+h,spectrumGlow)
            c.drawLine(x,center-h,x,center+h,spectrumCore)
        }
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);backgroundTransform?.updateMatrix()}
    private fun graffiti(c:Canvas,w:Float,h:Float){
        fill(c,RectF(0f,0f,w,h),surface(Role.SURFACE, originalShell()),14*sx)
        texture(c,w,h,surface(Role.OUTLINE, 0x225e625d))
        val save=c.save();c.scale(sx,sy)
        // Fixed paths form the paint and paper decoration, never sample player components.
        val pink=Path().apply{moveTo(29f,if(full)102f else 48f);cubicTo(78f,if(full)149f else 76f,130f,if(full)90f else 34f,169f,if(full)139f else 74f);cubicTo(105f,if(full)112f else 45f,65f,if(full)200f else 117f,24f,if(full)155f else 89f)}
        stroke(c,pink,role(Role.SECONDARY, 0xffff16ab.toInt()),if(full)18f else 12f)
        val cyan=Path().apply{moveTo(111f,if(full)116f else 48f);cubicTo(238f,if(full)124f else 84f,287f,if(full)343f else 168f,180f,if(full)355f else 146f);cubicTo(229f,if(full)254f else 79f,70f,if(full)262f else 136f,68f,if(full)305f else 148f)}
        stroke(c,cyan,role(Role.PRIMARY, 0xff00f2e7.toInt()),if(full)24f else 15f)
        val rnd=java.util.Random(19);for(i in 0..95){p.color=if(i%2==0)role(Role.SECONDARY, 0xfffc149b.toInt())else role(Role.PRIMARY, 0xff02d6cf.toInt());val x=20+rnd.nextFloat()*315;val y=if(full)80+rnd.nextFloat()*310 else 35+rnd.nextFloat()*135;c.drawCircle(x,y,0.5f+rnd.nextFloat()*2,p)}
        val paper=Path().apply{moveTo(27f,if(full)94f else 46f);lineTo(132f,if(full)79f else 35f);lineTo(170f,if(full)279f else 149f);lineTo(146f,if(full)285f else 154f);lineTo(137f,if(full)279f else 150f);lineTo(128f,if(full)289f else 158f);lineTo(40f,if(full)307f else 165f);close()};p.color=surface(Role.SURFACE_VARIANT, 0xffdfe2d6.toInt());c.drawPath(paper,p)
        p.color=surface(Role.OUTLINE, 0xff66695c.toInt());for(i in 0..65){val x=40+rnd.nextFloat()*80;val y=if(full)104+rnd.nextFloat()*174 else 53+rnd.nextFloat()*93;c.drawCircle(x,y,0.35f,p)}
        fill(c,if(full)RectF(37f,463f,322f,648f)else RectF(139f,62f,323f,161f),surface(Role.SURFACE_VARIANT, 0xaab3bbb3.toInt()),if(full)19f else 10f)
        p.style=Paint.Style.STROKE;p.strokeWidth=0.8f;p.color=surface(Role.OUTLINE, 0x88ffffff.toInt());c.drawRoundRect(if(full)RectF(37f,463f,322f,648f)else RectF(139f,62f,323f,161f),if(full)19f else 10f,if(full)19f else 10f,p);p.style=Paint.Style.FILL
        // Neon brush mark and hand-drawn signature flourish are purely decoration.
        val lime=Path().apply{moveTo(280f,if(full)631f else 150f);lineTo(313f,if(full)614f else 137f);lineTo(295f,if(full)652f else 166f);lineTo(337f,if(full)633f else 145f)};stroke(c,lime,role(Role.PRIMARY, 0xffbdff00.toInt()),if(full)10f else 7f)
        val ink=Path().apply{moveTo(17f,if(full)361f else 162f);cubicTo(37f,if(full)305f else 128f,45f,if(full)388f else 189f,65f,if(full)345f else 157f);cubicTo(64f,if(full)383f else 191f,80f,if(full)323f else 151f,104f,if(full)362f else 174f)};stroke(c,ink,label(Color.WHITE),2f)
        c.restoreToCount(save)
    }
    private fun vinylBackground(c:Canvas,w:Float,h:Float){
        fill(c,RectF(0f,0f,w,h),surface(Role.SURFACE, originalShell()),12*sx);texture(c,w,h,surface(Role.OUTLINE, 0x333e4140))
        val cx=if(full)180*sx else 93*sx;val cy=if(full)204*sy else 116*sy;val radius=if(full)min(153*sx,153*sy) else 68*sx
        p.shader=RadialGradient(cx,cy,radius,intArrayOf(surface(Role.SURFACE_VARIANT, 0xff343635.toInt()), surface(Role.BACKGROUND, 0xff070808.toInt()), surface(Role.SURFACE_VARIANT, 0xff333534.toInt()), surface(Role.BACKGROUND, 0xff060707.toInt())),floatArrayOf(0f,0.49f,0.73f,1f),Shader.TileMode.CLAMP);c.drawCircle(cx,cy,radius,p);p.shader=null
        p.style=Paint.Style.STROKE;p.strokeWidth=0.6f*sx;for(i in 0..68){p.color=if(i%3==0)surface(Role.OUTLINE, 0xff424543.toInt())else surface(Role.SURFACE_VARIANT, 0xff252827.toInt());c.drawCircle(cx,cy,radius*(0.48f+i*0.0073f),p)};p.style=Paint.Style.FILL

        if(full){fill(c,RectF(34*sx,373*sy,326*sx,555*sy),surface(Role.SURFACE_VARIANT, 0x773e4140),19*sx);p.color=surface(Role.OUTLINE, 0x447b817c);p.style=Paint.Style.STROKE;p.strokeWidth=sx;c.drawRoundRect(RectF(34*sx,373*sy,326*sx,555*sy),19*sx,19*sx,p);p.style=Paint.Style.FILL}
    }
    private fun texture(c:Canvas,w:Float,h:Float,color:Int){val r=java.util.Random(71);p.color=color;for(i in 0..1800){val x=r.nextFloat()*w;val y=r.nextFloat()*h;c.drawCircle(x,y,0.25f+0.35f*sx,p)}}
    // The retained upper arm ends at the first bend. Account for its round cap,
    // then overlap its visible edge by 2 physical dp rather than scaled artwork units.
    private fun vinylPortraitRadius():Float {
        val cx=if(full)180*sx else 93*sx;val cy=if(full)204*sy else 116*sy
        val ex=(if(full)315*sx else 149*sx)-2*sx
        val ey=(if(full)91*sy else 61*sy)+27*sx
        return hypot(ex-cx,ey-cy)-1.5f*sx+2f*resources.displayMetrics.density
    }
    private fun drawVinylArm(c:Canvas){
        val tx=if(full)315*sx else 149*sx;val ty=if(full)91*sy else 61*sy
        val arm=Path().apply{moveTo(tx,ty);lineTo(tx-2*sx,ty+27*sx)}
        stroke(c,arm,role(Role.OUTLINE, 0xff949694.toInt()),3*sx);p.color=surface(Role.SURFACE_VARIANT, 0xff686b68.toInt());c.drawCircle(tx,ty,5*sx,p)
    }
    private fun drawPortrait(c:Canvas,x:Float,y:Float,r:Float){val save=c.save();portraitClip.reset();portraitClip.addCircle(x,y,r,Path.Direction.CW);c.clipPath(portraitClip);if(style==3||style==2&&!full)c.rotate(portraitAngle,x,y);val b=portrait;if(b!=null){val n=min(b.width,b.height);p.color=Color.WHITE;portraitSource.set((b.width-n)/2,(b.height-n)/2,(b.width+n)/2,(b.height+n)/2);portraitTarget.set(x-r,y-r,x+r,y+r);c.drawBitmap(b,portraitSource,portraitTarget,bitmapPaint)}else{p.color=surface(Role.SURFACE_VARIANT, 0xff535a57.toInt());c.drawCircle(x,y,r,p);p.color=label(0xffb7c0bb.toInt());c.drawCircle(x,y-r*0.23f,r*0.25f,p);portraitTarget.set(x-r*0.55f,y+r*0.08f,x+r*0.55f,y+r*0.86f);c.drawOval(portraitTarget,p)};c.restoreToCount(save);if(style==3)drawVinylArm(c)}
    private fun loadCover(url:String){
        if(custom)return
        // A cached replacement must also invalidate an older in-flight download.
        if(url!=coverKey){coverKey=url;generation++;coverRequested=false}
        // Cache lookup remains immediate while the optional custom photo is checked.
        covers.get(url)?.let{bitmap->portrait=bitmap;return}
        if(customLoading||coverRequested||url.isBlank())return
        val request=generation
        coverRequested=true
        try { worker.execute{
            // HomeDownloads publishes its result to the owner cache before UI delivery.
            val bitmap = HomeDownloads.bitmap(services, url)
            services.main.post{if(isAttachedToWindow&&generation==request&&!custom){if(bitmap!=null)portrait=bitmap;invalidate()}}
        } } catch(failure:java.util.concurrent.RejectedExecutionException){coverRequested=false;services.feature.report(failure)}
    }

    private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float,max:Float,color:Int,center:Boolean=false){p.shader=null;p.color=color;p.typeface=boldTypeface;p.textSize=size;textPaint.set(p);val t=android.text.TextUtils.ellipsize(s,textPaint,max,android.text.TextUtils.TruncateAt.END).toString();HomeForeground.paint(p,!opaqueChrome,2*resources.displayMetrics.density);c.drawText(t,if(center)x-p.measureText(t)/2 else x,y,p);p.clearShadowLayer()}
    private fun spectrum(c:Canvas,s:MusicPaintState,area:RectF){if(barGradient==null||barGradientLeft!=area.left||barGradientRight!=area.right){barGradientLeft=area.left;barGradientRight=area.right;barGradient=LinearGradient(area.left,0f,area.right,0f,if(style==2)intArrayOf(role(Role.SECONDARY, 0xffff109a.toInt()), role(Role.PRIMARY, 0xff08f6de.toInt()))else intArrayOf(role(Role.PRIMARY, 0xffc2ff00.toInt()), role(Role.SECONDARY, 0xff00ffd9.toInt()), role(Role.PRIMARY_CONTAINER, 0xffff139c.toInt())),null,Shader.TileMode.CLAMP)};p.shader=barGradient;for(i in 0..63){val value=if(s.playing)s.spectrum.getOrElse(i){0f}else 0f;val bw=area.width()/64;val hh=max(sx,value*area.height());c.drawRect(area.left+i*bw,area.bottom-hh,area.left+(i+0.65f)*bw,area.bottom,p)};p.shader=null}
    private fun drawProgress(c:Canvas,s:MusicPaintState,left:Float,right:Float,y:Float,lime:Boolean){
        progress.set(left,y-14*sx,right,y+14*sx)
        p.shader=null;p.color=role(Role.OUTLINE, if(style==2&&!full)0xaaffffff.toInt() else 0xff777d79.toInt())
        progressTrack.set(left,y-sx,right,y+sx);c.drawRoundRect(progressTrack,sx,sx,p)
        val x=left+(right-left)*(if(s.duration>0)s.position.toFloat()/s.duration else 0f).coerceIn(0f,1f)
        p.color=role(Role.PRIMARY, if(style==2&&!full)0xffffa12a.toInt() else if(lime)0xffabff00.toInt() else Color.WHITE)
        progressTrack.set(left,y-sx,x,y+sx);c.drawRoundRect(progressTrack,sx,sx,p);if(style!=2||full)c.drawCircle(x,y,2.5f*sx,p)
    }

    private fun icon(c:Canvas,key:String,act:String,x:Float,y:Float,size:Float,color:Int){val bounds=size/0.52f;val v=icons.getOrPut(key){MusicIcon(context,key)};v.exposedForeground=!opaqueChrome;v.setTextColor(color);if(v.width!=bounds.toInt()||v.height!=bounds.toInt())v.layout(0,0,bounds.toInt(),bounds.toInt());val save=c.save();c.translate(x-bounds/2,y-bounds/2);v.draw(c);c.restoreToCount(save);val hit=max(18*sx,size*0.7f);val index=hits.size;val entry=hitPool.getOrNull(index)?.takeIf{it.second==act}?: (RectF() to act).also{if(index<hitPool.size)hitPool[index]=it else hitPool.add(it)};entry.first.set(x-hit,y-hit,x+hit,y+hit);hits.add(entry)}
    private fun playIcon(c: Canvas, s: MusicPaintState, x: Float, y: Float, r: Float, dark: Boolean) {
        val fill = if (dark) Role.PRIMARY else Role.ON_SURFACE
        p.color = if (dark) role(fill, Color.BLACK) else label(Color.WHITE)
        HomeForeground.paint(p, !opaqueChrome, 2 * resources.displayMetrics.density)
        if (dark) c.drawCircle(x, y, r, p) else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * sx
            c.drawCircle(x, y, r, p)
            p.style = Paint.Style.FILL
        }
        p.clearShadowLayer()
        val original = 0xffb4ff00.toInt()
        val glyph = if (dark) MonetUiTheme.readable(role(Role.ON_PRIMARY, original), original, p.color, Color.BLACK)
            else label(Color.WHITE)
        icon(c, if (s.playing) "Ⅱ" else "▶", "play", x, y, r * .9f, glyph)
    }
    private fun favoriteIcon(c:Canvas,s:MusicPaintState,x:Float,y:Float,size:Float,color:Int){
        icon(c,if(s.favorite)"♥" else "♡","favorite",x,y,size,if(s.favorite)Color.RED else color)
    }
    private fun controls(c:Canvas,s:MusicPaintState,y:Float,dark:Boolean){
        val color=label(if(dark) Color.BLACK else Color.WHITE, inControls = dark)
        icon(c,"|◀","previous",(if(style==2)64f else 107f)*sx,y,25*sx,color)
        playIcon(c,s,(if(style==2)132f else 180f)*sx,y,25*sx,dark)
        icon(c,"▶|","next",(if(style==2)200f else 253f)*sx,y,25*sx,color)
        if(style==2){favoriteIcon(c,s,252*sx,y,21*sx,color);icon(c,"☰","favorites",300*sx,y,18*sx,color)}
    }
    private fun tools(c:Canvas,s:MusicPaintState,y:Float,color:Int){
        if(style==2){
            val xs=floatArrayOf(178f,216f,254f,292f)
            arrayOf("☷","♫","◷","▤").forEachIndexed{i,key->icon(c,key,arrayOf("versions","quality","timer","lyrics")[i],xs[i]*sx,y,21*sx,color)}
        }else{
            val keys=arrayOf("☷","♫","♡","◷","▤")
            val actions=arrayOf("versions","quality","favorite","timer","lyrics")
            keys.forEachIndexed{i,key->val x=(60f+i*60f)*sx
                if(actions[i]=="favorite")favoriteIcon(c,s,x,y,21*sx,color)else icon(c,key,actions[i],x,y,21*sx,color)
            }
        }
    }
    private fun lyrics(c:Canvas,s:MusicPaintState){if(lyricSource!=s.lyric){lyricSource=s.lyric;lines=HomeMusicLyrics.parse(s.lyric);scroll=-1f;lastPosition=-1};val save=c.save();c.clipRect(43*sx,461*sy,317*sx,544*sy);if(lines.isEmpty())text(c,"暂无同步歌词",180*sx,495*sy,16*sx,260*sx,label(Color.LTGRAY, muted = true, inControls = true),true)else{val index=HomeMusicLyrics.indexAt(lines,s.position);if(lastPosition<0||abs(lastPosition-s.position)>1500||index<scroll||!s.playing)scroll=index.toFloat()else scroll+=(index-scroll)*0.09f;lastPosition=s.position;for(i in max(0,floor(scroll).toInt()-1)..min(lines.lastIndex,ceil(scroll).toInt()+2))text(c,lines[i].second,180*sx,489*sy+(i-scroll)*35*sy,17*sx,263*sx,if(i==index)label(Color.WHITE, inControls = true) else label(Color.LTGRAY, muted = true, inControls = true),true)};c.restoreToCount(save)}
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(!full&&backgroundTransform!=null){
            if(e.actionMasked==MotionEvent.ACTION_DOWN)backgroundTouch=!progress.contains(e.x,e.y)&&hits.none{it.first.contains(e.x,e.y)}
            if(backgroundTouch){
                val editing=backgroundTransform?.isEditing()==true
                backgroundTransform?.onTouchEvent(e)
                if(editing||backgroundTransform?.isEditing()==true){if(e.actionMasked==MotionEvent.ACTION_UP||e.actionMasked==MotionEvent.ACTION_CANCEL)backgroundTouch=false;return true}
            }
        }
        when(e.actionMasked){MotionEvent.ACTION_DOWN->{downX=e.x;downY=e.y;tracking=progress.contains(e.x,e.y);parent?.requestDisallowInterceptTouchEvent(tracking);return true};MotionEvent.ACTION_MOVE->{if(tracking)seek(((e.x-progress.left)/progress.width()).coerceIn(0f,1f));return true};MotionEvent.ACTION_CANCEL->{tracking=false;parent?.requestDisallowInterceptTouchEvent(false);return true};MotionEvent.ACTION_UP->{parent?.requestDisallowInterceptTouchEvent(false);if(tracking){seek(((e.x-progress.left)/progress.width()).coerceIn(0f,1f));tracking=false;return true};if(abs(e.x-downX)>12*sx||abs(e.y-downY)>12*sx)return true;performClick();val hit=hits.filter{it.first.contains(e.x,e.y)}.minByOrNull{val dx=e.x-it.first.centerX();val dy=e.y-it.first.centerY();dx*dx+dy*dy};if(hit!=null)action(hit.second)else if(!full)action("open");return true}};return true}
    override fun performClick():Boolean{super.performClick();return true}
    private fun time(ms:Int)="%02d:%02d".format(ms.coerceAtLeast(0)/60000,ms.coerceAtLeast(0)/1000%60)

}
internal data class MusicPaintState(val title:String,val position:Int,val duration:Int,val playing:Boolean,val spectrum:FloatArray,val lyric:String="",val coverUrl:String="",val favorite:Boolean=false,val artist:String="")

/** Paused portraits are immediately upright; playback keeps the 12-second turn. */
internal fun advancePortraitAngle(angle:Float,elapsedMs:Long,playing:Boolean):Float =
    if(playing)(angle+elapsedMs.coerceAtLeast(0).toFloat()*360f/12000f)%360f else 0f
