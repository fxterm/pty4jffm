package fxterm.pty4jffm.unix;

import module java.base;

/** Blocking streams over the pty master. The fd is closed by the reader when it reaches the end, or after the process
 *  has ended by {@link #closeWhenIdle()} when nobody reads any more (a terminal widget stops reading when its tab
 *  closes). Every close happens under the lock the writer takes and never while a read is inside the syscall, so no
 *  read or write can land on a reused fd number. */
final class FdStreams {
    final Posix posix;
    final int fd;
    boolean closed, reading, closeAfterRead;

    FdStreams(Posix posix, int fd) { this.posix = posix; this.fd = fd; }

    synchronized void closeFd() { if (!closed) { closed = true; posix.close(fd); } }

    synchronized void closeWhenIdle() { if (reading) closeAfterRead = true; else closeFd(); }

    synchronized boolean beginRead() { if (closed) return false; reading = true; return true; }

    synchronized void endRead(boolean end) { reading = false; if (end || closeAfterRead) closeFd(); }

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
                if (!beginRead()) { eof = true; return -1; }
                var n = (int) posix.read(fd, buf, Math.min(len, buf.byteSize()));
                endRead(n <= 0);
                if (n <= 0) { eof = true; return -1; }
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
