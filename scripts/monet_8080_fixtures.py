"""Render the existing Monet JVM cases with only the 8080 host declarations and resource table."""
import re

# Independent fixture data from the two compiled resource tables. For renamed selectors,
# compare resolved day/night leaves (e.g. 8078 czk -> 8080 czv), not just the same name.
ROLES = {
    0x7f080460: 0x7f080465, 0x7f080461: 0x7f080466, 0x7f080495: 0x7f08049a,
    0x7f080497: 0x7f08049c, 0x7f0804b5: 0x7f0804ba, 0x7f08053c: 0x7f080542,
    0x7f080f80: 0x7f080f20, 0x7f080f81: 0x7f080f21, 0x7f08118a: 0x7f08112a,
    0x7f08118b: 0x7f08112b, 0x7f08118c: 0x7f08112c, 0x7f08118d: 0x7f08112d,
    0x7f0816c5: 0x7f081618, 0x7f0a05be: 0x7f0a05b4, 0x7f0a05cb: 0x7f0a05c1,
    0x7f0a05e0: 0x7f0a05d6, 0x7f0a05e3: 0x7f0a05d9, 0x7f0a0867: 0x7f0a0856,
    0x7f0a0b2b: 0x7f0a0b13, 0x7f0a0b2c: 0x7f0a0b14, 0x7f0a0ef2: 0x7f0a0ef9,
    0x7f0a0f66: 0x7f0a0f6d, 0x7f0a0f67: 0x7f0a0f6e, 0x7f0a0f73: 0x7f0a0f7a,
    0x7f0a0f77: 0x7f0a0f7e, 0x7f0a15fa: 0x7f0a160a, 0x7f0a17af: 0x7f0a17c0,
    0x7f0a1c39: 0x7f0a1c3e, 0x7f0a37a8: 0x7f0a37c7, 0x7f0a38f8: 0x7f0a3896,
    0x7f0a48cc: 0x7f0a480e, 0x7f0a49b3: 0x7f0a48fc, 0x7f0a49b4: 0x7f0a48fd,
    0x7f0a49c5: 0x7f0a490e, 0x7f0a4dd3: 0x7f0a4cd1, 0x7f0a4dd7: 0x7f0a4cd5,
    0x7f0a4ddb: 0x7f0a4cd9, 0x7f0a4de1: 0x7f0a4cdf, 0x7f0a4df2: 0x7f0a4cf0,
    0x7f0a5403: 0x7f0a52fa, 0x7f0a55b9: 0x7f0a5497, 0x7f0a5ba2: 0x7f0a5a77,
    0x7f0a5bec: 0x7f0a5ac1, 0x7f0a6943: 0x7f0a67f7, 0x7f0a6c40: 0x7f0a6af4,
    0x7f0a7199: 0x7f0a7053, 0x7f080011: 0x7f080015, 0x7f080018: 0x7f08001c,
    0x7f080019: 0x7f08001d, 0x7f08001a: 0x7f08001e, 0x7f080021: 0x7f080025,
    0x7f080022: 0x7f080026, 0x7f0803c4: 0x7f0803c9, 0x7f0803c9: 0x7f0803ce,
    0x7f0803cf: 0x7f0803d4, 0x7f0803d1: 0x7f0803d6, 0x7f0803d6: 0x7f0803db,
    0x7f0803dc: 0x7f0803e1, 0x7f0803e1: 0x7f0803e6, 0x7f080463: 0x7f080468,
    0x7f080464: 0x7f080469, 0x7f080474: 0x7f080479, 0x7f08049a: 0x7f08049f,
    0x7f0804b6: 0x7f0804bb, 0x7f0804c1: 0x7f0804c6, 0x7f0804c2: 0x7f0804c7,
    0x7f080510: 0x7f080515, 0x7f08053e: 0x7f080544, 0x7f080540: 0x7f080546,
    0x7f080541: 0x7f080547, 0x7f08056c: 0x7f080571, 0x7f080c3d: 0x7f080c0c,
    0x7f0810cd: 0x7f08106b, 0x7f0810ce: 0x7f08106c, 0x7f0810cf: 0x7f08106d,
    0x7f0810ea: 0x7f081088, 0x7f0810eb: 0x7f081089, 0x7f0810f5: 0x7f081093,
    0x7f0810f6: 0x7f081094, 0x7f0812a6: 0x7f08121e, 0x7f0812a7: 0x7f08121f,
    0x7f0812a8: 0x7f081220, 0x7f0812a9: 0x7f081221, 0x7f0812aa: 0x7f081222,
    0x7f0812ab: 0x7f081223, 0x7f081841: 0x7f08178f, 0x7f08198d: 0x7f0818de,
    0x7f0a05c0: 0x7f0a05b6, 0x7f0a05c2: 0x7f0a05b8, 0x7f0a05c5: 0x7f0a05bb,
    0x7f0a0f6d: 0x7f0a0f74,
}


