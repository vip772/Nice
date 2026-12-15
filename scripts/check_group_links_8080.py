"""Real leave/rename shared URI callbacks on both profile ABI fixtures."""
from pathlib import Path
import ast
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_group_notice_links.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.If):
        break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), ns)
original = ns['FIXTURES']
ns['main']()
modern = {}
for name, text in original.items():
    name = name.replace('pb5/', 'gc5/').replace('/storage/e9.java', '/storage/f9.java')
    text = text.replace('pb5', 'gc5').replace('storage.e9', 'storage.f9').replace('class e9', 'class f9')
    if name.endswith('GroupNoticeLinksChecks.java'):
        text = text.replace('registry.apply(values,3180L)', '''registry.apply(values,new FeatureEnvironment(
            com.nice.mm.core.host.HostProfile.V8080_3220, Set.of(
            com.nice.mm.core.host.HostCapability.GROUP_LEAVE_MONITOR,
            com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR)))''')
        text = text.replace('var defs=FeatureDefinitions.all().stream().filter(d->Set.of(LEAVE,RENAME).contains(d.id())).toList();',
            '''var defs=FeatureDefinitions.all().stream().filter(d->Set.of(LEAVE,RENAME).contains(d.id()))
            .map(d->d.withRequirements(FeatureRequirements.required("Explicit 3220 URI business fixture",
            d.id().equals(LEAVE)?com.nice.mm.core.host.HostCapability.GROUP_LEAVE_MONITOR:
            com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR))).toList();''')
        text = text.replace('Android/3180 ABI', 'Android/3220 ABI')
    modern[name] = text
ns['FIXTURES'] = modern
ns['main']()
print('PASS both dedicated profile URI contracts; no device or ART acceptance')
