"""Run the production codec with large settings and both persisted format versions."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
source=r"""
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
import java.io.*;
import java.security.MessageDigest;
public class PaymentCodecChecks {
 public static void main(String[] args) throws Exception {
  var schema=FeatureDefinitions.schema(List.of(new FeatureDefinition("auto_redpacket","payment","payment","auto-redpacket",AutoRedPacketSettings.ENABLED,AutoRedPacketSettings.ALL_SETTINGS,Set.of("com.tencent.mm"),Set.of(3180L),128)));
  var values=new TreeMap<String,Object>(schema.defaults());
  String rules="红包规则".repeat(20000);
  values.putAll(AutoRedPacketSettings.patch(values,Map.of("hb_rule_templates_v1",rules,"hb_reply_text","","hb_stats_count",9)));
  byte[] encoded=ConfigCodec.encode(schema,values,false);
  if(!ConfigCodec.decode(schema,encoded,false).equals(values))throw new AssertionError("large roundtrip");
  var backup=ConfigCodec.decode(schema,ConfigCodec.encode(schema,values,true),true);
  if(!rules.equals(backup.get("auto_redpacket.hb_rule_templates_v1")) || !AutoRedPacketSettings.snapshot(backup).contains("hb_reply_text") || AutoRedPacketSettings.snapshot(backup).contains("hb_stats_count"))throw new AssertionError("presence and backup");
  var bytes=new ByteArrayOutputStream();
  try(var out=new DataOutputStream(bytes)){out.writeInt(0x4E494345);out.writeInt(1);out.writeBoolean(false);out.writeInt(1);out.writeUTF("auto_redpacket.hb_reply_text");out.writeByte(3);out.writeUTF("旧格式");}
  byte[] old=bytes.toByteArray(); bytes.write(MessageDigest.getInstance("SHA-256").digest(old));
  if(!"旧格式".equals(ConfigCodec.decode(schema,bytes.toByteArray(),false).get("auto_redpacket.hb_reply_text")))throw new AssertionError("v1");
  encoded[encoded.length-1]^=1;
  try{ConfigCodec.decode(schema,encoded,false);throw new AssertionError("corruption");}catch(IOException expected){}
  if(AutoRedPacketSettings.BY_SOURCE_KEY.get("hb_reply_type").accepts(10)||AutoRedPacketSettings.BY_SOURCE_KEY.get("hb_auto_delay_value").accepts(-1))throw new AssertionError("range");
  System.out.println("PASS payment codec v2 large Unicode, v1 migration, presence, backup exclusions, corruption and scalar ranges");
 }
}
"""
with tempfile.TemporaryDirectory(prefix='nice-payment-codec-') as tmp:
 p=Path(tmp);(p/'PaymentCodecChecks.java').write_text(source)
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java')),str(p/'PaymentCodecChecks.java')],check=True)
 subprocess.run(['java','-cp',tmp,'PaymentCodecChecks'],check=True)
