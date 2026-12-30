package br.com.ldz.tvldz;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Random;

/** A user-initiated HTTPS throughput estimate against Cloudflare's edge. */
final class InternetSpeedTest {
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
    private volatile HttpURLConnection connection;
    private final Listener listener;

    InternetSpeedTest(Listener listener) {
        this.listener = listener;
    }

    void start() {
        new Thread(this::run, "tvldz-speed-test").start();
    }

    void cancel() {
        // A pending socket is bounded by the connection/read timeouts. Avoid blocking the UI on disconnect.
        cancelled = true;
    }

    private void publish(String phase, double down, double up, long latency, int progress) {
        Result result = new Result(phase, down, up, latency, progress);
        main.post(() -> { if (!cancelled) listener.update(result); });
    }

    private HttpURLConnection open(String path) throws IOException {
        if (cancelled) throw new IOException("Cancelled");
        HttpURLConnection c = (HttpURLConnection) new URL("https://speed.cloudflare.com" + path).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache");
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setInstanceFollowRedirects(false);
        connection = c;
        return c;
    }

    private long download(int bytes) throws IOException {
        HttpURLConnection c = open("/__down?bytes=" + bytes);
        long start = SystemClock.elapsedRealtimeNanos();
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            int count = 0;
            byte[] buffer = new byte[16384];
            try (InputStream in = c.getInputStream()) {
                for (int n; (n = in.read(buffer)) != -1; ) {
                    if (cancelled) throw new IOException("Cancelled");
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
        long start = SystemClock.elapsedRealtimeNanos();
        try {
            try (OutputStream out = c.getOutputStream()) {
                for (int offset = 0; offset < bytes; offset += 16384) {
                    if (cancelled) throw new IOException("Cancelled");
                    out.write(data, offset, Math.min(16384, bytes - offset));
                }
            }
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("HTTP " + status);
            return Math.max(1, SystemClock.elapsedRealtimeNanos() - start);
        } finally {
            c.disconnect();
            connection = null;
        }
    }

    private static double mbps(long bytes, long nanos) {
        return bytes * 8000.0 / nanos;
    }

    private void run() {
        double down = 0, up = 0;
        long latency = -1;
        try {
            // Warm up TLS before measuring HTTP round trips.
            download(0);
            long[] pings = new long[5];
            for (int i = 0; i < pings.length; i++) {
                pings[i] = download(0) / 1_000_000L;
                publish("latency", down, up, latency, (i + 1) * 3);
            }
            Arrays.sort(pings);
            latency = pings[2];
            int[] sizes = {1024 * 1024, 4 * 1024 * 1024, 12 * 1024 * 1024};
            for (int i = 0; i < sizes.length; i++) {
                long elapsed = download(sizes[i]);
                // Larger transfers reduce the impact of connection setup on the estimate.
                down = mbps(sizes[i], elapsed);
                publish("download", down, up, latency, 20 + (i + 1) * 15);
            }
            byte[] data = new byte[4 * 1024 * 1024];
            new Random().nextBytes(data);
            for (int i = 0; i < 2; i++) {
                int size = i == 0 ? 1024 * 1024 : data.length;
                up = mbps(size, upload(data, size));
                publish("upload", down, up, latency, 75 + (i + 1) * 12);
            }
            publish("done", down, up, latency, 100);
        } catch (IOException | RuntimeException e) {
            publish("failed", down, up, latency, 0);
        }
    }
}
