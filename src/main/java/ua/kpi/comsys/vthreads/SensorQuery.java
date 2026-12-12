package ua.kpi.comsys.vthreads;

/**
 * Запит клієнта: з якого пристрою і яку метрику потрібно отримати.
 * Валідація виконується сервісом (див. {@link SensorQueryValidator}).
 */
public record SensorQuery(String deviceId, String metricType) {
}
