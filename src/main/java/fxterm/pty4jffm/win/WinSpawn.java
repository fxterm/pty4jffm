package fxterm.pty4jffm.win;

import module java.base;
import fxterm.pty4jffm.WinSize;
import fxterm.pty4jffm.win.kernel32.*;
import static fxterm.pty4jffm.win.kernel32.Kernel32.*;
import static java.lang.foreign.ValueLayout.*;

/** The ConPTY start sequence: two pipes, the pseudo console, an attribute list naming it, CreateProcessW. */
final class WinSpawn {
    private WinSpawn() {}

    static MemorySegment coord(SegmentAllocator a, WinSize s) {
        var c = _COORD.allocate(a);
        _COORD.X(c, (short) s.columns());
        _COORD.Y(c, (short) s.rows());
        return c;
    }

    static WinPtyProcess spawn(List<String> argv, Map<String, String> env, String dir, WinSize size) throws IOException {
        try (var a = Arena.ofConfined()) {
            SetConsoleCtrlHandler(MemorySegment.NULL, 0);
            var p = a.allocate(ADDRESS, 4);
            check(CreatePipe(p.asSlice(0), p.asSlice(8), MemorySegment.NULL, 0) != 0, "CreatePipe");
            check(CreatePipe(p.asSlice(16), p.asSlice(24), MemorySegment.NULL, 0) != 0, "CreatePipe");
            MemorySegment consoleIn = p.getAtIndex(ADDRESS, 0), toConsole = p.getAtIndex(ADDRESS, 1),
                    fromConsole = p.getAtIndex(ADDRESS, 2), consoleOut = p.getAtIndex(ADDRESS, 3);
            var phPC = a.allocate(ADDRESS);
            var hr = CreatePseudoConsole(coord(a, size), consoleIn, consoleOut, 0, phPC);
            CloseHandle(consoleIn);
            CloseHandle(consoleOut);
            if (hr != 0) {
                CloseHandle(toConsole); CloseHandle(fromConsole);
                throw new IOException("CreatePseudoConsole failed, HRESULT 0x" + Integer.toHexString(hr));
            }
            var hPC = phPC.get(ADDRESS, 0);
            try {
                var pi = createProcess(a, argv, env, dir, hPC);
                CloseHandle(_PROCESS_INFORMATION.hThread(pi));
                return new WinPtyProcess(hPC, _PROCESS_INFORMATION.hProcess(pi), _PROCESS_INFORMATION.dwProcessId(pi) & 0xffffffffL,
                        toConsole, fromConsole, size);
            } catch (IOException e) {
                ClosePseudoConsole(hPC); CloseHandle(toConsole); CloseHandle(fromConsole);
                throw e;
            }
        }
    }

    static MemorySegment createProcess(Arena a, List<String> argv, Map<String, String> env, String dir, MemorySegment hPC) throws IOException {
        var listSize = a.allocate(JAVA_LONG);
        InitializeProcThreadAttributeList(MemorySegment.NULL, 1, 0, listSize);
        var list = a.allocate(listSize.get(JAVA_LONG, 0), 8);
        check(InitializeProcThreadAttributeList(list, 1, 0, listSize) != 0, "InitializeProcThreadAttributeList");
        try {
            check(UpdateProcThreadAttribute(list, 0, PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE(), hPC, ADDRESS.byteSize(),
                    MemorySegment.NULL, MemorySegment.NULL) != 0, "UpdateProcThreadAttribute");
            var si = _STARTUPINFOEXW.allocate(a);
            var inner = _STARTUPINFOEXW.StartupInfo(si);
            _STARTUPINFOW.cb(inner, (int) _STARTUPINFOEXW.sizeof());
            _STARTUPINFOW.dwFlags(inner, STARTF_USESTDHANDLES());
            _STARTUPINFOEXW.lpAttributeList(si, list);
            var pi = _PROCESS_INFORMATION.allocate(a);
            var utf16 = StandardCharsets.UTF_16LE;
            var state = WinError.newState(a);
            var ok = WinError.createProcess(state, MemorySegment.NULL, a.allocateFrom(WinArgs.commandLine(argv), utf16), MemorySegment.NULL,
                    MemorySegment.NULL, 0, EXTENDED_STARTUPINFO_PRESENT() | CREATE_UNICODE_ENVIRONMENT(),
                    a.allocateFrom(WinArgs.environmentBlock(env), utf16), a.allocateFrom(dir, utf16), si, pi);
            if (ok == 0) throw new IOException("Cannot run program \"" + argv.getFirst() + "\" (in directory \"" + dir + "\"): " + WinError.text(WinError.lastError(state)));
            return pi;
        } finally {
            DeleteProcThreadAttributeList(list);
        }
    }

    static void check(boolean ok, String call) throws IOException {
        if (!ok) throw new IOException(call + " failed");
    }
}
