package ua.kpi.comsys.vthreads;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Імітація трьох резервних реплік сервера даних (Replica-A, Replica-B, Replica-C).
 *
 * <p>Надає два способи звернення до репліки:
 * <ul>
 *     <li>{@link #ping} — блокуючий виклик (Thread.sleep), як класичний мережевий I/O;</li>
 *     <li>{@link #pingAsync} — неблокуючий виклик: затримка відміряється планувальником,
 *     а потік під час очікування не зайнятий.</li>
 * </ul>
 * Лічильники дозволяють перевірити, що повільні запити справді скасовуються.
 */
public final class ReplicaSimulator {

    public static final List<String> REPLICAS = List.of("Replica-A", "Replica-B", "Replica-C");
    public static final long MIN_DELAY_MS = 100;
    public static final long MAX_DELAY_MS = 600;
    public static final double DEFAULT_FAILURE_PROBABILITY = 0.05;

    private final ReplicaBehavior behavior;
    private final AtomicInteger started = new AtomicInteger();
    private final AtomicInteger completed = new AtomicInteger();
    private final AtomicInteger failed = new AtomicInteger();
    private final AtomicInteger cancelled = new AtomicInteger();

    public ReplicaSimulator() {
        this(ReplicaBehavior.random(MIN_DELAY_MS, MAX_DELAY_MS, DEFAULT_FAILURE_PROBABILITY));
    }

    public ReplicaSimulator(ReplicaBehavior behavior) {
        if (behavior == null) {
            throw new IllegalArgumentException("behavior cannot be null");
        }
        this.behavior = behavior;
    }

    /**
     * Блокуючий запит до репліки. Під час затримки потік спить; при скасуванні
     * задачі (interrupt) сон переривається і ресурси звільняються одразу.
     */
    public SensorPing ping(String replicaNode, SensorQuery query, MetricType type) throws InterruptedException {
        started.incrementAndGet();
        try {
            Thread.sleep(behavior.delayMs(replicaNode));
        } catch (InterruptedException e) {
            cancelled.incrementAndGet();
            throw e;
        }
        return respond(replicaNode, query, type);
    }

    /**
     * Неблокуючий запит до репліки: результат з'явиться у CompletableFuture після затримки.
     * Якщо future скасують раніше, відповідь не формується взагалі.
     */
    public CompletableFuture<SensorPing> pingAsync(String replicaNode, SensorQuery query, MetricType type) {
        started.incrementAndGet();
        // Runnable::run — відповідь формується прямо в потоці планувальника затримок,
        // без зайвого перемикання в ForkJoinPool.commonPool(): робота дешева і неблокуюча.
        var delayed = CompletableFuture.delayedExecutor(
                behavior.delayMs(replicaNode), TimeUnit.MILLISECONDS, Runnable::run);
        CompletableFuture<SensorPing> future =
                CompletableFuture.supplyAsync(() -> respond(replicaNode, query, type), delayed);
        future.whenComplete((ping, error) -> {
            if (future.isCancelled()) {
                cancelled.incrementAndGet();
            }
        });
        return future;
    }

    private SensorPing respond(String replicaNode, SensorQuery query, MetricType type) {
        if (behavior.fails(replicaNode)) {
            failed.incrementAndGet();
            throw new ReplicaFailureException(replicaNode);
        }
        completed.incrementAndGet();
        return new SensorPing(query.deviceId(), replicaNode, type.randomValue(), Instant.now());
    }

    public int startedCount() {
        return started.get();
    }

    public int completedCount() {
        return completed.get();
    }

    public int failedCount() {
        return failed.get();
    }

    public int cancelledCount() {
        return cancelled.get();
    }
}
