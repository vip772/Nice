"""Run the production shared database adapter with explicit JVM host declarations."""
from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
core = root / 'core/src/main/java/com/nice/mm/core'
runtime = root / 'runtime/src/main/java/com/nice/mm/runtime'
content_values = root / 'runtime/src/test/java/android/content/ContentValues.java'
checks = root / 'scripts/fixtures/membertitle/MemberTitleDatabaseChecks.java'
backends = ('android.database.sqlite', 'com.tencent.wcdb.database', 'com.tencent.wcdb.compat')

database = '''package {package};
import android.content.ContentValues;
public final class SQLiteDatabase {{
    public long insertWithOnConflict(String table, String nullColumn, ContentValues values, int conflict) {{ return 0L; }}
    public int updateWithOnConflict(String table, ContentValues values, String where, String[] args, int conflict) {{ return 0; }}
    public int delete(String table, String where, String[] args) {{ return 0; }}
    public int delete(String table, String where, Object[] args) {{ return 0; }}
}}
'''

with tempfile.TemporaryDirectory(prefix='nice-member-title-database-') as temporary:
    work = Path(temporary)
    declarations = []
    for backend in backends:
        declaration = work / backend.replace('.', '/') / 'SQLiteDatabase.java'
        declaration.parent.mkdir(parents=True, exist_ok=True)
        declaration.write_text(database.format(package=backend), encoding='utf-8')
        declarations.append(declaration)

    sources = [core / 'feature/FeatureInvocation.java', core / 'feature/FeatureInterceptor.java',
               core / 'feature/ScriptPluginSettings.java', core / 'config/BackupPolicy.java', core / 'config/SettingKey.java',
               core / 'lifecycle/ResourceBudget.java', runtime / 'SharedDatabaseWrites.java',
               content_values, *declarations, checks]
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', temporary, *map(str, sources)],
                   check=True, timeout=120)
    subprocess.run(['java', '-cp', temporary, 'com.nice.mm.runtime.MemberTitleDatabaseChecks'],
                   check=True, timeout=30)
