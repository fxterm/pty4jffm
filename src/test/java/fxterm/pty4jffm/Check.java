package fxterm.pty4jffm;

import module java.base;

/** Runs real shells on a ConPTY and checks what the terminal stack needs. Prints PASS or FAIL per check. */
public class Check {
    static int failed;

    static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  " + detail));
        if (!ok) failed++;
    }

    static PtyProcess start(String... cmd) throws IOException {
        return new PtyProcessBuilder(cmd).setInitialColumns(120).setInitialRows(30).start();
    }

    /** Collects output on a thread so the pipe never fills. */
    static StringBuffer drain(PtyProcess p) {
        var sb = new StringBuffer();
        Thread.ofVirtual().start(() -> {
            try (var r = new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)) {
                var buf = new char[8192];
                for (int n; (n = r.read(buf)) > 0; ) sb.append(buf, 0, n);
            } catch (IOException ignored) {}
        });
        return sb;
    }

    static boolean await(StringBuffer sb, String text, int ms) throws InterruptedException {
        for (var t = 0; t < ms; t += 50) { if (sb.indexOf(text) >= 0) return true; Thread.sleep(50); }
        return false;
    }

    static void type(PtyProcess p, String s) throws IOException {
        p.getOutputStream().write(s.getBytes(StandardCharsets.UTF_8));
        p.getOutputStream().flush();
    }

    /** A program or directory that does not exist must fail with the program's name and the system's own reason. */
    static void badProgram() throws Exception {
        var reason = Pattern.compile("(?i)cannot find|no such file|not found|invalid");
        var name = "no-such-program-" + System.nanoTime();
        try { start(name); check("missing program is an error", false, "started"); }
        catch (IOException e) { check("missing program: names it and says why", e.getMessage().contains(name) && reason.matcher(e.getMessage()).find(), e.getMessage()); }
        try { new PtyProcessBuilder(new String[]{"cmd.exe".equals(name) ? name : System.getProperty("os.name").startsWith("Windows") ? "cmd.exe" : "sh"}).setDirectory("no-such-dir-" + System.nanoTime()).start(); check("missing directory is an error", false, "started"); }
        catch (IOException e) { check("missing directory: says why", reason.matcher(e.getMessage()).find(), e.getMessage()); }
    }

    public static void main(String[] args) throws Exception {
        var windows = System.getProperty("os.name").startsWith("Windows");
        for (var c : !windows ? UnixChecks.all() : List.<Checks.Body>of(Checks::exitCode, Check::badProgram, Checks::unicode, Checks::interactiveExit, Checks::ctrlC,
                Checks::resize, Checks::longOutput, Checks::powershell, Checks::bash, Checks::clink, Checks::teardown, Checks::leaks))
            try { c.run(); } catch (Exception e) { check(c.toString(), false, e.toString()); }
        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
