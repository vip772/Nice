package android.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup

open class FrameLayout(context: Context) : ViewGroup(context) {
    class LayoutParams(width: Int, height: Int) : ViewGroup.LayoutParams(width, height)
}
class MediaController(context: Context) {
    interface MediaPlayerControl {
        fun start()
        fun pause()
        fun getDuration(): Int
        fun getCurrentPosition(): Int
        fun seekTo(position: Int)
        fun isPlaying(): Boolean
        fun getBufferPercentage(): Int
        fun canPause(): Boolean
        fun canSeekBackward(): Boolean
        fun canSeekForward(): Boolean
        fun getAudioSessionId(): Int
    }
    fun setMediaPlayer(control: MediaPlayerControl) { }
    fun setAnchorView(view: View) { }
    fun show() { }
    fun hide() { }
}
