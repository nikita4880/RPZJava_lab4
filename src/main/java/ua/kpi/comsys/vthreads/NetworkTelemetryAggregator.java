package ua.kpi.comsys.vthreads;

/**
 * Опитувач IoT-телеметрії: паралельно звертається до трьох реплік і повертає
 * першу успішну відповідь, скасовуючи решту запитів.
 */
public interface NetworkTelemetryAggregator {

    /**
     * @throws IllegalArgumentException     якщо запит не проходить валідацію
     * @throws TelemetryUnavailableException якщо жодна репліка не відповіла успішно
     */
    TelemetryReport fetchFastestMetric(SensorQuery query);
}
