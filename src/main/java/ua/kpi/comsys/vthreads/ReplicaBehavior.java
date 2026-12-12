package ua.kpi.comsys.vthreads;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Модель поведінки реплік: скільки триває відповідь і чи відбувається збій.
 * Дозволяє в тестах задати детерміновані затримки.
 */
public interface ReplicaBehavior {

    long delayMs(String replicaNode);

    boolean fails(String replicaNode);

    /**
     * Випадкова затримка в діапазоні [minMs, maxMs] і збій із заданою ймовірністю.
     */
    static ReplicaBehavior random(long minMs, long maxMs, double failureProbability) {
        if (minMs < 0 || maxMs < minMs) {
            throw new IllegalArgumentException("Invalid delay range");
        }
        if (failureProbability < 0.0 || failureProbability > 1.0) {
            throw new IllegalArgumentException("failureProbability must be in [0, 1]");
        }
        return new ReplicaBehavior() {
            @Override
            public long delayMs(String replicaNode) {
                return ThreadLocalRandom.current().nextLong(minMs, maxMs + 1);
            }

            @Override
            public boolean fails(String replicaNode) {
                return ThreadLocalRandom.current().nextDouble() < failureProbability;
            }
        };
    }

    /**
     * Фіксовані затримки для кожної репліки та множина реплік, що завжди падають.
     */
    static ReplicaBehavior fixed(Map<String, Long> delays, Set<String> failingReplicas) {
        return new ReplicaBehavior() {
            @Override
            public long delayMs(String replicaNode) {
                return delays.getOrDefault(replicaNode, 0L);
            }

            @Override
            public boolean fails(String replicaNode) {
                return failingReplicas.contains(replicaNode);
            }
        };
    }
}
