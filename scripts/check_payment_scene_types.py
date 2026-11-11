"""Validate reviewed scene signatures against installed APK DEX metadata, then run resolver with signature-only doubles."""
from pathlib import Path
import json,subprocess,tempfile
root=Path(__file__).resolve().parents[1]
evidence=json.loads((root/'docs/evidence/auto-redpacket/host-3180-candidates.json').read_text())
classes={entry['class']:entry for dex in evidence['dex'] for entry in dex['classes']}
expected={
'n6':('IILjava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;', 'int a,int b,String c,String d,int e,String f,String g'),
'o6':('IILjava/lang/String;Ljava/lang/String;ILjava/lang/String;', 'int a,int b,String c,String d,int e,String f'),
'h6':('IILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;', 'int a,int b,String c,String d,String e,String f,String g,String h,String i,String j'),
'i6':('IILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;', 'int a,int b,String c,String d,String e,String f,String g,String h,String i,String j'),
'g6':('Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;', 'String a,String b,String c,String d')}
for name,(signature,_) in expected.items():
 methods=classes['Lcom/tencent/mm/plugin/luckymoney/model/'+name+';']['methods']
 assert any(m['name']=='<init>' and m['signature']=='('+signature+')V' for m in methods), name
 assert any(m['name']=='onGYNetEnd' and m['signature']=='(ILjava/lang/String;Lorg/json/JSONObject;)V' for m in methods),name
with tempfile.TemporaryDirectory(prefix='nice-scenes-') as tmp:
 path=Path(tmp);sources=[]
 json_type=path/'org/json/JSONObject.java';json_type.parent.mkdir(parents=True);json_type.write_text('package org.json; public class JSONObject {}');sources.append(json_type)
 for name,(_,parameters) in expected.items():
  p=path/('com/tencent/mm/plugin/luckymoney/model/'+name+'.java');p.parent.mkdir(parents=True,exist_ok=True)
  p.write_text('package com.tencent.mm.plugin.luckymoney.model; public class '+name+' { public '+name+'('+parameters+'){throw new AssertionError("must not construct");} public void onGYNetEnd(int a,String b,org.json.JSONObject c){} }');sources.append(p)
 check=path/'SceneChecks.java';check.write_text('''import com.nice.mm.runtime.host.payment.PaymentSceneTypes;
public class SceneChecks {public static void main(String[] args)throws Exception {
var types=new PaymentSceneTypes(3180,SceneChecks.class.getClassLoader());
if(types.receive().constructor().getParameterCount()!=7 || types.unionReceive().constructor().getParameterCount()!=6 || types.open().constructor().getParameterCount()!=10 || types.unionOpen().constructor().getParameterCount()!=10 || types.wish().constructor().getParameterCount()!=4)throw new AssertionError();
try{new PaymentSceneTypes(3179,SceneChecks.class.getClassLoader());throw new AssertionError();}catch(IllegalArgumentException expected){}
System.out.println("PASS: scene metadata resolution and version rejection; signature-only doubles, no host invocation");}}''');sources.append(check)
 sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentSceneTypes.java')
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'SceneChecks'],check=True)
print('PASS: all five reviewed scene constructors/completions match installed APK DEX metadata; APK SHA256 '+evidence['apk_sha256'])