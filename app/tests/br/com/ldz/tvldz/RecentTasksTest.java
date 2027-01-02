package br.com.ldz.tvldz;

import java.util.List;

public final class RecentTasksTest {
    private static final String APP = "br.com.ldz.tvldz";

    public static void main(String[] args) {
        List<RecentTasks.Task> tasks = RecentTasks.parse(
                "Recent tasks:\n"
                + " * Recent #0: TaskRecord{aa #14 A=app.one}\n"
                + "    intent={cmp=app.one/.Splash} realActivity=app.one/.Player\n"
                + " * Recent #1: Task{bb taskId=19 type=home}\n"
                + "    realActivity=app.home/.Main\n"
                + " Recent #2: Task{cc taskId=20}\n"
                + "    baseIntent={cmp=app.two/.Main}\n"
                + " * Recent #3: Task{dd #21}\n"
                + "    realActivity=app.one/.Player\n"
                + " * Recent #4: Task{ee #22}\n"
                + "    realActivity=br.com.ldz.tvldz/.HomeActivity\n", APP);
        check(tasks != null && tasks.size() == 2);
        check(tasks.get(0).id == 14 && tasks.get(0).component.equals("app.one/.Player"));
        check(tasks.get(1).id == 20 && tasks.get(1).pkg.equals("app.two"));
        check(RecentTasks.parse("Recent tasks:\n  (nothing)\n", APP).isEmpty());
        check(RecentTasks.parse("Unexpected task output", APP) == null);
        check(RecentTasks.parse(" * Recent #0: proprietary task entry", APP) == null);
        System.out.println("RecentTasksTest passed");
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
