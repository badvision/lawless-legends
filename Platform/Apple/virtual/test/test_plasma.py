"""Run isolated game routines with the bundled PLASMA compiler and host VM.

Requires Python 3, a JDK, ACME and GCC on PATH. The temporary C wrapper
reports the module initializer's result and opens binary data on Windows.
"""
import os
from pathlib import Path
import re
import subprocess
import tempfile

here = Path(__file__).resolve().parent
src = here.parent / "src/plasma"
tools = here.parents[1] / "tools/PLASMA/src"


def function(module, name):
    text = (src / (module + ".pla")).read_text(encoding="utf-8")
    match = re.search(rf"^(?:export )?def {name}\b.*?^end\b", text, re.M | re.S)
    if not match:
        raise ValueError(f"Missing {module}.{name}")
    return match.group().removeprefix("export ")


def run(work, vm, test):
    code = [(src / header).read_text() for header in ("globalDefs.plh", "playtype.plh")]
    for line in test.read_text().splitlines():
        if line.startswith("// use "):
            module, *functions = line[7:].split()
            code.extend(function(module, name) for name in functions)
        else:
            code.append(line)
    result = subprocess.run(["java", "-cp", tools / "plasm.jar", "plasma.Plasma", "-AMOW"],
                            cwd=work, input="\n".join(code) + "\n", text=True,
                            stdout=subprocess.PIPE, check=True)
    # The module address $1000 follows the two-byte segment length.
    (work / "test.a").write_text("*=$0FFE\n" + result.stdout)
    subprocess.run(["acme", "-f", "plain", "-o", "TEST#FE1000", "test.a"], cwd=work, check=True)
    result = subprocess.run([vm, "TEST"], cwd=work, stdout=subprocess.PIPE, text=True,
                            check=True, timeout=10)
    if result.stdout.splitlines()[-1] != "Result 0":
        raise AssertionError(f"{test.name}: {result.stdout}")
    print(test.name, "passed")


def main():
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        c = (tools / "plvm.c").read_text()
        c = c.replace("            load_mod(dci);",
                      '            printf("Result %d\\n", load_mod(dci));')
        if os.name == "nt":
            c = c.replace("O_RDONLY,", "O_RDONLY | O_BINARY,")
        (work / "vm.c").write_text(c)
        vm = work / ("vm.exe" if os.name == "nt" else "vm")
        subprocess.run(["gcc", "vm.c", "-o", vm], cwd=work, check=True)
        for test in sorted(here.glob("*.pla")):
            run(work, vm, test)


if __name__ == "__main__":
    main()
