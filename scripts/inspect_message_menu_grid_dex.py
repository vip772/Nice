"""Read only the exact 3180 message-menu contracts from retained standard DEX files.

This is a narrow class-data / instruction decoder, not a decompiler or an ART test.
It does not import or run historical inspectors and never rewrites their evidence.
"""
from pathlib import Path
import argparse
import hashlib
import json
import struct


class Dex:
    def __init__(self, path):
        self.path = path
        self.data = path.read_bytes()
        if not self.data.startswith(b'dex\n') or self.data[7] != 0:
            raise ValueError('A standard DEX input is required: ' + str(path))
        self.strings, self.types, self.protos = {}, {}, {}

    def u16(self, offset):
        return struct.unpack_from('<H', self.data, offset)[0]

    def u32(self, offset):
        return struct.unpack_from('<I', self.data, offset)[0]

    def uleb(self, offset):
        value = shift = 0
        while True:
            byte = self.data[offset]
            offset += 1
            value |= (byte & 127) << shift
            if byte < 128:
                return value, offset
            shift += 7
            if shift > 28:
                raise ValueError('Invalid ULEB128')

    def string(self, index):
        if index not in self.strings:
            offset = self.u32(self.u32(60) + 4 * index)
            _, offset = self.uleb(offset)
            end = self.data.index(0, offset)
            self.strings[index] = self.data[offset:end].decode('utf-8', 'replace')
        return self.strings[index]

    def type(self, index):
        if index not in self.types:
            self.types[index] = self.string(self.u32(self.u32(68) + 4 * index))
        return self.types[index]

    def type_list(self, offset):
        return [] if not offset else [self.type(self.u16(offset + 4 + 2 * index))
                                     for index in range(self.u32(offset))]

    def proto(self, index):
        if index not in self.protos:
            offset = self.u32(76) + 12 * index
            self.protos[index] = ('(' + ''.join(self.type_list(self.u32(offset + 8)))
                                  + ')' + self.type(self.u32(offset + 4)))
        return self.protos[index]

    def method(self, index):
        owner, proto, name = struct.unpack_from('<HHI', self.data, self.u32(92) + 8 * index)
        return self.type(owner) + '->' + self.string(name) + self.proto(proto)

    def field(self, index):
        owner, kind, name = struct.unpack_from('<HHI', self.data, self.u32(84) + 8 * index)
        return {'owner': self.type(owner), 'name': self.string(name), 'type': self.type(kind)}

    def classes(self, wanted):
        found = {}
        for index in range(self.u32(96)):
            offset = self.u32(100) + 32 * index
            owner = self.type(self.u32(offset))
            if owner not in wanted:
                continue
            superclass = self.u32(offset + 8)
            item = {'class': owner, 'flags': self.u32(offset + 4),
                    'super': None if superclass == 0xffffffff else self.type(superclass),
                    'interfaces': self.type_list(self.u32(offset + 12)),
                    'fields': [], 'methods': []}
            base = self.u32(offset + 24)
            if base:
                counts = []
                for _ in range(4):
                    count, base = self.uleb(base)
                    counts.append(count)
                for count in counts[:2]:
                    field_index = 0
                    for _ in range(count):
                        delta, base = self.uleb(base)
                        field_index += delta
                        flags, base = self.uleb(base)
                        item['fields'].append({**self.field(field_index), 'flags': flags})
                for count in counts[2:]:
                    method_index = 0
                    for _ in range(count):
                        delta, base = self.uleb(base)
                        method_index += delta
                        flags, base = self.uleb(base)
                        code, base = self.uleb(base)
                        item['methods'].append({'descriptor': self.method(method_index),
                                                'flags': flags, 'code_offset': code})
            found[owner] = item
        return found

    def body(self, method):
        code = method['code_offset']
        if not code:
            return {'code_units': 0, 'events': []}
        size = self.u32(code + 12)
        units = struct.unpack_from('<' + 'H' * size, self.data, code + 16)
        events = []
        offset = 0
        while offset < size:
            word = units[offset]
            opcode = word & 255
            width = instruction_width(units, offset)
            raw = units[offset:offset + width]
            if len(raw) != width:
                raise ValueError('Truncated instruction in ' + method['descriptor'])
            event = {'code_unit_offset': offset, 'opcode': hex(opcode),
                     'raw_code_units': [f'{value:04x}' for value in raw]}
            if opcode in INVOKES:
                if opcode in (0x74, 0x75, 0x76, 0x77, 0x78, 0xfb):
                    registers = list(range(units[offset + 2], units[offset + 2] + (word >> 8)))
                else:
                    packed = units[offset + 2]
                    registers = [(packed >> shift) & 15 for shift in (0, 4, 8, 12)] + [(word >> 8) & 15]
                    registers = registers[:word >> 12]
                event.update(kind='invoke', instruction=INVOKES[opcode],
                             target=self.method(units[offset + 1]), registers=registers)
            elif 0x52 <= opcode <= 0x6d:
                event.update(kind='field', target=self.field(units[offset + 1]),
                             register=(word >> 8) & (255 if opcode >= 0x60 else 15))
                if opcode < 0x60:
                    event['instance_register'] = word >> 12
            elif opcode in (0x1c, 0x1f, 0x20, 0x22, 0x23):
                event.update(kind='type', target=self.type(units[offset + 1]),
                             register=(word >> 8) & (15 if opcode in (0x20, 0x23) else 255))
            elif 0x01 <= opcode <= 0x0c:
                if opcode in (0x01, 0x04, 0x07):
                    event.update(kind='move', register=(word >> 8) & 15, source_register=word >> 12)
                elif opcode in (0x02, 0x05, 0x08):
                    event.update(kind='move', register=word >> 8, source_register=units[offset + 1])
                elif opcode in (0x03, 0x06, 0x09):
                    event.update(kind='move', register=units[offset + 1], source_register=units[offset + 2])
                else:
                    event.update(kind='move_result', register=word >> 8)
            elif 0x0e <= opcode <= 0x11:
                event.update(kind='return')
                if opcode != 0x0e:
                    event['register'] = word >> 8
            elif opcode in (0x1a, 0x1b):
                string_index = units[offset + 1] if opcode == 0x1a else units[offset + 1] | units[offset + 2] << 16
                event.update(kind='string', value=self.string(string_index), register=word >> 8)
            elif opcode in (0x12, 0x13, 0x14, 0x15):
                if opcode == 0x12:
                    value = signed(word >> 12, 4)
                    register = (word >> 8) & 15
                elif opcode == 0x13:
                    value, register = signed(units[offset + 1], 16), word >> 8
                elif opcode == 0x14:
                    value = signed(units[offset + 1] | units[offset + 2] << 16, 32)
                    register = word >> 8
                else:
                    value, register = signed(units[offset + 1] << 16, 32), word >> 8
                event.update(kind='constant', value=value, hex_value=hex(value & 0xffffffff), register=register)
            elif opcode in (0x28, 0x29, 0x2a, 0x2b, 0x2c) or 0x32 <= opcode <= 0x3d:
                event.update(kind='control_flow')
                if opcode == 0x28:
                    delta = signed(word >> 8, 8)
                elif opcode in (0x2a, 0x2b, 0x2c):
                    delta = signed(units[offset + 1] | units[offset + 2] << 16, 32)
                else:
                    delta = signed(units[offset + 1], 16)
                event['payload_offset' if opcode in (0x2b, 0x2c) else 'branch_target'] = offset + delta
            if 'kind' in event:
                events.append(event)
            offset += width
        if offset != size:
            raise ValueError('Instruction boundary mismatch in ' + method['descriptor'])
        return {'registers': self.u16(code), 'incoming_words': self.u16(code + 2),
                'try_items': self.u16(code + 6), 'code_units': size,
                'complete_instruction_boundaries': True,
                'total_invokes': sum(event['kind'] == 'invoke' for event in events), 'events': events}


