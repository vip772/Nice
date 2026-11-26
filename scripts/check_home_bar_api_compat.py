"""Check the compiled low-API entry with original dependency bytecode and denied shader classes.

Requires an isolated Java21 runtime because the unmodified blur AAR contains Java21 classes.
Android Build is a fixture; no ART, HWUI pixels or optimizer behavior is implied.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess

ROOT = Path(__file__).resolve().parents[1]
DRIVER = r'''
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
public final class HomeBarApiChecks {
    static final class Platform extends URLClassLoader {
        int forbidden;
        Platform(URL[] urls) { super(urls, ClassLoader.getPlatformClassLoader()); }
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals("android.graphics.RuntimeShader") || name.equals("android.graphics.RenderEffect")
                || name.equals("android.graphics.BlendMode")
                || name.equals("com.nice.mm.host.homebar.HomeBarBackdropApi33")
                || name.equals("top.yukonga.miuix.kmp.blur.DrawBackdropModifierKt")) {
                forbidden++;
                throw new ClassNotFoundException("Forbidden API33 entry: " + name);
            }
            return super.loadClass(name, resolve);
        }
    }
    public static void main(String[] args) throws Exception {
        int sdk = Integer.parseInt(args[0]);
        URL[] urls = new URL[args.length - 1];
        for (int i = 1; i < args.length; i++) urls[i - 1] = Path.of(args[i]).toUri().toURL();
        try (Platform loader = new Platform(urls)) {
            loader.loadClass("android.os.Build$VERSION").getField("SDK_INT").setInt(null, sdk);
            Class<?> modifier = loader.loadClass("androidx.compose.ui.Modifier");
            Object base = modifier.getField("Companion").get(null);
            Class<?> backdrop = loader.loadClass("top.yukonga.miuix.kmp.blur.Backdrop");
            Object source = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{backdrop},
                (proxy, method, values) -> { throw new AssertionError("Backdrop callback unexpectedly executed"); });
            Class<?> f0 = loader.loadClass("kotlin.jvm.functions.Function0");
            Class<?> f1 = loader.loadClass("kotlin.jvm.functions.Function1");
            Class<?> f2 = loader.loadClass("kotlin.jvm.functions.Function2");
            InvocationHandler reject = (proxy, method, values) -> {
                throw new AssertionError("Effect callback unexpectedly executed: " + method.getName());
            };
            Object shape = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{f0}, reject);
            Object effect = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{f1}, reject);
            Object draw = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{f2}, reject);
            Method entry = Arrays.stream(loader.loadClass("com.nice.mm.host.homebar.HomeBarBackdropKt").getMethods())
                .filter(method -> method.getName().startsWith("drawHomeBarBackdrop-")
                    && !method.getName().endsWith("$default")).findFirst().orElseThrow();
            Object[] values = {base, source, shape, effect, effect, null, effect, draw,
                effect, effect, 3, null, true};
            if (sdk < 33) {
                if (entry.invoke(null, values) != base) throw new AssertionError("Disabled entry changed base modifier");
                values[5] = effect; // Optional transform is retained without invoking it during construction.
                Object transformed = entry.invoke(null, values);
                if (transformed == base || !modifier.isInstance(transformed))
                    throw new AssertionError("Disabled entry lost the source's optional graphics layer");
                Class<?> contract = loader.loadClass("com.nice.mm.host.homebar.animation.InteractiveHighlight");
                contract.getDeclaredMethods();
                contract.getDeclaredFields();
                if (loader.forbidden != 0) throw new AssertionError("Low API tried loading shader entry");
                System.out.println("PASS API" + sdk + ": base/transform preserved, zero effects/native shader loads");
            } else {
                try { entry.invoke(null, values); throw new AssertionError("API33 never reached the native boundary"); }
                catch (InvocationTargetException expected) {
                    if (!(expected.getCause() instanceof NoClassDefFoundError) || loader.forbidden != 1)
                        throw expected;
                }
                System.out.println("PASS API33: enters the isolated production shader boundary");
            }
        }
    }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--jre', type=Path, required=True)
    parser.add_argument('--deps-lock', type=Path, required=True)
    parser.add_argument('--work', type=Path, required=True)
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=False)
    source = args.work / 'android/os/Build.java'
    source.parent.mkdir(parents=True)
    source.write_text('package android.os; public final class Build { public static final class VERSION { public static int SDK_INT; } }')
    driver = args.work / 'HomeBarApiChecks.java'
    driver.write_text(DRIVER)
    subprocess.run(['javac', '--release', '17', '-d', str(args.work), str(source), str(driver)], check=True)
    paths = [args.work, args.sdk]
    for item in json.loads(args.deps_lock.read_text()):
        path = Path('/tmp/nice-homebar-sdk-deps') / item['path']
        assert hashlib.sha256(path.read_bytes()).hexdigest() == item['sha256']
        if path.suffix == '.aar':
            path = args.sdk / (path.name + '.jar')
        elif path.suffix != '.jar':
            continue
        paths.append(path)
    paths += [Path('/tmp/nice-android37-sdk/android.jar'), Path('/tmp/nice-stage2/api102.jar')]
    results = []
    for sdk in range(27, 34):
        command = [str(args.jre), '-cp', str(args.work), 'HomeBarApiChecks', str(sdk), *map(str, paths)]
        result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (args.work / f'api{sdk}.log').write_text(result.stdout)
        print(result.stdout, end='', flush=True)
        results.append({'sdk': sdk, 'returncode': result.returncode})
        assert result.returncode == 0
    (args.work / 'result.json').write_text(json.dumps({'results': results,
        'scope': 'Production common entry and original libraries on JVM21; Build fixture and forbidden API33 boundary',
        'art': False, 'r8': False, 'pixels': False}, indent=2) + '\n')


if __name__ == '__main__':
    main()
