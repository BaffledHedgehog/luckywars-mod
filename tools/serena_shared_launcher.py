"""Share one loopback Serena/JDTLS service across Codex stdio connections."""
import json
import os
from pathlib import Path
import socket
import subprocess
import sys
import time

ROOT = Path(os.environ.get("SERENA_LAUNCHER_HOME", str(Path.home() / ".codex/mcp/serena")))
PORT = 38763
URL = f"http://127.0.0.1:{PORT}/mcp"
PID_FILE = ROOT / "shared-service.json"


def alive():
    import psutil
    try:
        state = json.loads(PID_FILE.read_text(encoding="utf-8"))
        process = psutil.Process(state["pid"])
        if abs(process.create_time() - state["created"]) > .01:
            return False
        if not any(Path(arg) == ROOT / "run-service.py" for arg in process.cmdline()):
            return False
        if "streamable-http" not in process.cmdline():
            return False
        with socket.create_connection(("127.0.0.1", PORT), timeout=.3):
            return True
    except (OSError, ValueError, KeyError, psutil.Error):
        return False


def ensure_service():
    import msvcrt
    import psutil
    # Windows releases this advisory lock on a crash. Only startup is serialized;
    # semantic requests use Serena's native task queue and session registry.
    with (ROOT / "shared-startup.lock").open("a+b") as lock:
        lock.seek(0, 2)
        if not lock.tell():
            lock.write(b"0")
            lock.flush()
        deadline = time.monotonic() + 150
        while True:
            try:
                lock.seek(0)
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
                break
            except OSError:
                if alive():
                    return
                if time.monotonic() >= deadline:
                    raise TimeoutError("Shared Serena startup lock timed out")
                time.sleep(.2)
        try:
            if alive():
                return
            # Never spawn another backend over an unhealthy recorded process.
            if PID_FILE.exists():
                previous = json.loads(PID_FILE.read_text(encoding="utf-8"))
                try:
                    process = psutil.Process(previous["pid"])
                    if abs(process.create_time() - previous["created"]) < .01:
                        raise RuntimeError("Recorded Serena backend still running but not ready")
                except psutil.NoSuchProcess:
                    pass
            args = sys.argv[1:]
            if not args or args[0] != "start-mcp-server" or "--transport" in args:
                raise ValueError("Expected configured Serena start-mcp-server arguments")
            command = [sys.executable, str(ROOT / "run-service.py"), *args,
                       "--transport", "streamable-http", "--host", "127.0.0.1", "--port", str(PORT)]
            environment = dict(os.environ)
            environment.setdefault("SERENA_HOME", str(ROOT / "state"))
            startup = subprocess.STARTUPINFO()
            startup.dwFlags |= subprocess.STARTF_USESHOWWINDOW
            startup.wShowWindow = 0
            with (ROOT / "shared-service.log").open("ab") as log:
                child = subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=log, stderr=log,
                    cwd=ROOT, env=environment, startupinfo=startup,
                    creationflags=subprocess.DETACHED_PROCESS | subprocess.CREATE_NEW_PROCESS_GROUP)
            process = psutil.Process(child.pid)
            state = {"pid": child.pid, "created": process.create_time(), "url": URL}
            PID_FILE.write_text(json.dumps(state), encoding="utf-8")
            while not alive():
                if child.poll() is not None:
                    raise RuntimeError("Shared Serena exited; see shared-service.log")
                if time.monotonic() >= deadline:
                    raise TimeoutError("Shared Serena startup timed out; see shared-service.log")
                time.sleep(.2)
        finally:
            lock.seek(0)
            msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)


async def relay():
    import anyio
    from mcp.client.streamable_http import streamable_http_client
    from mcp.server.stdio import stdio_server
    async with streamable_http_client(URL) as remote:
        async with stdio_server() as (local_read, local_write):
            async with anyio.create_task_group() as group:
                async def pump(source, destination):
                    try:
                        async for message in source:
                            if isinstance(message, Exception):
                                raise message
                            await destination.send(message)
                    finally:
                        group.cancel_scope.cancel()
                group.start_soon(pump, local_read, remote[1])
                group.start_soon(pump, remote[0], local_write)


if __name__ == "__main__":
    ensure_service()
    import anyio
    anyio.run(relay)
