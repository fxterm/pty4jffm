package fxterm.pty4jffm.unix.mac;

import module java.base;
import fxterm.pty4jffm.unix.*;
import fxterm.pty4jffm.unix.mac.libc.*;
import static fxterm.pty4jffm.unix.mac.libc.Libc.*;
import static java.lang.foreign.ValueLayout.*;

/** Posix over the macOS libc. The spawn attribute types are opaque pointers here and sigset_t is an int, so their
 *  storage comes from Libc's own layouts. Whether opening the slave in the new session makes it the controlling
 *  terminal is what the self-test's job-control check proves. */
public final class MacPosix implements Posix {
    static final ioctl SET_WINSIZE = ioctl.makeInvoker(ADDRESS);

    public static FunctionDescriptor winSizeDescriptor() { return SET_WINSIZE.descriptor(); }

    @Override public int openMaster() throws IOException {
        var fd = posix_openpt(O_RDWR() | O_NOCTTY());
        if (fd < 0 || grantpt(fd) != 0 || unlockpt(fd) != 0) throw new IOException("could not open a pty");
        return fd;
    }

    @Override public String slaveName(int master) throws IOException {
        try (var a = Arena.ofConfined()) {
            var buf = a.allocate(256);
            if (ptsname_r(master, buf, buf.byteSize()) != 0) throw new IOException("ptsname_r failed");
            return buf.getString(0);
        }
    }

    @Override public void setWinSize(int fd, int columns, int rows) {
        try (var a = Arena.ofConfined()) {
            var ws = winsize.allocate(a);
            winsize.ws_col(ws, (short) columns);
            winsize.ws_row(ws, (short) rows);
            SET_WINSIZE.apply(fd, TIOCSWINSZ(), ws);
        }
    }

    @Override public long read(int fd, MemorySegment buf, long n) { return Libc.read(fd, buf, n); }
    @Override public long write(int fd, MemorySegment buf, long n) { return Libc.write(fd, buf, n); }
    @Override public int close(int fd) { return Libc.close(fd); }
    @Override public int kill(int pid, int sig) { return Libc.kill(pid, sig); }
    @Override public int sighup() { return SIGHUP(); }
    @Override public int sigkill() { return SIGKILL(); }

    @Override public int waitpid(int pid) {
        try (var a = Arena.ofConfined()) {
            var status = a.allocate(JAVA_INT);
            return Libc.waitpid(pid, status, 0) == pid ? status.get(JAVA_INT, 0) : -1;
        }
    }

    /** The master is passed to the child only by inheritance, so it is closed there by a file action. */
    @Override public int spawn(List<String> argv, Map<String, String> env, String dir, String slave, int master) throws IOException {
        try (var a = Arena.ofConfined()) {
            var attr = a.allocate(Libc.posix_spawnattr_t);
            var actions = a.allocate(Libc.posix_spawn_file_actions_t);
            var signals = a.allocate(Libc.sigset_t);
            posix_spawnattr_init(attr);
            posix_spawn_file_actions_init(actions);
            try {
                posix_spawnattr_setflags(attr, (short) (POSIX_SPAWN_SETSID() | POSIX_SPAWN_SETSIGMASK() | POSIX_SPAWN_SETSIGDEF()));
                sigemptyset(signals);
                posix_spawnattr_setsigmask(attr, signals);
                sigfillset(signals);
                sigdelset(signals, SIGKILL());
                sigdelset(signals, SIGSTOP());
                posix_spawnattr_setsigdefault(attr, signals);
                posix_spawn_file_actions_addchdir_np(actions, a.allocateFrom(dir));
                posix_spawn_file_actions_addopen(actions, 0, a.allocateFrom(slave), O_RDWR(), (short) 0);
                posix_spawn_file_actions_adddup2(actions, 0, 1);
                posix_spawn_file_actions_adddup2(actions, 0, 2);
                posix_spawn_file_actions_addclose(actions, master);
                var pid = a.allocate(JAVA_INT);
                var rc = posix_spawnp(pid, a.allocateFrom(argv.getFirst()), actions, attr, CStrings.array(a, argv), CStrings.array(a, CStrings.env(env)));
                if (rc != 0) throw new IOException("Cannot run program \"" + argv.getFirst() + "\" (in directory \"" + dir + "\"): error " + rc + ": " + Libc.strerror(rc).reinterpret(256).getString(0));
                return pid.get(JAVA_INT, 0);
            } finally {
                posix_spawn_file_actions_destroy(actions);
                posix_spawnattr_destroy(attr);
            }
        }
    }
}
