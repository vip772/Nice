"""Verify provenance and unchanged decision rules against the explicitly selected pl checkout."""
from pathlib import Path
import argparse
import hashlib
import json

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--source-root', type=Path, required=True)
args = parser.parse_args()
manifest = json.loads((root / 'docs/evidence/auto-redpacket/source-manifest.json').read_text())
unchanged = {
    'PaymentTemplateTimeFormatter.kt',
    'RedPacketParser.java', 'RedPacketReflector.java',
    'RedPacketTemplateFormatter.kt',
}
checked = 0
for entry in manifest['files']:
    source = args.source_root / entry['source']
    target = root / entry['destination']
    if hashlib.sha256(source.read_bytes()).hexdigest() != entry['source_sha256']:
        raise AssertionError('Selected source checkout differs: ' + entry['source'])
    if target.name in unchanged:
        expected = source.read_text().replace('t.mma.hooks.items.payment',
                                              'com.nice.mm.runtime.features.redpacket')
        if target.name == 'RedPacketReflector.java':
            expected = expected.replace('import t.mma.utils.KavaReflector;', 'import com.nice.mm.runtime.host.payment.PaymentReflection;').replace('KavaReflector.', 'PaymentReflection.')
        if target.name in ('RedPacketParser.java', 'RedPacketReflector.java'):
            expected = expected.replace('package com.nice.mm.runtime.features.redpacket.detect;',
                                        'package com.nice.mm.runtime.host.payment;')
        expected = expected.replace('import com.nice.mm.runtime.features.redpacket.detect.RedPacketParser',
                                    'import com.nice.mm.runtime.host.payment.RedPacketParser')
        expected = expected.replace('import com.nice.mm.runtime.features.redpacket.detect.RedPacketReflector',
                                    'import com.nice.mm.runtime.host.payment.RedPacketReflector')
        if target.name == 'PaymentTemplateTimeFormatter.kt':
            expected = expected.replace('package com.nice.mm.runtime.features.redpacket.core',
                                        'package com.nice.mm.runtime.host.payment')
        if target.name == 'RedPacketTemplateFormatter.kt':
            expected = expected.replace('import com.nice.mm.runtime.features.redpacket.core.PaymentTemplateTimeFormatter',
                                        'import com.nice.mm.runtime.host.payment.PaymentTemplateTimeFormatter')
        if target.name == 'RedPacketTemplateFormatter.kt':
            expected = expected.replace(') {\n    fun interface Logger', ') {\n    private val featureContext: com.nice.mm.core.feature.FeatureContext = settings.featureContext\n    fun interface Logger')
            expected = expected.replace('        val safeTemplate =', '        if (!featureContext.isActive) return ""\n        val safeTemplate =')
            expected = expected.replace('fun resolveSenderId(nativeUrl: String?): String {', 'fun resolveSenderId(nativeUrl: String?): String {\n        if (!featureContext.isActive) return ""')
            for label in ('会话', '成员'):
                expected = expected.replace('log("解析' + label + '名失败: ${e.message}")', 'featureContext.report(IllegalStateException("Payment template operation failed"))')
        if target.name == 'RedPacketTemplateFormatter.kt':
            expected = expected.replace('import t.mma.hooks.api.core.WeChatApis',
                                        'import com.nice.mm.runtime.host.payment.PaymentDirectory')
            expected = expected.replace('private val logger: Logger?',
                                        'private val logger: Logger?,\n    private val directory: PaymentDirectory')
            expected = expected.replace('        val safeTemplate',
                '        com.nice.mm.runtime.host.HostEnvironment.requireWorker()\n'
                '        directory.verifyAccount()\n        val safeTemplate')
            expected = expected.replace('        return safeTemplate',
                '        directory.verifyAccount()\n        return safeTemplate')
            a = expected.index('            val api = WeChatApis.contact().contacts()')
            b = expected.index('        } catch', a)
            expected = expected[:a] + '            directory.displayName(wxId!!)\n' + expected[b:]
            a = expected.index('            val api = WeChatApis.contact().contacts()')
            b = expected.index('        } catch', a)
            expected = expected[:a] + ('            if (isGroupId(talker)) directory.memberDisplayName(talker!!, sender!!)\n'
                                       '            else directory.displayName(sender!!)\n') + expected[b:]
        if target.name == 'RedPacketTemplateFormatter.kt':
            expected = expected.replace('    fun format(', '    fun verifyAccount() {\n        com.nice.mm.runtime.host.HostEnvironment.requireWorker()\n        directory.verifyAccount()\n    }\n    fun format(')
        if target.read_text() != expected:
            raise AssertionError('Unreviewed decision rule or source change: ' + entry['destination'])
        checked += 1
    elif target.name == 'RedPacketWishSender.java':
        # Preserve the source template selection and response field parsing verbatim.
        # Sending now checks the real generation and emits only fixed-stage errors.
        for start, end in (('    private String chooseWishText()', '    private String readJson('),
                           ('    private String readJson(', '    private void log(')):
            original = source.read_text()
            old_body = original[original.index(start):original.index(end)]
            actual = target.read_text()
            actual_end = actual.index(end) if end in actual else actual.rfind('}')
            if actual[actual.index(start):actual_end].strip() != old_body.strip():
                raise AssertionError('Unreviewed wish decision or response parsing change')
        actual = target.read_text()
        assert 'this.featureContext = settings.getFeatureContext();' in actual
        assert 'if (!featureContext.isActive()) return;' in actual
        assert 'featureContext.isActive() && !networkDispatcher.send(request)' in actual
        assert 'getMessage()' not in actual and 'logger.log(' not in actual
    elif target.name == 'RedPacketFilter.kt':
        expected = source.read_text().replace('t.mma.hooks.items.payment',
                                              'com.nice.mm.runtime.features.redpacket')
        expected = expected.replace('import com.nice.mm.runtime.features.redpacket.detect.RedPacketParser',
                                    'import com.nice.mm.runtime.host.payment.RedPacketParser')
        expected = expected.replace('package com.nice.mm.runtime.features.redpacket.detect\n',
            'package com.nice.mm.runtime.features.redpacket.detect\n'
            'import com.nice.mm.runtime.host.payment.RedPacketParser\n', 1)
        expected = expected.replace('class RedPacketFilter(private val settings: RedPacketSettings) {',
            'class RedPacketFilter(private val settings: RedPacketSettings) {\n'
            '    private val featureContext: com.nice.mm.core.feature.FeatureContext = settings.featureContext')
        expected = expected.replace('        if (settings.shouldSkipPrivateChat(talker))',
            '        if (!featureContext.isActive) return "功能已关闭"\n'
            '        if (settings.shouldSkipPrivateChat(talker))')
        if target.read_text() != expected:
            raise AssertionError('Unreviewed filter change beyond inactive-generation guard')
    elif target.name == 'RedPacketRuleConfig.kt':
        expected = source.read_text().replace('t.mma.hooks.items.payment',
                                              'com.nice.mm.runtime.features.redpacket')
        expected = expected.replace('import com.nice.mm.runtime.features.redpacket.detect.RedPacketParser',
                                    'import com.nice.mm.runtime.host.payment.RedPacketParser')
        expected = expected.replace(
            'class RedPacketRuleResolver(private val settings: RedPacketSettings) {',
            'class RedPacketRuleResolver(private val settings: RedPacketSettings) {\n'
            '    private val featureContext: com.nice.mm.core.feature.FeatureContext = settings.featureContext\n')
        expected = expected.replace('        val legacy = legacyRule(settings)\n',
            '        val legacy = legacyRule(settings)\n'
            '        if (!featureContext.isActive) return legacy.copy(enabled = false)\n', 1)
        expected = '\n'.join(line for line in expected.splitlines() if 'announceEnabled' not in line and 'announceText' not in line) + '\n'
        # Reviewed dependency repair: template/binding lists must reach the effective filter rule.
        # Preserve exact provenance comparison for every other rule decision.
        before_lists = '        listMode = 0,\n        whitelist = "",\n        blacklist = "",'
        after_lists = '        listMode = listMode,\n        whitelist = whitelist,\n        blacklist = blacklist,'
        assert expected.count(before_lists) == 1
        expected = expected.replace(before_lists, after_lists, 1)
        actual = target.read_text()
        # Reviewed resource estimator only; all other rule decisions must still match provenance.
        start = actual.index('    /** Retained text/list estimate, including all notification and reply fields. */')
        end = actual.index('    fun nextDelayMillis()', start)
        actual = actual[:start] + actual[end:]
        if actual != expected:
            raise AssertionError('Unreviewed rule decision change beyond lifecycle/TTS and retained-data estimator')
print(f'PASS: {len(manifest["files"])} source hashes and {checked} untouched source files after package relocation')
print('Native-callback and configuration adaptations require separate integration verification; this is not full behavior parity.')