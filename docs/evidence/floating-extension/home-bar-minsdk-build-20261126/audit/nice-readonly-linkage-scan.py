"""Read-only member/type linkage scan for the retained home-bar AARs; no Gradle."""
from pathlib import Path
import io,json,zipfile,struct,re,collections
ROOT=Path('/root/workspace/Nice'); OUT=Path('/tmp/nice-build-minsdk-final-20261126/audit'); CACHE=Path('/tmp/nice-homebar-sdk-deps')
lock=json.loads((Path('/tmp/nice-build-minsdk-final-20261126/compile/dependencies.json')).read_text())
blobs={}; new={}; majors={}; opened=[]
for row in lock:
 p=CACHE/row['path']
 if p.suffix not in ('.jar','.aar') or any(s in p.name for s in ('kotlin-compiler-','kotlin-compose-compiler-plugin-','kotlin-daemon-','kotlin-build-tools-api-')):continue
 z=zipfile.ZipFile(p)
 jars=[(p.name,z)] if p.suffix=='.jar' else [(p.name+'!'+n,zipfile.ZipFile(io.BytesIO(z.read(n)))) for n in z.namelist() if n=='classes.jar' or n.startswith('libs/') and n.endswith('.jar')]
 for label,j in jars:
  for n in j.namelist():
   if n.endswith('.class') and not n.startswith('META-INF/'):
    blobs[n[:-6]]=j.read(n)
    if 'miuix' in row['path'] or 'composables' in row['path']:new[n[:-6]]=row['path']
  if j is not z:j.close()
 z.close()
for p in ('/tmp/nice-android37-sdk/android.jar','/tmp/nice-stage2/api102.jar'):
 z=zipfile.ZipFile(p);opened.append(z)
 for n in z.namelist():
  if n.endswith('.class'):blobs[n[:-6]]=(z,n)

def parse(d):
 count=struct.unpack_from('>H',d,8)[0];pos=10;cp=[None]*count;i=1
 while i<count:
  tag=d[pos];pos+=1
  if tag==1:
   size=struct.unpack_from('>H',d,pos)[0];pos+=2;cp[i]=(tag,d[pos:pos+size].decode(errors='replace'));pos+=size
  elif tag in (3,4):pos+=4
  elif tag in (5,6):pos+=8;i+=1
  elif tag in (7,8,16,19,20):cp[i]=(tag,struct.unpack_from('>H',d,pos)[0]);pos+=2
  elif tag in (9,10,11,12,17,18):cp[i]=(tag,*struct.unpack_from('>HH',d,pos));pos+=4
  elif tag==15:pos+=3
  else:raise ValueError(tag)
  i+=1
 flags,this,sup=struct.unpack_from('>HHH',d,pos);pos+=6
 cnt=struct.unpack_from('>H',d,pos)[0];pos+=2
 parents=([cp[cp[sup][1]][1]] if sup else [])+[cp[cp[struct.unpack_from('>H',d,pos+2*i)[0]][1]][1] for i in range(cnt)];pos+=cnt*2
 members=[set(),set()];descriptors=[]
 for kind in range(2):
  cnt=struct.unpack_from('>H',d,pos)[0];pos+=2
  for _ in range(cnt):
   acc,ni,di,attrs=struct.unpack_from('>HHHH',d,pos);pos+=8
   members[kind].add((cp[ni][1],cp[di][1]));descriptors.append(cp[di][1])
   for _ in range(attrs):ai,alen=struct.unpack_from('>HI',d,pos);pos+=6+alen
 return cp,parents,members,descriptors
parsed={}
def load(name):
 if name not in parsed:
  d=blobs.get(name)
  if d is None:return None
  if isinstance(d,tuple):d=d[0].read(d[1])
  parsed[name]=parse(d)
 return parsed[name]
def exists(owner,name,desc,kind,seen=None):
 if owner.startswith(('java/','javax/','sun/','jdk/','[')):return True
 if seen is None:seen=set()
 if owner in seen:return False
 seen.add(owner);node=load(owner)
 if node is None:return False
 if (name,desc) in node[2][kind]:return True
 if name in ('<init>','<clinit>'):return False
 return any(exists(p,name,desc,kind,seen) for p in node[1])
missing_types={};missing_members={};api_refs={};reflect={}
for name,artifact in new.items():
 cp,parents,members,descs=load(name);refs=set(parents);bad=[];apis=[];dynamic=[]
 majors.setdefault(artifact,collections.Counter())[struct.unpack_from('>H',blobs[name],6)[0]]+=1
 for c in cp:
  if not c:continue
  if c[0]==7:
   ref=cp[c[1]][1]
   refs.update(re.findall(r'L([^;]+);',ref) if ref.startswith('[') else [ref])
  elif c[0] in (9,10,11):
   owner=cp[cp[c[1]][1]][1];nt=cp[c[2]];member=cp[nt[1]][1];desc=cp[nt[2]][1]
   refs.add(owner);refs.update(re.findall(r'L([^;]+);',desc))
   if not exists(owner,member,desc,0 if c[0]==9 else 1):bad.append({'owner':owner,'member':member,'descriptor':desc,'constant_pool_tag':c[0]})
   if owner.startswith('android/'):apis.append({'owner':owner,'member':member,'descriptor':desc})
   if owner in ('java/lang/Class','java/lang/ClassLoader','java/lang/reflect/Method','java/lang/reflect/Field') and member not in ('getName','getSimpleName','getClassLoader'):dynamic.append({'owner':owner,'member':member})
  elif c[0]==16:refs.update(re.findall(r'L([^;]+);',cp[c[1]][1]))
 for d in descs:refs.update(re.findall(r'L([^;]+);',d))
 absent=sorted(r for r in refs if r not in blobs and not r.startswith(('java/','javax/','sun/','jdk/','[')))
 if absent:missing_types[name]=absent
 if bad:missing_members[name]=bad
 if apis:api_refs[name]=apis
 if dynamic:reflect[name]=dynamic
for label,obj in [('precise-missing-types',missing_types),('precise-missing-members',missing_members),('new-libraries-platform-members',api_refs),('new-libraries-reflection',reflect),('new-libraries-major-versions',{k:dict(v) for k,v in majors.items()})]:
 (OUT/(label+'.json')).write_text(json.dumps(obj,indent=2)+'\n')
print(json.dumps({'new_library_classes':len(new),'unresolved_type_owners':len(missing_types),'unresolved_member_owners':len(missing_members),'reflection_owners':len(reflect),'majors':{k:dict(v) for k,v in majors.items()}},indent=2))
for z in opened:z.close()
