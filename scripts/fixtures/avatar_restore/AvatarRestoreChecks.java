import android.graphics.BitmapFactory;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.CustomFriendAvatarSettings;
import com.nice.mm.runtime.config.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Production ConfigStore/MediaStore/archive/helper; explicit deterministic image/SQLite/platform doubles. */
public final class AvatarRestoreChecks {
    interface Action {void run() throws Exception;}
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static void reject(Action action)throws Exception {
        try{action.run();throw new AssertionError("invalid operation accepted");}
        catch(IOException|IllegalArgumentException expected){}
    }
    static byte[] image(int width,int height,int color)throws IOException {
        var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);
        out.write(new byte[]{(byte)137,80,78,71,13,10,26,10});out.writeInt(width);out.writeInt(height);out.writeInt(color);
        return bytes.toByteArray();
    }
    static String name(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))+".png";}
    static File source(Path root,byte[] bytes)throws IOException {Path file=Files.createTempFile(root,"fixture-",".png");Files.write(file,bytes);return file.toFile();}
    static byte[] archive(Map<String,Object> config,Map<String,File> attachments)throws Exception {
        var out=new ByteArrayOutputStream();PaymentBackupArchive.write(ConfigStore.SCHEMA,config,attachments,out);return out.toByteArray();
    }
    static void rejectRestore(ConfigStore store,byte[] bytes)throws Exception {
        var before=store.read();reject(()->store.restore(new ByteArrayInputStream(bytes)));
        check(store.read().equals(before),"rejected restore retains original configuration");
    }
    static void cleanScratch(android.content.Context context)throws IOException {
        try(var files=Files.list(context.getCacheDir().toPath())){check(files.findAny().isEmpty(),"scratch/staging leaked");}
    }
    static void removeTree(Path root)throws IOException {
        try(var walk=Files.walk(root)){for(Path path:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}
    }
    public static void main(String[] args)throws Exception {
        Path root=Files.createTempDirectory("avatar-restore-");
        try {
            var context=new android.content.Context(root.resolve("original").toFile());var store=new ConfigStore(context);
            var media=new PaymentMediaStore(context);
            byte[] png=image(16,16,0xff121212),png2=image(32,32,0xff434343);
            String id=name(png),id2=name(png2),ref=PaymentMediaStore.PREFIX+id,ref2=PaymentMediaStore.PREFIX+id2;
            var values=new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            for(var setting:CustomFriendAvatarSettings.ALL_SETTINGS) {
                if(setting.type()==Boolean.class)values.put(setting.id(),!((Boolean)setting.defaultValue()));
            }
            String encoded=CustomFriendAvatarSettings.encode(Map.of("wxid_a",ref,"group@chatroom",ref2));
            values.put(CustomFriendAvatarSettings.ENTRIES.id(),encoded);
            byte[] valid=archive(values,Map.of(id,source(root,png),id2,source(root,png2)));
            store.restore(new ByteArrayInputStream(valid));check(store.read().equals(values),"all 12 avatar settings restore");
            ByteArrayOutputStream exported=new ByteArrayOutputStream();store.exportBackup(exported);
            store.reset();check(CustomFriendAvatarSettings.entries((String)store.read().get(CustomFriendAvatarSettings.ENTRIES.id())).isEmpty(),"reset clears mappings");
            // Restore to a clean installation: no preexisting attachment can hide a missing transport file.
            var fresh=new android.content.Context(root.resolve("fresh").toFile());var restored=new ConfigStore(fresh);
            restored.restore(new ByteArrayInputStream(exported.toByteArray()));check(restored.read().equals(values),"backup-to-clean-install preserves settings");
            var freshMedia=new PaymentMediaStore(fresh);check(freshMedia.referenced(restored.read()).size()==2,"both PNG attachments restored");
            for(var attachment:freshMedia.referenced(restored.read()).entrySet())freshMedia.verify(attachment.getKey(),attachment.getValue());
            rejectRestore(restored,archive(values,Map.of(id,source(root,png)))); // missing
            byte[] extra=image(8,8,1);rejectRestore(restored,archive(values,Map.of(id,source(root,png),id2,source(root,png2),name(extra),source(root,extra))));
            rejectRestore(restored,archive(values,Map.of(id,source(root,new byte[]{1,2,3}),id2,source(root,png2))));
            for(byte[] bad:new byte[][]{image(16,8,1),image(1025,1025,1),new byte[]{1,2,3},Arrays.copyOf(png,12),new byte[(int)CustomFriendAvatarSettings.MAX_FILE_BYTES+1]}) {
                String badId=name(bad);var invalid=new TreeMap<String,Object>(values);
                invalid.put(CustomFriendAvatarSettings.ENTRIES.id(),CustomFriendAvatarSettings.encode(Map.of("invalid",PaymentMediaStore.PREFIX+badId)));
                rejectRestore(restored,archive(invalid,Map.of(badId,source(root,bad))));
            }
            // Unknown archive entry is rejected before publishing anything.
            var unknown=new ByteArrayOutputStream();try(var zip=new ZipOutputStream(unknown)) {
                zip.putNextEntry(new ZipEntry("configuration.bin"));zip.write(ConfigCodec.encode(ConfigStore.SCHEMA,values,true));zip.closeEntry();
                zip.putNextEntry(new ZipEntry("unknown-entry"));zip.write(1);zip.closeEntry();
            }
            rejectRestore(restored,unknown.toByteArray());
            // Use an independently permissive serialization schema to transport invalid payloads;
            // production schema/decoder must reject them, rather than the test encoder hiding them.
            List<SettingKey<?>> unknownKeys=new ArrayList<>(ConfigStore.SCHEMA.keys());
            var unknownSetting=new SettingKey<>("avatar_unknown.enabled","avatar_unknown",Boolean.class,false,1,BackupPolicy.INCLUDE,value->true);
            unknownKeys.add(unknownSetting);var unknownConfig=new TreeMap<String,Object>(values);unknownConfig.put(unknownSetting.id(),true);
            restored.restore(new ByteArrayInputStream(ConfigCodec.encode(new ConfigSchema(unknownKeys),unknownConfig,true)));
            check(!(restored.read().get(unknownSetting.id()) instanceof Boolean), "future avatar scalar is opaque");
            check(Boolean.TRUE.equals(ConfigCodec.decode(new ConfigSchema(unknownKeys),
                    ConfigCodec.encode(ConfigStore.SCHEMA,restored.read(),true),true).get(unknownSetting.id())), "future field survives restore/save");
            List<SettingKey<?>> permissiveKeys=new ArrayList<>();
            for(var key:ConfigStore.SCHEMA.keys())if(!key.id().equals(CustomFriendAvatarSettings.ENTRIES.id()))permissiveKeys.add(key);
            permissiveKeys.add(new SettingKey<>(CustomFriendAvatarSettings.ENTRIES.id(),CustomFriendAvatarSettings.ID,String.class,"",1,BackupPolicy.INCLUDE,value->true));
            for(String malformed:List.of("bad\\t"+ref+"\\nbad\\t"+ref,"bad\\t"+ref+"\\n","bad\\t/sdcard/avatar.png")){
                var invalid=new TreeMap<String,Object>(values);invalid.put(CustomFriendAvatarSettings.ENTRIES.id(),malformed);
                rejectRestore(restored,ConfigCodec.encode(new ConfigSchema(permissiveKeys),invalid,true));
            }
            StringBuilder tooMany=new StringBuilder();for(int i=0;i<129;i++){if(i>0)tooMany.append('\n');tooMany.append(String.format(Locale.ROOT,"id%03d",i)).append('\t').append(ref);}
            var overMappings=new TreeMap<String,Object>(values);overMappings.put(CustomFriendAvatarSettings.ENTRIES.id(),tooMany.toString());
            rejectRestore(restored,ConfigCodec.encode(new ConfigSchema(permissiveKeys),overMappings,true));
            // Raw backups require already-published, valid avatar bytes, not stale path strings.
            restored.restore(new ByteArrayInputStream(ConfigCodec.encode(ConfigStore.SCHEMA,values,true)));
            var rawMissing=new TreeMap<String,Object>(values);rawMissing.put(CustomFriendAvatarSettings.ENTRIES.id(),CustomFriendAvatarSettings.encode(Map.of("missing","nice-media:"+"f".repeat(64)+".png")));
            rejectRestore(restored,ConfigCodec.encode(ConfigStore.SCHEMA,rawMissing,true));
            Files.write(freshMedia.resolve(id).toPath(),new byte[]{1,1,1});rejectRestore(restored,ConfigCodec.encode(ConfigStore.SCHEMA,values,true));Files.write(freshMedia.resolve(id).toPath(),png);
            // Latest mapping merge, not a stale page snapshot; independent changes survive.
            restored.updateCustomAvatar("latest_a",ref);new ConfigStore(fresh).updateCustomAvatar("latest_b",ref2);restored.updateCustomAvatar("latest_a",ref2);
            var merged=CustomFriendAvatarSettings.entries((String)restored.read().get(CustomFriendAvatarSettings.ENTRIES.id()));
            check(merged.get("latest_a").equals(ref2)&&merged.get("latest_b").equals(ref2),"single-entry merge preserves others");
            var before=restored.read();reject(()->restored.updateCustomAvatar("bad","nice-media:"+"f".repeat(64)+".png"));check(before.equals(restored.read()),"missing update unchanged");
            String missingEncoded=CustomFriendAvatarSettings.encode(Map.of("bad","nice-media:"+"f".repeat(64)+".png"));
            reject(()->restored.update(CustomFriendAvatarSettings.ENTRIES.id(),missingEncoded));check(before.equals(restored.read()),"whole mapping commit validates missing attachment before write");
            restored.updateCustomAvatar("latest_a","");check(CustomFriendAvatarSettings.entries((String)restored.read().get(CustomFriendAvatarSettings.ENTRIES.id())).containsKey("latest_b"),"remove preserves independent identities");
            // Metadata quota: exactly 128 accepted, 129 rejected; replacement at capacity survives.
            TreeMap<String,String> full=new TreeMap<>();for(int i=0;i<128;i++)full.put("capacity_"+i,ref);
            restored.update(CustomFriendAvatarSettings.ENTRIES.id(),CustomFriendAvatarSettings.encode(full));
            before=restored.read();reject(()->restored.updateCustomAvatar("overflow",ref));check(before.equals(restored.read()),"129th mapping keeps original");
            restored.updateCustomAvatar("capacity_0",ref2);check(CustomFriendAvatarSettings.entries((String)restored.read().get(CustomFriendAvatarSettings.ENTRIES.id())).size()==128,"replace at full metadata capacity");
            // Source-equivalent normalization; real helper and immutable media store, synthetic decoder only.
            File wide=source(root,image(2048,1024,0xffabcdef));String imported=CustomAvatarMedia.importDocument(fresh,android.net.Uri.parse(wide.toURI().toString()));
            File normalized=freshMedia.resolve(imported.substring(PaymentMediaStore.PREFIX.length()));CustomAvatarMedia.validate(normalized);
            var dimensions=new android.graphics.BitmapFactory.Options();dimensions.inJustDecodeBounds=true;BitmapFactory.decodeFile(normalized.getPath(),dimensions);
            check(dimensions.outWidth==512&&dimensions.outHeight==512,"power-of-two sample then center square");cleanScratch(fresh);
            File empty=source(root,new byte[0]);reject(()->CustomAvatarMedia.importDocument(fresh,android.net.Uri.parse(empty.toURI().toString())));cleanScratch(fresh);
            BitmapFactory.failCompress=true;try{reject(()->CustomAvatarMedia.importDocument(fresh,android.net.Uri.parse(wide.toURI().toString())));}finally{BitmapFactory.failCompress=false;}cleanScratch(fresh);
            Thread.currentThread().interrupt();try{reject(()->CustomAvatarMedia.importDocument(fresh,android.net.Uri.parse(wide.toURI().toString())));}finally{Thread.interrupted();}cleanScratch(fresh);
            File huge=root.resolve("huge-source.png").toFile();try(var output=new RandomAccessFile(huge,"rw")){output.setLength(CustomFriendAvatarSettings.MAX_RAW_BYTES+1);}
            reject(()->CustomAvatarMedia.importDocument(fresh,android.net.Uri.parse(huge.toURI().toString())));cleanScratch(fresh);
            // Physical publication rejection on full media directory leaves old avatar mapping unchanged.
            before=restored.read();File folder=new File(fresh.getFilesDir(),"payment-media");int existing=Objects.requireNonNull(folder.list()).length;
            for(int i=existing;i<PaymentBackupArchive.MAX_ATTACHMENTS;i++)Files.write(folder.toPath().resolve(String.format(Locale.ROOT,"%064x.png",i+1000)),new byte[]{1});
            File replacement=source(root,image(64,64,0xff818181));reject(()->{String next=CustomAvatarMedia.importDocument(fresh,android.net.Uri.parse(replacement.toURI().toString()));restored.updateCustomAvatar("capacity_0",next);});
            check(before.equals(restored.read()),"failed replacement publication retains old mapping");cleanScratch(fresh);
            // Injected actual configuration write failure must roll back newly-published archive bytes.
            var rollbackContext=new android.content.Context(root.resolve("rollback").toFile());var rollback=new ConfigStore(rollbackContext);
            android.util.AtomicFile.fail=true;try{rejectRestore(rollback,valid);}finally{android.util.AtomicFile.fail=false;}
            check(new PaymentMediaStore(rollbackContext).referenced(rollback.read()).isEmpty(),"failed commit has no referenced media");
            File[] published=new File(rollbackContext.getFilesDir(),"payment-media").listFiles();check(published==null||published.length==0,"archive write rollback has no new files");cleanScratch(rollbackContext);
            System.out.println("PASS avatar production restore/import: 12 fields+PNG archive clean install, strict reference set/digest, malformed/unknown/oversized/non-square/non-PNG rejection preserves original, raw validation, latest mapping merge, 128/129, publication-full replacement retains old, normalize/cancel/compression/raw-limit scratch cleanup, rollback");
            System.out.println("BOUNDARY explicit synthetic PNG decoder/Bitmap/SQLite/AtomicFile/content-resolver doubles; not real PNG decoder, Android/ART, UI, notifications or long-term performance acceptance");
        } finally {removeTree(root);}
    }
}
