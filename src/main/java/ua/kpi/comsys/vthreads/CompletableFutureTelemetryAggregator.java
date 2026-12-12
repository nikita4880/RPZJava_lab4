package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Модель 2: асинхронні неблокуючі ланцюжки CompletableFuture.
 *
 * <p>Репліки викликаються через {@link ReplicaSimulator#pingAsync} (supplyAsync поверх
 * планувальника затримки), тому під час очікування жоден потік не заблокований.
 * Перша успішна відповідь завершує загальний future, після чого решта запитів скасовується.
 */
public class CompletableFutureTelemetryAggregator implements NetworkTelemetryAggregator {

    static final long TIMEOUT_MS = 5_000;

    private final ReplicaSimulator replicas;

    public CompletableFutureTelemetryAggregator(ReplicaSimulator replicas) {
        if (replicas == null) {
            throw new IllegalArgumentException("replicas cannot be null");
        }
        this.replicas = replicas;
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        try {
            return fetchFastestMetricAsync(query).join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof TelemetryUnavailableException unavailable) {
                throw unavailable;
            }
            throw new TelemetryUnavailableException("Telemetry request failed", e.getCause());
        }
    }

    /**
     * Повністю неблокуюча версія: повертає future звіту одразу.
     *
     * @throws IllegalArgumentException синхронно, якщо запит некоректний
     */
    public CompletableFuture<TelemetryReport> fetchFastestMetricAsync(SensorQuery query) {
        MetricType type = SensorQueryValidator.validate(query);
        long start = System.nanoTime();

        List<CompletableFuture<SensorPing>> calls = ReplicaSimulator.REPLICAS.stream()
                .map(node -> replicas.pingAsync(node, query, type))
                .toList();

        return firstSuccessful(calls)
                .orTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .whenComplete((ping, error) -> calls.forEach(call -> call.cancel(true)))
                .thenApply(ping -> new TelemetryReport(TraceIds.next(), query, ping,
                        ThreadPoolTelemetryAggregator.elapsedMs(start)));
    }

    /**
     * На відміну від {@code anyOf}, ігнорує невдалі відповіді й чекає першу успішну.
     * Якщо впали всі — future завершується з {@link TelemetryUnavailableException}.
     */
    private static CompletableFuture<SensorPing> firstSuccessful(List<CompletableFuture<SensorPing>> calls) {
        CompletableFuture<SensorPing> first = new CompletableFuture<>();
        AtomicInteger failures = new AtomicInteger();
        for (CompletableFuture<SensorPing> call : calls) {
            call.whenComplete((ping, error) -> {
                if (error == null) {
                    first.complete(ping);
                } else if (failures.incrementAndGet() == calls.size()) {
                    first.completeExceptionally(new TelemetryUnavailableException(
                            "All replicas failed", unwrap(error)));
                }
            });
        }
        return first;
    }

    private static Throwable unwrap(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }
}
