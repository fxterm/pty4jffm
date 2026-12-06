package fxterm.pty4jffm.win;

import module java.base;
import static fxterm.pty4jffm.win.kernel32.Kernel32.*;
import static java.lang.foreign.ValueLayout.*;

/** Why a Windows call failed. GetLastError is read in the same native call that failed (FFM's captured call state),
 *  because the JVM may run Windows code of its own between two calls and overwrite it. The call is made through
 *  jextract's own descriptor and address for CreateProcessW, so no signature is typed by hand. */
public final class WinError {
    private WinError() {}

    public static final Linker.Option CAPTURE = Linker.Option.captureCallState("GetLastError");
    static final MethodHandle CREATE_PROCESS = Linker.nativeLinker().downcallHandle(CreateProcessW$address(), CreateProcessW$descriptor(), CAPTURE);
    static final long LAST_ERROR = Linker.Option.captureStateLayout().byteOffset(MemoryLayout.PathElement.groupElement("GetLastError"));

    static MemorySegment newState(Arena a) { return a.allocate(Linker.Option.captureStateLayout()); }

    /** CreateProcessW, with the error code left in {@code state} when it returns 0. */
    static int createProcess(MemorySegment state, MemorySegment app, MemorySegment cmd, MemorySegment procAttrs, MemorySegment threadAttrs,
                             int inherit, int flags, MemorySegment env, MemorySegment dir, MemorySegment startup, MemorySegment info) {
        try {
            return (int) CREATE_PROCESS.invoke(state, app, cmd, procAttrs, threadAttrs, inherit, flags, env, dir, startup, info);
        } catch (Throwable t) {
            throw new IllegalStateException("CreateProcessW", t);
        }
    }

    static int lastError(MemorySegment state) { return state.get(JAVA_INT, LAST_ERROR); }

    /** "error 2: The system cannot find the file specified." */
    public static String text(int code) {
        try (var a = Arena.ofConfined()) {
            var buf = a.allocate(JAVA_CHAR, 512);
            var n = FormatMessageW(FORMAT_MESSAGE_FROM_SYSTEM() | FORMAT_MESSAGE_IGNORE_INSERTS(), MemorySegment.NULL, code, 0, buf, 512, MemorySegment.NULL);
            var msg = n == 0 ? "" : new String(buf.toArray(JAVA_CHAR), 0, n).strip();
            return "error " + code + (msg.isEmpty() ? "" : ": " + msg);
        }
    }
}
