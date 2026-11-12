package android.content;
public class ContentResolver {
 public static java.util.function.Supplier<android.os.Bundle> snapshot;
 public android.os.Bundle call(android.net.Uri uri,String method,String arg,android.os.Bundle data){return snapshot.get();}
}
