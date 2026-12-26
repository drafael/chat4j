#!/usr/bin/env python3
"""Run a native transcript smoke check from a disposable jpackage app image."""

import argparse
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from zipfile import ZipFile


SMOKE_CLASS = 'com.github.drafael.chat4j.verification.NativeWebViewSmoke'
SMOKE_CLASS_PATH = Path(*SMOKE_CLASS.split('.'))
APP_NAME = 'Chat4JNativeSmoke'
SMOKE_TIMEOUT_SECONDS = 300
JCEF_EXIT_TIMEOUT_SECONDS = 20
CLEANUP_TIMEOUT_SECONDS = 10


def package_launcher(target, workspace):
    jars = sorted(target.glob('chat4j-*.jar'))
    if len(jars) != 1:
        raise SystemExit('Expected one shaded JAR. Run mvn -B -ntp -DskipTests clean verify first.')
    classes = target / 'test-classes'
    if not (classes / SMOKE_CLASS_PATH.with_suffix('.class')).is_file():
        raise SystemExit('NativeWebViewSmoke was not compiled. Use -DskipTests, not -Dmaven.test.skip=true.')

    inputs = workspace / 'input'
    inputs.mkdir()
    for jar in (*jars, *target.glob('openhtmltopdf-*.jar')):
        shutil.copy2(jar, inputs)
    # Keep the smoke entry point separate from the unmodified shaded application JAR.
    with ZipFile(inputs / 'smoke.jar', 'w') as archive:
        archive.writestr('META-INF/MANIFEST.MF', f'Manifest-Version: 1.0\r\nClass-Path: {jars[0].name}\r\n\r\n')
        for path in (classes / SMOKE_CLASS_PATH.parent).glob(f'{SMOKE_CLASS_PATH.name}*.class'):
            archive.write(path, path.relative_to(classes).as_posix())

    home = workspace / 'home'
    tmp = workspace / 'tmp'
    home.mkdir()
    tmp.mkdir()
    java_home = os.environ.get('JAVA_HOME')
    jpackage = str(Path(java_home) / 'bin' / 'jpackage') if java_home else 'jpackage'
    command = [
        jpackage, '--type', 'app-image', '--name', APP_NAME, '--dest', str(workspace),
        '--input', str(inputs), '--main-jar', 'smoke.jar', '--main-class', SMOKE_CLASS,
        '--add-modules', 'java.se,jdk.crypto.ec,jdk.unsupported,jdk.zipfs',
        '--java-options', '--enable-preview',
        '--java-options', f'-Duser.home="{home}"',
        '--java-options', f'-Djava.io.tmpdir="{tmp}"',
    ]
    if sys.platform == 'darwin':
        command += ['--mac-package-identifier', 'local.chat4j.native-smoke', '--java-options', '-Dsun.java2d.metal=false']
        for flag in ('--add-exports', '--add-opens'):
            for package in ('sun.awt', 'sun.lwawt', 'sun.lwawt.macosx'):
                command += ['--java-options', f'{flag}=java.desktop/{package}=ALL-UNNAMED']
        launcher = workspace / f'{APP_NAME}.app' / 'Contents' / 'MacOS' / APP_NAME
    elif sys.platform == 'win32':
        command += ['--win-console']
        launcher = workspace / APP_NAME / f'{APP_NAME}.exe'
    else:
        launcher = workspace / APP_NAME / 'bin' / APP_NAME

    subprocess.run(command, check=True, timeout=120)
    return launcher, home, tmp


def wait_for_jcef(process, marker):
    deadline = time.monotonic() + SMOKE_TIMEOUT_SECONDS
    while process.poll() is None:
        if time.monotonic() >= deadline:
            raise subprocess.TimeoutExpired(process.args, SMOKE_TIMEOUT_SECONDS)
        if marker.is_file():
            try:
                process.wait(timeout=JCEF_EXIT_TIMEOUT_SECONDS)
            except subprocess.TimeoutExpired:
                return True
            break
        time.sleep(0.1)
    return False


