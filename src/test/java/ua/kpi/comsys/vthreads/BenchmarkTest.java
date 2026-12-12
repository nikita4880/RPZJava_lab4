package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchmarkTest {

    @Test
    void computesNearestRankPercentiles() {
        long[] nanos = new long[100];
        for (int i = 0; i < nanos.length; i++) {
            nanos[i] = (100 - i) * 1_000_000L; // 100..1 ms у зворотному порядку
        }
        var stats = new LatencyStats(nanos);

        assertEquals(50.0, stats.percentileMs(50));
        assertEquals(95.0, stats.percentileMs(95));
        assertEquals(99.0, stats.percentileMs(99));
        assertEquals(100.0, stats.percentileMs(100));
    }

    @Test
    void singleValuePercentiles() {
        var stats = new LatencyStats(new long[]{7_000_000});
        assertEquals(7.0, stats.percentileMs(50));
        assertEquals(7.0, stats.percentileMs(99));
    }

    @Test
    void rejectsInvalidInput() {
        assertThrows(IllegalArgumentException.class, () -> new LatencyStats(new long[0]));
        assertThrows(IllegalArgumentException.class, () -> new LatencyStats(null));
        var stats = new LatencyStats(new long[]{1});
        assertThrows(IllegalArgumentException.class, () -> stats.percentileMs(0));
        assertThrows(IllegalArgumentException.class, () -> stats.percentileMs(101));
    }

    @Test
    @Timeout(10)
    void runLoadCollectsMetrics() {
        var replicas = new ReplicaSimulator(ReplicaBehavior.fixed(
                Map.of("Replica-A", 20L, "Replica-B", 20L, "Replica-C", 20L), Set.of()));
        var aggregator = new VirtualThreadTelemetryAggregator(replicas);

        BenchmarkResult result = PerformanceBenchmarkMain.runLoad("VT", aggregator, 500);

        assertEquals("VT", result.approach());
        assertEquals(500, result.requests());
        assertEquals(0, result.failures());
        assertTrue(result.throughputOpsPerSec() > 0);
        assertTrue(result.p50Ms() >= 20, "p50 " + result.p50Ms());
        assertTrue(result.p50Ms() <= result.p95Ms() && result.p95Ms() <= result.p99Ms());
        assertTrue(result.peakPlatformThreads() > 0);
        assertTrue(result.peakHeapUsedMb() >= 0);
    }
}
