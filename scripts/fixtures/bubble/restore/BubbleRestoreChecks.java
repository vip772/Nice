import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.config.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
/** Actual ConfigStore/MediaStore/archive and image rules; BitmapFactory/AtomicFile/SQLite are explicit doubles. */
public final class BubbleRestoreChecks {
    static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    static byte[] archive(Map<String,Object> values,Map<String,File> files)throws Exception{
        var out=new ByteArrayOutputStream();PaymentBackupArchive.write(ConfigStore.SCHEMA,values,files,out);return out.toByteArray();
    }
    static void reject(ConfigStore store,byte[] bytes)throws Exception{
        var before=store.read();try{store.restore(new ByteArrayInputStream(bytes));throw new AssertionError("invalid bubble archive accepted");}catch(IOException expected){}
        check(before.equals(store.read()),"rejected restore preserves configuration");
    }
    static void decoder(){BitmapFactory.fixture=new Bitmap(4,4,0xff101010);}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("bubble-restore-");
        try{
            var context=new android.content.Context(root.toFile());var store=new ConfigStore(context);var values=new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());
            byte[] image={4,3,2,1};String id=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image))+".image";
            File source=root.resolve("source.image").toFile();Files.write(source.toPath(),image);String ref="nice-media:"+id;
            values.put(MessageBubbleSettings.ENABLED.id(),true);values.put(MessageBubbleSettings.SEPARATE_DARK_MODE.id(),true);
            for(var slot:MessageBubbleSettings.Slot.values())values.put(slot.setting().id(),ref);
            values.put(HomeExtensionSettings.HOME_EXTENSION_PHOTO.id(),ref);values.put(HomeSidePanelSettings.BACKGROUND.id(),ref);
            for(var key:List.of(ImmersiveSettings.CHAT,ImmersiveSettings.WECHAT,ImmersiveSettings.CONTACTS,ImmersiveSettings.DISCOVER,ImmersiveSettings.ME))values.put(key.id(),ref);
            values.putAll(AutoRedPacketSettings.patch(values,Map.of("hb_auto_enable",true,"hb_reply_media_paths",ref)));
            values.putAll(AutoTransferSettings.patch(values,Map.of("transfer_auto_enable",true,"transfer_reply_items_v1", "[{\"mode\":2,\"content\":\""+ref+"\",\"delayMs\":0}]")));
            byte[] valid=archive(values,Map.of(id,source));
            BitmapFactory.fixture=null;reject(store,valid);check(!new File(context.getFilesDir(),"payment-media/"+id).exists(),"invalid decode never publishes media");
            decoder();android.util.AtomicFile.fail=true;try{reject(store,valid);}finally{android.util.AtomicFile.fail=false;}
            check(!new File(context.getFilesDir(),"payment-media/"+id).exists(),"failed configuration commit rolls back staged media");
            decoder();store.restore(new ByteArrayInputStream(valid));check(values.equals(store.read()),"all bubble and existing media settings restore");
            check(BitmapFactory.fixture.isRecycled(),"validation bitmap recycled after successful transport");
            var media=new PaymentMediaStore(context);check(media.referenced(store.read()).size()==1,"all consumers collect the identical content only once");media.verify(id,media.resolve(id));
            var missing=new TreeMap<String,Object>(values);missing.put(MessageBubbleSettings.Slot.LEFT_LIGHT.setting().id(),"nice-media:"+"f".repeat(64)+".image");
            reject(store,archive(missing,Map.of(id,source)));
            File corrupt=root.resolve("corrupt.image").toFile();Files.write(corrupt.toPath(),new byte[]{9,9});reject(store,archive(values,Map.of(id,corrupt)));
            decoder();store.restore(new ByteArrayInputStream(ConfigCodec.encode(ConfigStore.SCHEMA,values,true)));check(values.equals(store.read()),"raw backup validates already-published bubble image");
            reject(store,ConfigCodec.encode(ConfigStore.SCHEMA,missing,true));
            Files.write(media.resolve(id).toPath(),new byte[]{1,1,1});decoder();reject(store,ConfigCodec.encode(ConfigStore.SCHEMA,values,true));
            Files.write(media.resolve(id).toPath(),image);
            var old=new TreeMap<String,Object>(ConfigStore.SCHEMA.defaults());old.put(HomeExtensionSettings.HOME_EXTENSION_PHOTO.id(),"nice-media:"+"b".repeat(64)+".image");
            store.restore(new ByteArrayInputStream(ConfigCodec.encode(ConfigStore.SCHEMA,old,true)));check(store.read().equals(old),"legacy non-bubble raw reference restore semantics unchanged");
            try(var cache=Files.list(root.resolve("cache"))){check(cache.count()==0,"no restore staging residue");}
            // Public envelope changed additively: 78/704MiB legacy ->206/1344MiB with avatars.
            // Preserve the original at-limit accept / +1 reject assertions, not their historical literals.
            var files=new TreeMap<String,File>();for(int i=0;i<PaymentBackupArchive.MAX_ATTACHMENTS;i++)files.put(String.format("%064x.image",i),source);
            archive(ConfigStore.SCHEMA.defaults(),files);files.put(String.format("%064x.image",PaymentBackupArchive.MAX_ATTACHMENTS),source);
            try{archive(ConfigStore.SCHEMA.defaults(),files);throw new AssertionError("attachment count overflow accepted");}catch(IOException expected){}
            File sparse=root.resolve("sparse.image").toFile();try(var out=new RandomAccessFile(sparse,"rw")){out.setLength(PaymentBackupArchive.MAX_ATTACHMENT_BYTES+1);}
            try{archive(ConfigStore.SCHEMA.defaults(),Map.of(id,sparse));throw new AssertionError("single byte overflow accepted");}catch(IOException expected){}
            try(var out=new RandomAccessFile(sparse,"rw")){out.setLength(PaymentBackupArchive.MAX_ATTACHMENT_BYTES);}
            files.clear();int totalOverflow=(int)(PaymentBackupArchive.MAX_TOTAL_BYTES/PaymentBackupArchive.MAX_ATTACHMENT_BYTES)+1;
            for(int i=0;i<totalOverflow;i++)files.put(String.format("%064x.image",i),sparse);
            try{archive(ConfigStore.SCHEMA.defaults(),files);throw new AssertionError("total overflow accepted");}catch(IOException expected){}
            // Exact total-byte admission uses File metadata doubles; no 1344MiB allocation or ZIP copy.
            // All files are individually <=100MiB. Reaching FileInputStream proves preflight accepted.
            class DeclaredFile extends File {
                final long bytes;DeclaredFile(long bytes){super(root.resolve("absent-capacity-probe").toString());this.bytes=bytes;}
                @Override public boolean isFile(){return true;}@Override public boolean canRead(){return true;}
                @Override public long length(){return bytes;}
            }
            files.clear();long remaining=PaymentBackupArchive.MAX_TOTAL_BYTES;int count=0;
            while(remaining>0){long bytes=Math.min(remaining,PaymentBackupArchive.MAX_ATTACHMENT_BYTES);files.put(String.format("%064x.image",count++),new DeclaredFile(bytes));remaining-=bytes;}
            try{archive(ConfigStore.SCHEMA.defaults(),files);throw new AssertionError("missing probe file opened");}catch(FileNotFoundException admitted){}
            files.put(String.format("%064x.image",count),new DeclaredFile(1));
            try{archive(ConfigStore.SCHEMA.defaults(),files);throw new AssertionError("total +1 byte accepted");}
            catch(FileNotFoundException wrong){throw new AssertionError("total +1 reached I/O instead of rejection",wrong);}
            catch(IOException rejected){check("Archive capacity".equals(rejected.getMessage()),"total+1 rejected at exact preflight");}
            System.out.println("PASS actual ConfigStore bubble restore: all 14 slots + existing home/side/immersive/payment consumers, image/digest/missing rejection before publish, AtomicFile failure rollback, raw legacy preservation, public MAX_ATTACHMENTS/+1 and exact total/+1 byte preflight; BitmapFactory/SQLite/AtomicFile doubles, not Android acceptance");
        }finally{try(var walk=Files.walk(root)){for(Path p:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    }
}