def signed(value, bits):
    return value - (1 << bits) if value & (1 << (bits - 1)) else value


def instruction_width(units, offset):
    word = units[offset]
    opcode = word & 255
    if opcode == 0:
        kind = word >> 8
        if kind == 0:
            return 1
        if kind == 1:
            return 4 + units[offset + 1] * 2
        if kind == 2:
            return 2 + units[offset + 1] * 4
        if kind == 3:
            count = units[offset + 2] | units[offset + 3] << 16
            return 4 + (units[offset + 1] * count + 1) // 2
        raise ValueError('Unknown DEX payload')
    if opcode in (0x03, 0x06, 0x09, 0x14, 0x17, 0x1b, 0x24, 0x25, 0x26, 0x2a, 0x2b, 0x2c, 0xfc, 0xfd) or 0x6e <= opcode <= 0x72 or 0x74 <= opcode <= 0x78:
        return 3
    if opcode == 0x18:
        return 5
    if opcode in (0xfa, 0xfb):
        return 4
    if opcode in (0x02, 0x05, 0x08, 0x13, 0x15, 0x16, 0x19, 0x1a, 0x1c, 0x1f, 0x20, 0x22, 0x23, 0x29, 0xfe, 0xff) or 0x2d <= opcode <= 0x3d or 0x44 <= opcode <= 0x6d or 0x90 <= opcode <= 0xaf or 0xd0 <= opcode <= 0xe2:
        return 2
    if 0x01 <= opcode <= 0x12 or opcode in (0x1d, 0x1e, 0x21, 0x27, 0x28) or 0x7b <= opcode <= 0x8f or 0xb0 <= opcode <= 0xcf:
        return 1
    raise ValueError('Unsupported standard DEX opcode ' + hex(opcode))


