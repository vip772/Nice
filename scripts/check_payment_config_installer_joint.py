"""Compose real archive codec and production installer regression; retain explicit external doubles."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
source=(root/'scripts/check_payment_installer_runtime.py').read_text()
needle='RedPacketHooker.fail=true;registry.apply(values,3180);'
addition='''var encoded=new java.io.ByteArrayOutputStream();com.nice.mm.runtime.config.PaymentBackupArchive.write(schema,values,Map.of(),encoded);var stage=java.nio.file.Files.createTempDirectory("joint-config");try{values=new TreeMap<String,Object>(com.nice.mm.runtime.config.PaymentBackupArchive.read(schema,new java.io.ByteArrayInputStream(encoded.toByteArray()),stage.toFile()).configuration());}finally{try(var paths=java.nio.file.Files.walk(stage)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())java.nio.file.Files.delete(p);}}'''
assert needle in source
source=source.replace(needle,addition+needle)
needle=" sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core/AutoRedPacketFeature.java')"
assert needle in source
source=source.replace(needle,needle+"\n sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/config/PaymentBackupArchive.java')")
exec(compile(source,str(root/'scripts/check_payment_installer_runtime.py'),'exec'),{'__file__':str(root/'scripts/check_payment_installer_runtime.py')})
print('PASS real Schema/config archive restore -> production installer -> registry generation rollback/recovery/reload; business root and host transport are explicit doubles')