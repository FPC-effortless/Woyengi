import contextlib
import io
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import audit_apk_permissions as auditor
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

    def test_passes_with_real_aapt_package_header_and_no_internet_permission(self):
        self.fake_aapt("printf '%s\\n' 'package: example.app'\n")
        receipt = audit(self.apk, self.aapt)
        self.assertTrue(receipt["internet_permission_absent"])
        self.assertEqual(receipt["qualification"], "PARTIAL_PERMISSION_CHECK_ONLY")
        self.assertEqual(len(receipt["apk_sha256"]), 64)

    def test_accepts_badging_style_package_header(self):
        self.fake_aapt("""printf '%s\\n' "package: name='example.app'"\n""")
        self.assertTrue(audit(self.apk, self.aapt)["internet_permission_absent"])

    def test_rejects_internet_permission(self):
        self.fake_aapt("""printf '%s\\n' 'package: example.app' "uses-permission: name='android.permission.INTERNET'"\n""")
        with self.assertRaises(PermissionError):
            audit(self.apk, self.aapt)

    def test_rejects_unquoted_aapt_permission_format(self):
        self.fake_aapt("printf '%s\\n' 'package: example.app' 'uses-permission: android.permission.INTERNET'\n")
        with self.assertRaises(PermissionError):
            audit(self.apk, self.aapt)

    def test_rejects_sdk_scoped_internet_permission(self):
        self.fake_aapt("printf '%s\\n' 'package: example.app' 'uses-permission-sdk-23: name=android.permission.INTERNET'\n")
        with self.assertRaises(PermissionError):
            audit(self.apk, self.aapt)

    def test_rejects_aapt_failure(self):
        self.fake_aapt("echo inspection-failed >&2\nexit 7\n")
        with self.assertRaisesRegex(RuntimeError, "inspection-failed"):
            audit(self.apk, self.aapt)

    def test_rejects_successful_but_unrecognized_aapt_output(self):
        self.fake_aapt("printf 'inspection produced no package inventory\\n'\n")
        with self.assertRaisesRegex(RuntimeError, "no recognizable package header"):
            audit(self.apk, self.aapt)

    def test_rejects_aapt_timeout(self):
        self.fake_aapt("sleep 2\nprintf '%s\\n' 'package: example.app'\n")
        with self.assertRaisesRegex(RuntimeError, "exceeded 0.01s timeout"):
            audit(self.apk, self.aapt, timeout_seconds=0.01)

    def test_rejects_nonpositive_timeout(self):
        self.fake_aapt("printf '%s\\n' 'package: example.app'\n")
        with self.assertRaisesRegex(ValueError, "timeout must be a finite positive number"):
            audit(self.apk, self.aapt, timeout_seconds=0)

    def test_rejects_nonfinite_or_non_numeric_timeout(self):
        self.fake_aapt("printf '%s\\n' 'package: example.app'\n")
        for value in (float("nan"), float("inf"), float("-inf"), True):
            with self.subTest(timeout=value):
                with self.assertRaisesRegex(ValueError, "finite positive number"):
                    audit(self.apk, self.aapt, timeout_seconds=value)

    def test_rejects_oversized_integer_timeout(self):
        self.fake_aapt("printf '%s\\n' 'package: example.app'\n")
        with self.assertRaisesRegex(ValueError, "finite positive number"):
            audit(self.apk, self.aapt, timeout_seconds=10**1000)

    def test_cli_passes_explicit_timeout_to_audit(self):
        with patch.object(sys, "argv", [
            "audit_apk_permissions.py",
            "--apk", str(self.apk),
            "--aapt", str(self.aapt),
            "--timeout-seconds", "0.25",
        ]), patch.object(auditor, "audit", return_value={"qualification": "PARTIAL_PERMISSION_CHECK_ONLY"}) as mocked, contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(auditor.main(), 0)
        mocked.assert_called_once_with(self.apk, self.aapt, timeout_seconds=0.25)

    def test_cli_rejects_invalid_timeouts_before_running_aapt(self):
        marker = self.root / "aapt-was-run"
        self.fake_aapt(f"touch '{marker}'\\nprintf '%s\\\\n' 'package: example.app'\\n")
        for value in ("0", "nan", "inf", "-inf"):
            with self.subTest(timeout=value):
                stderr = io.StringIO()
                with patch.object(sys, "argv", [
                    "audit_apk_permissions.py",
                    "--apk", str(self.apk),
                    "--aapt", str(self.aapt),
                    "--timeout-seconds", value,
                ]), contextlib.redirect_stderr(stderr):
                    self.assertEqual(auditor.main(), 1)
                self.assertIn("finite positive number", stderr.getvalue())
                self.assertFalse(marker.exists(), "invalid timeout must fail before launching aapt")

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
