"""Compatibility entry: the runtime now requires the joint Java/Kotlin/API102 check."""
from pathlib import Path
import os
import subprocess
import sys
root = Path(__file__).resolve().parents[1]
if len(sys.argv) > 1:
    print("Legacy dependency arguments are deprecated; use scripts/check_payment_joint_sdk.py.")
subprocess.run([sys.executable, str(root / "scripts/check_payment_joint_sdk.py")],
               cwd=root, env=dict(os.environ, NICE_PAYMENT_RUNTIME_CHECKS="1"), check=True)
