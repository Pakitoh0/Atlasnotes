"""Pruebas positivas y negativas de los controles de CI (CI-CD.md §5 y §12.1).

Ejecutar: python3 -m unittest discover -s scripts/ci/tests
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import time
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
SCOPE = ROOT / "scripts/ci/check-scope.py"
REPORTS = ROOT / "scripts/ci/check-reports.py"
POLICY = ROOT / "ci/policy.json"
MANIFEST = "app/src/main/AndroidManifest.xml"


def run(*args, cwd=None):
    return subprocess.run(args, cwd=cwd, capture_output=True, text=True)


class ScopeGuard(unittest.TestCase):
    """Cada prueba parte de un repo sintético con una base y aplica un cambio encima."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.repo = self.tmp.name
        files = {
            "LICENSE": "MIT\n",
            "app/src/main/cpp/CMakeLists.txt": "project(x)\n",
            "app/src/main/cpp/THIRD_PARTY": "pdfium\n",
            "app/src/main/java/com/xnotes/format/Serializer.kt": "class Serializer\n",
            "app/src/main/res/drawable/ic_stroke_regular.xml": "<vector/>\n",
            "ci/policy.json": "{}\n",
            MANIFEST: '<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n</manifest>\n',
        }
        for path, text in files.items():
            self.write(path, text)
        for cmd in (["git", "init", "-q", "-b", "main"], ["git", "add", "-A"],
                    ["git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "base"]):
            subprocess.run(cmd, cwd=self.repo, check=True)

    def tearDown(self):
        self.tmp.cleanup()

    def write(self, path, text):
        p = pathlib.Path(self.repo, path)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)

    def commit_and_check(self):
        subprocess.run(["git", "add", "-A"], cwd=self.repo, check=True)
        subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "cambio"], cwd=self.repo, check=True)
        return run(sys.executable, str(SCOPE), "--base", "HEAD~1", "--policy", str(POLICY), "--repo", self.repo)

    def test_drawable_change_passes(self):
        self.write("app/src/main/res/drawable/ic_stroke_regular.xml", "<vector><path/></vector>\n")
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 0, r.stdout)

    def test_cmake_change_fails(self):
        self.write("app/src/main/cpp/CMakeLists.txt", "project(y)\n")
        self.assertEqual(self.commit_and_check().returncode, 1)

    def test_serializer_change_fails(self):
        self.write("app/src/main/java/com/xnotes/format/Serializer.kt", "class Serializer { }\n")
        self.assertEqual(self.commit_and_check().returncode, 1)

    def test_license_delete_fails(self):
        os.remove(pathlib.Path(self.repo, "LICENSE"))
        self.assertEqual(self.commit_and_check().returncode, 1)

    def test_protected_rename_fails(self):
        pathlib.Path(self.repo, "app/src/main/java/com/xnotes/ui").mkdir(parents=True)
        subprocess.run(["git", "mv", "app/src/main/java/com/xnotes/format/Serializer.kt", "app/src/main/java/com/xnotes/ui/Serializer.kt"], cwd=self.repo, check=True)
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 1)
        self.assertIn("format/Serializer.kt", r.stdout)

    def test_internet_permission_fails(self):
        self.write(MANIFEST, '<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n'
                             '    <uses-permission android:name="android.permission.INTERNET" />\n</manifest>\n')
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 1)
        self.assertIn("INTERNET", r.stdout)

    def test_permission_removal_is_reviewed(self):
        self.write(MANIFEST, """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            xmlns:tools="http://schemas.android.com/tools">
            <uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
            </manifest>""")
        result = self.commit_and_check()
        self.assertEqual(result.returncode, 0)
        self.assertIn("permiso retirado android.permission.INTERNET", result.stdout)

    def test_removal_cannot_hide_active_permission(self):
        self.write(MANIFEST, """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            xmlns:tools="http://schemas.android.com/tools">
            <uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
            <uses-permission-sdk-23
                android:name="android.permission.INTERNET" />
            </manifest>""")
        result = self.commit_and_check()
        self.assertEqual(result.returncode, 1)
        self.assertIn("permiso nuevo android.permission.INTERNET", result.stdout)

    def test_guard_change_needs_review_but_passes(self):
        self.write("ci/policy.json", '{"block": []}\n')
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 0)
        self.assertIn("REVIEW  M ci/policy.json", r.stdout)

    def test_missing_base_is_error(self):
        r = run(sys.executable, str(SCOPE), "--base", "noexiste", "--policy", str(POLICY), "--repo", self.repo)
        self.assertEqual(r.returncode, 2)


class Reports(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.d = pathlib.Path(self.tmp.name)
        (self.d / "junit").mkdir()
        self.since = time.time() - 1
        self.apk = self.d / "app-debug.apk"
        self.apk.write_bytes(b"apk")

    def tearDown(self):
        self.tmp.cleanup()

    def junit(self, tests, failures=0):
        (self.d / "junit/TEST-x.xml").write_text(f'<testsuite name="x" tests="{tests}" failures="{failures}" errors="0" skipped="0"/>')

    def check(self, min_tests=2, since=None):
        return run(sys.executable, str(REPORTS), "--junit", str(self.d / "junit"), "--min-tests", str(min_tests),
                   "--apk", str(self.apk), "--since", str(since or self.since), "--out", str(self.d / "out"))

    def test_ok(self):
        self.junit(3)
        r = self.check()
        self.assertEqual(r.returncode, 0, r.stdout)
        info = json.loads((self.d / "out/build-info.json").read_text())
        self.assertEqual(info["tests"]["status"], "PASS")
        self.assertTrue((self.d / "out/SHA256SUMS.txt").exists())

    def test_no_reports_is_not_pass(self):
        r = self.check()
        self.assertEqual(r.returncode, 1)
        self.assertIn("NO_TESTS", r.stdout)

    def test_zero_tests_is_not_pass(self):
        self.junit(0)
        self.assertEqual(self.check().returncode, 1)

    def test_failed_test_fails(self):
        self.junit(3, failures=1)
        self.assertEqual(self.check().returncode, 1)

    def test_below_minimum_fails(self):
        self.junit(1)
        self.assertEqual(self.check(min_tests=2).returncode, 1)

    def test_stale_apk_fails(self):
        self.junit(3)
        r = self.check(since=time.time() + 60)
        self.assertEqual(r.returncode, 1)
        self.assertIn("anterior", r.stdout)


if __name__ == "__main__":
    unittest.main()
