package br.com.ldz.tvldz;

/** Remote navigation over a row-major grid, including its possibly incomplete last row. */
final class GridFocus {
    private GridFocus() {}

    static int move(int current, int count, int columns, int dx, int dy) {
        if (dx != 0) {
            int next = current + dx;
            return next >= 0 && next < count ? next : current;
        }
        int start = (current / columns + dy) * columns;
        return start >= 0 && start < count ? Math.min(count - 1, start + current % columns) : current;
    }
}
