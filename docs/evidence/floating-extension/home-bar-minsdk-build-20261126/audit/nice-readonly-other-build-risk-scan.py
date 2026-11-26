from pathlib import Path
import zipfile,io,json,hashlib,xml.etree.ElementTree as ET,collections,struct,re
ROOT=Path('/root/workspace/Nice'); CACHE=Path('/tmp/nice-homebar-sdk-deps'); OUT=Path('/tmp/nice-build-minsdk-final-20261126/audit'); OUT.mkdir(exist_ok=True)
lock_path=Path('/tmp/nice-build-minsdk-final-20261126/compile/dependencies.json')
lock=json.loads(lock_path.read_text()); aars=[]; classes={}; duplicate={}; java_resources=collections.defaultdict(list); metadata=[]; hashes=[]
skip_compiler=('kotlin-compiler-','kotlin-compose-compiler-plugin-','kotlin-daemon-','kotlin-build-tools-api-')
class_blobs={}; artifact_classes=collections.defaultdict(list)
for item in lock:
 p=CACHE/item['path']; data=p.read_bytes(); hashes.append({'path':item['path'],'matches':hashlib.sha256(data).hexdigest()==item['sha256']})
 if p.suffix not in ('.jar','.aar') or any(s in p.name for s in skip_compiler):continue
 jars=[]
 with zipfile.ZipFile(p) as z:
  if p.suffix=='.aar':
   manifest=z.read('AndroidManifest.xml').decode(errors='replace') if 'AndroidManifest.xml' in z.namelist() else None
   props={}
   for n in z.namelist():
    if n.endswith('aar-metadata.properties'):
     for l in z.read(n).decode().splitlines():
      if '=' in l and not l.startswith('#'):k,v=l.split('=',1);props[k]=v
   root=ET.fromstring(manifest) if manifest else None
   sdk=root.find('uses-sdk') if root is not None else None
   api='{http://schemas.android.com/apk/res/android}'
   entry={'path':item['path'],'min_sdk':sdk.get(api+'minSdkVersion') if sdk is not None else None,'target_sdk':sdk.get(api+'targetSdkVersion') if sdk is not None else None,'package':root.get('package') if root is not None else None,'aar_metadata':props,'consumer_rules':{n:z.read(n).decode(errors='replace') for n in z.namelist() if n in ('proguard.txt','consumer-rules.pro')},'jni':[n for n in z.namelist() if n.startswith('jni/')],'res_count':sum(n.startswith('res/') and not n.endswith('/') for n in z.namelist())}
   metadata.append(entry)
   (OUT/(p.stem+'-manifest.xml')).write_text(manifest or '')
   jars=[(p.name+'!'+n,z.read(n)) for n in z.namelist() if n=='classes.jar' or n.startswith('libs/') and n.endswith('.jar')]
  else:jars=[(p.name,data)]
 for label,b in jars:
  with zipfile.ZipFile(io.BytesIO(b)) as z:
   for n in z.namelist():
    if n.endswith('/') or n.startswith('META-INF/versions/'):continue
    if n.endswith('.class'):
     classname=n[:-6]
     if classname in classes:duplicate.setdefault(classname,[classes[classname]]).append(label)
     classes[classname]=label
     class_blobs[classname]=z.read(n)
     artifact_classes[item['path']].append(classname)
    elif not (n.upper().endswith(('MANIFEST.MF','.SF','.RSA','.DSA')) or n.startswith('META-INF/services/')):
     java_resources[n].append(label)

def constants(data):
 count=struct.unpack_from('>H',data,8)[0];i=10; cp=[None]*count;j=1
 while j<count:
  tag=data[i];i+=1
  if tag==1:
   size=struct.unpack_from('>H',data,i)[0];i+=2;cp[j]=('s',data[i:i+size].decode('utf8',errors='replace'));i+=size
  elif tag in (3,4):i+=4
  elif tag in (5,6):i+=8;j+=1
  elif tag in (7,8,16,19,20):cp[j]=(tag,struct.unpack_from('>H',data,i)[0]);i+=2
  elif tag in (9,10,11,12,17,18):cp[j]=(tag,*struct.unpack_from('>HH',data,i));i+=4
  elif tag==15:i+=3
  else:raise ValueError(tag)
  j+=1
 return cp
