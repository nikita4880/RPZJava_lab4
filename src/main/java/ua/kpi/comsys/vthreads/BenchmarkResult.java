package ua.kpi.comsys.vthreads;

/**
 * Метрики одного прогону навантажувального тесту.
 */
public record BenchmarkResult(
        String approach,
        int requests,
        int failures,
        long totalTimeMs,
        double throughputOpsPerSec,
        double p50Ms,
        double p95Ms,
        double p99Ms,
        int peakPlatformThreads,
        long heapUsedMb,
        long peakHeapUsedMb
) {
}
