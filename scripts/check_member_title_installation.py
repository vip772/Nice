"""Run the production member title installer with JVM Android and native host doubles."""
from pathlib import Path
import os
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
libs = Path(os.environ.get('NICE_KOTLIN_LIBS', '/tmp/pl-kotlin-libs'))
stdlib = libs / 'kotlin-stdlib-2.4.0.jar'
compiler = os.pathsep.join(map(str, (stdlib, *(libs / name for name in (
    'kotlin-compiler-embeddable-2.4.0.jar', 'kotlin-build-tools-api-2.4.0.jar',
    'kotlin-script-runtime-2.4.0.jar', 'kotlin-daemon-embeddable-2.4.0.jar',
    'kotlin-reflect-1.6.10.jar', 'kotlinx-coroutines-core-jvm-1.8.0.jar', 'annotations-23.0.0.jar',
)))))
source = root / 'runtime/src/main/java/com/nice/mm/runtime'
host = source / 'host/membertitle'
kt_sources = [host / f'MemberTitle{name}.kt' for name in ('Services', 'Contract', 'Rows', 'BadgeSpan', 'Directory')]
kt_sources.append(source / 'host/chatname/ChatNameSurface.kt')
fixtures = root / 'scripts/fixtures/membertitle'
installation = fixtures / 'installation'
row_doubles = fixtures / 'rows'
java_sources = sorted((root / 'core/src/main/java').rglob('*.java')) + [
    host / 'MemberTitleRoles.java', source / 'config/MemberTitleConfigProtocol.java', installation / 'Bundle.java',
]
backends = ('android.database.sqlite', 'com.tencent.wcdb.database', 'com.tencent.wcdb.compat')


with tempfile.TemporaryDirectory(prefix='nice-member-title-installation-') as work:
    temporary = Path(work)
    generated = []
    for index, backend in enumerate(backends):
        sql_class = temporary / f'Sqlite{index}.kt'
        sql_class.write_text(f'''package {backend}
import android.content.ContentValues
class SQLiteDatabase {{
    fun insertWithOnConflict(table: String, column: String?, values: ContentValues, conflict: Int): Long = 0L
    fun updateWithOnConflict(table: String, values: ContentValues, where: String?, args: Array<String>?, conflict: Int): Int = 0
    fun delete(table: String, where: String?, args: Array<String>?): Int = 0
}}
''', encoding='utf-8')
        generated.append(sql_class)

    # Reuse the lower-level graphics/text doubles; only this harness needs the view context.
    widget = temporary / 'TextView.kt'
    template = (row_doubles / 'TextView.kt').read_text(encoding='utf-8')
    header = 'class TextView : View() {'
    assert template.count(header) == 1
    widget.write_text(template.replace(header, header + '\n    var context = android.content.Context()\n    var isAttachedToWindow = true'), encoding='utf-8')
    generated.append(widget)
    doubles = sorted(installation.glob('*.kt')) + sorted(
        path for path in row_doubles.glob('*.kt') if path.name not in ('TextView.kt', 'MemberTitleRowsChecks.kt'))
    subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                    *map(str, java_sources)], check=True, timeout=120)
    classpath = os.pathsep.join((work, str(stdlib)))
    subprocess.run(['java', '-Xmx384m', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', classpath,
                    '-d', work, *map(str, kt_sources + doubles + generated)], check=True, timeout=120)
    subprocess.run(['java', '-cp', classpath, 'com.nice.mm.runtime.host.membertitle.MemberTitleInstallationChecksKt'],
                   check=True, timeout=45)
