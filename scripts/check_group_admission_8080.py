"""Registry refusal paths for the three real group installer entrypoints.
Positive admission and business behavior run in the dedicated --manifest suites.
"""
from pathlib import Path
import subprocess
import tempfile
ROOT = Path(__file__).resolve().parents[1]
CODE = r'''package com.nice.mm.core;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.*;
public class GroupAdmissionChecks {
 static int assertions;
 static void check(boolean ok,String label){assertions++;if(!ok)throw new AssertionError(label);}
 static final class Resources implements FeatureResources {
  int touches;
  AssertionError touched(){touches++;return new AssertionError("refused installer acquired resource");}
  public TaskOwner tasks(String id,Consumer<Throwable> e){throw touched();}
  public <K,V> BudgetCache<K,V> cache(String id){throw touched();}
  public AutoCloseable own(String id,AutoCloseable h){throw touched();}
  public AutoCloseable observe(Executable m,String id,Consumer<Executable> c){throw touched();}
 }
 public static void main(String[] args)throws Exception{
  Map<String,String> targets=Map.of(
   "group_member_history","com.nice.mm.runtime.features.grouphistory.GroupMemberHistoryFeature",
   "group_leave_monitor","com.nice.mm.runtime.features.groupleave.GroupLeaveMonitorFeature",
   "new_group_mute","com.nice.mm.runtime.features.groupmute.NewGroupMuteFeature",
   "group_rename_monitor","com.nice.mm.runtime.host.grouprename.GroupRenameMonitorServices");
  for(var target:targets.entrySet()){
   FeatureDefinition def=FeatureDefinitions.all().stream().filter(d->d.id().equals(target.getKey())).findFirst().orElseThrow();
   Method installer=Class.forName(target.getValue()).getMethod("install",FeatureContext.class,android.app.Application.class);
   check(def.requirements().contracts().stream().noneMatch(r->r.capability()==HostCapability.LEGACY_CONTRACTS),"no legacy admission");
   for(HostProfile profile:List.of(HostProfile.V8078_3180,HostProfile.V8080_3220)){
    var full=HostCapabilityManifest.environment(profile);
    for(var requirement:def.requirements().contracts()){
     Set<HostCapability> caps=new HashSet<>(full.capabilities());caps.remove(requirement.capability());
     refuse(def,installer,new FeatureEnvironment(profile,caps),requirement.capability());
    }
    refuse(def,installer,new FeatureEnvironment(HostProfile.UNKNOWN,full.capabilities()),null);
   }
  }
  System.out.println("PASS group published admission: "+assertions+" assertions; each required capability removed independently, UNKNOWN with full capability set, zero installer calls/resources, both profiles, actual installer method references");
 }
 static void refuse(FeatureDefinition def,Method installer,FeatureEnvironment environment,HostCapability missing)throws Exception{
  var schema=FeatureDefinitions.schema(List.of(def));var values=new HashMap<String,Object>(schema.defaults());
  for(var key:def.activationSwitches())values.put(key.id(),true);
  Resources resources=new Resources();int[] calls={0};List<Throwable> errors=new ArrayList<>();
  try(FeatureRegistry registry=new FeatureRegistry(schema,resources,"com.tencent.mm",errors::add)){
   registry.register(def,c->{calls[0]++;installer.invoke(null,c,new android.app.Application());});
   registry.apply(values,environment);
   check(registry.states().get(def.id()).equals("UNSUPPORTED"),"unsupported "+def.id()+environment);
   check(calls[0]==0&&resources.touches==0&&errors.isEmpty(),"no installer or resources");
   if(missing!=null)check(registry.featureStatuses().get(def.id()).missingRequired().contains(missing),"precise missing capability");
  }
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-group-admission-') as temp:
 out=Path(temp)
 source=out/'GroupAdmissionChecks.java';source.write_text(CODE)
 app=out/'android/app/Application.java';app.parent.mkdir(parents=True);app.write_text('package android.app; public class Application {public ClassLoader getClassLoader(){return getClass().getClassLoader();}}')
 deps=[Path('/tmp/nice-group8080/compiled'),Path('/tmp/nice-wechat8080-sdk-final/runtime')]
 cp=':'.join(map(str,[out,*deps]))
 sources=list((ROOT/'core/src/main/java').rglob('*.java'))+[ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java',source,app]
 sources += list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/groupmute').glob('*.java'))
 sources += list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/features/groupmute').glob('*.java'))
 subprocess.run(['javac','--release','17','-cp',cp,'-d',str(out),*map(str,sources)],check=True)
 subprocess.run(['java','-cp',cp,'com.nice.mm.core.GroupAdmissionChecks'],check=True)
