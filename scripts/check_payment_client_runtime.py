"""Execute production payment client reset semantics with explicit Binder/Android doubles."""
from pathlib import Path
import subprocess
import tempfile
root=Path(__file__).resolve().parents[1]
fixtures={
'android/os/Looper.java':'package android.os;public class Looper {public static Looper myLooper(){return null;}public static Looper getMainLooper(){return new Looper();}}',
'android/os/Bundle.java':'''package android.os;import java.util.*;public class Bundle {private final Map<String,Object> values=new HashMap<>();public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k,boolean d){return (boolean)values.getOrDefault(k,d);}public void putInt(String k,int v){values.put(k,v);}public void putByteArray(String k,byte[] v){values.put(k,v);}public byte[] getByteArray(String k){return (byte[])values.get(k);}}''',
'android/net/Uri.java':'package android.net;public class Uri {}',
'android/content/Context.java':'package android.content;public class Context {public final ContentResolver resolver=new ContentResolver();public Context getApplicationContext(){return this;}public ContentResolver getContentResolver(){return resolver;}}',
'android/content/ContentResolver.java':'''package android.content;import android.os.Bundle;import android.net.Uri;public class ContentResolver {public String epoch="11111111-1111-1111-1111-111111111111",captured;public byte[] config;public Bundle call(Uri uri,String method,String arg,Bundle extras){Bundle r=new Bundle();r.putBoolean("ok",true);if(method.equals("payment-snapshot")){r.putString("epoch",epoch);r.putByteArray("config",config);}else if(method.equals("payment-counter")||method.equals("payment-amount")){captured=extras.getString("epoch");r.putBoolean("ok",epoch.equals(captured));}else throw new AssertionError(method);return r;}}''',
'com/nice/mm/core/feature/FeatureContext.java':'package com.nice.mm.core.feature;public class FeatureContext {public boolean active=true;public boolean isActive(){return active;}}',
'com/nice/mm/runtime/config/ConfigStore.java':'package com.nice.mm.runtime.config;public class ConfigStore {public static final android.net.Uri URI=new android.net.Uri();public static final com.nice.mm.core.config.ConfigSchema SCHEMA=com.nice.mm.core.config.ConfigSchema.standard();}',
'com/nice/mm/runtime/config/PaymentConfigProtocol.java':'package com.nice.mm.runtime.config;import java.util.Map;public class PaymentConfigProtocol {public static final String METHOD="unused";public static android.os.Bundle encode(Map<String,?> a,Map<String,?> b){throw new AssertionError();}}',
'ClientChecks.java':'''import android.content.*;import com.nice.mm.core.feature.*;import com.nice.mm.core.config.*;import com.nice.mm.runtime.host.payment.PaymentConfigClient;
public class ClientChecks {static void check(boolean v){if(!v)throw new AssertionError();}public static void main(String[] args)throws Exception {
 Context context=new Context();context.resolver.config=ConfigCodec.encode(ConfigSchema.standard(),ConfigSchema.standard().defaults(),false);FeatureContext feature=new FeatureContext();PaymentConfigClient client=new PaymentConfigClient(feature,context);
 check(client.read()!=null);String old=context.resolver.epoch;String id=PaymentStatistics.amountIdentity("packet");check(client.recordCounter(id,true));check(old.equals(context.resolver.captured));
 context.resolver.epoch="22222222-2222-2222-2222-222222222222";check(!client.recordCounter(id,true));check(old.equals(context.resolver.captured));
 try{client.read();throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
 check(!client.recordAmount(id,1));check(old.equals(context.resolver.captured));
 PaymentConfigClient reopened=new PaymentConfigClient(feature,context);check(reopened.read()!=null);check(reopened.recordCounter(id,true));check(context.resolver.epoch.equals(context.resolver.captured));
 feature.active=false;check(!reopened.recordCounter(id,true));check(reopened.read()==null);
 System.out.println("PASS: production PaymentConfigClient atomic snapshot binding, reset refuses old writes/read refresh without rebinding, reopen and closed generation; Android/Binder doubles");}}
'''}
with tempfile.TemporaryDirectory(prefix='nice-payment-client-') as tmp:
 work=Path(tmp)
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java'))],check=True)
 sources=[]
 for name,content in fixtures.items():
  path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(content);sources.append(str(path))
 sources.append(str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentConfigClient.java'))
 subprocess.run(['javac','--release','17','-cp',tmp,'-d',tmp,*sources],check=True)
 subprocess.run(['java','-cp',tmp,'ClientChecks'],check=True,timeout=20)
