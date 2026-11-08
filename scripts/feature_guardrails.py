"""Source guardrails for business feature packages, not a Java semantic sandbox."""
from pathlib import Path
import re

# Deliberately conservative: business implementations must use FeatureContext adapters.
FORBIDDEN = {
    'raw scheduling': r'\b(?:Thread|ThreadPoolExecutor|ScheduledThreadPoolExecutor|Executors|ExecutorService|Timer|TimerTask|HandlerThread|Handler|CompletableFuture|ForkJoinPool)\b',
    'raw hooks/runtime': r'\b(?:XposedInterface|RuntimeServices|FeatureResources|FeatureController|FeatureRegistry|ResourceScope|TaskOwner|SharedTasks|SharedHooks|ResourceBudget)\b|\.(?:hook|intercept|unhook)\s*\(',
    'raw configuration': r'\b(?:ConfigStore|ConfigProvider|SharedPreferences|PreferenceManager|FileOutputStream|FileWriter|RandomAccessFile|Files)\b',
    'unbounded cache': r'\b(?:HashMap|LinkedHashMap|ConcurrentHashMap|LruCache|WeakHashMap)\b',
    'global retained objects': r'\bstatic\s+(?:(?:public|private|protected|final|volatile)\s+)*(?:Context|Activity|View|Bitmap|Drawable|FeatureContext)\b',
}

def violations(text):
    # Remove comments/strings so documentation is not mistaken for executable code.
    code = re.sub(r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', ' ', text, flags=re.S)
    return [name for name, pattern in FORBIDDEN.items() if re.search(pattern, code)]

def check(root):
    for module in ('core', 'runtime'):
        source = root / module / 'src/main'
        for path in source.rglob('*'):
            if path.suffix not in ('.java', '.kt'):
                continue
            text = path.read_text()
            business = 'features' in path.relative_to(source).parts or path.stem.endswith('Feature')
            if business:
                assert re.search(r'package\s+com\.nice\.mm\.(?:core|runtime)\.features\b', text), path
                failures = violations(text)
                assert not failures, (path, failures)
                assert 'FeatureContext' in text, (path, 'business code must use FeatureContext')
    fixtures = {
        'new Thread(work).start();': 'raw scheduling',
        'java.util.concurrent.Executors.newFixedThreadPool(2);': 'raw scheduling',
        'api.hook(method).intercept(callback);': 'raw hooks/runtime',
        'ConfigStore.update(key, true);': 'raw configuration',
        'new java.util.HashMap<>();': 'unbounded cache',
        'static final Activity screen = activity;': 'global retained objects',
    }
    for code, expected in fixtures.items():
        assert expected in violations(code), (code, expected)
    assert not violations('context.submit(context.guard(work)); context.cache(); context.observe(method, callback);')
    assert not violations('// new Thread(work);\nString text = "HashMap";')
    print('PASS: business feature resource guardrails and prohibited-code fixtures')

if __name__ == '__main__':
    check(Path(__file__).resolve().parents[1])
