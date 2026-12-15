"""Assert registry admission and real installer guards deny ungranted chat contracts with zero hooks."""
import argparse,json,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk-classes',type=Path,required=True)
p.add_argument('--display-work',type=Path,required=True)
p.add_argument('--details-work',type=Path,help='add current production message details installer admission checks')
p.add_argument('--records-work',type=Path,help='add current production input hint and edit installer admission checks')
p.add_argument('--voice-work',type=Path,help='add current voice conversion installer admission checks')
p.add_argument('--work',type=Path,required=True)
a=p.parse_args();work=a.work.resolve();work.mkdir(parents=True,exist_ok=False)
roots=([a.voice_work/'current'] if a.voice_work else [])+([a.records_work/'current'] if a.records_work else [])+([a.details_work/'current'] if a.details_work else [])
meta=json.loads((a.sdk_classes/'validation.json').read_text())
cp=':'.join(map(str,[work,*roots,a.display_work/'current',a.display_work/'8080/bubble/platform',Path('/tmp/nice-wechat8080-voice-v2'),Path(meta['classes_dir']),*[Path(v) for v in meta['dependencies']]]))
source='''package com.nice.mm.runtime;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.config.*;
import com.nice.mm.core.host.*;
import java.util.*;
public class ChatDisplayAdmissionChecks {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] ignored)throws Exception {
  String[] ids={"chat_time_style","message_text_color","message_bubble"};
  HostCapability[] caps={HostCapability.CHAT_TIME_STYLE,HostCapability.MESSAGE_TEXT_COLOR,HostCapability.MESSAGE_BUBBLE};
   int cases=0;
   for(int i=0;i<ids.length;i++)for(int mode=0;mode<(ids[i].equals("input_hint")||ids[i].equals("edit_message")||ids[i].equals("voice_to_text")?8:4);mode++){
    cases++;
   String id=ids[i];HostCapability cap=caps[i];var errors=new ArrayList<Throwable>();
   try(var services=new RuntimeServices(api(),errors::add)){
    var schema=ConfigSchema.standard();var values=new HashMap<String,Object>(schema.defaults());
     if(id.equals("message_details"))values.put(MessageDetailsSettings.ENABLED.id(),true);
     if(id.equals("input_hint"))values.put(InputHintSettings.ENABLED.id(),true);
      if(id.equals("edit_message"))values.put(EditMessageSettings.ENABLED.id(),true);
      if(id.equals("voice_to_text"))values.put(VoiceToTextSettings.ENABLED.id(),true);
    if(id.equals("chat_time_style")){values.put(ChatTimeStyleSettings.ENABLED.id(),true);values.put(ChatTimeStyleSettings.MODE.id(),"custom");}
    if(id.equals("message_text_color"))values.put(MessageTextColorSettings.ENABLED.id(),true);
    if(id.equals("message_bubble"))values.put(MessageBubbleSettings.ENABLED.id(),true);
    var def=FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();
     if(mode==3||mode==5||mode==6)def=def.withRequirements(FeatureRequirements.required("force real installer guard",HostCapability.DEX));
     int[] attempts={0};boolean forceUnknown=mode==6;
     var registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
     registry.register(def,c->{attempts[0]++;
      if(forceUnknown){var environment=FeatureContext.class.getDeclaredField("environment");environment.setAccessible(true);
       environment.set(c,new FeatureEnvironment(HostProfile.UNKNOWN,Set.of(HostCapability.values())));}
      switch(id){
     case "chat_time_style"->com.nice.mm.runtime.features.chattime.ChatTimeStyleFeature.install(c,new Application());
     case "message_text_color"->com.nice.mm.runtime.features.textcolor.MessageTextColorFeature.install(c,new Application());
     case "message_bubble"->com.nice.mm.runtime.features.bubble.MessageBubbleFeature.install(c,new Application());
    }});
      var withoutTarget=EnumSet.allOf(HostCapability.class);withoutTarget.remove(cap);
      var withoutDirectory=EnumSet.allOf(HostCapability.class);withoutDirectory.remove(HostCapability.DIRECTORY);
     var env=switch(mode){
      case 0->new FeatureEnvironment(HostProfile.V8080_3220,withoutTarget);
     case 1->new FeatureEnvironment(HostProfile.UNKNOWN,Set.of(HostCapability.values()));
      case 2->new FeatureEnvironment(HostProfile.V8080_3220,Set.of(HostCapability.LEGACY_CONTRACTS,HostCapability.DEX,HostCapability.DIRECTORY));
      case 4,5->new FeatureEnvironment(HostProfile.V8080_3220,withoutDirectory);
      case 6->new FeatureEnvironment(HostProfile.V8080_3220,Set.of(HostCapability.values()));
      case 7->new FeatureEnvironment(HostProfile.UNKNOWN,Set.of(HostCapability.DEX,HostCapability.DIRECTORY,cap));
     default->new FeatureEnvironment(HostProfile.V8080_3220,Set.of(HostCapability.DEX));
    };
     registry.apply(values,env);
     android.os.Handler.drain();
     boolean direct=mode==3||mode==5||mode==6;
     check(attempts[0]==(direct?1:0),"registry/installer guard boundary "+id+" "+mode);
      var status=registry.featureStatuses().get(id);
      if(direct)check(status.availability()==FeatureStatus.Availability.INSTALL_FAILED,"admitted direct guard reports install failure "+id+" "+mode);
      else check(status.availability()==FeatureStatus.Availability.UNSUPPORTED,"registry rejects missing/unknown production contract "+id+" "+mode);
      if(mode==0)check(status.missingRequired().contains(cap),"target capability is reported missing "+id);
      if(mode==4)check(status.missingRequired().contains(HostCapability.DIRECTORY),"directory requirement is reported missing "+id);
    check(nativeHooks.isEmpty(),"no native hook on denied contract");
     if(direct)check(!errors.isEmpty(),"real guard reports missing capability/profile");
    registry.close();android.os.Handler.drain();registry.close();services.close();released(services);
    check(budget(services,RuntimeServices.class,"cacheBytes")==0,"no retained state after denied installation");
   }
  }
   System.out.println("PASS "+cases+" chat admission negatives: required capabilities, UNKNOWN, foreign legacy grant and real installer guards; zero native hooks/cache residue");
 }
}'''
if a.voice_work:
 source=source.replace('String[] ids={','String[] ids={"voice_to_text",')
 source=source.replace('HostCapability[] caps={','HostCapability[] caps={HostCapability.VOICE_TO_TEXT,')
 source=source.replace('case "message_bubble"->','case "voice_to_text"->com.nice.mm.runtime.features.voice.VoiceToTextFeature.install(c,new Application());\n      case "message_bubble"->')
