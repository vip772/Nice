package android.media

import android.graphics.Bitmap
import android.view.SurfaceHolder
import com.nice.mm.ui.CodecControl
import java.io.FileDescriptor

class MediaMetadataRetriever {
    companion object {
        const val OPTION_CLOSEST_SYNC = 2
        var releases = 0
    }
    fun setDataSource(descriptor: FileDescriptor) { }
    fun getScaledFrameAtTime(time: Long, option: Int, width: Int, height: Int): Bitmap? {
        CodecControl.decode()
        return Bitmap(width, height)
    }
    fun release() { releases++ }
}
class MediaPlayer {
    fun interface OnPreparedListener { fun onPrepared(player: MediaPlayer) }
    fun interface OnErrorListener { fun onError(player: MediaPlayer, what: Int, extra: Int): Boolean }
    companion object { var last: MediaPlayer? = null }
    var releaseFailures = 0
    var releaseCalls = 0
        private set
    var released = false
        private set
    private var onPrepared: OnPreparedListener? = null
    private var onError: OnErrorListener? = null
    val duration: Int get() = 1000
    val currentPosition: Int get() = 0
    val isPlaying: Boolean get() = false
    val audioSessionId: Int get() = 1
    init { last = this }
    fun setDisplay(holder: SurfaceHolder) { }
    fun setDataSource(descriptor: FileDescriptor) { }
    fun setOnPreparedListener(listener: OnPreparedListener?) { onPrepared = listener }
    fun setOnErrorListener(listener: OnErrorListener?) { onError = listener }
    fun prepareAsync() { onPrepared?.onPrepared(this) }
    fun start() { }
    fun pause() { }
    fun seekTo(position: Int) { }
    fun release() {
        releaseCalls++
        if (releaseFailures > 0) { releaseFailures--; throw IllegalStateException("injected native release failure") }
        released = true
    }
}
