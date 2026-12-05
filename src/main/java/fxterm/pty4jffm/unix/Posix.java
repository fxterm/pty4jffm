package fxterm.pty4jffm.unix;

import module java.base;

/** The libc calls a pty needs, one implementation per OS over that OS's own jextract bindings. */
public interface Posix {
    /** A new pty master, already granted and unlocked, with close-on-exec. */
    int openMaster() throws IOException;
    String slaveName(int master) throws IOException;
    void setWinSize(int fd, int columns, int rows);
    long read(int fd, MemorySegment buf, long n);
    long write(int fd, MemorySegment buf, long n);
    int close(int fd);
    int kill(int pid, int sig);
    /** Blocks until the child ends, then answers its raw wait status (or -1). */
    int waitpid(int pid);
    /** Starts argv[0] (searched on PATH) in a new session, the slave as its controlling terminal and stdin/out/err. */
    int spawn(List<String> argv, Map<String, String> env, String dir, String slave, int master) throws IOException;
    int sighup();
    int sigkill();
}
