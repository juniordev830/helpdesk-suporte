"""Validate the internal source archive using a clean extraction and a real Java client."""
import hashlib
import json
import os
import stat
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZIP_STORED, ZipFile


from package_candidate import FILES, FIXED_TIME, MANIFEST, ROOT, VERSION, build


class CandidateTest(unittest.TestCase):
    def test_rejects_source_hardlink(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "sources"
            source.mkdir()
            private = root / "fixture-private.txt"
            private.write_text("fictional fixture")
            (source / "README.md").hardlink_to(private)
            with patch("package_candidate.FILES", ("README.md",)):
                with self.assertRaises(ValueError):
                    build(root / "candidate.zip", source)
            self.assertFalse((root / "candidate.zip").exists())
            self.assertEqual(private.read_text(), "fictional fixture")

    @unittest.skipUnless(os.name == "posix", "POSIX file permissions")
    def test_candidate_private_under_permissive_umask(self):
        with tempfile.TemporaryDirectory() as directory:
            destination = Path(directory) / "candidate.zip"
            old = os.umask(0)
            try:
                build(destination)
            finally:
                os.umask(old)
            self.assertEqual(stat.S_IMODE(destination.stat().st_mode), 0o600)

    def test_failed_candidate_removed(self):
        with tempfile.TemporaryDirectory() as directory:
            destination = Path(directory) / "candidate.zip"
            with patch.object(ZipFile, "writestr", side_effect=OSError("fictional failure")):
                with self.assertRaises(OSError):
                    build(destination)
            self.assertFalse(destination.exists())

    @unittest.skipUnless(os.name == "posix", "POSIX allows replacing an open file")
    def test_failed_candidate_preserves_replacement(self):
        with tempfile.TemporaryDirectory() as directory:
            destination = Path(directory) / "candidate.zip"

            def replace_then_fail(*args, **kwargs):
                destination.unlink()
                destination.write_bytes(b"replacement")
                raise OSError("fictional failure")

            with patch.object(ZipFile, "writestr", side_effect=replace_then_fail):
                with self.assertRaises(OSError):
                    build(destination)
            self.assertEqual(destination.read_bytes(), b"replacement")

    def test_rejects_changed_source_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            allowed = root / "README.md"
            replacement = root / "replacement.txt"
            allowed.write_text("original fixture")
            replacement.write_text("replacement fixture")
            original_open = os.open

            def replace_before_open(filename, flags, *args, **kwargs):
                if Path(filename) == allowed:
                    replacement.replace(allowed)
                return original_open(filename, flags, *args, **kwargs)

            with patch("package_candidate.FILES", ("README.md",)):
                with patch.object(os, "open", side_effect=replace_before_open):
                    with self.assertRaises(ValueError):
                        build(root / "candidate.zip", root)
            self.assertFalse((root / "candidate.zip").exists())

    def test_reproducible_extraction_and_consumer(self):
        with tempfile.TemporaryDirectory(prefix="helpdesk-candidate-") as directory:
            root = Path(directory)
            a, b, c = [root / name for name in ("a.zip", "b.zip", "c.zip")]
            build(a)
            build(b)
            self.assertEqual(a.read_bytes(), b.read_bytes())
            app = root / "app"
            with ZipFile(a) as archive:
                self.assertIsNone(archive.testzip())
                self.assertEqual(archive.namelist(), sorted((*FILES, MANIFEST)))
                self.assertEqual(len(archive.namelist()), len(set(FILES)) + 1)
                manifest = json.loads(archive.read(MANIFEST))
                self.assertEqual(manifest["version"], VERSION)
                self.assertEqual(manifest["status"], "internal-source-candidate")
                self.assertEqual(set(manifest["sha256"]), set(FILES))
                for member in archive.infolist():
                    self.assertEqual(member.date_time, FIXED_TIME)
                    self.assertEqual(member.compress_type, ZIP_STORED)
                    if member.filename != MANIFEST:
                        self.assertEqual(hashlib.sha256(archive.read(member)).hexdigest(),
                                         manifest["sha256"][member.filename])
                # Paths have been compared to the trusted allowlist above.
                archive.extractall(app)
            build(c, app)
            self.assertEqual(a.read_bytes(), c.read_bytes())
            print(f"ZIP interno: {a.stat().st_size} bytes SHA-256 "
                  f"{hashlib.sha256(a.read_bytes()).hexdigest()}")

            # Domain library has no third-party runtime dependencies. Build the
            # extracted Java sources with JDK 17+, package only them, and execute
            # the actual consumer without Spring, source-tree classes or a server.
            classes = root / "classes"
            classes.mkdir()
            domain = app / "src/main/java/br/junior/helpdesk"
            subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8",
                            "-d", str(classes), *map(str, sorted(domain.glob("*.java")))],
                           check=True, timeout=120)
            library = root / "helpdesk-library.jar"
            subprocess.run(["jar", "--create", "--file", str(library), "-C",
                            str(classes), "."], check=True, timeout=60)
            result = subprocess.run(["java", "--class-path", str(library),
                                     str(app / "examples/PrimeiroChamado.java")],
                                    capture_output=True, text=True, check=True, timeout=60)
            self.assertEqual(result.stdout.splitlines(), [
                "Prazo: 2026-01-06",
                "Pendentes antes de resolver: 1",
                "Pendentes após resolver: 0",
                "Eventos de auditoria: 3",
            ])

    def test_excludes_unlisted_files_and_preserves_existing_destination(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / "sources"
            for name in FILES:
                path = source / name
                path.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(ROOT / name, path)
            (source / ".env").write_text("fake-test-secret=not-for-package")
            (source / "fixture-personal.txt").write_text("fictional fixture")
            destination = root / "candidate.zip"
            build(destination, source)
            before = destination.read_bytes()
            with ZipFile(destination) as archive:
                self.assertNotIn(".env", archive.namelist())
                self.assertNotIn("fixture-personal.txt", archive.namelist())
            with self.assertRaises(FileExistsError):
                build(destination, source)
            self.assertEqual(destination.read_bytes(), before)
            link = root / "link.zip"
            link.symlink_to(destination)
            with self.assertRaises(FileExistsError):
                build(link, source)
            self.assertEqual(destination.read_bytes(), before)
            self.assertTrue(link.is_symlink())

            # A source absent or substituted by a symbolic link fails before
            # writing an archive, even if the symlink points to an existing file.
            selected = source / FILES[0]
            selected.unlink()
            missing = root / "missing.zip"
            with self.assertRaises(FileNotFoundError):
                build(missing, source)
            self.assertFalse(missing.exists())
            selected.symlink_to(source / "fixture-personal.txt")
            with self.assertRaises(ValueError):
                build(missing, source)
            self.assertFalse(missing.exists())


if __name__ == "__main__":
    unittest.main()
