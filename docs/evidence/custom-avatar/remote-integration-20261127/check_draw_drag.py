"""Run unchanged draw/drag suites using SHA256-verified local dependency lock."""
from pathlib import Path
import hashlib, json, runpy, sys
ROOT=Path(__file__).resolve().parents[4]
LOCK=ROOT/'docs/evidence/floating-extension/homebar-six-20261127/dependencies.json'
CACHE=Path('/tmp/nice-homebar-sdk-deps')
sys.path.insert(0,str(ROOT/'scripts'))
rows=json.loads(LOCK.read_text())
for row in rows:
    path=CACHE/row['path']
    assert path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest()==row['sha256'], str(path)
files=[CACHE/row['path'] for row in rows if not row['path'].endswith('.pom')]
import check_home_bar_ui
check_home_bar_ui.resolve=lambda:(files, rows)
for script in ('check_home_bar_draw.py','check_home_bar_drag.py'):
    sys.argv=[script]
    runpy.run_path(str(ROOT/'scripts'/script),run_name='__main__')
