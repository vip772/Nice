package com.nice.mm.runtime.host.home

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicReference

internal data class HomeMusicSong(val title:String,val artist:String,val playUrl:String,val coverUrl:String,val lyric:String,val source:String="QQ音乐",val sourceId:String="")

internal class HomeMusic(private val services: HomeServices) {
    private val worker = services.worker
    private val main = services.main
    private val qq = QQMusicClient(::requestQQMusic)

    private fun requestQQMusic(url: String, body: String?, headers: Map<String, String>): String? {
        val connection = services.track(URL(url).openConnection() as HttpURLConnection)
        return try {
            connection.connectTimeout = 30_000
            connection.readTimeout = 30_000
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            if (connection.responseCode !in 200..299) null else connection.inputStream.use { HomeHttp.readText(it) }
        } finally {
            // Keep a failed disconnect in the owning HomeServices cleanup set.
            connection.disconnect()
            services.untrack(connection)
        }
    }


    private class StreamRequest(val song: HomeMusicSong, val quality: Int?)

    // Identity, not just song ID: a result from an earlier A → B → A must not win.
    private val pendingStream = AtomicReference<StreamRequest?>()
    private var player: MediaPlayer? = null
    private var current: HomeMusicSong? = null
    private var preparing = false
    private var playing = false
    private var shuffle=false;private var visualizer:android.media.audiofx.Visualizer?=null;@Volatile private var spectrum=FloatArray(64);private var spectrumWarned=false;private var liked=false; private var timerTask:Runnable?=null; private var lyricWindow:android.view.WindowManager?=null; private var lyricView:TextView?=null
    private val listeners=mutableSetOf<()->Unit>()
    private fun prefs(c:Context)=HomeStorage.preferences(c,HomeExtensionSettings.PREFS)
    fun style(c:Context)=prefs(c).getInt(HomeExtensionSettings.MUSIC_STYLE,1).let{if(it in 2..3)it else 1}
    fun setListener(l:()->Unit){listeners+=l}; fun removeListener(l:()->Unit){listeners-=l}
    private fun changed()=main.post{playerSampleAt=0L;if(lyricView!=null){main.removeCallbacks(lyricTick);main.post(lyricTick)};listeners.toList().forEach{it()}}
    private fun dp(c:Context,n:Int)=(n*c.resources.displayMetrics.density).toInt()
    private fun playerChrome(context: Context) = MonetUiTheme.color(context, Role.SURFACE, 0xff102330.toInt())

    private fun playerText(context: Context, original: Int, subdued: Boolean = false): Int {
        val role = if (subdued) Role.ON_SURFACE_VARIANT else Role.ON_SURFACE
        return MonetUiTheme.readable(
            MonetUiTheme.color(context, role, original), original, playerChrome(context), 0xff102330.toInt(),
        )
    }

