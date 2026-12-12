package ua.kpi.comsys.vthreads;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Модель 3: віртуальні потоки (Project Loom).
 *
 * <p>Кожен виклик репліки отримує власний віртуальний потік. Коли він блокується на
 * Thread.sleep / I/O, JVM знімає його з потоку-носія (carrier), тож десятки тисяч
 * одночасних блокуючих викликів обслуговуються кількома потоками ОС.
 *
 * <p>Executor створюється на кожен запит у try-with-resources: close() гарантує,
 * що жодна підзадача не «витече» за межі методу.
 */
public class VirtualThreadTelemetryAggregator implements NetworkTelemetryAggregator {

    private final ReplicaSimulator replicas;

    public VirtualThreadTelemetryAggregator(ReplicaSimulator replicas) {
        if (replicas == null) {
            throw new IllegalArgumentException("replicas cannot be null");
        }
        this.replicas = replicas;
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        MetricType type = SensorQueryValidator.validate(query);
        long start = System.nanoTime();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            SensorPing fastest = BlockingFirstResponse.pollReplicas(executor, replicas, query, type);
            return new TelemetryReport(TraceIds.next(), query, fastest,
                    ThreadPoolTelemetryAggregator.elapsedMs(start));
        }
    }
}
