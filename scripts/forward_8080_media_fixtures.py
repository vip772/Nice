"""3220 voice and Moments doubles for the full forward suite, after the common ABI mapping."""
from sns_menu_fixtures import extend as sns_sources


def extend(files: dict[str, str]) -> dict[str, str]:
    # The menu-only suite uses a constant account and a getter with an empty body.
    # Keep the full suite's switchable account, wire bytes and record ID instead.
    values = sns_sources(files, True)
    values['w41/z1.java'] = files['w41/z1.java']
    values['lm/t6.java'] = files['lm/t6.java'].replace('long s0()', 'long x0()')
    for old in ('im/t6.java', 'jk4/p.java', 'pc5/lj6.java', 'fk4/u0.java'):
        values.pop(old)
    # 3220 resetWidget removes the old widget before reinitializing its media.
    # updateNavState refreshes enableOptionMenu. The send callback still owns field e.
    page = 'com/tencent/mm/plugin/sns/ui/SnsUploadUI.java'
    values[page] = values[page].replace('void F7(', 'void e8(').replace('void L7()', 'void k8()')
    callback = 'com/tencent/mm/plugin/sns/ui/SnsUploadUI$10.java'
    values[callback] = values[callback].replace('SnsUploadUI$10(SnsUploadUI page)',
                                              'SnsUploadUI$10(SnsUploadUI page,boolean[] flags)')
    editor = 'com/nice/mm/runtime/ForwardSnsEditorChecks.java'
    values[editor] = (values[editor].replace('3180', '3220').replace('jp4 g/i', 'bs4 g/i')
                      .replace('new SnsUploadUI$10(page)', 'new SnsUploadUI$10(page,new boolean[1])')
                      .replace('getMethod("L7")', 'getMethod("k8")').replace('page.L7()', 'page.k8()'))

    # Short type names (especially c1 and d1) also occur in other host packages.
    for old, new in (('v61/c1', 'q71/d1'), ('v61/d1', 'q71/e1'), ('v61/o', 'q71/o'),
                     ('qv/h1', 'vv/h1'), ('ou5/x', 'jv5/x'), ('pv/p0', 'uv/p0')):
        old_package, old_name = old.split('/')
        package, name = new.split('/')
        source = values.pop(old + '.java').replace('package ' + old_package + ';', 'package ' + package + ';')
        values[new + '.java'] = source.replace('class ' + old_name + ' ', 'class ' + name + ' ')
    values['q71/e1.java'] = values['q71/e1.java'].replace('c1 k(', 'd1 k(').replace('new c1()', 'new d1()')
    values['uv/p0.java'] = values['uv/p0.java'].replace('String ej(ou5.x ', 'String Hj(jv5.x ').replace(
        'v61.d1.order.add(', 'if(key!=jv5.x.j)throw new AssertionError("Wrong voice key");q71.e1.order.add(')
    values['mc0/b.java'] = values['mc0/b.java'].replace('String Dj(', 'String gk(')
    values['fi5/n0.java'] = values['fi5/n0.java'].replace('qv.h1.class', 'vv.h1.class').replace('new pv.p0()', 'new uv.p0()')
    for path, text in values.items():
        values[path] = text.replace('v61.d1.', 'q71.e1.').replace('v61.o', 'q71.o')
    return values
