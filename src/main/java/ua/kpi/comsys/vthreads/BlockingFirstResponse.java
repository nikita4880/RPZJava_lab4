package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/**
 * Спільна логіка для блокуючих моделей (ThreadPool і Virtual Threads).
 */
final class BlockingFirstResponse {

    private BlockingFirstResponse() {
    }

    /**
     * Запускає опитування всіх реплік на переданому executor-і.
     *
     * <p>{@link ExecutorService#invokeAny} повертає результат першої задачі, що завершилась
     * успішно, і скасовує (interrupt) усі інші — це і є крок 4 сценарію.
     */
    static SensorPing pollReplicas(ExecutorService executor, ReplicaSimulator replicas,
                                   SensorQuery query, MetricType type) {
        List<Callable<SensorPing>> calls = ReplicaSimulator.REPLICAS.stream()
                .map(node -> (Callable<SensorPing>) () -> replicas.ping(node, query, type))
                .toList();
        try {
            return executor.invokeAny(calls);
        } catch (ExecutionException e) {
            throw new TelemetryUnavailableException("All replicas failed for " + query.deviceId(), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TelemetryUnavailableException("Interrupted while waiting for replicas", e);
        }
    }
}
