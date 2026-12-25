"""Local migration and two-session semantic regression check, no user JVMs."""
import json
import os
from pathlib import Path
import re
import sys
import time

import anyio
import psutil
from mcp.client import ClientSession
from mcp.client.stdio import StdioServerParameters, stdio_client

ROOT = Path(os.environ.get("SERENA_LAUNCHER_HOME", str(Path.home() / ".codex/mcp/serena")))
ARGS = [str(ROOT / "run-low-priority.py"), "start-mcp-server", "--context", "codex", "--project",
    "C:/Users/daeris/Desktop/SKyWARS2/luckywars-mod", "--agent-interface", "tools",
    "--enable-web-dashboard", "false", "--open-web-dashboard", "false", "--enable-gui-log-window", "false", "--log-level", "WARNING"]


def consolidate():
    matches = []
    for process in psutil.process_iter(["pid", "name", "cmdline", "ppid"]):
        command = process.info["cmdline"] or []
        if process.info["name"].lower() not in ("python.exe", "pythonw.exe"):
            continue
        if str(ROOT / "run-low-priority.py").replace("\\", "/") not in [s.replace("\\", "/") for s in command]:
            continue
        if "start-mcp-server" not in command:
            continue
        matches.append(process)
    ids = {p.pid for p in matches}
    roots = [p for p in matches if p.ppid() not in ids]
    for root in roots:
        tree = root.children(recursive=True) + [root]
        if any(p.name().lower() not in {"python.exe", "pythonw.exe", "java.exe", "cmd.exe", "conhost.exe"} for p in tree):
            raise RuntimeError("Unexpected descendant; migration stopped")
        print("Stopping confirmed legacy Serena tree", root.pid, "descendants", [p.pid for p in tree], flush=True)
        for process in reversed(tree[:-1]):
            try:
                process.terminate()
            except psutil.NoSuchProcess:
                pass
        try:
            root.terminate()
        except psutil.NoSuchProcess:
            pass
        psutil.wait_procs(tree, timeout=4)


async def check():
    parameters = StdioServerParameters(command=sys.executable, args=ARGS,
        env={"SERENA_HOME": str(ROOT / "state"), "JAVA_TOOL_OPTIONS": "-Dlombok.disable=true"})
    async with stdio_client(parameters) as first:
        async with ClientSession(first[0], first[1]) as a:
            initialized = await a.initialize()
            tools = await a.list_tools()
            assert "find_symbol" in {t.name for t in tools.tools}
            async with stdio_client(parameters) as second:
                async with ClientSession(second[0], second[1]) as b:
                    await b.initialize()
                    other = await b.list_tools()
                    assert {t.name for t in tools.tools} == {t.name for t in other.tools}
                    results = []
                    async def lookup(session):
                        response = await session.call_tool("find_symbol", {
                            "name_path_pattern": "SantofactMath/quality", "include_body": False,
                            "relative_path": "src/main/java/me/skywars2/game/skills/levelups/SantofactMath.java"})
                        assert not response.is_error, response
                        assert "SantofactMath" in str(response.content), response
                        results.append(True)
                    async with anyio.create_task_group() as group:
                        group.start_soon(lookup, a)
                        group.start_soon(lookup, b)
                    assert len(results) == 2
                    print("PASS two simultaneous stdio connections, identical tool lists, native Java symbol lookup in both", flush=True)
            # Closing the second session must not tear down the shared backend.
            assert not (await a.call_tool("find_symbol", {"name_path_pattern": "SantofactMath",
                "relative_path": "src/main/java/me/skywars2/game/skills/levelups/SantofactMath.java"})).is_error
    print("PASS connection close preserves backend; service", (ROOT / "shared-service.json").read_text(), flush=True)


if __name__ == "__main__":
    if "--consolidate" in sys.argv:
        consolidate()
    anyio.run(check)
