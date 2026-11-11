"""Run production ConfigStore/media/archive restore with independent transfer and redpacket configuration."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
source = (root / 'scripts/check_payment_restore_runtime.py').read_text()
old = 'config.putAll(AutoRedPacketSettings.patch(config,Map.of("hb_auto_enable",true,"hb_reply_media_paths","nice-media:"+id)));'
new = '''config.putAll(AutoRedPacketSettings.patch(config,Map.of("hb_auto_enable",true,"hb_reply_media_paths","nice-media:"+id)));
config.putAll(AutoTransferSettings.patch(config,Map.of("transfer_auto_enable",true,"transfer_notify_sound_uri","nice-media:"+id,"transfer_rule_templates_v1","[{\\"id\\":\\"t\\",\\"enabled\\":true,\\"receiveAccount\\":\\"preset:lqt\\",\\"replySteps\\":[{\\"mode\\":3,\\"content\\":\\"nice-media:"+id+"\\",\\"delayMs\\":0}]}]","transfer_rule_bindings_v1","[{\\"targetId\\":\\"friend\\",\\"templateId\\":\\"t\\",\\"enabled\\":true}]")));'''
# This replacement is inside an embedded Java source literal: retain Java string escapes through Python parsing.
new = new.replace('\\"', '\\\\"')
assert old in source
source = source.replace(old, new, 1)
needle = 'if(!Boolean.TRUE.equals(current.get("auto_redpacket.hb_auto_enable")))throw new AssertionError("config lost");'
addition = '''if(!Boolean.TRUE.equals(current.get("auto_transfer.transfer_auto_enable")))throw new AssertionError("transfer enable lost");
var transfer=AutoTransferSettings.snapshot(current);
if(!transfer.get("transfer_rule_templates_v1").toString().contains("preset:lqt")||!transfer.get("transfer_rule_bindings_v1").toString().contains("friend"))throw new AssertionError("transfer rule lost");
var redpacket=AutoRedPacketSettings.snapshot(current);
var update=new TreeMap<String,Object>();update.putAll(AutoTransferSettings.patch(current,Map.of("transfer_auto_enable",false)));
store.updateAll(update);if(!AutoRedPacketSettings.snapshot(store.read()).values().equals(redpacket.values()))throw new AssertionError("redpacket changed");
var stable=store.read();
try{store.updateAll(AutoTransferSettings.patch(stable,Map.of("transfer_rule_templates_v1","[broken")));throw new AssertionError("invalid rule accepted");}catch(java.io.IOException expected){}
if(!store.read().equals(stable))throw new AssertionError("invalid rule changed configuration");'''
# Snapshot has no raw Map accessor; equality is checked through every source key.
addition = addition.replace('!AutoRedPacketSettings.snapshot(store.read()).values().equals(redpacket.values())', '!AutoRedPacketSettings.BY_SOURCE_KEY.keySet().stream().allMatch(k -> java.util.Objects.equals(AutoRedPacketSettings.snapshot(store.read()).value(k), redpacket.value(k)))')
# Use a frozen schema subset instead of source snapshot accessors or checked exceptions in a lambda.
addition = addition.replace('var redpacket=AutoRedPacketSettings.snapshot(current);', 'var redpacket=new TreeMap<String,Object>();for(var entry:current.entrySet())if(entry.getKey().startsWith("auto_redpacket."))redpacket.put(entry.getKey(),entry.getValue());')
addition = addition.replace('if(!AutoRedPacketSettings.BY_SOURCE_KEY.keySet().stream().allMatch(k -> java.util.Objects.equals(AutoRedPacketSettings.snapshot(store.read()).value(k), redpacket.value(k))))', 'var after=store.read();if(!redpacket.entrySet().stream().allMatch(e -> java.util.Objects.equals(after.get(e.getKey()),e.getValue())))')
assert needle in source
source = source.replace(needle, needle + addition, 1)
exec(compile(source, str(root / 'scripts/check_payment_restore_runtime.py'), 'exec'), {'__file__': str(root / 'scripts/check_payment_restore_runtime.py')})
print('PASS transfer and redpacket archive settings/media together; transfer disable leaves every redpacket key unchanged; malformed transfer rule rejected atomically; platform and SQLite doubles, not reinstall/device acceptance')