package fxterm.pty4jffm.graal;

import module java.base;
import org.graalvm.nativeimage.hosted.*;
import fxterm.pty4jffm.unix.linux.LinuxPosix;
import fxterm.pty4jffm.unix.mac.MacPosix;

/** Registers every downcall for native-image from jextract's own FunctionDescriptors, so no signature is written by
 *  hand. Runs in the image builder, for the OS the image is built for. */
public final class ForeignRegistrations implements Feature {
    @Override public void duringSetup(DuringSetupAccess access) {
        var os = System.getProperty("os.name");
        if (os.startsWith("Windows")) {
            registerAll(fxterm.pty4jffm.win.kernel32.Kernel32.class);
            RuntimeForeignAccess.registerForDowncall(fxterm.pty4jffm.win.kernel32.Kernel32.CreateProcessW$descriptor(), Linker.Option.captureCallState("GetLastError"));
        } else if (os.equals("Linux")) {
            registerAll(fxterm.pty4jffm.unix.linux.libc.Libc.class);
            RuntimeForeignAccess.registerForDowncall(LinuxPosix.winSizeDescriptor(), Linker.Option.firstVariadicArg(2));
        } else if (os.startsWith("Mac")) {
            registerAll(fxterm.pty4jffm.unix.mac.libc.Libc.class);
            RuntimeForeignAccess.registerForDowncall(MacPosix.winSizeDescriptor(), Linker.Option.firstVariadicArg(2));
        }
    }

    static void registerAll(Class<?> bindings) {
        for (var m : bindings.getMethods())
            if (m.getName().endsWith("$descriptor") && m.getParameterCount() == 0 && Modifier.isStatic(m.getModifiers()))
                try { RuntimeForeignAccess.registerForDowncall(m.invoke(null)); }
                catch (ReflectiveOperationException e) { throw new IllegalStateException(m.getName(), e); }
    }
}
