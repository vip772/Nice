"""Offline Android AAR requirement regressions; no downloads, Gradle or APK."""
from pathlib import Path
import tempfile
import unittest
import zipfile
from android_dependency_metadata import check


class AndroidRequirementsChecks(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory(prefix='nice-aar-requirements-')
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        (self.root / 'app/src/main').mkdir(parents=True)
        (self.root / 'app/build.gradle.kts').write_text('android { compileSdk = 37; defaultConfig { minSdk = 27 } }')
        (self.root / 'build.gradle.kts').write_text('id("com.android.application") version "9.1.1"')
        self.manifest = self.root / 'app/src/main/AndroidManifest.xml'
        self.manifest.write_text('<manifest/>')

    def aar(self, name='library', min_sdk=27, metadata=''):
        path = self.root / (name + '.aar')
        with zipfile.ZipFile(path, 'w') as archive:
            archive.writestr('AndroidManifest.xml',
                '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.' + name + '">'
                '<uses-sdk android:minSdkVersion="' + str(min_sdk) + '"/></manifest>')
            archive.writestr('META-INF/com/android/build/gradle/aar-metadata.properties', metadata)
        return path

    def test_sdk_boundary_and_explicit_single_library_override(self):
        glass = self.aar('glass', min_sdk=33)
        with self.assertRaisesRegex(ValueError, 'minSdk 33 exceeds app minSdk 27'):
            check(self.root, [glass])
        self.manifest.write_text('<manifest xmlns:tools="http://schemas.android.com/tools">'
                                 '<uses-sdk tools:overrideLibrary="test.glass"/></manifest>')
        self.assertEqual(check(self.root, [glass])['min_sdk'], 27)
        unrelated = self.aar('unrelated', min_sdk=28)
        with self.assertRaisesRegex(ValueError, 'unrelated.aar: minSdk 28'):
            check(self.root, [glass, unrelated])

    def test_compile_sdk_and_agp_requirements_are_independent_of_min_sdk_override(self):
        self.manifest.write_text('<manifest xmlns:tools="http://schemas.android.com/tools">'
                                 '<uses-sdk tools:overrideLibrary="test.glass"/></manifest>')
        glass = self.aar('glass', min_sdk=33,
            metadata='minCompileSdk=38\nminAndroidGradlePluginVersion=9.2.0\n')
        with self.assertRaises(ValueError) as failure:
            check(self.root, [glass])
        self.assertIn('minCompileSdk 38 exceeds 37', str(failure.exception))
        self.assertIn('minimum AGP 9.2.0 exceeds 9.1.1', str(failure.exception))

    def test_exact_compile_requirements_pass_and_undeclared_extensions_fail(self):
        library = self.aar(metadata='minCompileSdk=37\nminAndroidGradlePluginVersion=9.1.1\n')
        self.assertEqual(check(self.root, [library])['aar_count'], 1)
        for field in ('minCompileSdkMinor', 'minCompileSdkExtension'):
            with self.subTest(field=field):
                library = self.aar(metadata=field + '=1\n')
                with self.assertRaisesRegex(ValueError, 'requires explicit DSL review'):
                    check(self.root, [library])


if __name__ == '__main__':
    unittest.main(verbosity=2)
