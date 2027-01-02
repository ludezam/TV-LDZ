package br.com.ldz.tvldz;

/** Main-thread state of the settings screen's speed test, independent of its drawing. */
final class SpeedTestSession {
    private InternetSpeedTest active;
    private InternetSpeedTest.Result result;

    boolean running() { return active != null; }
    InternetSpeedTest.Result result() { return result; }

    void cancel() {
        if (active != null) active.cancel();
        active = null;
        result = null;
    }

    /** False while an earlier cancelled transfer still owns the worker. */
    boolean toggle(Runnable updated, Runnable finished) {
        if (active != null) {
            cancel();
            updated.run();
            return true;
        }
        result = new InternetSpeedTest.Result("latency", 0, 0, -1, 0);
        active = new InternetSpeedTest(next -> {
            result = next;
            if ("done".equals(next.phase) || "partial".equals(next.phase) || "failed".equals(next.phase)) {
                active = null;
                finished.run();
            }
            updated.run();
        });
        if (!active.start()) {
            active = null;
            result = null;
            return false;
        }
        updated.run();
        return true;
    }
}
