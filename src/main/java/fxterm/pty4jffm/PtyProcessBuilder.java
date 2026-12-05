package fxterm.pty4jffm;

import module java.base;
import fxterm.pty4jffm.win.WinPtyProcess;
import fxterm.pty4jffm.unix.UnixPtyProcess;
import fxterm.pty4jffm.unix.linux.LinuxPosix;
import fxterm.pty4jffm.unix.mac.MacPosix;

/** Same setters as pty4j's builder, so a switch is a change of imports. */
public final class PtyProcessBuilder {
    String[] command;
    Map<String, String> environment = System.getenv();
    String directory = System.getProperty("user.dir");
    int columns = 80, rows = 25;

    public PtyProcessBuilder() {}
    public PtyProcessBuilder(String[] command) { this.command = command; }

    public PtyProcessBuilder setCommand(String[] command) { this.command = command; return this; }
    public PtyProcessBuilder setEnvironment(Map<String, String> environment) { this.environment = environment; return this; }
    public PtyProcessBuilder setDirectory(String directory) { this.directory = directory; return this; }
    public PtyProcessBuilder setInitialColumns(Integer columns) { if (columns != null) this.columns = columns; return this; }
    public PtyProcessBuilder setInitialRows(Integer rows) { if (rows != null) this.rows = rows; return this; }
    /** Accepted for pty4j compatibility; there is only ConPTY on Windows and nothing else to choose. */
    public PtyProcessBuilder setConsole(boolean console) { return this; }
    public PtyProcessBuilder setUseWinConPty(boolean use) { return this; }

    public PtyProcess start() throws IOException {
        if (command == null || command.length == 0) throw new IOException("no command");
        var argv = List.of(command);
        var size = new WinSize(columns, rows);
        var os = System.getProperty("os.name");
        if (os.startsWith("Windows")) return WinPtyProcess.start(argv, environment, directory, size);
        if (os.equals("Linux")) return UnixPtyProcess.start(new LinuxPosix(), argv, environment, directory, size);
        if (os.startsWith("Mac")) return UnixPtyProcess.start(new MacPosix(), argv, environment, directory, size);
        throw new IOException("pty4jffm: no pty for " + os);
    }
}
