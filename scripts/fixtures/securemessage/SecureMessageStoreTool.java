import android.content.Context;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.runtime.config.ConfigStore;
import java.nio.file.*;
import java.util.*;

/** Compiled against current and immediately previous real stores; platform storage is doubled. */
public final class SecureMessageStoreTool {
    private static final String[] KEYS={"enabled","anti","text","image","video","link","emoji"};
    public static void main(String[] args)throws Exception{
        String action=args[0];var store=new ConfigStore(new Context(Path.of(args[1]).toFile()));
        int bits=Integer.parseInt(args[3]);
        if(action.startsWith("create")){
            var values=new HashMap<String,Object>(ConfigStore.SCHEMA.defaults());
            if(action.equals("create"))for(int i=0;i<KEYS.length;i++)values.put("secure_message."+KEYS[i],(bits&(1<<i))!=0);
            values.put(ConfigSchema.LOGGING_ENABLED.id(),true);store.updateAll(values);
        }else{
            if(!action.endsWith("local"))try(var input=Files.newInputStream(Path.of(args[2]))){store.restore(input);}
            if(action.startsWith("edit")){
                if(ConfigStore.SCHEMA.keys().stream().anyMatch(k->k.id().startsWith("secure_message.")))throw new AssertionError("old schema unexpectedly knows feature");
                store.update(ConfigSchema.LOGGING_ENABLED.id(),false);
            }else{
                var actual=store.read();
                for(int i=0;i<KEYS.length;i++)if(!Boolean.valueOf((bits&(1<<i))!=0).equals(actual.get("secure_message."+KEYS[i])))
                    throw new AssertionError("retained field "+KEYS[i]);
                if(!Boolean.valueOf(action.startsWith("upgrade")).equals(actual.get(ConfigSchema.LOGGING_ENABLED.id())))throw new AssertionError("old edit lost");
            }
        }
        try(var output=Files.newOutputStream(Path.of(args[2]))){store.exportBackup(output);}
    }
}
