"""Compare the compiled hot-update queries and cold index to two real APKs using DexSQL 0.1.1.

Run alongside check_cold_start_dex_index.py. No APK execution, device access or network.
"""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

from sdk_validation import load_sdk

# Read the actual anchor lists, not a fixture that answers by query ID.
DUMP = r'''
import com.nice.mm.runtime.host.hotupdate.DisableHotUpdateAdapter;
import java.util.*;
class Queries {
    public static void main(String[] args) throws Exception {
        Class<?> index = Class.forName("com.nice.mm.runtime.host.ColdStartDexIndex");
        for (String version : List.of("8078", "8080")) {
            var field = index.getDeclaredField("V" + version);
            field.setAccessible(true);
            Map<?, ?> cold = (Map<?, ?>) field.get(null);
            for (var query : List.of(DisableHotUpdateAdapter.AUTO_DOWNLOAD,
                    version.equals("8078") ? DisableHotUpdateAdapter.UPGRADE_8078 : DisableHotUpdateAdapter.UPGRADE_8080,
                    DisableHotUpdateAdapter.MANUAL_DOWNLOAD, DisableHotUpdateAdapter.MANUAL)) {
                if (!(cold.get(query) instanceof List<?> methods) || methods.size() != 1)
                    throw new AssertionError("Missing or ambiguous cold entry: " + query.id());
                System.out.println(version + "|" + methods.get(0) + "|" + query.exactAnchors() + "|"
                        + String.join("|", query.anchors()));
            }
        }
    }
}
'''


def query_sql(slot, exact, anchors):
    conditions = []
    for anchor in anchors:
        text = anchor.replace("'", "''")
        if not exact and ('%' in text or '_' in text):
            raise ValueError('LIKE metacharacters are not literal substring evidence')
        conditions.append(f"value = '{text}'" if exact else f"value LIKE '%{text}%'")
    intersection = ' AND '.join(f'SUM(CASE WHEN {c} THEN 1 ELSE 0 END) > 0' for c in conditions)
    return (f"SELECT method, {slot} AS slot FROM method_strings WHERE " + ' OR '.join(conditions)
            + ' GROUP BY method HAVING ' + intersection)


def verify(dexsql, apk, version, rows):
    queries, expected = [], []
    for family, method, exact, *anchors in rows:
        if version == family:
            queries.append(query_sql(len(queries), exact == 'true', anchors))
            expected.append(method)
    if len(expected) != 4 or len(set(expected)) != 4:
        raise AssertionError(f'{version}: four distinct targets required')
    owner = expected[0].split('->')[0]
    response = 'Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;'
    methods = ','.join(f"'{method}'" for method in expected)
    queries.append(f'SELECT method_descriptor, 4 AS slot FROM class_methods WHERE method_descriptor IN ({methods}) '
                   'AND access_flags = 17 ORDER BY method_descriptor')
    queries.append(f"SELECT field_descriptor, 5 AS slot FROM class_fields WHERE ((class_descriptor = '{owner}' "
                   f"AND field_name = 'd') OR (class_descriptor = '{response}' AND field_name = 'f')) "
                   'AND (access_flags & 8) = 0 ORDER BY field_descriptor')
    cmd = [dexsql, '-t', '2', 'query', '-i', apk]
    for sql in queries:
        cmd.extend(['-s', sql])
    result = subprocess.check_output(cmd, text=True, timeout=120)
    hits = [[] for _ in queries]
    for line in result.splitlines():
        if line.startswith('| L'):
            _, descriptor, slot, _ = line.split('|')
            hits[int(slot)].append(descriptor.strip())
    fields = sorted([f'{owner}->d:{response}', f'{response}->f:Ljava/lang/Integer;'])
    if hits != [[m] for m in expected] + [sorted(expected), fields]:
        raise AssertionError(f'{version} anchor/signature/field mismatch: {hits!r}')
    print(f'PASS {version}: four unique same-method intersections, modifiers and both instance fields; not ART')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dexsql', default='dexsql')
    parser.add_argument('--sdk', required=True, type=Path)
    parser.add_argument('--host-apk', required=True, type=Path)
    parser.add_argument('--host-8080-apk', required=True, type=Path)
    args = parser.parse_args()
    classes, deps = load_sdk(args.sdk)
    with tempfile.TemporaryDirectory(prefix='nice-hot-apk-') as temp:
        driver = Path(temp) / 'Queries.java'
        driver.write_text(DUMP)
        cp = os.pathsep.join(map(str, (classes, *deps)))
        result = subprocess.check_output(['java', '-cp', cp, driver], text=True, timeout=60)
    rows = [line.split('|') for line in result.splitlines()]
    verify(args.dexsql, args.host_apk, '8078', rows)
    verify(args.dexsql, args.host_8080_apk, '8080', rows)


if __name__ == '__main__':
    main()