    private fun rounded(c:Context,color:Int,r:Int=18)=GradientDrawable().apply{setColor(color);cornerRadius=dp(c,r).toFloat()}
    private fun txt(c:Context,s:String,size:Float,color:Int=Color.WHITE)=TextView(c).apply{text=s;textSize=size;setTextColor(color);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
    private fun storeSong(c:Context,s:HomeMusicSong){prefs(c).edit().putString("title",s.title).putString("artist",s.artist).putString("url",s.playUrl).putString("cover",s.coverUrl).putString("lyric",s.lyric).putString("source",s.source).putString("source_id",s.sourceId).apply()}
    private fun load(c: Context): HomeMusicSong? {
        val p = prefs(c)
        val url = p.getString("url", "").orEmpty()
        val id = p.getString("source_id", "").orEmpty()
        if (url.isBlank() && id.isBlank()) return null
        // Older selections could be persisted before a URL had been resolved.
        val song = HomeMusicSong(
            p.getString("title", "音乐").orEmpty(), p.getString("artist", "").orEmpty(), url,
            p.getString("cover", "").orEmpty(), p.getString("lyric", "").orEmpty(),
            p.getString("source", "QQ音乐").orEmpty(), id,
        )
        return song.takeIf { url.isNotBlank() || HomeMusicSources.canRefresh(it) }
    }
    private fun favorites(c:Context):MutableList<HomeMusicSong>{val j=runCatching{org.json.JSONArray(prefs(c).getString("music_favorites","[]"))}.getOrDefault(org.json.JSONArray());return (0 until j.length()).mapNotNull{i->runCatching{val o=j.getJSONObject(i);HomeMusicSong(o.getString("title"),o.getString("artist"),o.getString("url"),o.optString("cover"),o.optString("lyric"),o.optString("source"),o.optString("id"))}.getOrNull()}.toMutableList()}
    private var favoriteRevision=0L
    private var paintedFavoriteRevision=-1L
    private var paintedFavoriteSong:HomeMusicSong?=null
    private var paintedFavorite=false
    private fun saveFavorites(c:Context,list:List<HomeMusicSong>){val j=org.json.JSONArray();list.forEach{s->j.put(org.json.JSONObject().put("title",s.title).put("artist",s.artist).put("url",s.playUrl).put("cover",s.coverUrl).put("lyric",s.lyric).put("source",s.source).put("id",s.sourceId))};prefs(c).edit().putString("music_favorites",j.toString()).apply();favoriteRevision++}
    private fun sameSong(a:HomeMusicSong,b:HomeMusicSong?)=b!=null&&a.source==b.source&&(if(a.sourceId.isNotBlank()&&b.sourceId.isNotBlank())a.sourceId==b.sourceId else a.title==b.title&&a.artist==b.artist)
    private fun isFavorite(c:Context,s:HomeMusicSong)=favorites(c).any{sameSong(it,s)}
    private fun toggleFavorite(c:Context,s:HomeMusicSong){val list=favorites(c);if(list.any{sameSong(it,s)})list.removeAll{sameSong(it,s)}else if(list.size<64)list.add(0,s);saveFavorites(c,list);changed()}
    private fun loadCover(v:ImageView,url:String){if(url.isBlank())return;val target=java.lang.ref.WeakReference(v);worker.execute{val bitmap=HomeDownloads.bitmap(services,url);main.post{if(services.isActive())target.get()?.setImageBitmap(bitmap)}}}
    private fun qqSong(t:QQMusicTrack)=HomeMusicSong(t.title,t.singer,t.playUrl,t.coverUrl,t.lyric,"QQ音乐",t.mid)
    private fun searchSource(query:String,source:String,done:(List<HomeMusicSong>)->Unit){
        worker.execute{
            val songs=runCatching{
                if(source==HomeMusicAggregate.CHANNEL) HomeMusicAggregate.search(query)
                else if(source=="QQ音乐") (qq.search(query) as? QQMusicSearchResult.Success)?.track?.let{listOf(qqSong(it))}?:emptyList()
                else HomeMusicSources.searchMany(query,source)
            }.getOrDefault(emptyList()).filter{it.source==source || (source==HomeMusicAggregate.CHANNEL && HomeMusicAggregate.owns(it.source))}.distinctBy{it.source+"\u0000"+it.sourceId.ifBlank{it.title+"\u0000"+it.artist}}
            main.post{done(songs)}
        }
    }
    private fun searchAll(query:String,done:(List<HomeMusicSong>)->Unit){
        val result=java.util.Collections.synchronizedList(mutableListOf<HomeMusicSong>());val pending=java.util.concurrent.atomic.AtomicInteger(4)
        listOf<()->List<HomeMusicSong>>({(qq.search(query) as? QQMusicSearchResult.Success)?.track?.let{listOf(qqSong(it))}?:emptyList()}, {HomeMusicSources.searchMany(query,"网易云")},{HomeMusicSources.searchMany(query,"酷我")},{HomeMusicSources.searchMany(query,"咪咕")}).forEach{task->worker.execute{runCatching{result.addAll(task())};if(pending.decrementAndGet()==0){val songs=result.toList().distinctBy{it.source+it.sourceId}.sortedBy{if(it.source=="QQ音乐")0 else 1};main.post{done(songs)}}}}
    }
    fun search(c:Context,query:String,callback:(HomeMusicSong?)->Unit)=searchAll(query){songs->songs.firstOrNull()?.let{storeSong(c,it)};callback(songs.firstOrNull())}

    private fun musicEnabled() = services.isActive() && services.preferences.getBoolean(HomeExtensionSettings.MUSIC, false)

    private fun play(c: Context, song: HomeMusicSong, fromSearch: Boolean = false) {
        if (!musicEnabled()) return
        val active = player
        if (active != null && sameSong(song, current)) {
            pendingStream.set(null)
            if (preparing) return
            runCatching {
                if (playing) {
                    active.pause()
                    playing = false
                } else if (!active.isPlaying) {
                    active.start()
                    playing = true
                    if (visualizer == null) captureSpectrum(c, active)
                }
                changed()
            }.onFailure { toast(c, "播放器正在准备，请稍后再试") }
            return
        }

        // Only an immediate search result (QQ) or a legacy URL-only song can skip resolution.
        if ((fromSearch && song.playUrl.isNotBlank()) || !HomeMusicSources.canRefresh(song)) {
            pendingStream.set(null)
            if (song.playUrl.isBlank()) toast(c, "该歌曲暂无可用播放地址") else startPlayer(song)
            return
        }
        requestStream(song)
    }

    private fun requestStream(song: HomeMusicSong, quality: Int? = null) {
        if (!musicEnabled()) return
        // null = normal playback; an explicit quality selection also restores the position.
        val previous = pendingStream.get()
        if (previous != null && previous.quality == quality && sameSong(previous.song, song)) return
        val request = StreamRequest(song, quality)
        pendingStream.set(request)
        val context = services.hostContext()
        try {
            worker.execute {
                if (pendingStream.get() !== request) return@execute
                val resolved = runCatching { HomeMusicSources.resolvePlayback(song, quality ?: 0, qq) }.getOrNull()
                if (pendingStream.get() !== request) return@execute
                val posted = main.post {
                    if (!pendingStream.compareAndSet(request, null) || !musicEnabled()) return@post
                    if (resolved == null) {
                        toast(context, if (quality == null) "该歌曲暂无可用播放地址" else "当前音源未返回该音质的可用地址")
                        return@post
                    }
                    val position = if (quality != null && sameSong(song, current)) {
                        runCatching { player?.currentPosition ?: 0 }.getOrDefault(0)
                    } else 0
                    startPlayer(resolved, position)
                }
                if (!posted) pendingStream.compareAndSet(request, null)
            }
            if (quality == null && song.playUrl.isBlank()) toast(context, "正在获取播放地址…")
        } catch (_: RejectedExecutionException) {
            if (pendingStream.compareAndSet(request, null)) toast(context, "播放请求繁忙，请稍后重试")
        }
    }

    private fun releasePlayer() {
        val old = player
        player = null
        sampledPlayer = null
        preparing = false
        playing = false
        releaseSpectrum()
        old?.release()
    }

    // Already resolved: never re-enter play(), re-resolve or toggle a quality change.
    private fun startPlayer(song: HomeMusicSong, position: Int = 0) {
        val context = services.hostContext()
        releasePlayer()
        current = song
        preparing = true
        changed()
        try {
            val mp = MediaPlayer()
            player = mp
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.setDataSource(song.playUrl)
            mp.setOnSeekCompleteListener { if (player === it) changed() }
            mp.setOnPreparedListener {
                if (player !== it || !musicEnabled()) return@setOnPreparedListener
                if (pendingStream.get() != null) {
                    releasePlayer()
                    changed()
                    return@setOnPreparedListener
                }
                preparing = false
                try {
                    if (position > 0) it.seekTo(position)
                    it.start()
                } catch (_: IllegalStateException) {
                    releasePlayer()
                    changed()
                    toast(context, "该音源暂时无法播放")
                    return@setOnPreparedListener
                }
                playing = true
                // Commit only a stream which actually started. A failed selection must not
                // replace the last playable song or rewrite the favorites list.
                try {
                    storeSong(context, song)
                } catch (_: IllegalArgumentException) {
                    toast(context, "歌曲信息超出保存限制，未更新上次播放")
                }
                captureSpectrum(services.currentActivity() ?: context, it)
                changed()
                updateLyric(song)
            }
            mp.setOnCompletionListener {
                if (player !== it || !musicEnabled()) return@setOnCompletionListener
                releaseSpectrum()
                playing = false
                changed()
                if (pendingStream.get() == null && favorites(context).isNotEmpty()) next(context)
            }
            mp.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    releasePlayer()
                    changed()
                    if (pendingStream.get() == null && musicEnabled()) toast(context, "该音源暂时无法播放")
                }
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            releasePlayer()
            changed()
            toast(context, "播放地址失效或网络不可用")
        }
    }