if a.details_work:
 source=source.replace('"message_bubble"};','"message_bubble","message_details"};')
 source=source.replace('HostCapability.MESSAGE_BUBBLE};','HostCapability.MESSAGE_BUBBLE,HostCapability.MESSAGE_DETAILS};')
 source=source.replace('case "message_bubble"->','case "message_details"->com.nice.mm.runtime.features.message.MessageDetailsFeature.install(c,new Application());\n      case "message_bubble"->')
 source=source.replace('PASS 12 chat admission negatives','PASS 16 chat admission negatives')
if a.records_work:
 source=source.replace('String[] ids={','String[] ids={"input_hint","edit_message",')
 source=source.replace('HostCapability[] caps={','HostCapability[] caps={HostCapability.INPUT_HINT,HostCapability.EDIT_MESSAGE,')
 source=source.replace('case "message_bubble"->','case "input_hint"->com.nice.mm.runtime.features.inputhint.InputHintFeature.install(c,new Application());\n      case "edit_message"->com.nice.mm.runtime.features.editmsg.EditMessageFeature.install(c,new Application());\n      case "message_bubble"->')
 source=source.replace('PASS 16 chat admission negatives','PASS 24 chat admission negatives').replace('PASS 12 chat admission negatives','PASS 20 chat admission negatives')
path=work/'ChatDisplayAdmissionChecks.java';path.write_text(source)
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(work),str(ROOT/'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java'),str(ROOT/'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java'),str(path)],check=True)
subprocess.run(['java','-ea','-Dnice.install.files='+str(work/'files'),'-cp',cp,'com.nice.mm.runtime.ChatDisplayAdmissionChecks'],check=True,timeout=30)
