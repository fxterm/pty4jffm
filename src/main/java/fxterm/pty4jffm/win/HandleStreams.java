package fxterm.pty4jffm.win;

import module java.base;
import static fxterm.pty4jffm.win.kernel32.Kernel32.*;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Blocking streams over a pipe handle, through ReadFile and WriteFile. */
final class HandleStreams {
    private HandleStreams() {}

    static InputStream in(MemorySegment handle) {
        return new InputStream() {
            final Arena arena = Arena.ofAuto();
            final MemorySegment buf = arena.allocate(64 * 1024), count = arena.allocate(JAVA_INT);
            volatile boolean eof;

            @Override public int read() throws IOException {
                var one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override public synchronized int read(byte[] b, int off, int len) {
                if (eof) return -1;
                if (len == 0) return 0;
                var ok = ReadFile(handle, buf, (int) Math.min(len, buf.byteSize()), count, MemorySegment.NULL);
                var n = count.get(JAVA_INT, 0);
                if (ok == 0 || n == 0) { eof = true; CloseHandle(handle); return -1; }
                MemorySegment.copy(buf, ValueLayout.JAVA_BYTE, 0, b, off, n);
                return n;
            }
        };
    }

    static OutputStream out(MemorySegment handle) {
        return new OutputStream() {
            final Arena arena = Arena.ofAuto();
            final MemorySegment buf = arena.allocate(64 * 1024), count = arena.allocate(JAVA_INT);

            @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

            @Override public synchronized void write(byte[] b, int off, int len) throws IOException {
                while (len > 0) {
                    var n = (int) Math.min(len, buf.byteSize());
                    MemorySegment.copy(b, off, buf, ValueLayout.JAVA_BYTE, 0, n);
                    var done = 0;
                    while (done < n) {
                        if (WriteFile(handle, buf.asSlice(done), n - done, count, MemorySegment.NULL) == 0)
                            throw new IOException("the terminal's input pipe is closed");
                        done += count.get(JAVA_INT, 0);
                    }
                    off += n; len -= n;
                }
            }
        };
    }
}
