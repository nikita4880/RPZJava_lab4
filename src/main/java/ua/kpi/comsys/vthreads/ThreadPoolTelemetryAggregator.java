package ua.kpi.comsys.vthreads;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Модель 1: класичний фіксований пул платформних потоків ОС.
 *
 * <p>Кожен виклик репліки займає один потік ОС на весь час очікування (Thread.sleep).
 * При великій кількості одночасних запитів задачі стоять у черзі пулу — пропускна
 * здатність обмежена розміром пулу.
 */
public class ThreadPoolTelemetryAggregator implements NetworkTelemetryAggregator, AutoCloseable {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final ReplicaSimulator replicas;
    private final ExecutorService pool;

    public ThreadPoolTelemetryAggregator(ReplicaSimulator replicas) {
        this(replicas, DEFAULT_POOL_SIZE);
    }

    public ThreadPoolTelemetryAggregator(ReplicaSimulator replicas, int poolSize) {
        if (replicas == null) {
            throw new IllegalArgumentException("replicas cannot be null");
        }
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.replicas = replicas;
        this.pool = new ThreadPoolExecutor(poolSize, poolSize, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), namedThreads("telemetry-pool-"));
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        MetricType type = SensorQueryValidator.validate(query);
        long start = System.nanoTime();
        SensorPing fastest = BlockingFirstResponse.pollReplicas(pool, replicas, query, type);
        return new TelemetryReport(TraceIds.next(), query, fastest, elapsedMs(start));
    }

    @Override
    public void close() {
        pool.shutdownNow();
    }

    static long elapsedMs(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    private static ThreadFactory namedThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, prefix + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
