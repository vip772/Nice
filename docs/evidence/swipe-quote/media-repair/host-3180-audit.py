"""Read-only exact DEX declarations for the repaired swipe media call chain; no host execution."""
from pathlib import Path
import hashlib
import json
import struct

output = Path(__file__).resolve().parent
expected = {
    'Lwb0/b;->Dj(Lcom/tencent/mm/storage/e9;Ljava/lang/String;Z)Ljava/lang/String;',
    'Lpv/p0;->ej(Lou5/x;Ljava/lang/String;Z)Ljava/lang/String;',
    'Lv61/o;-><init>(Ljava/lang/String;I)V',
    'Lv61/o;-><init>(Ljava/lang/String;Z)V',
    'Lcom/tencent/mm/sdk/platformtools/e4;-><init>(Lcom/tencent/mm/sdk/platformtools/d4;Z)V',
    'Lcom/tencent/mm/sdk/platformtools/q3;-><init>()V',
    'Ls61/d3;->h(Ljava/lang/String;)Ls61/v2;',
    'Lcom/tencent/mm/ui/transmit/MsgRetransmitUI;->onCreate(Landroid/os/Bundle;)V',
}
wanted = {descriptor.split('->')[0] for descriptor in expected}
found = {}
classes = []
for path in sorted(Path('/tmp/wechat8078_dex').glob('*.dex')):
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    def u32(offset):
        return struct.unpack_from('<I', data, offset)[0]
    def uleb(offset):
        value = shift = 0
        while True:
            byte = data[offset]
            offset += 1
            value |= (byte & 127) << shift
            if byte < 128:
                return value, offset
            shift += 7
    strings = []
    for index in range(u32(56)):
        offset = u32(u32(60) + index * 4)
        _, offset = uleb(offset)
        strings.append(data[offset:data.index(0, offset)].decode('utf-8', 'replace'))
    types = [strings[u32(u32(68) + index * 4)] for index in range(u32(64))]
    prototypes = []
    for index in range(u32(72)):
        offset = u32(76) + index * 12
        parameters = u32(offset + 8)
        args = [] if not parameters else [types[struct.unpack_from('<H', data, parameters + 4 + part * 2)[0]] for part in range(u32(parameters))]
        prototypes.append('(' + ''.join(args) + ')' + types[u32(offset + 4)])
    methods = []
    for index in range(u32(88)):
        owner, prototype, name = struct.unpack_from('<HHI', data, u32(92) + index * 8)
        methods.append((types[owner], strings[name], prototypes[prototype]))
    for index in range(u32(96)):
        offset = u32(100) + index * 32
        owner = types[u32(offset)]
        base = u32(offset + 24)
        if owner not in wanted or not base:
            continue
        counts = []
        for _ in range(4):
            count, base = uleb(base)
            counts.append(count)
        for _ in range(counts[0] + counts[1]):
            _, base = uleb(base)
            _, base = uleb(base)
        declarations = []
        for count in counts[2:]:
            method_index = 0
            for _ in range(count):
                delta, base = uleb(base)
                method_index += delta
                flags, base = uleb(base)
                code, base = uleb(base)
                _, name, signature = methods[method_index]
                descriptor = owner + '->' + name + signature
                if descriptor in expected:
                    record = dict(descriptor=descriptor, dex=str(path), sha256=digest, flags=flags, code_offset=code)
                    found[descriptor] = record
                    declarations.append(record)
        classes.append(dict(owner=owner, superclass=types[u32(offset + 8)], dex=str(path), sha256=digest, declarations=declarations))
missing = sorted(expected - found.keys())
assert not missing, missing
assert all(record['flags'] & 1 and record['code_offset'] for record in found.values()), 'Expected public concrete declarations'
assert not found['Lwb0/b;->Dj(Lcom/tencent/mm/storage/e9;Ljava/lang/String;Z)Ljava/lang/String;']['flags'] & 8
assert found['Ls61/d3;->h(Ljava/lang/String;)Ls61/v2;']['flags'] & 8
assert next(item for item in classes if item['owner'] == 'Lcom/tencent/mm/sdk/platformtools/e4;')['superclass'] == 'Lcom/tencent/mm/sdk/platformtools/q3;'
result = dict(host='WeChat 8.0.78 / 3180', expected_count=len(expected), declared_count=len(found), missing=missing, classes=classes,
              boundary='Read-only exact declaration/flag/superclass audit; method body review documented separately; no ART/native sending acceptance')
(output / 'host-3180-contracts.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print('PASS swipe media exact declarations', len(found), '/', len(expected), 'and Looper timer superclass; no host execution')