def stop_jcef(process, workspace):
    killed_by_runner = False
    try:
        os.killpg(process.pid, signal.SIGKILL)
        killed_by_runner = True
    except ProcessLookupError:
        pass
    process.wait(timeout=CLEANUP_TIMEOUT_SECONDS)
    if not helpers_exited(process.pid, workspace):
        raise RuntimeError('Could not clean up the JCEF smoke-test processes')
    return killed_by_runner


def helpers_exited(group, workspace):
    # macOS can deny killpg(group, 0) after SIGKILL. Inspect both live group members
    # and helpers that started a new session with this disposable profile.
    deadline = time.monotonic() + CLEANUP_TIMEOUT_SECONDS
    while True:
        listing = subprocess.check_output(['ps', '-axww', '-o', 'pgid=', '-o', 'stat=', '-o', 'command='],
                                          text=True, errors='replace', timeout=CLEANUP_TIMEOUT_SECONDS)
        if not listing.strip():
            raise RuntimeError('Cannot verify JCEF process cleanup: empty process list')
        for line in listing.splitlines():
            pgid, state, *_ = line.split(None, 2)
            if not state.startswith('Z') and (pgid == str(group) or str(workspace) in line):
                break
        else:
            return True
        if time.monotonic() >= deadline:
            return False
        time.sleep(0.1)


def run_posix_jcef(command, workspace, env, allow_exit_timeout):
    marker = workspace / 'checks-complete'
    process = subprocess.Popen(command, cwd=workspace, env=env, start_new_session=True)
    killed_by_runner = False
    try:
        exit_timed_out = wait_for_jcef(process, marker)
    finally:
        if process.poll() is None:
            killed_by_runner = stop_jcef(process, workspace)
        elif not helpers_exited(process.pid, workspace):
            stop_jcef(process, workspace)
            raise RuntimeError('JCEF left live helpers after launcher exit')

    if exit_timed_out and killed_by_runner and process.returncode == -signal.SIGKILL:
        if not allow_exit_timeout:
            raise subprocess.TimeoutExpired(command, JCEF_EXIT_TIMEOUT_SECONDS)
        print('::warning title=macOS JCEF exit timeout::Native transcript checks passed, but JCEF did not '
              'exit on its own. The smoke-test processes were cleaned up; clean JCEF shutdown remains unverified.',
              flush=True)
    elif process.returncode:
        raise subprocess.CalledProcessError(process.returncode, command)
    elif not marker.is_file():
        raise RuntimeError('JCEF exited without completing the native transcript checks')


def cleanup_workspace(directory):
    # WebView2 can keep profile files open briefly after the launcher exits.
    deadline = time.monotonic() + CLEANUP_TIMEOUT_SECONDS
    while True:
        try:
            directory.cleanup()
            return
        except PermissionError as error:
            if getattr(error, 'winerror', None) != 32 or time.monotonic() >= deadline:
                raise
            time.sleep(0.1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('engine', choices=('system', 'jcef'))
    parser.add_argument('--allow-macos-jcef-exit-timeout', action='store_true')
    args = parser.parse_args()
    macos_jcef = sys.platform == 'darwin' and args.engine == 'jcef'
    if args.allow_macos_jcef_exit_timeout and not macos_jcef:
        parser.error('--allow-macos-jcef-exit-timeout is only valid for JCEF on macOS')
    directory = tempfile.TemporaryDirectory(prefix='chat4j-native-')
    try:
        workspace = Path(directory.name).resolve()
        launcher, home, tmp = package_launcher(Path('target'), workspace)
        env = dict(os.environ, HOME=str(home), CFFIXED_USER_HOME=str(home), TMPDIR=str(tmp),
                   WEBVIEW2_USER_DATA_FOLDER=str(workspace / 'webview2'))
        command = [str(launcher), args.engine, str(workspace)]
        if args.engine == 'jcef' and os.name == 'posix':
            run_posix_jcef(command, workspace, env, args.allow_macos_jcef_exit_timeout)
        else:
            subprocess.run(command, cwd=workspace, env=env, check=True, timeout=SMOKE_TIMEOUT_SECONDS)
    finally:
        cleanup_workspace(directory)


if __name__ == '__main__':
    main()
