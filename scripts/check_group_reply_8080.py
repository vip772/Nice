"""Dual-profile real leave text/@/webpage reply semantics; native sending is a signature double."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
source = (root / 'scripts/check_group_leave_reply_runtime.py').read_text()
ns = {'__file__': str(root / 'scripts/check_group_leave_reply_runtime.py')}
exec(compile(source[:source.index("with tempfile.TemporaryDirectory(")], ns['__file__'], 'exec'), ns)
for modern in (False, True):
    fixtures = dict(ns['fixtures'])
    if modern:
        fixtures['com/tencent/mm/pluginsdk/model/app/k0.java'] = fixtures['com/tencent/mm/pluginsdk/model/app/k0.java'].replace('int D(', 'int F(')
        fixtures['ReplyChecks.java'] = fixtures['ReplyChecks.java'].replace('new android.content.Context(),3180,', 'new android.content.Context(),3220,')
    with tempfile.TemporaryDirectory(prefix='nice-group-reply8080-') as temp:
        out = Path(temp)
        java = []
        for name, text in fixtures.items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            java.append(path)
        subprocess.run(['javac', '--release', '17', '-cp', str(ns['json_jar']), '-d', temp,
            *map(str, java), *[str(root / p) for p in ns['sources']]], check=True, timeout=120)
        subprocess.run(['java', '-cp', temp+':'+str(ns['json_jar']), 'ReplyChecks'], check=True, timeout=90)
        print('PASS', '3220 F webpage contract' if modern else '3180 retained D webpage contract', flush=True)
