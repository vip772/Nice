"""Execute unchanged production collection validators with org.json; no Android storage claims."""
from pathlib import Path
import subprocess, tempfile
root = Path(__file__).resolve().parents[1]
text = (root/'runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java').read_text()
start = text.index('    private static void validatePaymentCollections')
end = text.index('    /** Config replacement and removal', start)
methods = text[start:end].replace('private static void validatePaymentCollections', 'public static void validatePaymentCollections')
checks = r'''
import java.util.*;
import java.io.*;
public class CollectionChecks {
 static void reject(String key,String json)throws Exception {
  try { Validators.validatePaymentCollections(Map.of("auto_redpacket."+key,json));throw new AssertionError("accepted malformed collection"); }
  catch(IOException expected){}
 }
 public static void main(String[] args)throws Exception {
  String step="{\"id\":\"s\",\"mode\":3,\"content\":\"nice-media:"+"a".repeat(64)+".png\",\"delayMs\":150}";
  Validators.validatePaymentCollections(Map.of("auto_redpacket.hb_reply_items_v1","["+step+"]"));
  Validators.validatePaymentCollections(Map.of("auto_redpacket.hb_rule_templates_v1","[{\"id\":\"t\",\"replySteps\":["+step+"]}]"));
  reject("hb_reply_items_v1","[{\"mode\":10}]");
  reject("hb_reply_items_v1","[{\"mode\":1,\"delayMs\":-1}]");
  reject("hb_reply_items_v1","["+String.join(",",Collections.nCopies(65,step))+"]");
  reject("hb_rule_templates_v1","[{\"id\":\"x\"},{\"id\":\"x\"}]");
  reject("hb_rule_templates_v1","[{\"id\":\"x\",\"grabMode\":2}]");
  reject("hb_rule_templates_v1","[{\"id\":\"x\",\"quietEndSecond\":86400}]");
  reject("hb_rule_templates_v1","[{\"id\":\"x\",\"randomMinMs\":5,\"randomMaxMs\":4}]");
  reject("hb_rule_bindings_v1","[{\"targetId\":\"g\"},{\"targetId\":\"g\"}]");
  reject("hb_rule_bindings_v1","[{\"targetId\":\"g\",\"overrideRule\":{\"replyMode\":10}}]");
  reject("hb_reply_items_v1","[] trailing");
  System.out.println("PASS production collection validators: nested steps/media refs, modes, times, duplicate IDs/targets, 64-step boundary and trailing garbage");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='nice-collections-') as tmp:
 p=Path(tmp)
 (p/'Validators.java').write_text('import java.util.*;import java.io.*;public class Validators {\n'+methods+'}\n')
 (p/'CollectionChecks.java').write_text(checks)
 jar=Path('/tmp/join-json-20240303.jar')
 subprocess.run(['javac','--release','17','-cp',str(jar),'-d',tmp,str(p/'Validators.java'),str(p/'CollectionChecks.java')],check=True)
 subprocess.run(['java','-cp',tmp+':'+str(jar),'CollectionChecks'],check=True)
