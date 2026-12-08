import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from audit_apk_permissions import audit


class ApkPermissionAuditTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.apk = self.root / "app.apk"
        self.apk.write_bytes(b"constructed apk bytes")
        self.aapt = self.root / "aapt"

    def tearDown(self):
        self.temp.cleanup()

    def fake_aapt(self, body):
        self.aapt.write_text("#!/bin/sh\n" + body, encoding="utf-8")
        self.aapt.chmod(0o755)

    def test_passes_without_internet_permission_and_emits_hashed_receipt(self):
        self.fake_aapt("""cat <<'EOF'
package: name='example.app'
EOF
""")
        receipt = audit(self.apk, self.aapt)
        self.assertTrue(receipt["internet_permission_absent"])
        self.assertEqual(receipt["qualification"], "PARTIAL_PERMISSION_CHECK_ONLY")
        self.assertEqual(len(receipt["apk_sha256"]), 64)

    def test_rejects_internet_permission(self):
        self.fake_aapt("""cat <<'EOF'
uses-permission: name='android.permission.INTERNET'
EOF
""")
        with self.assertRaises(PermissionError):
            audit(self.apk, self.aapt)

    def test_rejects_aapt_failure(self):
        self.fake_aapt("echo inspection-failed >&2\nexit 7\n")
        with self.assertRaisesRegex(RuntimeError, "inspection-failed"):
            audit(self.apk, self.aapt)


    def test_rejects_successful_but_unrecognized_aapt_output(self):
        self.fake_aapt("printf 'inspection produced no package inventory\\n'\\n")
        with self.assertRaisesRegex(RuntimeError, "no recognizable package header"):
            audit(self.apk, self.aapt)

    def test_rejects_sdk_scoped_internet_permission(self):
        self.fake_aapt("""cat <<'EOF'
package: name='example.app'
uses-permission-sdk-23: name='android.permission.INTERNET'
EOF
""")
        with self.assertRaises(PermissionError):
            audit(self.apk, self.aapt)

    def test_rejects_missing_apk(self):
        with self.assertRaisesRegex(ValueError, "APK does not exist"):
            audit(self.root / "missing.apk", self.aapt)

    def test_rejects_missing_or_non_executable_aapt(self):
        with self.assertRaisesRegex(ValueError, "aapt is missing"):
            audit(self.apk, self.aapt)
        self.aapt.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
        self.aapt.chmod(0o644)
        with self.assertRaisesRegex(ValueError, "aapt is missing"):
            audit(self.apk, self.aapt)


if __name__ == "__main__":
    unittest.main()
