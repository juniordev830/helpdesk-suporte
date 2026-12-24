"""Verify the managed security versions in the actual executable demo JAR."""

import argparse
from pathlib import Path
from zipfile import ZipFile

EXPECTED = {
    "tomcat-embed-core-11.0.30.jar",
    "tomcat-embed-el-11.0.30.jar",
    "tomcat-embed-websocket-11.0.30.jar",
    "snakeyaml-2.7.jar",
}


def verify(jar: Path) -> list[str]:
    with ZipFile(jar) as archive:
        modules = [
            name.removeprefix("BOOT-INF/lib/")
            for name in archive.namelist()
            if name.startswith(("BOOT-INF/lib/tomcat-embed-", "BOOT-INF/lib/snakeyaml-"))
        ]
        if archive.testzip() is not None:
            raise ValueError("JAR de demonstração corrompido.")
    if set(modules) != EXPECTED or len(modules) != len(EXPECTED):
        raise ValueError(f"Versões de runtime inesperadas: {sorted(modules)}")
    return sorted(modules)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    args = parser.parse_args()
    for module in verify(args.jar):
        print(module)
