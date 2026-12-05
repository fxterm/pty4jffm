package fxterm.pty4jffm;

/** A process attached to a pseudo terminal. Its output is everything the terminal shows, its input is what is typed. */
public abstract class PtyProcess extends Process {
    public abstract void setWinSize(WinSize size);
    public abstract WinSize getWinSize();
}
