#!/usr/bin/env python3
"""Read only APK resource-table/XML evidence. Standard Python, no APK/device build.

Writes only explicitly requested output metadata/XML below --output. Contains no
contact data or screenshots. Resolves resource ids in compiled XML from the same
resources.arsc, preserving config payloads instead of guessing runtime selection.
"""
import argparse
import hashlib
import json
from pathlib import Path
import struct
import zipfile


def u16(data, offset):
    return struct.unpack_from('<H', data, offset)[0]


def u32(data, offset):
    return struct.unpack_from('<I', data, offset)[0]


def chunks(data, start=0, end=None):
    end = len(data) if end is None else end
    while start < end:
        kind, header, size = struct.unpack_from('<HHI', data, start)
        if size < header or header < 8 or start + size > end:
            raise ValueError(('invalid chunk', hex(start), kind, header, size, end))
        yield start, kind, header, size
        start += size
    if start != end:
        raise ValueError('chunk boundary mismatch')


def string_pool(data, offset):
    count, _, flags, strings_start = struct.unpack_from('<IIII', data, offset + 8)
    utf8 = bool(flags & 0x100)
    offsets = offset + u16(data, offset + 2)
    def size8(pos):
        first = data[pos]
        return (((first & 0x7f) << 8) | data[pos + 1], pos + 2) if first & 0x80 else (first, pos + 1)
    def size16(pos):
        first = u16(data, pos)
        return (((first & 0x7fff) << 16) | u16(data, pos + 2), pos + 4) if first & 0x8000 else (first, pos + 2)
    result = []
    for index in range(count):
        pos = offset + strings_start + u32(data, offsets + 4 * index)
        if utf8:
            _, pos = size8(pos)
            length, pos = size8(pos)
            result.append(data[pos:pos + length].decode('utf-8'))
        else:
            length, pos = size16(pos)
            result.append(data[pos:pos + 2 * length].decode('utf-16le'))
    return result


