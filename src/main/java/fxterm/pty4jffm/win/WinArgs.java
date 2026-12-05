package fxterm.pty4jffm.win;

import module java.base;

/** A command line and an environment block in the forms CreateProcessW takes. */
final class WinArgs {
    private WinArgs() {}

    /** Quotes each argument the way the Microsoft C runtime splits them back. */
    static String commandLine(List<String> argv) {
        return argv.stream().map(WinArgs::quote).collect(Collectors.joining(" "));
    }

    static String quote(String a) {
        if (!a.isEmpty() && a.chars().noneMatch(c -> c == ' ' || c == '\t' || c == '"')) return a;
        var sb = new StringBuilder("\"");
        var slashes = 0;
        for (var c : a.toCharArray()) {
            if (c == '\\') { slashes++; continue; }
            sb.repeat('\\', c == '"' ? slashes * 2 + 1 : slashes).append(c);
            slashes = 0;
        }
        return sb.repeat('\\', slashes * 2).append('"').toString();
    }

    /** "k=v\0k=v\0\0", sorted without case as Windows expects; the final \0 comes from the allocation. */
    static String environmentBlock(Map<String, String> env) {
        var sb = new StringBuilder();
        new TreeMap<>(String.CASE_INSENSITIVE_ORDER) {{ putAll(env); }}
            .forEach((k, v) -> sb.append(k).append('=').append(v).append('\0'));
        return sb.isEmpty() ? "\0" : sb.toString();
    }
}
