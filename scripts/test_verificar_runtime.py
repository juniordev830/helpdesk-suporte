import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile
from verificar_runtime import verify


class RuntimeTests(unittest.TestCase):
    def test_required_versions_and_reject_old_missing_mixed(self):
        expected = [
            "tomcat-embed-core-11.0.30.jar",
            "tomcat-embed-el-11.0.30.jar",
            "tomcat-embed-websocket-11.0.30.jar",
            "snakeyaml-2.7.jar",
        ]
        variants = [
            expected,
            expected[:-1],
            expected + ["tomcat-embed-core-11.0.27.jar"],
            expected[:-1] + ["snakeyaml-2.5.jar"],
            expected + [expected[0]],
        ]
        with tempfile.TemporaryDirectory() as tmp:
            jar = Path(tmp) / "demo.jar"
            for i, modules in enumerate(variants):
                with self.subTest(i=i):
                    with ZipFile(jar, "w") as archive:
                        for module in modules:
                            archive.writestr("BOOT-INF/lib/" + module, b"fixture")
                    if i == 0:
                        self.assertEqual(verify(jar), sorted(expected))
                    else:
                        with self.assertRaises(ValueError):
                            verify(jar)
