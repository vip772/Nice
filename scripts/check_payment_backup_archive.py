"""Exercise the real bounded archive implementation without Android substitutes."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
source=r'''
import com.nice.mm.core.config.*;
import com.nice.mm.runtime.config.PaymentBackupArchive;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class PaymentArchiveChecks {
 public static void main(String[] args) throws Exception {
  Path root=Files.createTempDirectory("payment-archive-test");
  try {
   String id="a".repeat(64)+".png";
   File media=root.resolve("source").toFile();Files.write(media.toPath(),new byte[]{1,2,3,4});
   var schema=ConfigSchema.standard();var bytes=new ByteArrayOutputStream();
   PaymentBackupArchive.write(schema,schema.defaults(),Map.of(id,media),bytes);
   File stage=Files.createDirectory(root.resolve("stage")).toFile();
   var restored=PaymentBackupArchive.read(schema,new ByteArrayInputStream(bytes.toByteArray()),stage);
   if(!restored.configuration().equals(schema.defaults()) || !Arrays.equals(Files.readAllBytes(restored.attachments().get(id).toPath()),new byte[]{1,2,3,4}))throw new AssertionError("roundtrip");
   var home = new TreeMap<String,Object>(schema.defaults());
   home.put(com.nice.mm.core.feature.HomeExtensionSettings.ENABLED.id(),true);
   home.put(com.nice.mm.core.feature.HomeExtensionSettings.FAVORITE_IDS.id(),"wxid_one,wxid_two");
   home.put(com.nice.mm.core.feature.HomeExtensionSettings.CALENDAR_EFFECT_STYLE.id(),2);
   for(var slot:List.of(com.nice.mm.core.feature.HomeExtensionSettings.HOME_CALENDAR_BACKGROUND,
       com.nice.mm.core.feature.HomeExtensionSettings.HOME_EXTENSION_PHOTO,
       com.nice.mm.core.feature.HomeExtensionSettings.HOME_MUSIC_AVATAR,
       com.nice.mm.core.feature.HomeExtensionSettings.HOME_MUSIC_THREE_AVATAR,
       com.nice.mm.core.feature.HomeExtensionSettings.HOME_MUSIC_STYLE2_BACKGROUND))home.put(slot.id(),"nice-media:"+id);
   var homeBytes=new ByteArrayOutputStream();PaymentBackupArchive.write(schema,home,Map.of(id,media),homeBytes);
   var homeRestored=PaymentBackupArchive.read(schema,new ByteArrayInputStream(homeBytes.toByteArray()),Files.createTempDirectory(root,"home").toFile());
   if(!home.equals(homeRestored.configuration())||!Arrays.equals(Files.readAllBytes(homeRestored.attachments().get(id).toPath()),new byte[]{1,2,3,4}))throw new AssertionError("home settings/media archive lost");
   System.out.println("PASS homepage enabled/contact/effect/five attachment slots and binary media archive roundtrip");
   var monitor = new TreeMap<String,Object>(schema.defaults());
   monitor.put("group_leave_monitor.enable",true);
   monitor.put("group_leave_monitor.invite_detail_enable",true);
   monitor.put("group_leave_monitor.reply_enable",true);
   monitor.put("group_leave_monitor.listen_groups","room@chatroom");
   monitor.put("group_leave_monitor.join_images","[\"nice-media:"+id+"\",\"nice-media:"+id+"\"]");
   monitor.put("group_leave_monitor.media_sequence",String.join(",",Collections.nCopies(64,"favorite")));
   monitor.put("group_leave_monitor.join_favorites"," 1 | 2 , 1 ");
   monitor.put("group_leave_monitor.group_overrides","{\"room@chatroom\":{\"mediaMode\":\"custom\",\"joinImages\":[\"nice-media:"+id+"\"],\"promptType\":\"both\"}}");
   monitor.put("group_leave_monitor.reply_templates","[{\"id\":\"template\",\"name\":\"测试\",\"mediaMode\":\"custom\",\"leftFiles\":[\"nice-media:"+id+"\"],\"joinText\":\"欢迎：%userName%\"}]");
   monitor.put("group_leave_monitor.reply_template_bindings","[{\"groupId\":\"room@chatroom\",\"label\":\"群\",\"templateId\":\"template\"}]");
   var monitorBytes=new ByteArrayOutputStream();PaymentBackupArchive.write(schema,monitor,Map.of(id,media),monitorBytes);
   var monitorRestored=PaymentBackupArchive.read(schema,new ByteArrayInputStream(monitorBytes.toByteArray()),Files.createTempDirectory(root,"monitor").toFile());
   if(!monitor.equals(monitorRestored.configuration())||!monitorRestored.attachments().keySet().equals(Set.of(id)))throw new AssertionError("monitor archive settings/media lost");
   var oldKeys=new ArrayList<SettingKey<?>>(schema.keys());oldKeys.removeIf(k->k.featureId().equals("group_leave_monitor"));
   var oldSchema=new ConfigSchema(oldKeys);var oldBytes=new ByteArrayOutputStream();
   PaymentBackupArchive.write(oldSchema,oldSchema.defaults(),Map.of(),oldBytes);
   var oldRestored=PaymentBackupArchive.read(schema,new ByteArrayInputStream(oldBytes.toByteArray()),Files.createTempDirectory(root,"pre-monitor").toFile());
   for(var key:com.nice.mm.core.feature.GroupLeaveMonitorSettings.ALL_SETTINGS)if(!Objects.equals(oldRestored.configuration().get(key.id()),key.defaultValue()))throw new AssertionError("monitor legacy default lost");
   var allMedia=new LinkedHashMap<String,File>();
   for(int i=0;i<PaymentBackupArchive.MAX_ATTACHMENTS;i++)allMedia.put(String.format("%064x",i)+".bin",media);
   var atLimit=new ByteArrayOutputStream();PaymentBackupArchive.write(schema,monitor,allMedia,atLimit);
   var atLimitRestored=PaymentBackupArchive.read(schema,new ByteArrayInputStream(atLimit.toByteArray()),Files.createTempDirectory(root,"at-limit").toFile());
   if(atLimitRestored.attachments().size()!=PaymentBackupArchive.MAX_ATTACHMENTS)throw new AssertionError("transport attachment limit reduced");
   allMedia.put("f".repeat(64)+".bin",media);
   try{PaymentBackupArchive.write(schema,monitor,allMedia,new ByteArrayOutputStream());throw new AssertionError("archive excess accepted");}catch(IOException expected){}
   System.out.println("PASS monitor three-switch/settings/nested-media/repeated-sequence/favorite/bindings archive roundtrip, pre-monitor defaults and exact full transport attachment bound");
   for(String name:List.of("../escape","media/../../escape","unknown")){
    var bad=new ByteArrayOutputStream();
    try(var zip=new ZipOutputStream(bad)){zip.putNextEntry(new ZipEntry(name));zip.write(1);zip.closeEntry();}
    File reject=Files.createTempDirectory(root,"reject").toFile();
    try{PaymentBackupArchive.read(schema,new ByteArrayInputStream(bad.toByteArray()),reject);throw new AssertionError("entry accepted");}catch(IOException expected){}
   }
   try{PaymentBackupArchive.write(schema,schema.defaults(),Map.of("../x",media),new ByteArrayOutputStream());throw new AssertionError("write traversal");}catch(IOException expected){}
   var configured = new TreeMap<String,Object>(schema.defaults());
   configured.putAll(com.nice.mm.core.feature.AutoRedPacketSettings.patch(configured,Map.of("hb_auto_enable",true,"hb_skip_self",true)));
   var configuredBytes=new ByteArrayOutputStream();
   PaymentBackupArchive.write(schema,configured,Map.of(),configuredBytes);
   var roundtrip=PaymentBackupArchive.read(schema,new ByteArrayInputStream(configuredBytes.toByteArray()),Files.createTempDirectory(root,"configured").toFile()).configuration();
   var definition=com.nice.mm.core.feature.FeatureDefinitions.all().stream().filter(d->d.id().equals("auto_redpacket")).findFirst().orElseThrow();
   if(!Boolean.TRUE.equals(roundtrip.get(definition.enabled().id())) || !Boolean.TRUE.equals(roundtrip.get("auto_redpacket.hb_skip_self")))throw new AssertionError("configured archive lost settings");
   var previousKeys=new ArrayList<SettingKey<?>>(schema.keys());
   previousKeys.add(new SettingKey<>("auto_redpacket.hb_wish_enable","auto_redpacket",Boolean.class,false,1,BackupPolicy.INCLUDE,v->true));
   var previousSchema=new ConfigSchema(previousKeys);
   var previousValues=new TreeMap<String,Object>(configured);
   previousValues.put("auto_redpacket.hb_wish_enable",true);
   previousValues.put("auto_redpacket.present",previousValues.get("auto_redpacket.present")+",hb_wish_enable");
   var oldArchive=new ByteArrayOutputStream();
   PaymentBackupArchive.write(previousSchema,previousValues,Map.of(id,media),oldArchive);
   var migrated=PaymentBackupArchive.read(schema,new ByteArrayInputStream(oldArchive.toByteArray()),Files.createTempDirectory(root,"legacy-wish").toFile());
   if(!migrated.configuration().equals(configured) || !migrated.attachments().keySet().equals(Set.of(id)))throw new AssertionError("retired wish archive migration lost unrelated configuration/media");
   System.out.println("PASS pre-removal wish archive restores other configuration/media and drops retired fields/presence");
   var errors=new ArrayList<Throwable>();var closed=new java.util.concurrent.atomic.AtomicInteger();
   var controller=new com.nice.mm.core.feature.FeatureController(definition.id(),definition.resourceLimit(),errors::add);
   for(int failAt=0;failAt<67;failAt++) {
    final int failure=failAt;final int before=closed.get();
    if(controller.enable(session->{for(int i=0;i<67;i++){session.own(closed::incrementAndGet);if(i==failure)throw new IOException("injected install failure");}}))throw new AssertionError("failure installed");
    if(closed.get()-before!=failAt+1)throw new AssertionError("rollback leaked");
   }
   final com.nice.mm.core.feature.FeatureController.Session[] sessionRef={null};
   int before=closed.get();
   if(!controller.enable(session->{sessionRef[0]=session;for(int i=0;i<67;i++)session.own(closed::incrementAndGet);}))throw new AssertionError("budget refused");
   controller.close();controller.close();
   if(sessionRef[0].isActive() || closed.get()-before!=67)throw new AssertionError("close leaked");
   System.out.println("PASS real configured archive/definition and real Session 67-resource rollback at every acquisition, reopen and idempotent close; synthetic handles, not native installer");
   System.out.println("PASS real archive configuration/media roundtrip, unknown entry and path traversal rejection");
  }finally{try(var paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
 }
}
'''
with tempfile.TemporaryDirectory(prefix='nice-payment-archive-') as tmp:
 p=Path(tmp);(p/'PaymentArchiveChecks.java').write_text(source)
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java')),str(root/'runtime/src/main/java/com/nice/mm/runtime/config/PaymentBackupArchive.java'),str(p/'PaymentArchiveChecks.java')],check=True)
 subprocess.run(['java','-cp',tmp,'PaymentArchiveChecks'],check=True)
