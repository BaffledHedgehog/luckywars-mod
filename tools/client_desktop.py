"""Launch an owned graphical fixture on desktop 2 without selecting that desktop.

Tool-only dependency: pyvda==0.6.0, installed under
%LOCALAPPDATA%/LuckyWars/tools/client-desktop, outside the server/client JARs.
"""
from __future__ import annotations

import os
from pathlib import Path
import subprocess
import sys
import time


def launch_on_second_desktop(command, *, placement_timeout=90, **kwargs):
    dependency = Path(os.environ['LOCALAPPDATA']) / 'LuckyWars/tools/client-desktop'
    sys.path.insert(0, str(dependency))
    import pyvda
    from comtypes import COMError
    import win32con
    import win32gui
    import win32process

    desktops = pyvda.get_virtual_desktops()
    if len(desktops) < 2:
        raise RuntimeError('Client fixture requires an existing Windows desktop 2')
    target = desktops[1]
    before = str(pyvda.VirtualDesktop.current().id)
    startup = kwargs.pop('startupinfo', None) or subprocess.STARTUPINFO()
    startup.dwFlags |= subprocess.STARTF_USESHOWWINDOW
    startup.wShowWindow = win32con.SW_HIDE
    # SDL may raise the game after the initial hidden Win32 startup. Suppress
    # both requests for this child only, including during resource reloads.
    env = dict(kwargs.get('env') or os.environ)
    env.update(SDL_WINDOW_ACTIVATE_WHEN_SHOWN='0', SDL_WINDOW_ACTIVATE_WHEN_RAISED='0')
    kwargs['env'] = env
    process = subprocess.Popen(command, startupinfo=startup, **kwargs)
    deadline = time.monotonic() + placement_timeout
    relocated = {}
    try:
        import ctypes
        native = ctypes.WinDLL('ntdll')
        native.NtSetInformationProcess.argtypes = [ctypes.c_void_p, ctypes.c_int,
                ctypes.c_void_p, ctypes.c_ulong]
        priority = ctypes.c_ulong(1)
        if native.NtSetInformationProcess(ctypes.c_void_p(int(process._handle)),
                33, ctypes.byref(priority), 4) != 0:
            raise RuntimeError('Could not set low disk priority before client startup')
        while process.poll() is None and time.monotonic() < deadline:
            windows = []

            def collect(hwnd, _):
                if win32process.GetWindowThreadProcessId(hwnd)[1] != process.pid:
                    return
                # 26.3 uses SDL; ignore its tiny hidden auxiliary windows.
                rect = win32gui.GetWindowRect(hwnd)
                kind = win32gui.GetClassName(hwnd)
                # Windows can report a 960 px fixture as 640 logical px at 150%
                # scaling. SDL's auxiliary windows here are under 300 px wide.
                minimum_width = 600 if kind == 'SDL_app' else 300
                if (kind in {'SDL_app', 'GLFW30', 'TkTopLevel'}
                        and rect[2] - rect[0] >= minimum_width and rect[3] - rect[1] >= 200):
                    windows.append(hwnd)

            win32gui.EnumWindows(collect, None)
            for hwnd in windows:
                if hwnd not in relocated:
                    relocated[hwnd] = win32gui.GetWindowRect(hwnd)
                # Moving a foreground window can make Windows follow it. Hide it
                # before changing its desktop, and never activate it afterwards.
                win32gui.ShowWindow(hwnd, win32con.SW_HIDE)
                if win32gui.GetForegroundWindow() == hwnd:
                    win32gui.ShowWindow(hwnd, win32con.SW_MINIMIZE)
                    continue
                # GLFW creates its window before showing it. Keep even the first
                # shown frame off-screen until the shell has registered its view.
                win32gui.SetWindowLong(hwnd, win32con.GWL_EXSTYLE,
                        win32gui.GetWindowLong(hwnd, win32con.GWL_EXSTYLE)
                        | win32con.WS_EX_NOACTIVATE | win32con.WS_EX_APPWINDOW)
                flags = win32con.SWP_NOSIZE | win32con.SWP_NOZORDER | win32con.SWP_NOACTIVATE
                win32gui.SetWindowPos(hwnd, 0, -32000, -32000, 0, 0, flags)
                win32gui.ShowWindow(hwnd, win32con.SW_SHOWNOACTIVATE)
                # Explorer registers the off-screen window asynchronously. Hiding
                # it again every 20 ms can starve registration under memory pressure.
                time.sleep(.15)
                if not win32gui.IsWindow(hwnd) or win32process.GetWindowThreadProcessId(hwnd)[1] != process.pid:
                    continue
                try:
                    view = pyvda.AppView(hwnd=hwnd)
                    win32gui.ShowWindow(hwnd, win32con.SW_HIDE)
                    if win32gui.GetForegroundWindow() == hwnd:
                        continue
                    view.move(target)
                    # The shell can expose the new view before assigning its
                    # desktop ID. Treat that short registration gap as pending;
                    # constructing VirtualDesktop(None) raises a generic error.
                    desktop_id = view.desktop_id
                    if desktop_id is None or str(desktop_id) != str(target.id):
                        continue
                except (OSError, COMError):
                    continue
                left, top, _, _ = relocated[hwnd]
                win32gui.SetWindowPos(hwnd, 0, max(0, left), max(0, top), 0, 0, flags)
                win32gui.ShowWindow(hwnd, win32con.SW_SHOWNOACTIVATE)
                # SDL may recreate the shell view on show. Confirm the visible
                # view belongs to the same PID and desktop before returning.
                try:
                    time.sleep(.15)
                    if (win32process.GetWindowThreadProcessId(hwnd)[1] != process.pid
                            or str(pyvda.AppView(hwnd=hwnd).desktop_id) != str(target.id)):
                        continue
                except (OSError, COMError):
                    continue
                process.desktop_placement = {'pid': process.pid, 'hwnd': hwnd,
                        'desktop': 2, 'verifiedDesktopId': str(target.id),
                        'activeBefore': before,
                        'activeAfter': str(pyvda.VirtualDesktop.current().id)}
                return process
            time.sleep(.02)
        raise RuntimeError('Owned client window did not appear on desktop 2')
    except BaseException:
        # Never leave a failed fixture window on the user's current desktop.
        for hwnd in relocated:
            if win32gui.IsWindow(hwnd):
                win32gui.PostMessage(hwnd, win32con.WM_CLOSE, 0, 0)
        if process.poll() is None:
            process.terminate()
            process.wait(timeout=15)
        raise
