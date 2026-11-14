"""Read-only favorite declarations/fields and reviewed body excerpts for WeChat 3180. No host execution."""
from pathlib import Path
import hashlib
import json
import struct

output = Path(__file__).resolve().parent
prefix = 'Lcom/tencent/mm/plugin/fav/ui/'
create = '(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V'
context_create = '(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V'
click = '(Landroid/view/MenuItem;I)V'
select = '(Landroid/widget/AdapterView;Landroid/view/View;IJ)V'
hooks = {prefix + name + ';->a' + create for name in ('gc', 'ea')}
hooks |= {prefix + name + ';->onCreateContextMenu' + context_create for name in ('v1', 'w4')}
hooks |= {prefix + name + ';->onMMMenuItemSelected' + click for name in ('hc', 'ia', 'a2', 'a5')}
hooks |= {'Lde2/m;->a' + create, 'Lde2/n;->onMMMenuItemSelected' + click}
hooks |= {prefix + name + ';->onItemClick' + select for name in ('FavSelectUI', 'o9', 'j2', 'p5')}
static_calls = {'Ltc2/s2;->y(Lpc5/rq0;)Ljava/lang/String;', 'Ltc2/s2;->F0(Ltc2/m3;Z)V',
                'Ltc2/s2;->Z(J)F', 'Lcom/tencent/mm/vfs/z6;->j(Ljava/lang/String;)Z',
                'Lcom/tencent/mm/vfs/z6;->E(Ljava/lang/String;)Ljava/io/InputStream;'}
instance_calls = {prefix + 'adapter/c;->i(I)Ltc2/m3;', prefix + 'la;->J7()Landroid/widget/ListView;',
                  'Lcom/tencent/mm/plugin/fav/o;->sj()Ltc2/h5;', 'Ltc2/h5;->H(J)Ltc2/m3;'}
expected = hooks | static_calls | instance_calls
fields = {'Lde2/m;->b:Ltc2/m3;', 'Lzd2/g;->a:Ltc2/m3;', 'Lpc5/rq0;->y:I',
          'Lim/o3;->field_localId:J', 'Lim/o3;->field_type:I', 'Lim/o3;->field_favProto:Lpc5/mr0;'}
for owner, name, kind in [('gc', 'c', prefix+'FavoriteIndexUI;'), ('gc', 'a', 'I'), ('ea', 'a', prefix+'la;'),
                           ('ea', 'b', 'I'), ('v1', 'e', prefix+'FavFilterUI;'), ('v1', 'd', 'I'),
                           ('w4', 'e', prefix+'FavSearchUI;'), ('w4', 'd', 'I'),
                           ('FavoriteIndexUI', 'W', prefix+'adapter/c;'), ('la', 'n', prefix+'adapter/c;'),
                           ('FavFilterUI', 'o', prefix+'adapter/c;'), ('FavFilterUI', 'p', 'Landroid/widget/ListView;'),
                           ('FavSearchUI', 'n', prefix+'adapter/c;'), ('FavSearchUI', 'q', 'Landroid/widget/ListView;'),
                           ('FavBaseUI', 'h', 'Landroid/widget/ListView;')]:
    fields.add(prefix + owner + ';->' + name + ':' + kind)
wanted = {value.split('->')[0] for value in expected | fields} | {'Ltc2/m3;'}
found, found_fields, classes = {}, {}, []
for path in sorted(Path('/tmp/wechat8078_dex').glob('*.dex')):
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    def u32(offset): return struct.unpack_from('<I', data, offset)[0]
    def uleb(offset):
        value = shift = 0
        while True:
            byte = data[offset]; offset += 1
            value |= (byte & 127) << shift
            if byte < 128: return value, offset
            shift += 7
    strings = []
    for index in range(u32(56)):
        _, offset = uleb(u32(u32(60) + index * 4))
        strings.append(data[offset:data.index(0, offset)].decode('utf-8', 'replace'))
    types = [strings[u32(u32(68) + index * 4)] for index in range(u32(64))]
    prototypes = []
    for index in range(u32(72)):
        offset = u32(76) + index * 12
        params = u32(offset + 8)
        args = [] if not params else [types[struct.unpack_from('<H', data, params + 4 + part * 2)[0]] for part in range(u32(params))]
        prototypes.append('(' + ''.join(args) + ')' + types[u32(offset + 4)])
    methods = []
    for index in range(u32(88)):
        owner, prototype, name = struct.unpack_from('<HHI', data, u32(92) + index * 8)
        methods.append(types[owner] + '->' + strings[name] + prototypes[prototype])
    dex_fields = []
    for index in range(u32(80)):
        owner, kind, name = struct.unpack_from('<HHI', data, u32(84) + index * 8)
        dex_fields.append(types[owner] + '->' + strings[name] + ':' + types[kind])
    for index in range(u32(96)):
        offset = u32(100) + index * 32
        owner = types[u32(offset)]; base = u32(offset + 24)
        if owner not in wanted or not base: continue
        counts = []
        for _ in range(4):
            count, base = uleb(base); counts.append(count)
        declarations, declared_fields = [], []
        for count in counts[:2]:
            field_index = 0
            for _ in range(count):
                delta, base = uleb(base); field_index += delta
                flags, base = uleb(base); descriptor = dex_fields[field_index]
                if descriptor in fields:
                    assert descriptor not in found_fields, descriptor
                    record = dict(descriptor=descriptor, dex=path.name, sha256=digest, flags=flags)
                    found_fields[descriptor] = record; declared_fields.append(record)
        for count in counts[2:]:
            method_index = 0
            for _ in range(count):
                delta, base = uleb(base); method_index += delta
                flags, base = uleb(base); code, base = uleb(base)
                descriptor = methods[method_index]
                if descriptor in expected:
                    assert descriptor not in found, descriptor
                    record = dict(descriptor=descriptor, dex=path.name, sha256=digest, flags=flags, code_offset=code)
                    found[descriptor] = record; declarations.append(record)
        classes.append(dict(owner=owner, superclass=types[u32(offset+8)], dex=path.name, sha256=digest,
                            methods=declarations, fields=declared_fields))
assert not expected - found.keys(), sorted(expected - found.keys())
assert not fields - found_fields.keys(), sorted(fields - found_fields.keys())
abstract_contract = 'Ltc2/h5;->H(J)Ltc2/m3;'
assert found[abstract_contract]['flags'] == 1025 and found[abstract_contract]['code_offset'] == 0
assert all(record['code_offset'] and record['flags'] & 1 for key, record in found.items() if key != abstract_contract)
assert all(found[value]['flags'] & 8 for value in static_calls)
assert all(not found[value]['flags'] & 8 for value in hooks | instance_calls)
assert all(record['flags'] & 1 for record in found_fields.values())
assert next(c for c in classes if c['owner'] == 'Ltc2/m3;')['superclass'] == 'Lim/o3;'
result = dict(host='WeChat 8.0.78 / 3180', process='com.tencent.mm', loader='Application.classLoader',
              hook_count=len(hooks), method_count=len(found), field_count=len(found_fields), classes=classes,
              boundary='Read-only DEX declarations/flags; Android/ART/native sending/performance remain untested')
(output/'host-3180-contracts.json').write_text(json.dumps(result, ensure_ascii=False, indent=2)+'\n')
print('PASS favorite exact declarations', len(found), 'methods including',len(hooks),'hooks;',len(found_fields),'fields and m3 inheritance; no host execution')
