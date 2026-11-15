"""Read retained 3180 declarations used by the side screen and source immersive renderer."""
from pathlib import Path
import hashlib
import json
import struct
import sys

wanted = {"Lcom/tencent/mm/ui/LauncherUI;", "Lcom/tencent/mm/ui/HomeUI;", "Lcom/tencent/mm/ui/MainTabUI;", "Lcom/tencent/mm/ui/MainTabUI$TabsAdapter;", "Lcom/tencent/mm/ui/LauncherUIBottomTabView;", "Lcom/tencent/mm/ui/conversation/ConversationListView;", "Ljo5/y0;", "Lcom/tencent/mm/ui/contact/address/MvvmAddressUIFragment;", "Lcom/tencent/mm/ui/FindMoreFriendsUI;", "Lcom/tencent/mm/ui/MoreTabUI;", "Lcom/tencent/mm/ui/chatting/ChattingUI;", "Lcom/tencent/mm/storage/f9;", "Lcom/tencent/mm/ui/v5;", "Lcom/tencent/mm/sdk/platformtools/x3;", "Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;", "Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;", "Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;", "Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;"}
result = []
for path in sorted(Path('/tmp/wechat8078_dex').glob('*.dex')):
    data = path.read_bytes()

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
        offset = u32(u32(60) + 4 * index)
        _, offset = uleb(offset)
        strings.append(data[offset:data.index(0, offset)].decode('utf-8', 'replace'))
    types = [strings[u32(u32(68) + 4 * index)] for index in range(u32(64))]
    protos = []
    for index in range(u32(72)):
        offset = u32(76) + 12 * index
        parameters = u32(offset + 8)
        args = [] if not parameters else [types[struct.unpack_from('<H', data, parameters + 4 + 2 * j)[0]]
                                         for j in range(u32(parameters))]
        protos.append('(' + ''.join(args) + ')' + types[u32(offset + 4)])
    fields, methods = [], []
    for index in range(u32(80)):
        owner, kind, name = struct.unpack_from('<HHI', data, u32(84) + 8 * index)
        fields.append((types[owner], strings[name], types[kind]))
    for index in range(u32(88)):
        owner, proto, name = struct.unpack_from('<HHI', data, u32(92) + 8 * index)
        methods.append((types[owner], strings[name], protos[proto]))
    for index in range(u32(96)):
        offset = u32(100) + 32 * index
        owner, flags, parent = u32(offset), u32(offset + 4), u32(offset + 8)
        if types[owner] not in wanted and not types[owner].startswith("Lcom/tencent/mm/ui/conversation/"):
            continue
        base = u32(offset + 24)
        if not base:
            continue
        counts = []
        for _ in range(4):
            count, base = uleb(base)
            counts.append(count)
        declared_fields, declared_methods = [], []
        for count in counts[:2]:
            member = 0
            for _ in range(count):
                delta, base = uleb(base)
                member += delta
                access, base = uleb(base)
                declared_fields.append({'name': fields[member][1], 'type': fields[member][2], 'flags': access})
        for count in counts[2:]:
            member = 0
            for _ in range(count):
                delta, base = uleb(base)
                member += delta
                access, base = uleb(base)
                _, base = uleb(base)
                declared_methods.append({'name': methods[member][1], 'signature': methods[member][2], 'flags': access})
        result.append({'class': types[owner], 'super': None if parent == 0xffffffff else types[parent],
                       'flags': flags, 'dex': str(path), 'sha256': hashlib.sha256(data).hexdigest(),
                       'fields': declared_fields, 'methods': declared_methods})
assert {"Lcom/tencent/mm/ui/conversation/ConversationListView;", "Lcom/tencent/mm/ui/LauncherUI;", "Lcom/tencent/mm/ui/conversation/MainUI;", "Ljo5/y0;"}.issubset({e["class"] for e in result})
result = [entry for entry in result if entry['class'] in wanted or any(m['name'] == 'getView' and m['signature'] == '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;' for m in entry['methods'])]
output = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[1] / 'docs/evidence/home-side/host-3180-inventory.json'
output.parent.mkdir(parents=True, exist_ok=True)
output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print('PASS extracted exact homepage declarations from retained DEX:', output)
