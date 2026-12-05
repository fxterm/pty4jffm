package fxterm.pty4jffm;

public record WinSize(int columns, int rows) {
    public int getColumns() { return columns; }
    public int getRows() { return rows; }
}
