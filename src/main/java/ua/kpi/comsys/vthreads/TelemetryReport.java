package ua.kpi.comsys.vthreads;

/**
 * Підсумковий звіт: найшвидша відповідь серед реплік і повний час очікування.
 */
public record TelemetryReport(
        String traceId,
        SensorQuery query,
        SensorPing fastestPing,
        long totalLatencyMs
) {
}
