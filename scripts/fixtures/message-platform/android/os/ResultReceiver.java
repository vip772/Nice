package android.os;public class ResultReceiver implements Parcelable {
 private final Handler handler;public ResultReceiver(Handler value){handler=value;}protected void onReceiveResult(int code,Bundle data){}
 public void send(int code,Bundle data){if(handler==null)onReceiveResult(code,data);else handler.post(()->onReceiveResult(code,data));}
 public void writeToParcel(Parcel out,int flags){out.value=this;}public int describeContents(){return 0;}
 public static final Parcelable.Creator<ResultReceiver> CREATOR=new Parcelable.Creator<>(){public ResultReceiver createFromParcel(Parcel in){return (ResultReceiver)in.value;}public ResultReceiver[] newArray(int n){return new ResultReceiver[n];}};
}