    private fun toast(c:Context,s:String){main.post{Toast.makeText(c,s,Toast.LENGTH_SHORT).show()}}
    private fun iconButton(c:Context,s:String,theme:Boolean=false,action:()->Unit)=MusicIcon(c,s).apply{if(theme)setTextColor(playerText(c,Color.WHITE));contentDescription=when(s){"☷"->"其他版本";"♫"->"音质";"◷"->"定时";"▤"->"悬浮歌词";"☰"->"收藏夹";"⌕"->"搜索";else->s};background=rounded(c,0x22FFFFFF,12);setOnClickListener{action()}}
    private fun spaced(c:Context)=LinearLayout.LayoutParams(0,dp(c,56),1f).apply{setMargins(dp(c,4),0,dp(c,4),0)}
    fun card(c:Context,compact:Boolean=false):LinearLayout{val alpha=prefs(c).getInt(HomeExtensionSettings.MUSIC_ALPHA,100).coerceIn(0,100)*255/100;val root=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(c,16),dp(c,14),dp(c,16),dp(c,14));background=rounded(c,if(style(c) in 2..3)Color.TRANSPARENT else Color.argb(alpha,29,29,31),22)};if(style(c) in 2..3)root.setPadding(0,0,0,0);if(style(c)==2)root.tag="home_music_style2";root.setOnClickListener{showPlayer(c)};val render={if(style(c) in 2..3&&root.childCount>0){root.invalidate()}else{root.removeAllViews();root.addView(when(style(c)){2->styleTwo(c,false,root).also{(it as HomeMusicPaintedView).homeCompact=compact};3->styleThree(c,false,root);else->styleOne(c,compact,root)})}};render();root.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{override fun onViewAttachedToWindow(v:View){setListener(render)};override fun onViewDetachedFromWindow(v:View){removeListener(render)}});return root}
    private fun releaseSpectrum(){runCatching{visualizer?.release()};visualizer=null;spectrum=FloatArray(64)}
    private fun captureSpectrum(c:Context,mp:MediaPlayer){
        releaseSpectrum();if(style(c) !in 2..3)return
        try{
            if(c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                if(!spectrumWarned){spectrumWarned=true;toast(c,"真实律动需要微信的录音权限，请在系统应用权限中授权后重新播放");val activity=c as? android.app.Activity;if(activity!=null)activity.requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO),0x6D52)};return
            }
            val effect=android.media.audiofx.Visualizer(mp.audioSessionId);visualizer=effect
            effect.enabled=false;effect.captureSize=android.media.audiofx.Visualizer.getCaptureSizeRange()[1]
            effect.scalingMode=android.media.audiofx.Visualizer.SCALING_MODE_AS_PLAYED
            effect.setDataCaptureListener(object:android.media.audiofx.Visualizer.OnDataCaptureListener{
                override fun onWaveFormDataCapture(v:android.media.audiofx.Visualizer,data:ByteArray,rate:Int){}
                override fun onFftDataCapture(v:android.media.audiofx.Visualizer,data:ByteArray,rate:Int){
                    if(!playing){spectrum=FloatArray(64);return};val old=spectrum;val bins=data.size/2;val next=FloatArray(64)
                    for(i in next.indices){val start=kotlin.math.exp(kotlin.math.ln((bins-1).toDouble())*i/64).toInt().coerceAtLeast(1);val end=kotlin.math.exp(kotlin.math.ln((bins-1).toDouble())*(i+1)/64).toInt().coerceIn(start+1,bins);var peak=0.0
                        for(k in start until end){val re=data[k*2].toInt();val im=data[k*2+1].toInt();peak=maxOf(peak,kotlin.math.sqrt((re*re+im*im).toDouble()))}
                        val value=(kotlin.math.ln(1+peak)/kotlin.math.ln(182.0)).toFloat().coerceIn(0f,1f);next[i]=maxOf(value,old[i]*0.78f)
                    };spectrum=next
                }
            },minOf(30000,android.media.audiofx.Visualizer.getMaxCaptureRate()),false,true);effect.enabled=true
        }catch(e:Exception){releaseSpectrum();if(!spectrumWarned){spectrumWarned=true;toast(c,"当前设备未允许捕获播放频谱，真实律动暂不可用")}}
    }
    private var sampledPlayer:MediaPlayer?=null
    private var playerSampleAt=0L
    private var sampledPosition=0
    private var sampledDuration=0
    private var savedSong: HomeMusicSong? = null
    private var savedSongRevision = ""
    private fun paintState(c:Context):MusicPaintState{
        val now=android.os.SystemClock.uptimeMillis();val mp=player
        if(mp!==sampledPlayer||now-playerSampleAt>=200L||playerSampleAt==0L){
            sampledPlayer=mp;playerSampleAt=now
            sampledPosition=if(preparing)0 else runCatching{mp?.currentPosition?:0}.getOrDefault(0)
            sampledDuration=if(preparing)0 else runCatching{mp?.duration?:0}.getOrDefault(0)
        }
        val song=current ?: cachedSong(c)
        if(paintedFavoriteRevision!=favoriteRevision||paintedFavoriteSong!=song){
            paintedFavoriteSong=song;paintedFavoriteRevision=favoriteRevision
            paintedFavorite=song!=null&&isFavorite(c,song)
        }
        return MusicPaintState(song?.title?:"音乐",sampledPosition,sampledDuration,playing,spectrum,song?.lyric.orEmpty(),song?.coverUrl.orEmpty(),paintedFavorite,song?.artist.orEmpty())
    }
    private fun cachedSong(c: Context): HomeMusicSong? {
        val p = prefs(c)
        val revision = p.getString("url", "").orEmpty().ifBlank { p.getString("source_id", "").orEmpty() }
        if (revision != savedSongRevision) { savedSongRevision = revision; savedSong = load(c) }
        return savedSong
    }
    internal fun close() {
        pendingStream.set(null)
        var failure: Throwable? = null
        fun release(action: () -> Unit) { try { action() } catch (error: Throwable) { failure = error } }
        release { timerTask?.let(main::removeCallbacks); timerTask = null; main.removeCallbacks(lyricTick) }
        release { visualizer?.release(); visualizer = null; spectrum = FloatArray(64) }
        release {
            player?.let { it.setOnPreparedListener(null); it.setOnCompletionListener(null); it.setOnErrorListener(null); it.release() }
            player = null; sampledPlayer = null
        }
        release { lyricView?.let { lyricWindow?.removeViewImmediate(it) }; lyricView = null; lyricWindow = null }
        release { services.closeDialogs() }
        playing = false; preparing = false; current = null; savedSong = null; savedSongRevision = ""; listeners.clear()
        failure?.let { throw it }
    }
    private fun styleTwo(c:Context,full:Boolean,host:LinearLayout):View=HomeMusicPaintedView(c,2,full,{
        paintState(c)
    },{key->val song=current?:load(c);when(key){
        "play"->if(song!=null)play(c,song)else searchSheet(c,host)
        "previous"->previous(c);"next"->next(c);"open"->showPlayer(c);"search"->searchSheet(c,host)
        "favorite"->song?.let{toggleFavorite(c,it)}
        "favorites"->openSheet(c,favorites(c),"我的收藏");"versions"->versions(c);"quality"->quality(c,song);"timer"->timer(c);"lyrics"->toggleLyricWindow(c,song)
        "shuffle"->{shuffle=!shuffle;toast(c,if(shuffle)"随机播放已开启"else"顺序播放已开启")}
    }},{fraction->if(!preparing)runCatching{player?.let{if(it.duration>0){it.seekTo((it.duration*fraction).toInt());changed()}}}})
    private fun showStyleTwoPlayer(c:Context){if(playing&&visualizer==null)player?.let{captureSpectrum(c,it)};val dialog=HomeDialog(c, services);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);val host=LinearLayout(c).apply{NiceDialogStyle.panel(this,MonetUiTheme.color(c, Role.BACKGROUND, 0xFF242625.toInt()));setPadding(dp(c,4),dp(c,4),dp(c,4),dp(c,4));gravity=Gravity.CENTER};host.addView(styleTwo(c,true,host),LinearLayout.LayoutParams(-1,-1));dialog.setContentView(host);dialog.show();dialog.window?.setBackgroundDrawableResource(android.R.color.transparent);dialog.window?.setLayout(-1,-1)}
    private fun styleThree(c:Context,full:Boolean,host:LinearLayout):View=HomeMusicPaintedView(c,3,full,{
        paintState(c)
    },{key->val song=current?:load(c);when(key){
        "play"->if(song!=null)play(c,song)else searchSheet(c,host)
        "previous"->previous(c);"next"->next(c);"open"->showPlayer(c);"search"->searchSheet(c,host)
        "favorite"->song?.let{toggleFavorite(c,it)}
        "favorites"->openSheet(c,favorites(c),"我的收藏",allowRemove=true);"versions"->versions(c);"quality"->quality(c,song);"timer"->timer(c);"lyrics"->toggleLyricWindow(c,song)
        "shuffle"->{shuffle=!shuffle;toast(c,if(shuffle)"随机播放已开启"else"顺序播放已开启")}
    }},{fraction->if(!preparing)runCatching{player?.let{if(it.duration>0){it.seekTo((it.duration*fraction).toInt());changed()}}}})
    private fun showStyleThreePlayer(c:Context){if(playing&&visualizer==null)player?.let{captureSpectrum(c,it)};val dialog=HomeDialog(c, services);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);val host=LinearLayout(c).apply{NiceDialogStyle.panel(this,MonetUiTheme.color(c, Role.BACKGROUND, Color.BLACK));setPadding(dp(c,4),dp(c,4),dp(c,4),dp(c,4));gravity=Gravity.CENTER};host.addView(styleThree(c,true,host),LinearLayout.LayoutParams(-1,-1));dialog.setContentView(host);dialog.show();dialog.window?.setBackgroundDrawableResource(android.R.color.transparent);dialog.window?.setLayout(-1,-1)}
    private fun styleOne(c:Context,compact:Boolean,root:LinearLayout):View{
        val exposed=prefs(c).getInt(HomeExtensionSettings.MUSIC_ALPHA,100)<100
        fun label(context:Context,value:String,size:Float,color:Int=Color.WHITE)=txt(context,value,size,color).apply{HomeForeground.label(this,exposed)}
        fun button(context:Context,symbol:String,action:()->Unit)=iconButton(context,symbol,action=action).apply{exposedForeground=exposed}
        val s=current?:load(c);val box=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL};val header=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL};header.addView(label(c,s?.title?:"点击搜索音乐",if(compact)19f else 24f),LinearLayout.LayoutParams(0,-2,1f));header.addView(button(c,"⌕"){searchSheet(c,root)},LinearLayout.LayoutParams(dp(c,44),dp(c,44)));header.addView(label(c,"${s?.artist.orEmpty()}  ·  ${s?.source?:"QQ音乐"}",13f,0xFFAAAAAE.toInt()));box.addView(header);val row=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(c,12),0,dp(c,8))};val art=ImageView(c).apply{scaleType=ImageView.ScaleType.CENTER_CROP;background=rounded(c,0xFF343438.toInt(),14)};val size=if(compact)64 else 96;row.addView(art,LinearLayout.LayoutParams(dp(c,size),dp(c,size)).apply{rightMargin=dp(c,14)});s?.let{loadCover(art,it.coverUrl)};val info=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL};info.addView(label(c,s?.title?:"搜索并播放音乐",if(compact)17f else 21f));info.addView(label(c,s?.artist?:"",13f,0xFFAAAAAE.toInt()));row.addView(info,LinearLayout.LayoutParams(0,-2,1f));box.addView(row);val controls=LinearLayout(c).apply{gravity=Gravity.CENTER;setPadding(0,dp(c,8),0,dp(c,8))};controls.addView(button(c,"|◀"){previous(c)},LinearLayout.LayoutParams(dp(c,48),dp(c,48)).apply{rightMargin=dp(c,18)});controls.addView(button(c,if(playing)"Ⅱ" else "▶"){if(s!=null)play(c,s)else searchSheet(c,root)},LinearLayout.LayoutParams(dp(c,58),dp(c,58)));controls.addView(button(c,"▶|"){next(c)},LinearLayout.LayoutParams(dp(c,48),dp(c,48)).apply{leftMargin=dp(c,18)});box.addView(controls);val seek=SeekBar(c).apply{progressTintList=android.content.res.ColorStateList.valueOf(Color.WHITE);thumbTintList=android.content.res.ColorStateList.valueOf(Color.WHITE)};bindSeek(seek,null);box.addView(seek);val footer=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL};footer.addView(label(c,if(playing)"播放中" else "已暂停",12f,0xFFAAAAAE.toInt()),LinearLayout.LayoutParams(0,-2,1f));footer.addView(button(c,"☰"){openSheet(c,favorites(c),"我的收藏")},LinearLayout.LayoutParams(dp(c,46),dp(c,42)));box.addView(footer);return box}
    private fun playerActions(c:Context,s:HomeMusicSong?,host:LinearLayout,theme:Boolean=false):View{val wrap=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL};val action=LinearLayout(c).apply{gravity=Gravity.CENTER};action.addView(iconButton(c,"☷",theme){versions(c)},spaced(c));action.addView(iconButton(c,"♫",theme){quality(c,s)},spaced(c));action.addView(iconButton(c,"◷",theme){timer(c)},spaced(c));action.addView(iconButton(c,"▤",theme){toggleLyricWindow(c,s)},spaced(c));wrap.addView(action);val seek=SeekBar(c).apply{progressTintList=android.content.res.ColorStateList.valueOf(if(theme)playerText(c,Color.WHITE) else Color.WHITE);thumbTintList=android.content.res.ColorStateList.valueOf(if(theme)playerText(c,Color.WHITE) else Color.WHITE)};wrap.addView(seek);val times=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL};val now=txt(c,"00:00",12f,if(theme)playerText(c,Color.WHITE) else Color.WHITE);val total=txt(c,"00:00",12f,if(theme)playerText(c,Color.WHITE) else Color.WHITE);times.addView(now,LinearLayout.LayoutParams(0,-2,1f));times.addView(total.apply{gravity=Gravity.END},LinearLayout.LayoutParams(0,-2,1f));wrap.addView(times);val controls=LinearLayout(c).apply{gravity=Gravity.CENTER};controls.addView(iconButton(c,if(s!=null&&isFavorite(c,s))"♥" else "♡",theme){s?.let{toggleFavorite(c,it)}}.apply{setTextColor(if(s!=null&&isFavorite(c,s))Color.RED else if(theme)playerText(c,Color.WHITE) else Color.WHITE)} ,spaced(c));controls.addView(iconButton(c,"|◀",theme){previous(c)},spaced(c));controls.addView(iconButton(c,if(playing)"Ⅱ" else "▶",theme){s?.let{play(c,it)}},spaced(c));controls.addView(iconButton(c,"▶|",theme){next(c)},spaced(c));controls.addView(iconButton(c,"☰",theme){openSheet(c,favorites(c),"我的收藏")},spaced(c));wrap.addView(controls);var lastSecond=-1;var lastDuration=-1;bindSeek(seek,c){position,duration->
        if(lastSecond!=position/1000){lastSecond=position/1000;now.text=time(position)}
        if(lastDuration!=duration/1000){lastDuration=duration/1000;total.text=time(duration)}
    };return wrap}
    private fun bindSeek(seek:SeekBar,c:Context?,onPosition:((Int,Int)->Unit)?=null){
        var dragging=false;seek.max=1000;seek.progressBackgroundTintList=android.content.res.ColorStateList.valueOf(0x55FFFFFF)
        seek.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(v:SeekBar?,p:Int,user:Boolean){}
            override fun onStartTrackingTouch(v:SeekBar?){dragging=true;seek.tag=true}
            override fun onStopTrackingTouch(v:SeekBar?){val duration=runCatching{player?.duration?:0}.getOrDefault(0);if(duration>0)runCatching{player?.seekTo((duration.toLong()*seek.progress/seek.max).toInt());changed()};dragging=false;seek.tag=false}
        })
        val area=android.graphics.Rect()
        fun visible()=seek.isAttachedToWindow&&seek.isShown&&seek.hasWindowFocus()&&seek.getGlobalVisibleRect(area)
        val tick=object:Runnable{
            override fun run(){
                if(!visible())return
                if(!dragging&&!preparing)runCatching{player?.let{p->
                    val duration=p.duration
                    if(duration>0){val position=p.currentPosition;val next=(position.toLong()*seek.max/duration).toInt();if(seek.progress!=next)seek.progress=next;onPosition?.invoke(position,duration)}
                }}
                if(playing)main.postDelayed(this,500)
            }
        }
        val resume:()->Unit={main.removeCallbacks(tick);if(visible())main.post(tick)}
        var wasVisible=false
        val focus=android.view.ViewTreeObserver.OnWindowFocusChangeListener{resume()}
        val scroll=android.view.ViewTreeObserver.OnScrollChangedListener{
            val next=visible()
            if(next!=wasVisible){wasVisible=next;resume()}
        }
        var observer:android.view.ViewTreeObserver?=null
        seek.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(v:View){setListener(resume);observer=seek.viewTreeObserver.also{it.addOnScrollChangedListener(scroll);it.addOnWindowFocusChangeListener(focus)};resume()}
            override fun onViewDetachedFromWindow(v:View){removeListener(resume);main.removeCallbacks(tick);observer?.takeIf{it.isAlive}?.let{it.removeOnScrollChangedListener(scroll);it.removeOnWindowFocusChangeListener(focus)};observer=null}
        })
    }
    private fun time(ms:Int):String{val t=(ms/1000).coerceAtLeast(0);return "%02d:%02d".format(t/60,t%60)}
    private fun openSheet(c:Context,songs:List<HomeMusicSong>,title:String,allowRemove:Boolean=false,fromSearch:Boolean=false){
        val dialog=HomeDialog(c, services);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(c,18),dp(c,16),dp(c,18),dp(c,20));NiceDialogStyle.panel(this,playerChrome(c))}
        val head=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL}
        head.addView(txt(c,title,20f,playerText(c,Color.WHITE)),LinearLayout.LayoutParams(0,-2,1f))
        head.addView(iconButton(c,"×",theme=true){dialog.dismiss()},LinearLayout.LayoutParams(dp(c,44),dp(c,44)));root.addView(head)
        val list=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL}
        val displayed=songs.toMutableList()
        fun render(){
            list.removeAllViews()
            if(displayed.isEmpty())list.addView(txt(c,"暂无歌曲",15f,playerText(c,0xFFB7C2C9.toInt(),true)))
            displayed.forEach{song->
                val startPlayback = { play(c, song, fromSearch); dialog.dismiss() }
                val row=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(dp(c,8),dp(c,10),dp(c,8),dp(c,10));setOnClickListener{startPlayback()}}
                val text=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL}
                text.addView(txt(c,song.title,16f,playerText(c,Color.WHITE)));text.addView(txt(c,"${song.artist} · ${song.source}",12f,playerText(c,0xFFB7C2C9.toInt(),true)))
                row.addView(text,LinearLayout.LayoutParams(0,-2,1f))
                row.addView(iconButton(c,"▶",theme=true){startPlayback()},LinearLayout.LayoutParams(dp(c,44),dp(c,48)))
                if(allowRemove)row.addView(iconButton(c,"remove",theme=true){
                    val latest=favorites(c);latest.removeAll{sameSong(it,song)};saveFavorites(c,latest)
                    displayed.removeAll{sameSong(it,song)};changed();render()
                }.apply{contentDescription="移出收藏夹"},LinearLayout.LayoutParams(dp(c,44),dp(c,48)).apply{leftMargin=dp(c,12)})
                list.addView(row)
            }
        }
        render()
        root.addView(ScrollView(c).apply{addView(list)},LinearLayout.LayoutParams(-1,0,1f))
        dialog.setContentView(root);dialog.show();dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(-1,(c.resources.displayMetrics.heightPixels*0.82f).toInt());dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.window?.attributes=dialog.window?.attributes?.apply{windowAnimations=android.R.style.Animation_InputMethod}
    }
    private inner class SearchSongAction(c:Context,private val song:HomeMusicSong,private val favorite:Boolean):View(c){
        private val ink=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val shape=android.graphics.Path()
        private var active=false
        private val refresh:()->Unit={
            val next=if(favorite)isFavorite(context,song) else sameSong(song,current)&&playing&&!preparing&&player!=null
            if(active!=next){active=next;invalidate()}
            contentDescription=if(favorite){if(active)"取消收藏" else "收藏"}else{if(active)"暂停" else "播放"}
        }
        init{isFocusable=true;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES;refresh()}
        override fun onAttachedToWindow(){super.onAttachedToWindow();setListener(refresh);refresh()}
        override fun onDetachedFromWindow(){removeListener(refresh);super.onDetachedFromWindow()}
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
            super.onSizeChanged(w,h,oldw,oldh)
            shape.reset()
            if(favorite){
                shape.moveTo(0f,8f);shape.cubicTo(-2f,5f,-11f,0f,-10f,-5f)
                shape.cubicTo(-9f,-11f,-3f,-12f,0f,-6f)
                shape.cubicTo(3f,-12f,9f,-11f,10f,-5f)
                shape.cubicTo(11f,0f,2f,5f,0f,8f);shape.close()
            }else{shape.moveTo(-6f,-10f);shape.lineTo(10f,0f);shape.lineTo(-6f,10f);shape.close()}
        }
        override fun onDraw(canvas:android.graphics.Canvas){
            super.onDraw(canvas)
            val save=canvas.save();canvas.translate(width/2f,height/2f);val unit=resources.displayMetrics.density;canvas.scale(unit,unit)
            ink.color=if(favorite&&active)Color.RED else Color.WHITE
            ink.style=if(favorite&&!active)android.graphics.Paint.Style.STROKE else android.graphics.Paint.Style.FILL
            ink.strokeWidth=1.8f;ink.strokeJoin=android.graphics.Paint.Join.ROUND
            if(!favorite&&active){canvas.drawRoundRect(-8f,-10f,-3f,10f,1f,1f,ink);canvas.drawRoundRect(3f,-10f,8f,10f,1f,1f,ink)}else canvas.drawPath(shape,ink)
            canvas.restoreToCount(save)
        }
    }
    private fun searchSongRow(c:Context,song:HomeMusicSong):View{
        val startPlayback = { play(c, song, fromSearch = true) }
        return LinearLayout(c).apply{
            gravity=Gravity.CENTER_VERTICAL;setPadding(dp(c,12),dp(c,10),dp(c,6),dp(c,10));background=rounded(c,0xFF203744.toInt(),12)
            val info=LinearLayout(c).apply{
                orientation=LinearLayout.VERTICAL
                addView(txt(c,song.title,15f))
                addView(txt(c,"${song.artist} · ${song.source}",12f,0xFFB7C2C9.toInt()).apply{setPadding(0,dp(c,4),0,0)})
                setOnClickListener{startPlayback()}
            }
            addView(info,LinearLayout.LayoutParams(0,-2,1f))
            addView(SearchSongAction(c,song,false).apply{setOnClickListener{startPlayback()}},LinearLayout.LayoutParams(dp(c,44),dp(c,48)).apply{leftMargin=dp(c,4)})
            addView(SearchSongAction(c,song,true).apply{setOnClickListener{toggleFavorite(c,if(sameSong(song,current))current!! else song)}},LinearLayout.LayoutParams(dp(c,44),dp(c,48)).apply{leftMargin=dp(c,4)})
        }
    }
    private fun searchSheet(c:Context,host:LinearLayout){
        val dialog=HomeDialog(c, services);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val page=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(c,18),dp(c,16),dp(c,18),dp(c,18));NiceDialogStyle.panel(this,playerChrome(c))}
        val sourceKeys=listOf(HomeMusicAggregate.CHANNEL,"QQ音乐","网易云","酷我","咪咕")
        val sourceLabels=listOf("聚合音乐","QQ音乐","网易云音乐","酷我音乐","咪咕音乐")
        var selectedSource=0
        val sourceRow=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL}
        val sourceButtons=sourceLabels.mapIndexed { index,label ->
            txt(c,label,12f).apply{
                gravity=Gravity.CENTER;setPadding(dp(c,2),0,dp(c,2),0)
                sourceRow.addView(this,LinearLayout.LayoutParams(0,dp(c,42),1f).apply{if(index>0)leftMargin=dp(c,8)})
            }
        }
        fun updateSourceButtons(){sourceButtons.forEachIndexed{index,button->
            val active=index==selectedSource
            button.isSelected=active
            button.background=rounded(c,if(active)0xFF35677F.toInt() else 0xFF203744.toInt(),12)
            button.setTextColor(if(active)Color.WHITE else 0xFFB7C2C9.toInt())
        }}
        updateSourceButtons()
        page.addView(sourceRow,LinearLayout.LayoutParams(-1,dp(c,42)).apply{bottomMargin=dp(c,12)})
        val input=EditText(c).apply{hint="搜索歌曲或歌手";setSingleLine();setTextColor(Color.WHITE);setHintTextColor(0xFF9AAAB3.toInt());background=null;setPadding(dp(c,16),dp(c,10),dp(c,4),dp(c,10));imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH}
        val searchButton=object:View(c){
            private val iconPaint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;style=android.graphics.Paint.Style.STROKE;strokeWidth=dp(c,2).toFloat();strokeCap=android.graphics.Paint.Cap.ROUND}
            override fun onDraw(canvas:android.graphics.Canvas){
                super.onDraw(canvas)
                val unit=resources.displayMetrics.density;val cx=width/2f-2*unit;val cy=height/2f-2*unit
                canvas.drawCircle(cx,cy,7*unit,iconPaint)
                canvas.drawLine(cx+5*unit,cy+5*unit,cx+12*unit,cy+12*unit,iconPaint)
            }
        }.apply{contentDescription="搜索";isFocusable=true;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES}
        val bar=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL;background=rounded(c,0xFF203744.toInt(),24)}
        bar.addView(input,LinearLayout.LayoutParams(0,dp(c,48),1f))
        bar.addView(searchButton,LinearLayout.LayoutParams(dp(c,48),dp(c,48)))
        page.addView(bar,LinearLayout.LayoutParams(-1,dp(c,48)))
        val status=txt(c,"搜索 聚合音乐 的歌曲（最多 80 首）",13f,playerText(c,0xFFB7C2C9.toInt(),true)).apply{setPadding(0,dp(c,12),0,dp(c,8))};page.addView(status)
        val results=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL};page.addView(ScrollView(c).apply{addView(results)},LinearLayout.LayoutParams(-1,0,1f))
        var generation=0
        sourceButtons.forEachIndexed{index,button->button.setOnClickListener{
            if(selectedSource!=index){selectedSource=index;generation++;updateSourceButtons();results.removeAllViews();status.text="搜索 ${sourceLabels[index]} 的歌曲"}
        }}
        dialog.setOnDismissListener{generation++}
        val doSearch={val request=++generation;val source=sourceKeys[selectedSource];val label=sourceLabels[selectedSource];val q=input.text.toString().trim();if(q.isBlank()){input.error="请输入歌曲名或歌手"}else{status.text="正在搜索 $label…";results.removeAllViews();searchSource(q,source){songs->if(!dialog.isShowing||request!=generation)return@searchSource;status.text=if(songs.isEmpty())"没有可用结果" else "$label · ${songs.size} 首歌曲，选择一首播放";songs.forEach{song->val row=searchSongRow(c,song);val lp=LinearLayout.LayoutParams(-1,-2).apply{setMargins(0,dp(c,4),0,dp(c,4))};results.addView(row,lp)}}}}
        searchButton.setOnClickListener{doSearch()};input.setOnEditorActionListener{_,_,_->doSearch();true}
        dialog.setContentView(page);dialog.show();dialog.window?.setBackgroundDrawableResource(android.R.color.transparent);dialog.window?.setLayout(-1,(c.resources.displayMetrics.heightPixels*0.88f).toInt());dialog.window?.setGravity(Gravity.BOTTOM);dialog.window?.attributes=dialog.window?.attributes?.apply{windowAnimations=android.R.style.Animation_InputMethod}
    }
    private fun previous(c:Context) = stepFavorite(c, -1)
    private fun next(c:Context) = stepFavorite(c, 1)
    private fun stepFavorite(c:Context, direction:Int) {
        val list=favorites(c)
        if(list.isEmpty()){toast(c,"收藏夹为空，请先收藏歌曲");return}
        // Rapid next/previous presses advance from the last choice, even during I/O.
        val song = pendingStream.get()?.song ?: current ?: load(c)
        val index=list.indexOfFirst{sameSong(it,song)}
        val target=favoriteStepIndex(list.size,index,direction,shuffle)
        // Previous/next is a selection operation, never toggle pause for a one-song collection.
        if (sameSong(list[target], current) && player != null && (playing || preparing)) {
            pendingStream.set(null)
            return
        }
        play(c, list[target])
    }
    private fun quality(c:Context,s:HomeMusicSong?){
        if(s==null)return
        val labels=if(s.source=="QQ音乐" || s.source==HomeMusicAggregate.QQ)arrayOf("当前音源（实际码率以播放流为准）")else arrayOf("标准","高品质","无损")
        HomeAlertBuilder(c, services).setTitle("请求可用音质").setItems(labels){_,index->
            if(s.source=="QQ音乐" || s.source==HomeMusicAggregate.QQ){toast(c,"QQ 接口当前仅返回一种播放地址");return@setItems}
            requestStream(s, index)
        }.show()
    }
    private fun versions(c:Context){val s=current?:load(c);if(s==null){toast(c,"请先选择歌曲");return};toast(c,"正在搜索其他版本…");searchAll(s.title){openSheet(c,it,"${s.title} · 其他版本", fromSearch = true)}}
    private fun showPlayer(c:Context){if(style(c)==3){showStyleThreePlayer(c);return};if(style(c)==2){showStyleTwoPlayer(c);return};
        val dialog=HomeDialog(c, services);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val page=LinearLayout(c).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(c,18),dp(c,12),dp(c,18),dp(c,20));NiceDialogStyle.panel(this,playerChrome(c))}
        val render={page.removeAllViews();val s=current?:load(c);val top=LinearLayout(c).apply{gravity=Gravity.CENTER_VERTICAL};top.addView(iconButton(c,"×",theme=true){dialog.dismiss()},LinearLayout.LayoutParams(dp(c,48),dp(c,48)));top.addView(txt(c,s?.title?:"音乐播放器",20f,playerText(c,Color.WHITE)),LinearLayout.LayoutParams(0,-2,1f));top.addView(iconButton(c,"⌕",theme=true){searchSheet(c,page)},LinearLayout.LayoutParams(dp(c,48),dp(c,48)));page.addView(top)
            val cover=ImageView(c).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setPadding(dp(c,12),dp(c,16),dp(c,12),dp(c,16))};s?.let{loadCover(cover,it.coverUrl)};page.addView(cover,LinearLayout.LayoutParams(-1,0,1f));page.addView(txt(c,s?.artist.orEmpty(),16f,playerText(c,Color.WHITE)).apply{gravity=Gravity.CENTER});page.addView(playerActions(c,s,page,theme=true))}
        render();setListener(render);dialog.setOnDismissListener{removeListener(render)};dialog.setContentView(page);dialog.show();dialog.window?.setBackgroundDrawableResource(android.R.color.transparent);dialog.window?.setLayout(-1,-1)
    }
    private fun stopAtTimer() {
        pendingStream.set(null)
        if (preparing) releasePlayer() else runCatching { player?.pause() }
        playing = false
        changed()
        toast(services.hostContext(), "定时结束，已停止播放")
    }

    private fun timer(c: Context) {
        val options = arrayOf("关闭定时", "5分钟", "10分钟", "15分钟", "30分钟", "45分钟", "60分钟")
        HomeAlertBuilder(c, services).setTitle("停止播放倒计时").setItems(options) { _, index ->
            timerTask?.let(main::removeCallbacks)
            timerTask = null
            if (index > 0) {
                val stop = Runnable(::stopAtTimer)
                val delay = intArrayOf(0, 5, 10, 15, 30, 45, 60)[index] * 60_000L
                if (main.postDelayed(stop, delay)) {
                    timerTask = stop
                    toast(c, "将在${options[index]}后停止播放")
                } else toast(c, "无法设置定时，请稍后重试")
            }
        }.show()
    }
    private fun toggleLyricWindow(c:Context,s:HomeMusicSong?){
        if(lyricView!=null){runCatching{lyricWindow?.removeView(lyricView)};lyricView=null;lyricWindow=null;main.removeCallbacks(lyricTick);toast(c,"悬浮歌词已关闭");return}
        if(!Settings.canDrawOverlays(c)){
            val intent=Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching{c.startActivity(intent)};toast(c,"请授予悬浮窗权限后再次点击歌词");return
        }
        val wm=c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view=FloatingMusicLyricView(c).apply{
            text=s?.title?:"暂无歌词";textSize=16f;gravity=Gravity.CENTER
            setPadding(dp(c,18),dp(c,8),dp(c,18),dp(c,8));isSingleLine=true
            ellipsize=android.text.TextUtils.TruncateAt.MARQUEE;marqueeRepeatLimit=-1;isSelected=true
        }
        val display=android.graphics.Point().also{wm.defaultDisplay.getSize(it)}
        val density=c.resources.displayMetrics.density
        val lp=WindowManager.LayoutParams((display.x*0.8f).toInt().coerceAtLeast(1),dp(c,44),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,android.graphics.PixelFormat.TRANSLUCENT).apply{
            gravity=Gravity.TOP or Gravity.LEFT
            x=(prefs(c).getInt(HomeExtensionSettings.LYRIC_X,16)*density).toInt()
            y=(prefs(c).getInt(HomeExtensionSettings.LYRIC_Y,28)*density).toInt()
        }
        fun clamp(){
            wm.defaultDisplay.getSize(display)
            lp.width=(display.x*0.8f).toInt().coerceAtLeast(1)
            lp.x=lp.x.coerceIn(0,(display.x-lp.width).coerceAtLeast(0))
            lp.y=lp.y.coerceIn(0,(display.y-lp.height).coerceAtLeast(0))
        }
        clamp()
        var startX=0;var startY=0;var touchX=0f;var touchY=0f
        view.setOnTouchListener{_,event->
            when(event.actionMasked){
                android.view.MotionEvent.ACTION_DOWN->{startX=lp.x;startY=lp.y;touchX=event.rawX;touchY=event.rawY;true}
                android.view.MotionEvent.ACTION_MOVE->{
                    lp.x=startX+(event.rawX-touchX).toInt();lp.y=startY+(event.rawY-touchY).toInt();clamp()
                    runCatching{wm.updateViewLayout(view,lp)};true
                }
                android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL->{
                    prefs(c).edit().putInt(HomeExtensionSettings.LYRIC_X,(lp.x/density).toInt())
                        .putInt(HomeExtensionSettings.LYRIC_Y,(lp.y/density).toInt()).apply();true
                }
                else->true
            }
        }
        view.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->
            val oldX=lp.x;val oldY=lp.y;val oldWidth=lp.width;clamp()
            if(oldX!=lp.x||oldY!=lp.y||oldWidth!=lp.width)runCatching{wm.updateViewLayout(view,lp)}
        }
        runCatching{wm.addView(view,lp);lyricWindow=wm;lyricView=view;main.post(lyricTick)}.onFailure{toast(c,"悬浮歌词窗口无法显示")}
    }

    private val lyricTimeline=HomeMusicLyricTimeline()
    private val lyricTick=object:Runnable {
        override fun run() {
            val view=lyricView?:return
            val song=current
            val position=runCatching{player?.currentPosition?:0}.getOrDefault(0)
            val text=lyricTimeline.text(song?.lyric.orEmpty(),position,song?.title?:"音乐")
            if(view.text.toString()!=text)view.text=text
            if(playing)main.postDelayed(this,250)
        }
    }
    private fun updateLyric(s:HomeMusicSong){main.removeCallbacks(lyricTick);if(lyricView!=null)main.post(lyricTick)}
}

