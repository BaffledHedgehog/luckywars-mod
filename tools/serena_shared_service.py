"""Start the owned code-navigation service with low CPU and disk priority."""
import ctypes
import os

if os.name == 'nt':
    kernel = ctypes.WinDLL('kernel32', use_last_error=True)
    native = ctypes.WinDLL('ntdll')
    handle = ctypes.c_void_p
    kernel.GetCurrentProcess.restype = handle
    kernel.SetPriorityClass.argtypes = [handle, ctypes.c_ulong]
    native.NtSetInformationProcess.argtypes = [handle, ctypes.c_int, handle, ctypes.c_ulong]
    process = kernel.GetCurrentProcess()
    priority = ctypes.c_ulong(1)
    if not kernel.SetPriorityClass(process, 0x4000):
        raise ctypes.WinError(ctypes.get_last_error())
    if native.NtSetInformationProcess(process, 33, ctypes.byref(priority), 4) != 0:
        raise RuntimeError('Could not set low disk priority for the owned MCP service')

from serena.cli import top_level

top_level()
