from pathlib import Path
import argparse,datetime,subprocess,json,hashlib,time,sys
root=Path(__file__).resolve().parents[3]
parser=argparse.ArgumentParser(description='Replay the six allowed checks without replacing saved evidence')
parser.add_argument('--output',type=Path,help='New output directory; existing directories are rejected')
args=parser.parse_args()
out=args.output or Path(__file__).resolve().parent/('replay-'+datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%S%fZ'))
try:
    out.mkdir(parents=True,exist_ok=False)
except FileExistsError:
    parser.error('Output directory already exists; choose a new directory to preserve previous evidence')
checks=[('media','scripts/check_media_features.py'),('project','scripts/check_project.py'),('compose','scripts/check_payment_page_sdk.py'),('joint-sdk','scripts/check_payment_joint_sdk.py'),('host-status','scripts/check_host_runtime_status.py'),('plugin','scripts/check_plugin_script.py')]
def inputs():
    names=subprocess.check_output(['git','ls-files','--cached','--others','--exclude-standard','-z'],cwd=root).decode().split(chr(0))
    return {name:hashlib.sha256((root/name).read_bytes()).hexdigest() for name in sorted(set(names)) if name and not name.endswith('.md') and not name.startswith('docs/') and (root/name).is_file()}
before=inputs()
(out/'inputs-before.json').write_text(json.dumps(before,indent=2)+'\n')
results=[]
for label,script in checks:
    (out/'running.json').write_text(json.dumps({'check':label,'completed':results},indent=2)+'\n')
    start=time.time()
    with (out/(label+'.log')).open('w') as log:
        result=subprocess.run([sys.executable,script],cwd=root,stdout=log,stderr=subprocess.STDOUT)
    entry={'command':'python3 '+script,'returncode':result.returncode,'seconds':round(time.time()-start,2),'log':label+'.log','sha256':hashlib.sha256((out/(label+'.log')).read_bytes()).hexdigest()}
    results.append(entry)
    (out/(label+'.rc')).write_text(str(result.returncode)+'\n')
    (out/'checks.json').write_text(json.dumps(results,indent=2)+'\n')
    if result.returncode:break
after=inputs()
(out/'inputs-after.json').write_text(json.dumps(after,indent=2)+'\n')
(out/'running.json').write_text(json.dumps({'done':True,'all_passed':len(results)==len(checks) and all(x['returncode']==0 for x in results),'inputs_unchanged':before==after,'checks_completed':len(results)},indent=2)+'\n')

status=json.loads((out/'running.json').read_text())
sys.exit(0 if status['all_passed'] and status['inputs_unchanged'] else 1)
