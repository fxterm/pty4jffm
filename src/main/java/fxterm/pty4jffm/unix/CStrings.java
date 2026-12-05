package fxterm.pty4jffm.unix;

import module java.base;
import static java.lang.foreign.ValueLayout.ADDRESS;

/** NULL-terminated char* arrays for argv and envp. */
public final class CStrings {
    private CStrings() {}

    public static MemorySegment array(Arena a, List<String> strings) {
        var arr = a.allocate(ADDRESS, strings.size() + 1);
        for (var i = 0; i < strings.size(); i++) arr.setAtIndex(ADDRESS, i, a.allocateFrom(strings.get(i)));
        arr.setAtIndex(ADDRESS, strings.size(), MemorySegment.NULL);
        return arr;
    }

    public static List<String> env(Map<String, String> env) {
        return env.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList();
    }
}
