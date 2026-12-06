"""Audit direct prior/current production reads separately from explicit conversion support.
This reads Git source without checkout/stash and never changes the user's configuration.
"""
from pathlib import Path
import argparse
import io
import json
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--baseline', default='f1cc2623b3c3e22e573d0099d09bf25bac7b0081')
parser.add_argument('--report', type=Path, required=True)
args = parser.parse_args()
PROBE = '''import com.nice.mm.core.config.*;import java.nio.file.*;import java.util.*;
public final class CodecProbe {
 public static void main(String[] a)throws Exception {
  boolean backup=Boolean.parseBoolean(a[2]);boolean enabled=Boolean.parseBoolean(a[3]);
  if(a[0].equals("write")){
   var schema=ConfigSchema.standard();var v=new TreeMap<String,Object>(schema.defaults());
   v.put(ConfigSchema.LOGGING_ENABLED.id(),true);
   if(v.containsKey("disable_hot_update.enabled"))v.put("disable_hot_update.enabled",enabled);
   Files.write(Path.of(a[1]),ConfigCodec.encode(schema,v,backup));
   System.out.println("WROTE");return;
  }
  final Map<String,Object> v;
  try {v=ConfigCodec.decodeCurrentOrLegacy(Files.readAllBytes(Path.of(a[1])),backup);}
  catch(java.io.IOException rejected){System.out.println("REJECTED "+rejected.getClass().getSimpleName());System.exit(3);return;}
  if(!Boolean.TRUE.equals(v.get(ConfigSchema.LOGGING_ENABLED.id())))throw new AssertionError("Existing setting lost");
  if(v.containsKey("disable_hot_update.enabled")&&!Boolean.valueOf(enabled).equals(v.get("disable_hot_update.enabled")))
   throw new AssertionError("New setting not preserved/defaulted");
  System.out.println("READ existing=true new="+v.get("disable_hot_update.enabled"));
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-hot-compat-') as temporary:
    work = Path(temporary)
    archive = subprocess.check_output(['git', '-C', str(ROOT), 'archive', args.baseline, 'core/src/main/java'])
    previous = work / 'previous'
    with tarfile.open(fileobj=io.BytesIO(archive)) as source:
        for member in source.getmembers():
            if member.isfile() and member.name.endswith('.java'):
                path = previous / member.name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(source.extractfile(member).read())
    probe = work / 'CodecProbe.java'
    probe.write_text(PROBE)
    classes = {}
    for name, sources in [('previous', list(previous.rglob('*.java'))), ('current', list((ROOT / 'core/src/main/java').rglob('*.java')))]:
        output = work / (name + '-classes')
        output.mkdir()
        subprocess.run(['javac', '--release', '17', '-d', str(output), *map(str, sources), str(probe)], check=True)
        classes[name] = output
    report = {'baseline': args.baseline, 'current': 'worktree', 'format': None, 'historical_format': None, 'minimum_compatible_baseline': None, 'cases': []}
    for backup in [False, True]:
        for enabled in [False, True]:
            old = work / ('old-%s-%s.bin' % (backup, enabled))
            new = work / ('new-%s-%s.bin' % (backup, enabled))
            def run(version, action, path, expected):
                return subprocess.run(['java', '-cp', str(classes[version]), 'CodecProbe', action, str(path), str(backup).lower(), str(expected).lower()], capture_output=True, text=True)
            assert run('previous', 'write', old, enabled).returncode == 0
            upgrade = run('current', 'read', old, False)
            assert upgrade.returncode == 0, upgrade.stderr
            assert run('current', 'write', new, enabled).returncode == 0
            report['format'] = int.from_bytes(new.read_bytes()[4:8], 'big')
            report['historical_format'] = int.from_bytes(old.read_bytes()[4:8], 'big')
            downgrade = run('previous', 'read', new, enabled)
            assert downgrade.returncode in (0, 3), downgrade.stderr
            report['cases'].append({'backup': backup, 'enabled': enabled, 'old_to_new': 'PASS',
                                    'new_to_old': 'PASS' if downgrade.returncode == 0 else 'REJECTED',
                                    'old_modify_then_reupgrade': 'BLOCKED at old decode' if downgrade.returncode else 'not audited',
                                    'old_reader_exit': downgrade.returncode, 'old_reader_output': downgrade.stdout.strip()})
    rejected = sum(c['new_to_old'] == 'REJECTED' for c in report['cases'])
    report['status'] = 'DIRECT_DOWNGRADE_UNSUPPORTED' if rejected else 'DIRECT_READ_ONLY_PASS'
    report['scope'] = 'Unmodified historical reader only; explicit conversion and edit/re-upgrade are checked by check_config_compatibility.py'
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(f'AUDIT COMPLETE: 4/4 old-to-new pass; {rejected}/4 direct historical reads rejected; explicit conversion is checked separately.')
    print(args.report)