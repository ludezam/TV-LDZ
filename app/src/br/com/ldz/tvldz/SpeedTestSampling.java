package br.com.ldz.tvldz;

import java.io.IOException;

/** Bounded transfers so a rejected large request cannot discard earlier measurements. */
final class SpeedTestSampling {
    interface Transfer {
        long run(int bytes) throws IOException;
    }

    interface Progress {
        void update(double mbps, int samples);
    }

    static double mbps(long bytes, long nanos) {
        return bytes * 8000.0 / Math.max(1, nanos);
    }

    static double measure(Transfer transfer, Progress progress, int chunk, int maxSamples,
                          long targetNanos) throws IOException {
        long bytes = 0, nanos = 0;
        int samples = 0;
        for (; samples < maxSamples && nanos < targetNanos; samples++) {
            int size = chunk;
            long elapsed;
            try {
                elapsed = transfer.run(size);
            } catch (IOException first) {
                size = Math.min(size, 256 * 1024);
                try {
                    elapsed = transfer.run(size);
                    chunk = size;
                } catch (IOException retry) {
                    if (samples == 0) throw retry;
                    break;
                }
            }
            bytes += size;
            nanos += Math.max(1, elapsed);
            progress.update(mbps(bytes, nanos), samples + 1);
        }
        if (samples == 0) throw new IOException("No successful transfers");
        return mbps(bytes, nanos);
    }

    private SpeedTestSampling() {}
}
