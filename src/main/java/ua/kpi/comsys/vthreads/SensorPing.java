package ua.kpi.comsys.vthreads;

import java.time.Instant;

/**
 * Відповідь однієї репліки сервера даних.
 */
public record SensorPing(
        String deviceId,
        String replicaNode,
        double metricValue,
        Instant timestamp
) {
}
