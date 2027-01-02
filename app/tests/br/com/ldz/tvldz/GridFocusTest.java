package br.com.ldz.tvldz;

public final class GridFocusTest {
    public static void main(String[] args) {
        check(GridFocus.move(2, 8, 3, 1, 0), 3);
        check(GridFocus.move(3, 8, 3, -1, 0), 2);
        check(GridFocus.move(5, 8, 3, 0, 1), 7);
        check(GridFocus.move(7, 8, 3, 0, 1), 7);
        check(GridFocus.move(7, 8, 3, 1, 0), 7);
        check(GridFocus.move(0, 8, 3, -1, 0), 0);
        check(GridFocus.move(4, 16, 5, 1, 0), 5);
        check(GridFocus.move(14, 16, 5, 0, 1), 15);
        System.out.println("GridFocusTest passed");
    }

    private static void check(int actual, int expected) {
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }
}
