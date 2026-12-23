package android.media;

/** Only for the isolated homepage music JVM. Events are dispatched by the test. */
public final class MediaPlayer {
    public interface OnPreparedListener { void onPrepared(MediaPlayer player); }
    public interface OnCompletionListener { void onCompletion(MediaPlayer player); }
    public interface OnErrorListener { boolean onError(MediaPlayer player, int what, int extra); }
    public interface OnSeekCompleteListener { void onSeekComplete(MediaPlayer player); }
    public static MediaPlayer latest;
    public static int created, released;
    public String url;
    public boolean started, closed;
    public int position;
    private OnPreparedListener prepared;
    private OnCompletionListener completion;
    private OnErrorListener error;

    public MediaPlayer() { latest = this; created++; }
    public void setAudioAttributes(AudioAttributes attributes) {}
    public void setDataSource(String value) { url = value; }
    public void setOnSeekCompleteListener(OnSeekCompleteListener listener) {}
    public void setOnPreparedListener(OnPreparedListener listener) { prepared = listener; }
    public void setOnCompletionListener(OnCompletionListener listener) { completion = listener; }
    public void setOnErrorListener(OnErrorListener listener) { error = listener; }
    public void prepareAsync() {}
    public void start() { if (closed) throw new AssertionError("released player"); started = true; }
    public void pause() { started = false; }
    public boolean isPlaying() { return started; }
    public void seekTo(int value) { position = value; }
    public int getCurrentPosition() { return position; }
    public int getDuration() { return 180000; }
    public void release() {
        if (closed) throw new AssertionError("double release");
        released++; closed = true; started = false;
    }
    public void ready() { prepared.onPrepared(this); }
    public void finish() { started = false; completion.onCompletion(this); }
    public void fail() { if (!error.onError(this, 1, -1004)) throw new AssertionError("unhandled error"); }
}
