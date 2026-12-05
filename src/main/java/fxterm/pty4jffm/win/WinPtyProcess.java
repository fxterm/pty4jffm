package fxterm.pty4jffm.win;

import module java.base;
import fxterm.pty4jffm.*;
import fxterm.pty4jffm.win.kernel32.*;
import static fxterm.pty4jffm.win.kernel32.Kernel32.*;
import static java.lang.foreign.ValueLayout.*;

/** A process on a ConPTY. Closing the pseudo console ends every program attached to it, and only then does the
 *  output pipe reach its end, so a watcher closes it as soon as the process exits. */
public final class WinPtyProcess extends PtyProcess {
    final MemorySegment hPC, hProcess;
    final HandleStreams pipes;
    final long pid;
    final InputStream in;
    final OutputStream out;
    final CompletableFuture<Integer> exit = new CompletableFuture<>();
    volatile WinSize size;
    boolean consoleClosed;

    WinPtyProcess(MemorySegment hPC, MemorySegment hProcess, long pid, MemorySegment toConsole, MemorySegment fromConsole, WinSize size) {
        this.hPC = hPC; this.hProcess = hProcess; this.pid = pid; this.size = size;
        pipes = new HandleStreams(fromConsole, toConsole);
        in = pipes.in();
        out = pipes.out();
        Thread.ofPlatform().daemon().name("pty4jffm-wait-" + pid).start(this::watch);
    }

    public static WinPtyProcess start(List<String> argv, Map<String, String> env, String dir, WinSize size) throws IOException {
        return WinSpawn.spawn(argv, env, dir, size);
    }

    void watch() {
        WaitForSingleObject(hProcess, INFINITE());
        try (var a = Arena.ofConfined()) {
            var code = a.allocate(JAVA_INT);
            GetExitCodeProcess(hProcess, code);
            closeConsole();
            synchronized (exit) { exit.complete(code.get(JAVA_INT, 0)); CloseHandle(hProcess); }
        }
        try { Thread.sleep(3_000); } catch (InterruptedException ignored) {}
        pipes.closeOutputWhenIdle();
    }

    synchronized void closeConsole() {
        if (consoleClosed) return;
        consoleClosed = true;
        ClosePseudoConsole(hPC);
        pipes.closeInput();
    }

    @Override public OutputStream getOutputStream() { return out; }
    @Override public InputStream getInputStream() { return in; }
    @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
    @Override public long pid() { return pid; }
    @Override public boolean isAlive() { return !exit.isDone(); }
    @Override public CompletableFuture<Process> onExit() { return exit.thenApply(c -> this); }

    @Override public int waitFor() throws InterruptedException {
        try { return exit.get(); } catch (ExecutionException e) { throw new IllegalStateException(e.getCause()); }
    }

    @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
        try { exit.get(timeout, unit); return true; }
        catch (TimeoutException e) { return false; }
        catch (ExecutionException e) { throw new IllegalStateException(e.getCause()); }
    }

    @Override public int exitValue() {
        if (!exit.isDone()) throw new IllegalThreadStateException("process " + pid + " has not exited");
        return exit.join();
    }

    /** Closing the console sends every attached program CTRL_CLOSE, as closing a console window does; one that has
     *  not gone after two seconds is terminated. */
    @Override public void destroy() {
        if (!isAlive()) return;
        Thread.ofPlatform().daemon().start(() -> {
            closeConsole();
            try { if (!waitFor(2, TimeUnit.SECONDS)) destroyForcibly(); } catch (InterruptedException ignored) {}
        });
    }

    @Override public Process destroyForcibly() {
        synchronized (exit) { if (isAlive()) TerminateProcess(hProcess, 1); }
        return this;
    }

    @Override public synchronized void setWinSize(WinSize s) {
        if (consoleClosed) return;
        try (var a = Arena.ofConfined()) {
            ResizePseudoConsole(hPC, WinSpawn.coord(a, s));
            size = s;
        }
    }

    @Override public WinSize getWinSize() { return size; }
}
