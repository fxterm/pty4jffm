package fxterm.pty4jffm.win;

import module java.base;
import static fxterm.pty4jffm.win.kernel32.Kernel32.*;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Blocking streams over the two pipes of a pseudo console, through ReadFile and WriteFile. A handle is closed only
 *  under this object's lock and never while a call on it is in progress, so no call can land on a reused handle: the
 *  output pipe by the reader at its end, or by {@link #closeOutputWhenIdle()} once nobody reads any more (a terminal
 *  widget stops reading when its tab closes); the input pipe by {@link #closeInput()} when the console closes. */
final class HandleStreams {
    final MemorySegment fromConsole, toConsole;
    boolean outputClosed, inputClosed, reading, closeAfterRead;

    HandleStreams(MemorySegment fromConsole, MemorySegment toConsole) { this.fromConsole = fromConsole; this.toConsole = toConsole; }

    synchronized void closeOutput() { if (!outputClosed) { outputClosed = true; CloseHandle(fromConsole); } }

    synchronized void closeOutputWhenIdle() { if (reading) closeAfterRead = true; else closeOutput(); }

    synchronized void closeInput() { if (!inputClosed) { inputClosed = true; CloseHandle(toConsole); } }

    synchronized boolean beginRead() { if (outputClosed) return false; reading = true; return true; }

    synchronized void endRead(boolean end) { reading = false; if (end || closeAfterRead) closeOutput(); }

    InputStream in() {
        return new InputStream() {
            final Arena arena = Arena.ofAuto();
            final MemorySegment buf = arena.allocate(64 * 1024), count = arena.allocate(JAVA_INT);
            boolean eof;

            @Override public int read() throws IOException {
                var one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override public synchronized int read(byte[] b, int off, int len) {
                if (eof) return -1;
                if (len == 0) return 0;
                if (!beginRead()) { eof = true; return -1; }
                var ok = ReadFile(fromConsole, buf, (int) Math.min(len, buf.byteSize()), count, MemorySegment.NULL);
                var n = ok == 0 ? 0 : count.get(JAVA_INT, 0);
                endRead(n == 0);
                if (n == 0) { eof = true; return -1; }
                MemorySegment.copy(buf, ValueLayout.JAVA_BYTE, 0, b, off, n);
                return n;
            }
        };
    }

    OutputStream out() {
        return new OutputStream() {
            final Arena arena = Arena.ofAuto();
            final MemorySegment buf = arena.allocate(64 * 1024), count = arena.allocate(JAVA_INT);

            @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

            @Override public void write(byte[] b, int off, int len) throws IOException {
                synchronized (HandleStreams.this) {
                    while (len > 0) {
                        if (inputClosed) throw new IOException("the terminal is closed");
                        var n = (int) Math.min(len, buf.byteSize());
                        MemorySegment.copy(b, off, buf, ValueLayout.JAVA_BYTE, 0, n);
                        var done = 0;
                        while (done < n) {
                            if (WriteFile(toConsole, buf.asSlice(done), n - done, count, MemorySegment.NULL) == 0)
                                throw new IOException("the terminal's input pipe is closed");
                            done += count.get(JAVA_INT, 0);
                        }
                        off += n; len -= n;
                    }
                }
            }
        };
    }
}
