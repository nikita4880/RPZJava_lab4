package ua.kpi.comsys.vthreads;

import java.util.Arrays;

/**
 * Перцентилі затримок (nearest-rank метод).
 */
public final class LatencyStats {

    private final long[] sortedNanos;

    public LatencyStats(long[] latenciesNanos) {
        if (latenciesNanos == null || latenciesNanos.length == 0) {
            throw new IllegalArgumentException("latencies cannot be empty");
        }
        this.sortedNanos = latenciesNanos.clone();
        Arrays.sort(sortedNanos);
    }

    /**
     * @param percentile значення в діапазоні (0, 100]
     * @return затримка в мілісекундах
     */
    public double percentileMs(double percentile) {
        if (percentile <= 0 || percentile > 100) {
            throw new IllegalArgumentException("percentile must be in (0, 100]");
        }
        int rank = (int) Math.ceil(percentile / 100.0 * sortedNanos.length);
        return sortedNanos[Math.max(rank, 1) - 1] / 1_000_000.0;
    }
}