platform={}
for sdk in ('/tmp/nice-android37-sdk/android.jar','/tmp/nice-stage2/api102.jar'):
 with zipfile.ZipFile(sdk) as z:platform.update({n[:-6]:sdk for n in z.namelist() if n.endswith('.class')})
missing={}; class_versions=collections.Counter(); strings_hits={}
for path,names in artifact_classes.items():
 if not any(s in path for s in ('miuix','composables')):continue
 targets={};hits={};class_versions=collections.Counter()
 for name in names:
  b=class_blobs[name];class_versions[struct.unpack_from('>H',b,6)[0]]+=1
  cp=constants(b);refs=set()
  for c in cp:
   if not c:continue
   if c[0]==7:
    ref=cp[c[1]][1]
    if ref.startswith('['):refs.update(re.findall(r'L([^;]+);',ref))
    else:refs.add(ref)
   elif c[0]=='s':refs.update(re.findall(r'L([\w/$]+);',c[1]))
  absent=sorted(r for r in refs if r not in classes and r not in platform and not r.startswith(('java/','javax/','sun/','jdk/')))
  if absent:targets[name]=absent
  key_strings=[c[1] for c in cp if c and c[0]=='s' and (c[1].startswith(('android/graphics/RuntimeShader','android/graphics/RenderEffect','java/lang/ClassValue')) or c[1] in ('forName','getDeclaredMethod','getDeclaredField','loadClass'))]
  if key_strings:hits[name]=key_strings
 missing[path]=targets;strings_hits[path]=hits
 versions=dict(class_versions)
 (OUT/(Path(path).stem+'-class-major.json')).write_text(json.dumps(versions,indent=2)+'\n')
(OUT/'aar-metadata.json').write_text(json.dumps(metadata,indent=2)+'\n')
(OUT/'input-hashes.json').write_text(json.dumps(hashes,indent=2)+'\n')
(OUT/'duplicate-classes.json').write_text(json.dumps(duplicate,indent=2)+'\n')
(OUT/'java-resource-collisions.json').write_text(json.dumps({k:v for k,v in java_resources.items() if len(v)>1},indent=2)+'\n')
(OUT/'new-libraries-missing-types.json').write_text(json.dumps(missing,indent=2)+'\n')
(OUT/'new-libraries-reflection-and-api-strings.json').write_text(json.dumps(strings_hits,indent=2)+'\n')
inputs=json.loads((Path('/tmp/nice-build-minsdk-final-20261126/compile/inputs.json')).read_text())
drift=[p for p,h in inputs.items() if hashlib.sha256((ROOT/p).read_bytes()).hexdigest()!=h]
summary={'dependency_inputs':len(lock),'all_dependency_hashes_match':all(i['matches'] for i in hashes),'production_inputs':len(inputs),'changed_production_inputs':drift,'aars':len(metadata),'minSdk_above_27':[{'path':m['path'],'minSdk':m['min_sdk']} for m in metadata if m['min_sdk'] and int(m['min_sdk'])>27],'metadata_above_current':[m for m in metadata if int(m['aar_metadata'].get('minCompileSdk','1'))>37 or m['aar_metadata'].get('minAgpVersion','1')>'9.1.1'],'duplicate_classes':len(duplicate),'java_resource_collisions':sum(len(v)>1 for v in java_resources.values()),'new_library_unresolved_type_classes':{k:len(v) for k,v in missing.items()},'caveat':'Retained manual Maven resolution, not actual Gradle dependency graph. Compiler/daemon/buildtool jars removed. Constant pool scan includes annotation and unreachable references and is not R8.'}
(OUT/'summary.json').write_text(json.dumps(summary,indent=2)+'\n');print(json.dumps(summary,indent=2))