INVOKES = {0x6e: 'invoke-virtual', 0x6f: 'invoke-super', 0x70: 'invoke-direct',
           0x71: 'invoke-static', 0x72: 'invoke-interface',
           0x74: 'invoke-virtual/range', 0x75: 'invoke-super/range',
           0x76: 'invoke-direct/range', 0x77: 'invoke-static/range',
           0x78: 'invoke-interface/range', 0xfa: 'invoke-polymorphic', 0xfb: 'invoke-polymorphic/range'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dex-dir', type=Path, default=Path('/tmp/wechat8078_dex'))
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    paths = sorted(args.dex_dir.glob('*.dex'))
    if not paths:
        raise FileNotFoundError('No retained DEX inputs')
    retained = {}

    def locate(owner):
        for dex in retained.values():
            found = dex.classes({owner})
            if owner in found:
                return dex, found[owner]
        for path in paths:
            if path in retained:
                continue
            dex = Dex(path)
            found = dex.classes({owner})
            if owner in found:
                retained[path] = dex
                return dex, found[owner]
        raise LookupError('Missing exact class: ' + owner)

    selected = []
    for owner, signatures in (
        ('Leu5/s0;', {'p(II)Z'}),
        ('Lkj5/f5;', {'<init>(Landroid/content/Context;)V', 'setContentView(Landroid/view/View;)V'}),
        ('Lcom/tencent/mm/ui/chatting/viewitems/o0;', {'a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V'}),
    ):
        dex, item = locate(owner)
        if owner == 'Leu5/s0;':
            binding_type = next(field['type'] for field in item['fields'] if field['name'] == 't')
            item['fields'] = [field for field in item['fields'] if field['name'] in ('t', 'x', 'm', 'f', 'F', 'w')]
        else:
            item.pop('fields')
        requested = {owner + '->' + signature for signature in signatures}
        actual = {method['descriptor'] for method in item['methods']}
        if not requested <= actual:
            raise LookupError('Missing exact method(s): ' + repr(requested - actual))
        item['methods'] = [method for method in item['methods'] if method['descriptor'] in requested]
        for method in item['methods']:
            method['body'] = dex.body(method)
        selected.append((dex, item))
    dex, binding = locate(binding_type)
    binding_methods = [method for method in binding['methods']
                       if method['descriptor'].endswith('(Landroid/view/View;ILandroid/view/MenuItem;)V')]
    if len(binding_methods) != 1 or binding['flags'] & 0x200 == 0:
        raise ValueError('Binding interface contract mismatch')
    selected.append((dex, binding))
    limits = [
        'Instruction offsets describe bytecode order, not an executed branch trace.',
        'No APK manifest/version certificate/full fingerprint revalidation was performed.',
        'Resource IDs, casts and lookup calls do not prove XML parent/child hierarchy or orientation.',
        'No ART/API102 install, real window layout, click or long-term performance acceptance.',
    ]
    try:
        dex, wrapper = locate('Lkj5/e5;')
        wrapper.pop('fields')
        wrapper['methods'] = [method for method in wrapper['methods']
                              if '-><init>(' in method['descriptor']]
        for method in wrapper['methods']:
            method['body'] = dex.body(method)
        selected.append((dex, wrapper))
    except LookupError:
        limits.append('The retained DEX subset lacks the declaring definition of kj5.e5; its constructor call and instanceof use are verified in f5, but its superclass is not independently re-read.')
    show = selected[0][1]['methods'][0]['body']
    events = show['events']
    offsets = {event['code_unit_offset']: event for event in events}
    rows = []
    for resource_id in (0x7f0a48cf, 0x7f0a48d2, 0x7f0a48d1):
        constant = next(event for event in events
                        if event['kind'] == 'constant' and event['value'] == resource_id)
        index = constant['code_unit_offset']
        lookup, result, cast = offsets[index + 3], offsets[index + 6], offsets[index + 7]
        if (lookup.get('target') != 'Landroid/view/View;->findViewById(I)Landroid/view/View;'
                or cast.get('target') != 'Landroid/widget/LinearLayout;'
                or result['register'] != cast['register']):
            raise ValueError('Native row lookup evidence mismatch')
        rows.append({'id': hex(resource_id), 'constant_offset': index,
                     'lookup_offset': index + 3, 'cast_offset': index + 7,
                     'lookup_root_register': lookup['registers'][0],
                     'row_register': result['register'], 'cast_type': cast['target']})
    steps = []
    for label, offset, target in (
        ('native menu-create interface call', 126, 'Lkj5/p4;->a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V'),
        ('native menu root inflation', 619, 'Landroid/view/View;->inflate(Landroid/content/Context;ILandroid/view/ViewGroup;)Landroid/view/View;'),
        ('native indexed click listener construction', 1282, 'Leu5/l0;-><init>(Leu5/s0;I)V'),
        ('native item binding callback inside loop', 1304, 'Lkj5/t4;->a(Landroid/view/View;ILandroid/view/MenuItem;)V'),
        ('m popup content assignment after loop', 1372, 'Lkj5/f5;->setContentView(Landroid/view/View;)V'),
        ('native measurement inside F branch', 1394, 'Landroid/view/View;->measure(II)V'),
        ('native measurement after F branch', 1533, 'Landroid/view/View;->measure(II)V'),
        ('m popup absolute position show', 1700, 'Landroid/widget/PopupWindow;->showAtLocation(Landroid/view/View;III)V'),
    ):
        event = offsets[offset]
        if event.get('target') != target:
            raise ValueError('Exact retained method ordering changed at ' + str(offset))
        steps.append({'step': label, 'code_unit_offset': offset, 'target': target})
    flag_read, flag_branch = offsets[1375], offsets[1377]
    if flag_read.get('target', {}).get('name') != 'F' or flag_branch.get('branch_target') != 1524:
        raise ValueError('Native F branch changed')
    # Keep the supporting windows and the exact callback / popup call sites only.
    # Decode complete methods first, so retained operands can never masquerade as opcodes.
    windows = ((0, 20), (118, 141), (615, 658), (1076, 1117), (1278, 1540), (1688, 1704))
    interesting_calls = ('Lkj5/p4;->a(', 'Lkj5/t4;->a(', '->setContentView(', '->showAtLocation(')
    show['events'] = [event for event in events
                      if any(start <= event['code_unit_offset'] < end for start, end in windows)
                      or event['kind'] == 'invoke' and any(token in event['target'] for token in interesting_calls)]
    show['retained_event_policy'] = 'Exact grid-flow windows plus native create/bind/content/show calls; unrelated operations omitted.'
    menu_create = selected[2][1]['methods'][0]['body']
    menu_create['events'] = [event for event in menu_create['events']
                             if event['kind'] == 'string' and event['value'] in ('MicroMsg.ChattingItem', 'msg is null!')]
    if {event['value'] for event in menu_create['events']} != {'MicroMsg.ChattingItem', 'msg is null!'}:
        raise ValueError('Menu-create string anchors are missing')
    menu_create['retained_event_policy'] = 'Only both pre-existing menu-create literal anchors; unrelated creation operations omitted.'
    classes, inputs = [], {}
    for dex, item in selected:
        if str(dex.path) not in inputs:
            inputs[str(dex.path)] = {'path': str(dex.path), 'bytes': len(dex.data),
                                      'sha256': hashlib.sha256(dex.data).hexdigest()}
        item['dex'] = str(dex.path)
        classes.append(item)
    report = {
        'scope': 'Exact retained WeChat 3180 declarations and instruction events; no host execution',
        'source_reference': 'pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc message-menu extension; source repository is read-only',
        'decoder': 'Instruction-boundary-aware standard DEX decoder; not JADX or Smali output',
        'inputs': list(inputs.values()),
        'contracts': {'native_rows': rows, 'grid_bytecode_order': steps,
                      'F_branch': {'field_read_offset': 1375, 'if_eqz_offset': 1377,
                                   'zero_target': 1524, 'note': 'F=false skips offsets 1379..1523; measurement at 1533 remains after the branch.'},
                      'xml_hierarchy_reverified': False,
                      'xml_boundary': 'Same parent, parent orientation and child order remain source/runtime checks; XML files are not present in the read-only source checkout.'},
        'limits': limits,
        'classes': classes,
    }
    output = root / 'docs/evidence/message-menu-grid/host-3180-contracts.json'
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    for item in classes:
        print(item['class'], 'flags=' + hex(item['flags']), item['dex'])
        for method in item['methods']:
            if 'body' in method:
                print(' ', method['descriptor'], 'flags=' + hex(method['flags']),
                      'code_units=' + str(method['body']['code_units']),
                      'total_invokes=' + str(method['body']['total_invokes']),
                      'retained_events=' + str(len(method['body']['events'])))
    print('Wrote', str(output))


if __name__ == '__main__':
    main()