internal class MusicIcon(c:Context,private val symbol:String):TextView(c){
    var exposedForeground=false
    init{setTextColor(Color.WHITE);isFocusable=true}
    private val pen=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas:android.graphics.Canvas){
        val size=minOf(width,height)*0.52f;if(size<=0)return
        val save=canvas.save();canvas.translate((width-size)/2,(height-size)/2);canvas.scale(size/24,size/24)
        pen.color=currentTextColor;pen.strokeWidth=1.8f;pen.strokeCap=android.graphics.Paint.Cap.ROUND;pen.strokeJoin=android.graphics.Paint.Join.ROUND;pen.style=android.graphics.Paint.Style.STROKE
        HomeForeground.paint(pen,exposedForeground,2f)
        fun line(a:Float,b:Float,c:Float,d:Float)=canvas.drawLine(a,b,c,d,pen)
        fun path(vararg points:Float){val p=android.graphics.Path();p.moveTo(points[0],points[1]);for(i in 2 until points.size step 2)p.lineTo(points[i],points[i+1]);canvas.drawPath(p,pen)}
        when(symbol){
            "⌕"->{canvas.drawCircle(10f,10f,6f,pen);line(14.5f,14.5f,21f,21f)}
            "×"->{line(6f,6f,18f,18f);line(18f,6f,6f,18f)}
            "remove"->{line(4f,6f,20f,6f);path(9f,6f,9f,3f,15f,3f,15f,6f);path(6f,6f,7f,21f,17f,21f,18f,6f);line(10f,10f,10f,17f);line(14f,10f,14f,17f)}
            "◷"->{canvas.drawCircle(12f,13f,8f,pen);line(12f,13f,12f,8f);line(12f,13f,16f,15f);line(9f,2f,15f,2f)}
            "♫" -> for (i in 0..4) {
                val x = 4f + i * 4
                val h = when (i) {
                    0, 4 -> 5f
                    1, 3 -> 10f
                    else -> 16f
                }
                line(x, 12 - h / 2, x, 12 + h / 2)
            }
            "☷"->{for(i in 0..2){val y=6f+i*6;canvas.drawCircle(4f,y,0.8f,pen);line(8f,y,21f,y)}}
            "▤"->{canvas.drawRoundRect(2f,4f,22f,19f,3f,3f,pen);line(6f,9f,18f,9f);line(6f,14f,14f,14f);line(8f,22f,16f,22f)}
            "☰"->{path(3f,7f,3f,20f,21f,20f,21f,6f,12f,6f,10f,3f,3f,3f,3f,7f);line(8f,12f,16f,12f);line(12f,9f,12f,15f)}
            "♥","♡"->{val p=android.graphics.Path();p.moveTo(12f,21f);p.cubicTo(9f,18f,2f,13f,2f,8f);p.cubicTo(2f,1f,10f,1f,12f,7f);p.cubicTo(14f,1f,22f,1f,22f,8f);p.cubicTo(22f,13f,15f,18f,12f,21f);if(symbol=="♥")pen.style=android.graphics.Paint.Style.FILL;canvas.drawPath(p,pen)}
            "Ⅱ"->{pen.strokeWidth=4f;line(8f,4f,8f,20f);line(16f,4f,16f,20f)}
            "|◀","▶|"->{val prev=symbol=="|◀";val p=android.graphics.Path();p.moveTo(if(prev)17f else 7f,4f);p.lineTo(if(prev)6f else 18f,12f);p.lineTo(if(prev)17f else 7f,20f);p.close();canvas.drawPath(p,pen);line(if(prev)4f else 20f,4f,if(prev)4f else 20f,20f)}
            else->{val p=android.graphics.Path();p.moveTo(7f,3f);p.lineTo(21f,12f);p.lineTo(7f,21f);p.close();canvas.drawPath(p,pen)}
        };pen.clearShadowLayer();canvas.restoreToCount(save)
    }
}
