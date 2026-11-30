"""Compile the production statistics query against a synthetic SQLite/source oracle."""
from hashlib import sha256
from pathlib import Path
import shlex
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "scripts/fixtures/groupstatistics/data"
PRODUCTION = ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupstatistics/GroupStatisticsQuery.java"
REFERENCE = DATA / "ReferenceSource.java"
SQLITE = DATA / "SqliteDatabase.java"
CHECKS = DATA / "DataChecks.java"
BRIDGE = DATA / "query.py"
SEED = DATA / "seed.py"
PL_SOURCE = Path("/root/pl/app/src/main/java/t/mma/hooks/api/contact/WeChatContactApi.java")
PL_SOURCE_SHA256 = "638acea367e181abababd05f65b5c958044df8d760f1da534f64b162c848cfcd"
REFERENCE_SHA256 = "7fea1ef3ed1cdeabbcef81ea8d55095eb448c0fec8b61a3473c75c97b0523d1a"


def run(command: list[str], timeout: int, *, cwd: Path = ROOT) -> None:
    print("$ " + shlex.join(map(str, command)), flush=True)
    completed = subprocess.run(command, cwd=cwd, check=False, timeout=timeout)
    print(f"[exit code: {completed.returncode}]", flush=True)
    if completed.returncode != 0:
        raise SystemExit(completed.returncode)


def main() -> None:
    fixture_hash = sha256(REFERENCE.read_bytes()).hexdigest()
    if fixture_hash != REFERENCE_SHA256:
        raise SystemExit(f"ReferenceSource fixture hash mismatch: {fixture_hash}")
    print(f"PL WeChatContactApi source SHA-256: {PL_SOURCE_SHA256}")
    print(f"Pinned extracted ReferenceSource SHA-256: {fixture_hash}")
    if PL_SOURCE.is_file():
        live_hash = sha256(PL_SOURCE.read_bytes()).hexdigest()
        if live_hash != PL_SOURCE_SHA256:
            raise SystemExit(f"PL source changed: expected {PL_SOURCE_SHA256}, got {live_hash}")
        print("Live /root/pl source matches the pinned provenance.")
    else:
        print("/root/pl is absent; the de-identified pinned extraction keeps CI independent of PL checkout.")

    with tempfile.TemporaryDirectory(prefix="nice-group-statistics-data-") as temporary:
        work = Path(temporary)
        database = work / "statistics.sqlite"
        stub = work / "android/database/Cursor.java"
        stub.parent.mkdir(parents=True)
        stub.write_text("""package android.database;
public interface Cursor extends AutoCloseable {
    boolean moveToFirst();
    boolean moveToNext();
    boolean isNull(int column);
    String getString(int column);
    byte[] getBlob(int column);
    int getInt(int column);
    @Override void close();
}
""", encoding="utf-8")

        run([sys.executable, str(SEED), str(database)], 60)
        classes = work / "classes"
        classes.mkdir()
        sources = [stub, PRODUCTION, REFERENCE, SQLITE, CHECKS]
        run(["javac", "--release", "17", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
             "-d", str(classes), *map(str, sources)], 120)
        run(["java", f"-Dstatistics.bridge={BRIDGE}", f"-Dstatistics.database={database}",
             "-cp", str(classes), "com.nice.mm.runtime.host.groupstatistics.DataChecks"], 180)
    print("PASS group statistics data-layer source equivalence, bounds, cancellation, and cursor-close fixture.")


if __name__ == "__main__":
    main()
