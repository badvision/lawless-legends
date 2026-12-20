"""Run with Python 3 and a JDK on PATH from any directory."""
import os
from pathlib import Path
import subprocess
import tempfile

here = Path(__file__).resolve().parent
tools = here.parent.parent
src = here.parent / "src/org/badvision"
with tempfile.TemporaryDirectory() as folder:
    jars = [tools / "A2Copy/lib/ac.jar", tools / "PLASMA/src/plasm.jar",
            tools / "ACME/src/acme.jar", *sorted((here.parent / "lib").glob("*.jar"))]
    cp = os.pathsep.join(map(str, [folder, *jars]))
    subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                    "-d", folder, tools / "A2Copy/src/a2copy/A2Copy.java",
                    src / "Lx47Algorithm.java"], cwd=folder, check=True)
    for name in ("base_5m.2mg.gz", "base_140k.dsk.gz"):
        (Path(folder) / name).write_bytes((tools.parent / "virtual/data/disks" / name).read_bytes())
    subprocess.run(["java", "-Djava.awt.headless=true", "-cp", cp,
                    "groovy.ui.GroovyMain", here / "saves.groovy",
                    src / "A2PackPartitions.groovy"], cwd=folder, check=True)
