import android.os.*;
import com.nice.mm.runtime.config.ReceiverTransport;
public final class ReceiverCheck {
    static Bundle transport(ResultReceiver receiver) {
        Bundle source = new Bundle(); source.putParcelable("reply", receiver);
        Parcel wire = Parcel.obtain();
        try { wire.writeBundle(source); wire.setDataPosition(0); return wire.readBundle(ClassLoader.getSystemClassLoader().getParent()); }
        finally { wire.recycle(); }
    }
    @SuppressWarnings("deprecation")
    public static void main(String[] args) {
        final int[] value = {0};
        ResultReceiver local = new ResultReceiver(null) {
            @Override protected void onReceiveResult(int code, Bundle data) { value[0] = code; }
        };
        boolean oldFailed = false;
        try { transport(local).getParcelable("reply"); }
        catch (BadParcelableException expected) { oldFailed = true; }
        if (!oldFailed) throw new AssertionError("Old anonymous Parcelable must fail isolated loading");
        ResultReceiver remote = ReceiverTransport.remote(local);
        if (remote.getClass() != ResultReceiver.class) throw new AssertionError("Not framework type");
        ResultReceiver received = transport(remote).getParcelable("reply");
        received.send(73, null);
        if (value[0] != 73) throw new AssertionError("Callback lost");
        System.out.println("PASS: old subclass load failure reproduced; framework receiver isolated load and callback passed");
    }
}
