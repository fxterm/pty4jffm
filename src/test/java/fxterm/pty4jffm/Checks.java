package fxterm.pty4jffm;

import module java.base;
import static fxterm.pty4jffm.Check.*;

final class Checks {
    private Checks() {}
    interface Body { void run() throws Exception; }

    static final String BASH = Optional.ofNullable(System.getenv("PTY4JFFM_BASH")).orElse("C:/Program Files/Git/bin/bash.exe");

    static boolean onPath(String exe) {
        return Stream.of(System.getenv("PATH").split(File.pathSeparator)).anyMatch(d -> Files.exists(Path.of(d, exe)));
    }

    static void exitCode() throws Exception {
        var p = start("cmd.exe", "/c", "exit 42");
        drain(p);
        check("exit code 42", p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 42, "got " + (p.isAlive() ? "still running" : p.exitValue()));
    }

    static void unicode() throws Exception {
        var p = start("cmd.exe", "/c", "chcp 65001 >nul & echo नमस्ते ✓ καλημέρα 日本");
        var out = drain(p);
        p.waitFor(10, TimeUnit.SECONDS);
        check("unicode echo", await(out, "नमस्ते ✓ καλημέρα 日本", 3000), "output: " + out);
    }

    static void interactiveExit() throws Exception {
        var p = start("cmd.exe");
        var out = drain(p);
        check("cmd prompt appears", await(out, ">", 5000), out.toString());
        type(p, "echo hello-from-pty\r");
        check("typed command runs", await(out, "hello-from-pty", 5000), out.toString());
        type(p, "exit 7\r");
        check("typed exit 7", p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 7, "alive=" + p.isAlive());
    }

    static void ctrlC() throws Exception {
        var p = start("cmd.exe");
        var out = drain(p);
        await(out, ">", 5000);
        type(p, "ping -t 127.0.0.1\r");
        check("ping runs", await(out, "Reply from", 8000), out.toString());
        type(p, "\u0003");
        check("Ctrl+C stops ping", await(out, "Control-C", 5000), out.substring(Math.max(0, out.length() - 400)));
        type(p, "echo after-ctrl-c\r");
        check("shell alive after Ctrl+C", await(out, "after-ctrl-c", 5000) && p.isAlive(), "");
        type(p, "exit\r");
        p.waitFor(10, TimeUnit.SECONDS);
    }

    static void resize() throws Exception {
        var p = start("powershell.exe", "-NoLogo", "-NoProfile");
        var out = drain(p);
        await(out, "PS ", 90000);
        p.setWinSize(new WinSize(97, 33));
        Thread.sleep(300);
        type(p, "Write-Output (\"size=\" + $Host.UI.RawUI.WindowSize.Width + \"x\" + $Host.UI.RawUI.WindowSize.Height)\r");
        check("resize seen by shell", await(out, "size=97x33", 60000), out.substring(Math.max(0, out.length() - 300)));
        type(p, "exit 3\r");
        check("powershell exit 3", p.waitFor(90, TimeUnit.SECONDS) && p.exitValue() == 3, "");
    }

    static void longOutput() throws Exception {
        var p = start("cmd.exe", "/c", "for /L %i in (1,1,20000) do @echo line-%i-abcdefghijklmnopqrstuvwxyz");
        var out = drain(p);
        var done = p.waitFor(60, TimeUnit.SECONDS);
        check("long output, 20000 lines", done && await(out, "line-20000-", 5000), "done=" + done + " chars=" + out.length());
    }

    static void powershell() throws Exception {
        var p = start("powershell.exe", "-NoProfile", "-Command", "Write-Output ps-ok; exit 5");
        var out = drain(p);
        check("powershell -Command", p.waitFor(90, TimeUnit.SECONDS) && p.exitValue() == 5 && await(out, "ps-ok", 2000), out.toString());
    }

    static void bash() throws Exception {
        if (!Files.exists(Path.of(BASH))) { System.out.println("SKIP bash, not at " + BASH); return; }
        var p = start(BASH, "--login", "-i");
        var out = drain(p);
        type(p, "echo bash-$((6*7)); tput cols\r");
        check("bash interactive", await(out, "bash-42", 15000), out.toString());
        type(p, "exit 9\r");
        check("bash exit 9", p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 9, "");
    }

    static void clink() throws Exception {
        if (!onPath("clink.bat")) { System.out.println("SKIP Clink, not installed"); return; }
        var p = start("cmd.exe", "/k", "clink inject --quiet");
        var out = drain(p);
        await(out, ">", 15000);
        Thread.sleep(1500);
        type(p, "echo clink-%COMSPEC:~-7%\r");
        check("cmd with Clink runs a line", await(out, "clink-cmd.exe", 10000), out.substring(Math.max(0, out.length() - 400)));
        type(p, "ping -t 127.0.0.1\r");
        await(out, "Reply from", 8000);
        type(p, "\u0003");
        check("Ctrl+C under Clink", await(out, "Control-C", 5000), "");
        type(p, "exit 4\r");
        check("Clink exit 4", p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 4, "");
    }

    /** The whole tree must go with the terminal: cmd running ping, then destroy. */
    static void teardown() throws Exception {
        var p = start("cmd.exe");
        var out = drain(p);
        await(out, ">", 5000);
        type(p, "ping -t 127.0.0.1\r");
        await(out, "Reply from", 8000);
        var tree = ProcessHandle.of(p.pid()).orElseThrow().descendants().toList();
        check("child found under cmd", tree.stream().anyMatch(h -> h.info().command().orElse("").toLowerCase().endsWith("ping.exe")), tree.toString());
        p.destroy();
        check("destroy ends shell", p.waitFor(5, TimeUnit.SECONDS), "");
        Thread.sleep(1000);
        var left = tree.stream().filter(ProcessHandle::isAlive).filter(h -> !h.info().command().orElse("").toLowerCase().endsWith("conhost.exe")).toList();
        check("no orphans after destroy", left.isEmpty(), left.stream().map(h -> h.pid() + " " + h.info().command().orElse("?")).toList().toString());
    }

    /** Shells started and ended, half of them never read (as a closed tab): after a warm-up round, two more rounds of
     *  50 must not keep raising the handle count (one handle per shell would add 50 a round). */
    static void leaks() throws Exception {
        fiftyShells();
        var before = handles();
        fiftyShells();
        fiftyShells();
        var after = handles();
        check("no handle leak over 100 shells, half never read", after - before < 30, "before=" + before + " after=" + after);
    }

    static void fiftyShells() throws Exception {
        for (var i = 0; i < 50; i++) {
            var p = start("cmd.exe", "/c", "echo x");
            if (i % 2 == 0) drain(p);
            p.waitFor(10, TimeUnit.SECONDS);
        }
        Thread.sleep(4500);
    }

    static int handles() throws Exception {
        var ps = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", "(Get-Process -Id " + ProcessHandle.current().pid() + ").HandleCount").start();
        return Integer.parseInt(new String(ps.getInputStream().readAllBytes()).trim());
    }
}
