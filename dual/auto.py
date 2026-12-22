"""Activación de Dual por USB para una única tablet configurada."""
import contextlib
from pathlib import Path
import re
import select
import signal
import subprocess as sp
import sys
import time

ROOT = Path(__file__).resolve().parent
TEST_LINK = sys.argv[1:] == ["--lab", "--cut"]
PHYSICAL = sys.argv[1:] == ["--lab", "--cable"]
LAB = TEST_LINK or PHYSICAL or sys.argv[1:] == ["--lab"]
if sys.argv[1:] and not LAB:
    raise SystemExit("Opción desconocida")
ADB = str(Path.home() / "Android/Sdk/platform-tools/adb")
PACKAGE = "local.atlasnotes.app." + ("lab" if LAB else "debug")
# Caché externa de la app: el usuario shell llega sin run-as, que exige una versión depurable.
CACHE = f"/sdcard/Android/data/{PACKAGE}/cache/atlas-dual"
SOCKET = "localabstract:atlasnotes-dual"
PORT = "tcp:8766"
SERIAL = (sp.check_output([ADB, "-d", "get-serialno"]).decode().strip() if LAB
          else (ROOT / "serial").read_text().strip())
DEVICE = [ADB, "-s", SERIAL]
APP = [*DEVICE, "shell", "-T"]


def run(*args, data=b"", timeout=5):
    return sp.run(args, input=data, stdout=sp.PIPE, stderr=sp.DEVNULL,
                  timeout=timeout, check=True).stdout


@contextlib.contextmanager
def child(*args, **kwargs):
    proc = sp.Popen(args, **kwargs)
    try:
        yield proc
    finally:
        if proc.poll() is None:
            proc.terminate()
            try:
                proc.wait(timeout=4)
            except sp.TimeoutExpired:
                proc.kill()
                proc.wait()


def reply(folder, content):
    # folder comes exclusively from the strict event pattern below.
    run(*APP, "sh", "-c", f"'cd {folder} && cat > pending && mv pending reply'", data=content)


def send_code(folder, code):
    """El código de conexión. Antes de Android 11 otras apps podrían leer la carpeta: va en una
    difusión que la app solo acepta del usuario shell. Por stdin, para que no salga en `ps`."""
    if int(run(*APP, "getprop", "ro.build.version.sdk")) >= 30:
        return reply(folder, code)
    run(*APP, "sh", data=b"am broadcast -p %s -a com.atlasnotes.dual.REPLY --es id %s --es code %s\n"
        % (PACKAGE.encode(), folder.rsplit("/", 1)[1].encode(), code))


def remove_mapping(port):
    mappings = run(*DEVICE, "reverse", "--list").decode().splitlines()
    if any(line.split()[-2:] == [SOCKET, port] for line in mappings):
        run(*DEVICE, "reverse", "--remove", SOCKET)


def session(folder, events):
    port = PORT
    if TEST_LINK:
        from lab_link import LabLink
        link = LabLink()
        port = link.port
    run(*APP, "test", "-d", folder)
    binary = ROOT / ("target/release/atlasnotes-duald" if LAB else "atlasnotes-duald")
    with contextlib.ExitStack() as monitors, child(binary, "--auto", stdout=sp.PIPE) as server:
        if not select.select([server.stdout], [], [], 5)[0]:
            raise TimeoutError()
        tablet, web = server.stdout.readline(128).split()
        run(*DEVICE, "reverse", "--no-rebind", SOCKET, port)
        try:
            send_code(folder, tablet)
            with child("/usr/bin/node", ROOT / "auto.cjs", *sys.argv[1:], stdin=sp.PIPE, stdout=sp.PIPE if TEST_LINK else None) as browser:
                browser.stdin.write(web)
                browser.stdin.close()
                monitor = events
                missing = False
                while server.poll() is None and browser.poll() is None:
                    if TEST_LINK and select.select([browser.stdout], [], [], .05)[0]:
                        event = browser.stdout.readline().strip()
                        print(event.decode(), flush=True)
                        if event == b"HOLD":
                            link.hold.set()
                        elif event == b"CUT":
                            remove_mapping(port)
                            link.cut()
                            run(*APP,"touch",CACHE+"/cut-test")
                            try:
                                time.sleep(3)
                            finally:
                                run(*APP,"rm",CACHE+"/cut-test")
                            run(*DEVICE, "reverse", "--no-rebind", SOCKET, port)
                    elif monitor.poll() is not None:
                        if PHYSICAL and not missing:
                            print("USB_GONE", flush=True)
                            missing = True
                        # El cable nuevo no hereda la redirección. Solo recuperar la misma tablet USB.
                        try:
                            if run(*DEVICE, "get-devpath").startswith(b"usb:"):
                                run(*DEVICE, "reverse", "--no-rebind", SOCKET, port)
                                if PHYSICAL:
                                    print("USB_REBOUND", flush=True)
                                    missing = False
                                monitor = monitors.enter_context(child(*DEVICE, "wait-for-disconnect", stderr=sp.DEVNULL))
                        except (OSError, sp.SubprocessError):
                            pass
                        time.sleep(.45)
                    else:
                        time.sleep(.08)
                if browser.poll() is None:
                    browser.wait(timeout=10)
                if browser.returncode:
                    raise RuntimeError("Navegador")
                if LAB and server.wait(timeout=4) != 0:
                    raise RuntimeError("Cierre del servidor")
        finally:
            with contextlib.suppress(OSError, sp.SubprocessError):
                remove_mapping(port)
            if TEST_LINK:
                link.listener.close()


def watch():
    if not run(*DEVICE, "get-devpath").startswith(b"usb:"):
        return
    run(*APP, "mkdir", "-p", CACHE)
    with child(*APP, "inotifyd", "-", CACHE + ":n", stdout=sp.PIPE) as events:
        time.sleep(.3)
        run(*APP, "touch", CACHE + "/attached")
        print("Dual · esperando por USB", flush=True)
        for event in events.stdout:
            match = re.search(rb"(ping|open)-[0-9a-f-]{36}$", event.strip())
            if not match:
                continue
            folder = CACHE + "/" + match[0].decode()
            try:
                if match[1] == b"ping":
                    reply(folder, b"ready")
                else:
                    session(folder, events)
                    if LAB:
                        return
            except (OSError, ValueError, RuntimeError, sp.SubprocessError) as error:
                print("Dual · petición interrumpida", type(error).__name__, flush=True)
                if LAB:
                    raise


def stop(*_):
    raise SystemExit()


signal.signal(signal.SIGTERM, stop)
if LAB:
    watch()
else:
    while True:
        try:
            run(*DEVICE, "wait-for-usb-device", timeout=None)
            watch()
        except (OSError, sp.SubprocessError):
            pass
        time.sleep(3)
