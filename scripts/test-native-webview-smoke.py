#!/usr/bin/env python3
"""Test native smoke process and workspace cleanup without launching a browser."""

import contextlib
import importlib.util
import io
import os
from pathlib import Path
import signal
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import Mock, patch


SPEC = importlib.util.spec_from_file_location('native_smoke', Path(__file__).with_name('run-native-webview-smoke.py'))
smoke = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(smoke)


class WorkspaceCleanupTest(unittest.TestCase):
    @unittest.skipUnless(os.name == 'nt', 'requires Windows file sharing semantics')
    def test_cleanup_retries_until_webview_releases_its_profile(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        profile = Path(directory.name) / 'profile.log'
        with profile.open('w') as handle, patch.object(smoke.time, 'sleep', side_effect=lambda _: handle.close()):
            smoke.cleanup_workspace(directory)
        self.assertFalse(Path(directory.name).exists())

    def test_cleanup_rejects_persistent_sharing_violation(self):
        error = PermissionError()
        error.winerror = 32
        directory = Mock()
        directory.cleanup.side_effect = error
        with patch.object(smoke, 'CLEANUP_TIMEOUT_SECONDS', 0), self.assertRaises(PermissionError):
            smoke.cleanup_workspace(directory)

    def test_cleanup_does_not_retry_other_permission_errors(self):
        directory = Mock()
        directory.cleanup.side_effect = PermissionError()
        with self.assertRaises(PermissionError):
            smoke.cleanup_workspace(directory)
        directory.cleanup.assert_called_once()


@unittest.skipUnless(os.name == 'posix', 'requires POSIX process groups')
class PosixJcefExitPolicyTest(unittest.TestCase):
    MARK_COMPLETE = 'from pathlib import Path; Path("checks-complete").touch(); '

    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.workspace = Path(directory.name).resolve()
        for name, value in [('SMOKE_TIMEOUT_SECONDS', 2), ('JCEF_EXIT_TIMEOUT_SECONDS', 0.2)]:
            patcher = patch.object(smoke, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)

    def run_child(self, code, allow_exit_timeout):
        smoke.run_posix_jcef([sys.executable, '-c', code], self.workspace, os.environ, allow_exit_timeout)

    def test_completed_checks_and_clean_exit_succeed_without_warning(self):
        with contextlib.redirect_stdout(io.StringIO()) as output:
            self.run_child(self.MARK_COMPLETE, False)
        self.assertEqual(output.getvalue(), '')

    def test_release_accepts_only_cleaned_up_post_check_timeout(self):
        code = ('import subprocess, sys, time; '
                'subprocess.Popen([sys.executable, "-c", "import time; time.sleep(60)"]); '
                + self.MARK_COMPLETE + 'time.sleep(60)')
        with contextlib.redirect_stdout(io.StringIO()) as output:
            self.run_child(code, True)
        self.assertIn('::warning title=macOS JCEF exit timeout::', output.getvalue())

    def test_strict_run_rejects_post_check_timeout(self):
        with self.assertRaises(subprocess.TimeoutExpired) as error:
            self.run_child(self.MARK_COMPLETE + 'import time; time.sleep(60)', False)
        self.assertEqual(error.exception.timeout, smoke.JCEF_EXIT_TIMEOUT_SECONDS)

    def test_release_rejects_timeout_before_checks_complete(self):
        with self.assertRaises(subprocess.TimeoutExpired) as error:
            self.run_child('import time; time.sleep(60)', True)
        self.assertEqual(error.exception.timeout, smoke.SMOKE_TIMEOUT_SECONDS)

    def test_release_rejects_clean_exit_without_check_completion(self):
        with self.assertRaisesRegex(RuntimeError, 'without completing'):
            self.run_child('pass', True)

    def test_release_rejects_nonzero_exit_even_after_checks_complete(self):
        with self.assertRaises(subprocess.CalledProcessError) as error:
            self.run_child(self.MARK_COMPLETE + 'raise SystemExit(7)', True)
        self.assertEqual(error.exception.returncode, 7)

    def test_cleanup_needs_no_permission_to_probe_the_group_after_kill(self):
        process = Mock(pid=431)
        listing = ' 431 Z defunct\n 432 S unrelated\n'
        with (patch.object(smoke.os, 'killpg') as killpg,
              patch.object(smoke.subprocess, 'check_output', return_value=listing)):
            self.assertTrue(smoke.stop_jcef(process, self.workspace))
        killpg.assert_called_once_with(431, signal.SIGKILL)

    def test_cleanup_rejects_live_group_members_and_detached_helpers(self):
        for listing in ('431 S helper', f'432 S {self.workspace}/helper'):
            with (self.subTest(listing=listing),
                  patch.object(smoke.subprocess, 'check_output', return_value=listing),
                  patch.object(smoke, 'CLEANUP_TIMEOUT_SECONDS', 0)):
                self.assertFalse(smoke.helpers_exited(431, self.workspace))

    def test_clean_launcher_exit_does_not_excuse_a_leaked_helper(self):
        code = ('import subprocess, sys; '
                'subprocess.Popen([sys.executable, "-c", "import time; time.sleep(60)"]); '
                + self.MARK_COMPLETE)
        with (patch.object(smoke, 'CLEANUP_TIMEOUT_SECONDS', 1),
              self.assertRaisesRegex(RuntimeError, 'left live helpers')):
            self.run_child(code, False)

    def test_release_rejects_signals_it_did_not_send(self):
        for signum in (signal.SIGKILL, signal.SIGTRAP):
            process = Mock(returncode=-signum)
            process.poll.return_value = process.returncode
            with (self.subTest(signal=signum),
                  patch.object(smoke.subprocess, 'Popen', return_value=process),
                  patch.object(smoke, 'wait_for_jcef', return_value=True),
                  patch.object(smoke, 'helpers_exited', return_value=True),
                  self.assertRaises(subprocess.CalledProcessError)):
                self.run_child('pass', True)

    def test_release_rejects_failed_cleanup(self):
        process = Mock()
        process.poll.return_value = None
        with (patch.object(smoke.subprocess, 'Popen', return_value=process),
              patch.object(smoke, 'wait_for_jcef', return_value=True),
              patch.object(smoke, 'stop_jcef', side_effect=RuntimeError('cleanup failed')),
              self.assertRaisesRegex(RuntimeError, 'cleanup failed')):
            self.run_child('pass', True)


if __name__ == '__main__':
    unittest.main()
