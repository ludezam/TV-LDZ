package br.com.ldz.tvldz;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The recent-task listing emitted by supported Android TV firmware. */
final class RecentTasks {
    private static final Pattern ENTRY = Pattern.compile("(?m)^\\s*\\*?\\s*Recent #\\d+:[^\\r\\n]*");
    private static final Pattern ID = Pattern.compile("(?:#|\\btaskId=)(\\d+)");
    private static final String COMPONENT = "([a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+)/([a-zA-Z0-9_.$]+)";
    private static final Pattern REAL = Pattern.compile("realActivity=" + COMPONENT);
    private static final Pattern INTENT = Pattern.compile("cmp=" + COMPONENT);
    private static final Pattern EMPTY = Pattern.compile("(?is).*(?:\\(nothing\\)|recent tasks:[ \\t]*(?:\\(none\\))?|no recent tasks\\.?)\\s*$");
    private static final Pattern EXCLUDED = Pattern.compile("type=(?:home|recents|assistant)\\b|activityType=[234]\\b|isAvailable=false\\b");

    static final class Task {
        final int id;
        final String pkg, component;

        Task(int id, String pkg, String cls) {
            this.id = id;
            this.pkg = pkg;
            component = pkg + "/" + cls;
        }
    }

    private RecentTasks() {}

    /** Null means an unrecognized listing, versus a recognized listing with no apps. */
    static ArrayList<Task> parse(String dump, String ownPackage) {
        Matcher entry = ENTRY.matcher(dump);
        ArrayList<Task> tasks = new ArrayList<>();
        if (!entry.find()) {
            return EMPTY.matcher(dump).matches() && !dump.contains("Task{") && !dump.contains("TaskRecord{")
                    ? tasks : null;
        }
        Set<String> seen = new HashSet<>();
        boolean recognized = false;
        boolean unreadable = false;
        boolean more;
        do {
            int start = entry.start(), headerEnd = entry.end();
            more = entry.find();
            String block = dump.substring(headerEnd, more ? entry.start() : dump.length());
            String header = dump.substring(start, headerEnd);
            Matcher id = ID.matcher(header.substring(header.indexOf(':') + 1));
            if (!id.find()) continue;
            int taskId;
            try { taskId = Integer.parseInt(id.group(1)); } catch (NumberFormatException e) { continue; }
            recognized = true;
            if (EXCLUDED.matcher(header).find() || EXCLUDED.matcher(block).find()) continue;
            Matcher component = REAL.matcher(block);
            if (!component.find()) {
                component = INTENT.matcher(block);
                if (!component.find()) {
                    unreadable = true;
                    continue;
                }
            }
            String pkg = component.group(1);
            if (!pkg.equals(ownPackage) && seen.add(pkg)) tasks.add(new Task(taskId, pkg, component.group(2)));
        } while (more && tasks.size() < 5);
        return recognized && (!tasks.isEmpty() || !unreadable) ? tasks : null;
    }
}