class Resources:
    def __init__(self, data):
        self.records = {}
        self.strings = []
        top = next(chunks(data))
        if top[1] != 2:
            raise ValueError('not a resource table')
        for offset, kind, header, size in chunks(data, top[2], top[3]):
            if kind == 1:
                self.strings = string_pool(data, offset)
            elif kind == 0x200:
                self.package(data, offset, header, size)

    def package(self, data, base, header, total):
        package_id = u32(data, base + 8)
        package_name = data[base + 12:base + 268].decode('utf-16le').split('\0')[0]
        type_names = string_pool(data, base + u32(data, base + 268))
        keys = string_pool(data, base + u32(data, base + 276))
        type_id_offset = u32(data, base + 284) if header >= 288 else 0
        for offset, kind, chunk_header, size in chunks(data, base + header, base + total):
            if kind != 0x201:
                continue
            type_id, flags = data[offset + 8:offset + 10]
            count, start = struct.unpack_from('<II', data, offset + 12)
            config_size = u32(data, offset + 20)
            config = data[offset + 20:offset + 20 + config_size]
            ui_mode = config[29] if len(config) > 29 else 0
            config_label = 'night' if ui_mode & 0x30 == 0x20 else ('notnight' if ui_mode & 0x30 == 0x10 else 'unspecified')
            indices = []
            if flags & 1:
                for index in range(count):
                    entry_id, value = struct.unpack_from('<HH', data, offset + chunk_header + index * 4)
                    indices.append((entry_id, value * 4))
            elif flags & 2:
                indices = [(i, u16(data, offset + chunk_header + i * 2) * 4) for i in range(count)
                           if u16(data, offset + chunk_header + i * 2) != 0xffff]
            else:
                indices = [(i, u32(data, offset + chunk_header + i * 4)) for i in range(count)
                           if u32(data, offset + chunk_header + i * 4) != 0xffffffff]
            for entry_id, relative in indices:
                pos = offset + start + relative
                entry_size, entry_flags, key_index = struct.unpack_from('<HHI', data, pos)
                resource_id = (package_id << 24) | ((type_id + type_id_offset) << 16) | entry_id
                record = {'id': f'0x{resource_id:08x}', 'package': package_name, 'type': type_names[type_id - 1],
                          'name': keys[key_index], 'config': config_label, 'config_hex': config.hex()}
                if entry_flags & 1:
                    parent, length = struct.unpack_from('<II', data, pos + 8)
                    record['parent'] = f'0x{parent:08x}'
                    record['values'] = [{'name': f'0x{u32(data, pos + entry_size + i * 12):08x}',
                                         **self.value(data, pos + entry_size + i * 12 + 4)} for i in range(length)]
                else:
                    record.update(self.value(data, pos + entry_size))
                self.records.setdefault(resource_id, []).append(record)

    def value(self, data, pos):
        value_type, value_data = data[pos + 3], u32(data, pos + 4)
        result = {'value_type': f'0x{value_type:02x}', 'data': f'0x{value_data:08x}'}
        if value_type == 3:
            result['value'] = self.strings[value_data]
        return result

    def name(self, resource_id):
        found = self.records.get(resource_id)
        if found:
            return f"{found[0]['type']}/{found[0]['name']}({resource_id:#010x})"
        return f'{resource_id:#010x}'

    def xml(self, data):
        strings, names, output, depth = [], [], [], 0
        for offset, kind, header, size in chunks(data, 8):
            if kind == 1:
                strings = string_pool(data, offset)
            elif kind == 0x180:
                names = [u32(data, p) for p in range(offset + header, offset + size, 4)]
            elif kind == 0x102:
                name = strings[u32(data, offset + 20)]
                attr_start, attr_size, attr_count = struct.unpack_from('<HHH', data, offset + 24)
                attrs = []
                for index in range(attr_count):
                    p = offset + 16 + attr_start + index * attr_size
                    ns, key, raw = struct.unpack_from('<III', data, p)
                    value_type, value = data[p + 15], u32(data, p + 16)
                    key_name = strings[key]
                    key_id = names[key] if key < len(names) else None
                    if value_type == 3:
                        text = json.dumps(strings[value], ensure_ascii=False)
                    elif value_type == 1:
                        text = '@' + self.name(value)
                    elif value_type == 2:
                        text = '?' + self.name(value)
                    else:
                        text = f'0x{value:08x}[type=0x{value_type:02x}]'
                    attrs.append(f'{key_name}' + (f'({key_id:#010x})' if key_id else '') + '=' + text)
                output.append('  ' * depth + '<' + name + (' ' + ' '.join(attrs) if attrs else '') + '>')
                depth += 1
            elif kind == 0x103:
                depth -= 1
                output.append('  ' * depth + '</' + strings[u32(data, offset + 20)] + '>')
        return '\n'.join(output) + '\n'


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--apk', required=True)
    parser.add_argument('--output', required=True)
    parser.add_argument('--ids', nargs='*', default=[])
    parser.add_argument('--names', nargs='*', default=[])
    parser.add_argument('--xml', nargs='*', default=[])
    parser.add_argument('--style-attrs', nargs='*', default=[])
    parser.add_argument('--follow-references', action='store_true')
    args = parser.parse_args()
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.apk) as apk:
        arsc = apk.read('resources.arsc')
        resources = Resources(arsc)
        selected = {int(value, 0) for value in args.ids}
        selected.update(key for key, values in resources.records.items() if any(
            any(fragment.lower() in (v['type'] + '/' + v['name']).lower() for fragment in args.names) for v in values))
        attrs = {f'0x{int(value, 0):08x}' for value in args.style_attrs}
        styles = []
        for values in resources.records.values():
            for record in values:
                matches = [item for item in record.get('values', []) if item['name'] in attrs]
                if matches:
                    styles.append({key: value for key, value in record.items() if key != 'values'} | {'values': matches})
                    selected.update(int(item['data'], 0) for item in matches if item['value_type'] == '0x01')
        if args.follow_references:
            pending = list(selected)
            while pending:
                key = pending.pop()
                for record in resources.records.get(key, []):
                    if record.get('value_type') == '0x01':
                        target = int(record['data'], 0)
                        if target not in selected:
                            selected.add(target)
                            pending.append(target)
        records = [record for key in sorted(selected) for record in resources.records.get(key, [])]
        metadata = {'source': str(Path(args.apk).resolve()), 'resources_arsc_sha256': hashlib.sha256(arsc).hexdigest(),
                    'scope': 'Static APK resources, not live hierarchy or selected runtime configuration.',
                    'resources': records, 'style_attributes': styles}
        (output / 'resources.json').write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + '\n')
        for name in args.xml:
            data = apk.read(name)
            target = name.replace('/', '_') + '.txt'
            (output / target).write_text(resources.xml(data))
            print(json.dumps({'entry': name, 'sha256': hashlib.sha256(data).hexdigest(), 'output': target}))
        print(json.dumps({'resource_count': len(resources.records), 'selected_records': len(records), 'output': str(output)}))


if __name__ == '__main__':
    main()
