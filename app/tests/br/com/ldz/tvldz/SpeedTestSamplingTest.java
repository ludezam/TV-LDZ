package br.com.ldz.tvldz;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class SpeedTestSamplingTest {
    private static final int MIB = 1024 * 1024;

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        List<Integer> sizes = new ArrayList<>();
        double rate = SpeedTestSampling.measure(size -> {
            sizes.add(size);
            if (size == MIB && sizes.size() > 1) throw new IOException("HTTP 403");
            return size * 8000L / 100;
        }, (value, count) -> check(Math.abs(value - 100) < 0.01), MIB, 3, Long.MAX_VALUE);
        check(sizes.equals(Arrays.asList(MIB, MIB, MIB / 4, MIB / 4)));
        check(Math.abs(rate - 100) < 0.01);

        int[] attempts = {0};
        rate = SpeedTestSampling.measure(size -> {
            if (++attempts[0] > 1) throw new IOException("Connection lost");
            return 1_000_000_000L;
        }, (value, count) -> {}, MIB, 4, Long.MAX_VALUE);
        check(rate > 0 && attempts[0] == 3);

        boolean failed = false;
        try {
            SpeedTestSampling.measure(size -> { throw new IOException("Offline"); },
                    (value, count) -> {}, MIB, 4, Long.MAX_VALUE);
        } catch (IOException expected) { failed = true; }
        check(failed);

        attempts[0] = 0;
        SpeedTestSampling.measure(size -> { attempts[0]++; return 3_000_000_000L; },
                (value, count) -> {}, MIB, 12, 2_500_000_000L);
        check(attempts[0] == 1);

        // A second direction begins with its own byte count and clock.
        int bytes = 1_000_000;
        double download = SpeedTestSampling.measure(size -> 400_000_000L,
                (value, count) -> check(Math.abs(value - 20) < 0.01), bytes, 4, Long.MAX_VALUE);
        double upload = SpeedTestSampling.measure(size -> 160_000_000L,
                (value, count) -> check(Math.abs(value - 50) < 0.01), bytes, 4, Long.MAX_VALUE);
        check(Math.abs(download - 20) < 0.01 && Math.abs(upload - 50) < 0.01);
        System.out.println("SpeedTestSamplingTest passed");
    }
}
