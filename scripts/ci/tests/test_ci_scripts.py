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
import zipfile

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
            "app/src/main/java/com/atlasnotes/format/Serializer.kt": "class Serializer\n",
            "app/src/main/res/drawable/ic_stroke_regular.xml": "<vector/>\n",
            "ci/policy.json": "{}\n",
            MANIFEST: '<manifest>\n    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n</manifest>\n',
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

    def test_engine_and_data_changes_notify_without_blocking(self):
        paths = ["app/src/main/cpp/CMakeLists.txt", "app/src/main/jniLibs/test.so"]
        paths += ["app/src/main/java/com/atlasnotes/" + name for name in (
            "core/infinite/EraseSession.kt", "core/stroke/StrokeEngine.kt",
            "canvas/CanvasView.kt", "gl/CanvasScene.kt", "format/Serializer.kt",
            "platform/Storage.kt")]
        for path in paths:
            self.write(path, path)
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 0, r.stdout)
        for path in paths:
            self.assertIn(path, r.stdout)
        self.assertEqual(r.stdout.count("REVIEW  "), len(paths))

    def test_worktree_includes_staged_unstaged_and_new_paths(self):
        self.write("app/src/main/cpp/CMakeLists.txt", "project(y)")
        subprocess.run(["git", "add", "app/src/main/cpp/CMakeLists.txt"], cwd=self.repo, check=True)
        self.write("app/src/main/java/com/atlasnotes/format/Serializer.kt", "class Changed")
        self.write("app/src/main/java/com/atlasnotes/gl/New.kt", "class New")
        r = subprocess.run([sys.executable, str(SCOPE), "--base", "HEAD", "--worktree",
                            "--repo", self.repo, "--policy", str(POLICY)],
                           capture_output=True, text=True, env=dict(os.environ, GITHUB_ACTIONS="true"))
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(r.stdout.count("::warning title=AtlasNotes::"), 3)
        for path in ("CMakeLists.txt", "Serializer.kt", "New.kt"):
            self.assertIn(path, r.stdout)

    def test_desktop_unavailable_does_not_block(self):
        self.write("app/src/main/java/com/atlasnotes/gl/New.kt", "class New")
        self.write("bin/notify-send", "#!/bin/sh\nexit 1\n")
        folder = pathlib.Path(self.repo, "bin")
        (folder / "notify-send").chmod(0o755)
        r = subprocess.run([sys.executable, str(SCOPE), "--base", "HEAD", "--worktree",
                            "--notify", "--repo", self.repo, "--policy", str(POLICY)],
                           capture_output=True, text=True,
                           env=dict(os.environ, PATH=str(folder) + os.pathsep + os.environ["PATH"]))
        self.assertEqual(r.returncode, 0)
        self.assertIn("gl/New.kt", r.stdout)
        self.assertIn("Aviso de escritorio no disponible", r.stderr)

    def test_third_party_delete_still_fails(self):
        os.remove(pathlib.Path(self.repo, "app/src/main/cpp/THIRD_PARTY"))
        self.assertEqual(self.commit_and_check().returncode, 1)

    def test_license_delete_fails(self):
        os.remove(pathlib.Path(self.repo, "LICENSE"))
        self.assertEqual(self.commit_and_check().returncode, 1)

    def test_format_rename_notifies(self):
        pathlib.Path(self.repo, "app/src/main/java/com/atlasnotes/ui").mkdir(parents=True)
        subprocess.run(["git", "mv", "app/src/main/java/com/atlasnotes/format/Serializer.kt", "app/src/main/java/com/atlasnotes/ui/Serializer.kt"], cwd=self.repo, check=True)
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 0)
        self.assertIn("REVIEW  R ", r.stdout)
        self.assertIn("format/Serializer.kt", r.stdout)

    def test_internet_permission_fails(self):
        self.write(MANIFEST, '<manifest>\n    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n'
                             '    <uses-permission android:name="android.permission.INTERNET" />\n</manifest>\n')
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 1)
        self.assertIn("INTERNET", r.stdout)

    def test_removing_a_library_internet_permission_passes(self):
        self.write(MANIFEST, '<manifest>\n    <uses-permission android:name="android.permission.INTERNET" tools:node="remove" />\n</manifest>\n')
        r = self.commit_and_check()
        self.assertEqual(r.returncode, 0)
        self.assertIn("permiso retirado android.permission.INTERNET", r.stdout)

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
        self.write_apk()

    def write_apk(self, missing=None):
        with zipfile.ZipFile(self.apk, "w") as archive:
            for abi in ("arm64-v8a", "armeabi-v7a", "x86_64"):
                for bridge in ("pdf", "ts"):
                    name = f"lib/{abi}/libatlasnotes_{bridge}.so"
                    if name != missing:
                        archive.writestr(name, b"fixture")

    def test_missing_arm64_bridge_fails(self):
        self.junit(3)
        missing = "lib/arm64-v8a/libatlasnotes_pdf.so"
        self.write_apk(missing)
        result = self.check()
        self.assertEqual(result.returncode, 1)
        self.assertIn(missing, result.stdout)

    def test_invalid_archive_fails(self):
        self.junit(3)
        self.apk.write_bytes(b"bad")
        self.assertEqual(self.check().returncode, 1)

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


def load_release():
    import importlib.util
    spec = importlib.util.spec_from_file_location("check_release", ROOT / "scripts/ci/check-release.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


class Release(unittest.TestCase):
    """check-release.py: manifiesto fusionado y mapping de R8, sin necesitar el SDK."""

    BADGING = ("package: name='local.atlasnotes.app' versionCode='3' versionName='1.0.0' platformBuildVersionName='16'\n"
               "uses-permission: name='android.permission.RECORD_AUDIO'\n")

    def setUp(self):
        self.m = load_release()
        self.forbidden = set(json.loads(POLICY.read_text())["forbidden_permissions"])

    def test_clean_release_passes(self):
        self.assertEqual(self.m.badging_problems(self.BADGING, self.forbidden, "1.0.0"), [])

    def test_internet_fails(self):
        text = self.BADGING + "uses-permission: name='android.permission.INTERNET'\n"
        self.assertIn("permiso prohibido: android.permission.INTERNET", self.m.badging_problems(text, self.forbidden))

    def test_debuggable_and_wrong_version_fail(self):
        problems = self.m.badging_problems(self.BADGING + "application-debuggable\n", self.forbidden, "1.0.1")
        self.assertEqual(len(problems), 2)

    def test_debug_package_fails(self):
        text = self.BADGING.replace("local.atlasnotes.app'", "local.atlasnotes.app.debug'")
        self.assertTrue(self.m.badging_problems(text, self.forbidden))

    def test_mapping_keeps_onnx(self):
        kept = "".join(f"{c} -> {c}:\n    void a() -> a\n" for c in self.m.JNI_CLASSES)
        self.assertEqual(self.m.mapping_problems(kept), [])

    def test_mapping_renamed_or_dropped_fails(self):
        kept = "".join(f"{c} -> {c}:\n" for c in self.m.JNI_CLASSES[1:])
        renamed = kept.replace("ai.onnxruntime.OrtException -> ai.onnxruntime.OrtException:", "ai.onnxruntime.OrtException -> b.d:")
        self.assertEqual(len(self.m.mapping_problems(renamed)), 2)


if __name__ == "__main__":
    unittest.main()
