package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Однакові бізнес-вимоги перевіряються для всіх трьох реалізацій.
 */
class TelemetryAggregatorTest {

    enum Model {
        THREAD_POOL(ThreadPoolTelemetryAggregator::new),
        COMPLETABLE_FUTURE(CompletableFutureTelemetryAggregator::new),
        VIRTUAL_THREADS(VirtualThreadTelemetryAggregator::new);

        private final Function<ReplicaSimulator, NetworkTelemetryAggregator> factory;

        Model(Function<ReplicaSimulator, NetworkTelemetryAggregator> factory) {
            this.factory = factory;
        }
    }

    private static final SensorQuery QUERY = new SensorQuery("DEV-IOT01", "HUMIDITY");
    private static final long SLOW_MS = 3_000;

    private final List<AutoCloseable> toClose = new ArrayList<>();

    @AfterEach
    void closeAggregators() throws Exception {
        for (AutoCloseable closeable : toClose) {
            closeable.close();
        }
    }

    private NetworkTelemetryAggregator create(Model model, ReplicaSimulator replicas) {
        NetworkTelemetryAggregator aggregator = model.factory.apply(replicas);
        if (aggregator instanceof AutoCloseable closeable) {
            toClose.add(closeable);
        }
        return aggregator;
    }

    private static ReplicaSimulator replicas(long a, long b, long c, String... failing) {
        return new ReplicaSimulator(ReplicaBehavior.fixed(
                Map.of("Replica-A", a, "Replica-B", b, "Replica-C", c), Set.of(failing)));
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    @Timeout(2)
    void returnsFastestReplicaWithoutWaitingForSlowOnes(Model model) {
        var aggregator = create(model, replicas(SLOW_MS, 50, SLOW_MS));

        TelemetryReport report = aggregator.fetchFastestMetric(QUERY);

        assertEquals("Replica-B", report.fastestPing().replicaNode());
        assertTrue(report.totalLatencyMs() >= 50, "latency " + report.totalLatencyMs());
        assertTrue(report.totalLatencyMs() < 1_000, "latency " + report.totalLatencyMs());
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    @Timeout(2)
    void cancelsRemainingReplicasAfterFirstResponse(Model model) throws InterruptedException {
        var simulator = replicas(SLOW_MS, 30, SLOW_MS);
        var aggregator = create(model, simulator);

        aggregator.fetchFastestMetric(QUERY);

        // скасування асинхронне — даємо йому трохи часу
        for (int i = 0; i < 50 && simulator.cancelledCount() < 2; i++) {
            Thread.sleep(10);
        }
        assertEquals(3, simulator.startedCount());
        assertEquals(1, simulator.completedCount());
        assertEquals(2, simulator.cancelledCount());
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    @Timeout(2)
    void buildsReportFromQueryAndPing(Model model) {
        var aggregator = create(model, replicas(10, 20, 30));

        TelemetryReport report = aggregator.fetchFastestMetric(QUERY);

        assertTrue(report.traceId().startsWith("TRACE-IOT-"), report.traceId());
        assertEquals(36, report.traceId().length() - "TRACE-IOT-".length(), "UUID part");
        assertSame(QUERY, report.query());
        assertEquals("DEV-IOT01", report.fastestPing().deviceId());
        assertTrue(report.fastestPing().timestamp() != null);
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    @Timeout(2)
    void generatedValueMatchesMetricRange(Model model) {
        var aggregator = create(model, replicas(1, 1, 1));

        for (MetricType type : MetricType.values()) {
            for (int i = 0; i < 20; i++) {
                double value = aggregator.fetchFastestMetric(new SensorQuery("DEV-IOT01", type.name()))
                        .fastestPing().metricValue();
                assertTrue(value >= type.min() && value <= type.max(), type + " value " + value);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    @Timeout(2)
    void ignoresFailedReplicaAndUsesNextSuccessfulOne(Model model) {
        var aggregator = create(model, replicas(100, 10, SLOW_MS, "Replica-B"));

        TelemetryReport report = aggregator.fetchFastestMetric(QUERY);

        assertEquals("Replica-A", report.fastestPing().replicaNode());
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    @Timeout(2)
    void throwsWhenAllReplicasFail(Model model) {
        var aggregator = create(model, replicas(10, 20, 30, "Replica-A", "Replica-B", "Replica-C"));

        var ex = assertThrows(TelemetryUnavailableException.class, () -> aggregator.fetchFastestMetric(QUERY));
        assertInstanceOf(ReplicaFailureException.class, ex.getCause());
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void rejectsInvalidQueryBeforeCallingReplicas(Model model) {
        var simulator = replicas(10, 10, 10);
        var aggregator = create(model, simulator);

        assertThrows(IllegalArgumentException.class, () -> aggregator.fetchFastestMetric(null));
        assertThrows(IllegalArgumentException.class,
                () -> aggregator.fetchFastestMetric(new SensorQuery("bad", "HUMIDITY")));
        assertThrows(IllegalArgumentException.class,
                () -> aggregator.fetchFastestMetric(new SensorQuery("DEV-IOT01", "WIND")));
        assertEquals(0, simulator.startedCount());
    }

    @ParameterizedTest
    @EnumSource(Model.class)
    void rejectsNullSimulator(Model model) {
        assertThrows(IllegalArgumentException.class, () -> model.factory.apply(null));
    }

    @Test
    void threadPoolRejectsNonPositiveSize() {
        var simulator = replicas(1, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> new ThreadPoolTelemetryAggregator(simulator, 0));
        assertThrows(IllegalArgumentException.class, () -> new ThreadPoolTelemetryAggregator(simulator, -5));
    }

    @Test
    @Timeout(10)
    void virtualThreadsHandleThousandsOfConcurrentBlockingRequests() throws Exception {
        var aggregator = create(Model.VIRTUAL_THREADS, replicas(200, 200, 200));
        int clients = 3_000;

        long start = System.nanoTime();
        List<Future<TelemetryReport>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < clients; i++) {
                results.add(executor.submit(() -> aggregator.fetchFastestMetric(QUERY)));
            }
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        for (Future<TelemetryReport> result : results) {
            assertEquals("DEV-IOT01", result.get().fastestPing().deviceId());
        }
        // 9 000 блокуючих викликів по 200 мс: на пулі з 10 потоків це зайняло б ~3 хв
        assertTrue(elapsedMs < 5_000, "elapsed " + elapsedMs + " ms");
    }
}
