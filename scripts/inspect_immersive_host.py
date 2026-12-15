"""Extract relevant immutable declarations and ancestor identities from retained WeChat 3180 DEX."""
from pathlib import Path
import hashlib
import json
import re
import struct
import argparse
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('output', nargs='?', type=Path)
parser.add_argument('--dex-dir', type=Path, default=Path('/tmp/wechat8078_dex'))
parser.add_argument('--profile', choices=('8078', '8080'), default='8078')
options = parser.parse_args()
root = Path(__file__).resolve().parents[1]
source = (root / 'runtime/src/main/java/com/nice/mm/runtime/host/immersive/BackgroundBeautyRuntime.kt').read_text()
wanted = {'L' + name.replace('.', '/') + ';' for name in re.findall(r'"(com\.tencent\.[A-Za-z0-9_.$]+)"', source)}
wanted.update({'Lcom/tencent/mm/ui/MainTabUI$TabsAdapter;', 'Lcom/tencent/mm/pluginsdk/ui/tools/ScrollControlRecyclerView;'})
wanted.update({'Lcom/tencent/mm/ui/' + name + ';' for name in
               (('t5', 'wf', 'ok') if options.profile == '8080' else ('v5', 'uf', 'gk'))})
wanted.add('Lcom/tencent/mm/sdk/platformtools/' + ('u3' if options.profile == '8080' else 'x3') + ';')
wanted.add('Lcom/tencent/mm/ui/chatting/component/' + ('a3' if options.profile == '8080' else 'v2') + ';')
wanted.add('Lcom/tencent/mm/ui/chatting/ChattingUIFragment;')
if options.profile == '8080':
    wanted.update({'Lcp5/a1;', 'Lip5/o;', 'Lqw5/s0;', 'Lqw5/c;'})
all_classes = {}
for path in sorted(options.dex_dir.glob('*.dex')):
    data = path.read_bytes()
    def u32(offset): return struct.unpack_from('<I', data, offset)[0]
    def uleb(offset):
        value = shift = 0
        while True:
            byte = data[offset]
            offset += 1
            value |= (byte & 127) << shift
            if byte < 128: return value, offset
            shift += 7
    strings = []
    for index in range(u32(56)):
        offset = u32(u32(60) + 4 * index)
        _, offset = uleb(offset)
        strings.append(data[offset:data.index(0, offset)].decode('utf-8', 'replace'))
    types = [strings[u32(u32(68) + 4 * index)] for index in range(u32(64))]
    protos = []
    for index in range(u32(72)):
        offset = u32(76) + 12 * index
        parameters = u32(offset + 8)
        args = [] if not parameters else [types[struct.unpack_from('<H', data, parameters + 4 + 2 * j)[0]] for j in range(u32(parameters))]
        protos.append('(' + ''.join(args) + ')' + types[u32(offset + 4)])
    fields, methods = [], []
    for index in range(u32(80)):
        owner, kind, name = struct.unpack_from('<HHI', data, u32(84) + 8 * index)
        fields.append((types[owner], strings[name], types[kind]))
    for index in range(u32(88)):
        owner, proto, name = struct.unpack_from('<HHI', data, u32(92) + 8 * index)
        methods.append((types[owner], strings[name], protos[proto]))
    sha = hashlib.sha256(data).hexdigest()
    for index in range(u32(96)):
        offset = u32(100) + 32 * index
        owner, flags, parent = u32(offset), u32(offset + 4), u32(offset + 8)
        item = {'class': types[owner], 'super': None if parent == 0xffffffff else types[parent], 'flags': flags, 'dex': str(path), 'sha256': sha, 'fields': [], 'methods': []}
        base = u32(offset + 24)
        if base:
            counts = []
            for _ in range(4):
                count, base = uleb(base)
                counts.append(count)
            for count in counts[:2]:
                member = 0
                for _ in range(count):
                    delta, base = uleb(base)
                    member += delta
                    access, base = uleb(base)
                    item['fields'].append({'name': fields[member][1], 'type': fields[member][2], 'flags': access})
            for count in counts[2:]:
                member = 0
                for _ in range(count):
                    delta, base = uleb(base)
                    member += delta
                    access, base = uleb(base)
                    code, base = uleb(base)
                    item['methods'].append({'name': methods[member][1], 'signature': methods[member][2], 'flags': access, 'code': code})
        all_classes[item['class']] = item
selected = set(wanted & all_classes.keys())
while True:
    parents = {all_classes[name]['super'] for name in selected} & all_classes.keys()
    if parents <= selected: break
    selected |= parents
result = [all_classes[name] for name in sorted(selected)]
fixture = (root / 'scripts/fixtures/immersive/ImmersiveNativeFixtures.java').read_text()
names = set(re.findall(r'"([A-Za-z0-9_<>]+)"', fixture.split('public static void main')[0]))
for item in result:
    item['methods'] = [{key: method[key] for key in ('name', 'signature', 'flags')}
                       for method in item['methods'] if method['name'] in names]
    item['fields'] = [field for field in item['fields'] if field['name'] in
                      {'a', 'c', 'd', 'f', 'g', 'm', 'o', 'v', 'q', 'u', 'C', 'T', 'R', 'G1', 'K', 'P', 'x0', 'I', 'w', 'x', 's', 'X1', 'W1', 'U1', 'T1', 'itemView'}]
output = options.output or root / 'docs/evidence/home-side/immersive-install/host-3180-declarations.json'
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + chr(10))
print('PASS extracted', len(result), 'retained', options.profile, 'native declarations without method bodies:', output)
