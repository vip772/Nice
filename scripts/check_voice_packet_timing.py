"""Offline real SILK packet timing with a Linux JDK and the pinned SDK checkout, not ART."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile
from build_panel_silk import FLAGS, JNI, ROOT, sdk_sources

if __name__ == '__main__':
    java = Path(os.environ['JAVA_HOME'])
    fixtures = ROOT / 'scripts/fixtures/voice'
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        sdk = sdk_sources(Path(sys.argv[1]).resolve(), work)
        sp.run(['clang-18', '-shared', '-Wl,--gc-sections', *FLAGS, '-I', java / 'include',
                '-I', java / 'include/linux', JNI, fixtures / 'packet_timing.c', *sdk,
                '-lm', '-o', work / 'libnice_panel_silk.so'], check=True)
        sp.run([java / 'bin/javac', '-d', work, ROOT / 'runtime/src/main/java/me/yun/silk/SilkCodec.java',
                fixtures / 'PacketTiming.java'], check=True)
        sp.run([java / 'bin/java', '-Djava.library.path=.', 'PacketTiming'], cwd=work, check=True)
