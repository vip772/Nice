package rp5;
public class e {public static boolean fail;public static Runnable duringPack;
 public static void a(android.os.Bundle out,tp5.a param){
  if(fail)throw new IllegalArgumentException("Pack fixture");
  if(duringPack!=null)duringPack.run();
  out.putBundle("KEY_BUNDLE_BUNDLE",param.d);out.putString("fixture.activity",param.activity);
  out.putInt("fixture.request",param.request);out.putInt("fixture.orientation",param.orientation);
 }
}
