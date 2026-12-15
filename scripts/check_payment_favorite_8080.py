"""Run current favorite production adapter against both reviewed host fixture inventories."""
import ast
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / 'scripts/check_payment_favorite_runtime.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), ns)
for version in (3180, 3220):
    with tempfile.TemporaryDirectory(prefix='nice-favorite-dual-') as temporary:
        out = Path(temporary)
        sources = []
        for name, text in ns['f'].items():
            if version == 3220:
                for old, new in [('3180', '3220'), ('ph5', 'fi5'), ('tc2', 'be2'), ('pc5', 'gd5'),
                                 ('h6', 'r6'), ('h5', 'q5'), ('m3', 'u3'), ('s2', 'a3'),
                                 ('mr0', 'is0'), ('rq0', 'nr0'), ('fav.o', 'fav.n'), ('fav/o', 'fav/n'),
                                 ('class o ', 'class n '), (' sj(', ' Vj('), (' H(', ' K('),
                                 ('ui/x5', 'ui/i6'), ('class x5', 'class i6')]:
                    name, text = name.replace(old, new), text.replace(old, new)
            if name == 'FavoriteChecks.java':
                text = text.replace('var c=new FeatureContext();', '''try{new PaymentFavoriteSender(new FeatureContext(),new android.content.Context(),999,FavoriteChecks.class.getClassLoader(),new PaymentDirectory());throw new AssertionError();}catch(IllegalArgumentException expected){}
 var c=new FeatureContext();''', 1)
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            sources.append(path)
        sources.extend(ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle' / name for name in
                       ('BudgetCache.java', 'DeferredCleanup.java', 'ResourceBudget.java'))
        sources.extend([ROOT / 'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
                        ROOT / 'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java',
                        ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentFavoriteSender.java'])
        subprocess.run(['javac', '--release', '17', '-d', str(out), *map(str, sources)], check=True)
        subprocess.run(['java', '-cp', str(out), 'FavoriteChecks'], check=True, timeout=30)
        print('PASS favorite version ' + str(version) + '; voice/file dispatch explicit doubles', flush=True)
