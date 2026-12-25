"""Build an internal, deterministic source candidate; not a distribution license."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import stat
from zipfile import ZIP_STORED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
VERSION = "1.0.0-SNAPSHOT"
# Deliberate allowlist: no generated files, credentials, project history, or data.
FILES = (
    '.dockerignore',
    '.github/workflows/ci.yml',
    'Dockerfile',
    'README.md',
    'docs/CANDIDATO.md',
    'docs/ENGENHARIA_REVERSA.md',
    'docs/GUIA_DE_VALIDACAO.md',
    'docs/specs/001-indicadores-rest.md',
    'docs/specs/002-painel-angular.md',
    'docs/specs/002-triagem-rest-local.md',
    'docs/specs/003-container-spring.md',
    'examples/PrimeiroChamado.java',
    'painel/.gitignore',
    'painel/angular.json',
    'painel/e2e/indicadores.spec.ts',
    'painel/package-lock.json',
    'painel/package.json',
    'painel/playwright.config.ts',
    'painel/proxy.conf.json',
    'painel/src/index.html',
    'painel/src/main.ts',
    'painel/src/styles.css',
    'painel/tsconfig.json',
    'pom.xml',
    'scripts/package_candidate.py',
    'scripts/test_candidate.py',
    'scripts/test_verificar_runtime.py',
    'scripts/testar-container-demo.sh',
    'scripts/verificar_runtime.py',
    'src/main/java/br/junior/helpdesk/CentralAtendimento.java',
    'src/main/java/br/junior/helpdesk/Chamado.java',
    'src/main/java/br/junior/helpdesk/CsvChamados.java',
    'src/main/java/br/junior/helpdesk/HelpdeskService.java',
    'src/main/java/br/junior/helpdesk/PoliticaSla.java',
    'src/main/java/br/junior/helpdesk/RegistroEvento.java',
    'src/main/java/br/junior/helpdesk/RelatorioHelpdesk.java',
    'src/main/java/br/junior/helpdesk/api/HelpdeskDemoApplication.java',
    'src/main/java/br/junior/helpdesk/api/IndicadoresDemoController.java',
    'src/main/resources/application.properties',
    'src/test/java/br/junior/helpdesk/CentralAtendimentoTest.java',
    'src/test/java/br/junior/helpdesk/CsvChamadosTest.java',
    'src/test/java/br/junior/helpdesk/HelpdeskServiceTest.java',
    'src/test/java/br/junior/helpdesk/PoliticaSlaTest.java',
    'src/test/java/br/junior/helpdesk/RegistroEventoTest.java',
    'src/test/java/br/junior/helpdesk/RelatorioHelpdeskTest.java',
    'src/test/java/br/junior/helpdesk/api/IndicadoresDemoControllerTest.java',
)
MANIFEST = "MANIFEST.json"
FIXED_TIME = (2026, 12, 25, 0, 0, 0)


def read_source(root: Path, name: str) -> bytes:
    source = root / name
    before = source.lstat()
    if (source.resolve(strict=True) != source
            or not stat.S_ISREG(before.st_mode) or before.st_nlink != 1):
        raise ValueError(f"Fonte regular sem alias obrigatória: {name}")
    flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) | getattr(os, "O_NONBLOCK", 0)
    flags |= getattr(os, "O_BINARY", 0)
    with os.fdopen(os.open(source, flags), "rb") as stream:
        opened = os.fstat(stream.fileno())
        if (not stat.S_ISREG(opened.st_mode) or opened.st_nlink != 1
                or not os.path.samestat(before, opened)):
            raise ValueError(f"Fonte alterada durante abertura: {name}")
        return stream.read()


def build(destination: Path, root: Path = ROOT) -> None:
    root = root.resolve(strict=True)
    entries = {name: read_source(root, name) for name in FILES}
    entries[MANIFEST] = (
        json.dumps({
            "version": VERSION,
            "status": "internal-source-candidate",
            "sha256": {
                name: hashlib.sha256(data).hexdigest() for name, data in entries.items()
            },
        }, ensure_ascii=False, sort_keys=True, indent=2) + "\n"
    ).encode("utf-8")

    # Exclusive creation and restricted access from the start.
    created = None
    try:
        with open(destination, "xb", opener=lambda name, flags: os.open(name, flags, 0o600)) as output:
            created = os.fstat(output.fileno())
            with ZipFile(output, "w", compression=ZIP_STORED) as archive:
                for name, data in sorted(entries.items()):
                    member = ZipInfo(name, date_time=FIXED_TIME)
                    member.create_system = 3
                    member.external_attr = (stat.S_IFREG | 0o644) << 16
                    member.compress_type = ZIP_STORED
                    archive.writestr(member, data)
    except BaseException:
        # Remove our incomplete archive, not an existing or replaced destination.
        if created is not None:
            try:
                if os.path.samestat(created, destination.lstat()):
                    destination.unlink()
            except FileNotFoundError:
                pass
        raise


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    build(args.destination)
    print(f"{args.destination.stat().st_size} bytes SHA-256 "
          f"{hashlib.sha256(args.destination.read_bytes()).hexdigest()}")
