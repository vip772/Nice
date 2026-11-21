"""Validate the production group member title model and backup codec with Java 17."""
from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
core_sources = sorted((root / 'core/src/main/java').rglob('*.java'))
roles = root / 'runtime/src/main/java/com/nice/mm/runtime/host/membertitle/MemberTitleRoles.java'
fixtures = root / 'scripts/fixtures/membertitle'
suites = ('MemberTitleCoreChecks', 'MemberTitleRoleChecks')

with tempfile.TemporaryDirectory(prefix='nice-member-title-core-') as work:
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                    *map(str, core_sources), str(roles), *(str(fixtures / f'{suite}.java') for suite in suites)],
                   check=True, timeout=120)
    for suite in suites:
        subprocess.run(['java', '-cp', work, f'com.nice.mm.core.membertitle.{suite}'],
                       check=True, timeout=30)
