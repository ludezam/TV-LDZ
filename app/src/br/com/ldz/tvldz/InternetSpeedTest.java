package br.com.ldz.tvldz;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** A user-initiated HTTPS throughput estimate against Cloudflare's edge. */
final class InternetSpeedTest {
    private static final int SAMPLE_BYTES = 1_000_000;
    private static final int MAX_SAMPLES = 10;
    private static final long PHASE_TARGET_NANOS = 2_500_000_000L;
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static final ScheduledExecutorService DEADLINES = Executors.newSingleThreadScheduledExecutor();
    interface Listener {
        void update(Result result);
    }

    static final class Result {
        final String phase;
        final double download, upload;
        final long latency;
        final int progress;

        Result(String phase, double download, double upload, long latency, int progress) {
            this.phase = phase;
            this.download = download;
            this.upload = upload;
            this.latency = latency;
            this.progress = progress;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private volatile boolean timedOut;
    private volatile HttpURLConnection connection;
    private final Listener listener;

    InternetSpeedTest(Listener listener) {
        this.listener = listener;
    }

    boolean start() {
        if (!BUSY.compareAndSet(false, true)) return false;
        ScheduledFuture<?> deadline = DEADLINES.schedule(() -> {
            timedOut = true;
            disconnectAsync();
        }, 35, TimeUnit.SECONDS);
        new Thread(() -> {
            try {
                run();
            } finally {
                deadline.cancel(false);
                BUSY.set(false);
            }
        }, "tvldz-speed-test").start();
        return true;
    }

    void cancel() {
        if (cancelled) return;
        cancelled = true;
        disconnectAsync();
    }

    private void disconnectAsync() {
        HttpURLConnection active = connection;
        if (active != null) new Thread(active::disconnect, "tvldz-speed-disconnect").start();
    }

    private void checkRunning() throws IOException {
        if (cancelled || timedOut) throw new IOException(cancelled ? "Cancelled" : "Test timed out");
    }

    private void publish(String phase, double down, double up, long latency, int progress) {
        Result result = new Result(phase, down, up, latency, progress);
        main.post(() -> { if (!cancelled) listener.update(result); });
    }

    private HttpURLConnection open(String path) throws IOException {
        checkRunning();
        HttpURLConnection c = (HttpURLConnection) new URL("https://speed.cloudflare.com" + path).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache");
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setInstanceFollowRedirects(false);
        connection = c;
        try {
            checkRunning();
        } catch (IOException e) {
            c.disconnect();
            connection = null;
            throw e;
        }
        return c;
    }

    private long download(int bytes) throws IOException {
        HttpURLConnection c = open("/__down?bytes=" + bytes);
        try {
            c.connect();
            checkRunning();
            long start = SystemClock.elapsedRealtimeNanos();
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            int count = 0;
            byte[] buffer = new byte[16384];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(buffer)) != -1; ) {
                    checkRunning();
                    count += n;
                    if (count > bytes) throw new IOException("Unexpected response size");
                }
            }
            if (count != bytes) throw new IOException("Incomplete download");
            return Math.max(1, SystemClock.elapsedRealtimeNanos() - start);
        } finally {
            c.disconnect();
            connection = null;
        }
    }

    private long upload(byte[] data, int bytes) throws IOException {
        HttpURLConnection c = open("/__up");
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/octet-stream");
        c.setFixedLengthStreamingMode(bytes);
        try {
            c.connect();
            checkRunning();
            long start = SystemClock.elapsedRealtimeNanos();
            try (OutputStream out = c.getOutputStream()) {
                for (int offset = 0; offset < bytes; offset += 16384) {
                    checkRunning();
                    out.write(data, offset, Math.min(16384, bytes - offset));
                }
            }
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("HTTP " + status);
            // Wait for the server to acknowledge the body. Time spent writing into local buffers isn't enough.
            long elapsed = SystemClock.elapsedRealtimeNanos() - start;
            try (InputStream response = c.getInputStream()) {
                while (response.read() != -1) checkRunning();
            }
            return Math.max(1, elapsed);
        } finally {
            c.disconnect();
            connection = null;
        }
    }

    private void run() {
        double down = 0;
        String phase = "latency";
        try {
            long[] pings = new long[5];
            int count = 0;
            for (int attempt = 0; attempt < 8 && count < pings.length; attempt++) {
                try {
                    long elapsed = download(0) / 1_000_000L;
                    // The first request warms up the connection.
                    if (attempt > 0) pings[count++] = elapsed;
                    publish("latency", 0, 0, -1, count * 3);
                } catch (IOException e) {
                    if (cancelled || timedOut) throw e;
                }
            }
            Arrays.sort(pings, 0, count);
            final long latency = count == 0 ? -1 : pings[count / 2];
            phase = "download";
            publish(phase, 0, 0, latency, 20);
            down = SpeedTestSampling.measure(this::download, (rate, samples) ->
                    publish("download", rate, 0, latency, 20 + samples * 50 / MAX_SAMPLES),
                    SAMPLE_BYTES, MAX_SAMPLES, PHASE_TARGET_NANOS);
            final double measuredDown = down;
            phase = "upload";
            publish(phase, down, 0, latency, 70);
            byte[] data = new byte[SAMPLE_BYTES];
            new Random().nextBytes(data);
            double up;
            try {
                up = SpeedTestSampling.measure(size -> upload(data, size), (rate, samples) ->
                        publish("upload", measuredDown, rate, latency, 70 + samples * 25 / MAX_SAMPLES),
                        SAMPLE_BYTES, MAX_SAMPLES, PHASE_TARGET_NANOS);
            } catch (IOException e) {
                if (cancelled) return;
                Log.w("TVLDZ-SpeedTest", "Upload measurement unavailable", e);
                publish("partial", down, 0, latency, 100);
                return;
            }
            publish("done", down, up, latency, 100);
        } catch (IOException | RuntimeException e) {
            if (!cancelled) Log.w("TVLDZ-SpeedTest", "Measurement failed during " + phase, e);
            publish("failed", down, 0, -1, 0);
        }
    }
}