def modern(fixtures, candidate):
    classes = {'nt5': 'iu5', 'p4': 'z4', 'e0': 'iu5', 'v1': 'x4', 'kw5': 'fx5', 'gy5': 'cz5',
               'th5': 'ji5', 'ha': 'la', 'p0': 'o0', 'v2': 'a3', 'A0': 'B0'}
    fields = dict(zip('defopqgh', 'ghijklno'))
    env = ('new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220, '
           'java.util.Set.of(com.nice.mm.core.host.HostCapability.MONET_COLORS))' if candidate else
           'com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)')
    result = {}
    for name, text in fixtures.items():
        if name == 'gy5/j.java':
            # t() writes visibility directly. The corresponding animation listener has no fields.
            name = 'cz5/d.java'
            text = ('package cz5; public final class d { public void onAnimationStart('
                    'android.view.animation.Animation animation) {} }')
        if name == 'nt5/p4.java':
            text = re.sub(r'\b[defopqgh]\b', lambda m: fields[m[0]], text)
        if name.endswith(('MonetRuntimeChecks.java', 'MonetFooterPaletteChecks.java')):
            text = re.sub(r'(\b(?:panel|voice|grayButton|wrongVoice)\.)([defopqgh])\b',
                          lambda m: m[1] + fields[m[2]], text)
            text = re.sub(r'(field\((?:panel|voice|grayButton),\s*"|p4\.class\.getDeclaredField\(")([defopqgh])"',
                          lambda m: m[1] + fields[m[2]] + '"', text)
            text = text.replace('MODIFY_TARGETS + 26;', 'MODIFY_TARGETS + 25;').replace('31 modifiers/26', '31 modifiers/25')
        if name.endswith('MonetNativeChecks.java'):
            # Retain the 8078 ceiling, but require the exact 8080 graph (cz5.d has no write).
            text = text.replace('c.resources.modifying.used() + c.resources.definition.budget().afterTargets()',
                                'c.resources.modifying.used() + 25 && c.resources.definition.budget().afterTargets() == 26')
        if name.endswith(('WcPayKeyboard.java', 'MonetSceneBoundaryChecks.java')):
            text = re.sub(r'\b([uv])(?=\(\)|")', lambda m: {'u': 's', 'v': 't'}[m[1]], text)
            text = text.replace('new gy5.j(keyboard).onAnimationStart(new android.view.animation.Animation());',
                                '''keyboard.t();
                    new cz5.d().onAnimationStart(new android.view.animation.Animation());
                    check(!fixture.Hooks.installed.containsKey(cz5.d.class.getDeclaredMethod("onAnimationStart",
                            android.view.animation.Animation.class)), "empty native callback is not a visibility writer");''')
            text = text.replace('legacy keyboard animation visibility boundary', 'native direct keyboard visibility')
        if name.startswith('checks/'):
            text = re.sub(r'(registry\.apply\((?:c\.)?configuration,\s*)3180\)', r'\1' + env + ')', text)
        # Apply the table in one pass, as some native ids in the two builds collide.
        text = re.sub(r'0x7f[0-9a-fA-F]{6}\b', lambda m: hex(ROLES.get(int(m[0], 16), int(m[0], 16))), text)
        for old, new in classes.items():
            name = re.sub(r'\b' + old + r'\b', new, name)
            text = re.sub(r'\b' + old + r'\b', new, text)
        if name in result:
            raise ValueError('Duplicate host fixture: ' + name)
        result[name] = text.replace('3180', '3220')
    return result
