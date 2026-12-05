package fxterm.pty4jffm.unix;

import module java.base;

/** Blocking streams over the pty master. The fd is closed by the reader when it reaches the end, under the same lock
 *  the writer takes, so a write can never land on a reused fd number. */
final class FdStreams {
    final Posix posix;
    final int fd;
    boolean closed;

    FdStreams(Posix posix, int fd) { this.posix = posix; this.fd = fd; }

    synchronized void closeFd() { if (!closed) { closed = true; posix.close(fd); } }

    InputStream in() {
        return new InputStream() {
            final MemorySegment buf = Arena.ofAuto().allocate(64 * 1024);
            boolean eof;

            @Override public int read() throws IOException {
                var one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override public synchronized int read(byte[] b, int off, int len) {
                if (eof) return -1;
                if (len == 0) return 0;
                var n = (int) posix.read(fd, buf, Math.min(len, buf.byteSize()));
                if (n <= 0) { eof = true; closeFd(); return -1; }
                MemorySegment.copy(buf, ValueLayout.JAVA_BYTE, 0, b, off, n);
                return n;
            }
        };
    }

    OutputStream out() {
        return new OutputStream() {
            final MemorySegment buf = Arena.ofAuto().allocate(64 * 1024);

            @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

            @Override public void write(byte[] b, int off, int len) throws IOException {
                synchronized (FdStreams.this) {
                    while (len > 0) {
                        if (closed) throw new IOException("the terminal is closed");
                        var n = (int) Math.min(len, buf.byteSize());
                        MemorySegment.copy(b, off, buf, ValueLayout.JAVA_BYTE, 0, n);
                        var done = 0;
                        while (done < n) {
                            var w = posix.write(fd, buf.asSlice(done), n - done);
                            if (w <= 0) throw new IOException("write to the terminal failed");
                            done += (int) w;
                        }
                        off += n; len -= n;
                    }
                }
            }
        };
    }
}
