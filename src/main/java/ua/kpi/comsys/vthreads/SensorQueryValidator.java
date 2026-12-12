package ua.kpi.comsys.vthreads;

import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * Крок 1 бізнес-сценарію: сувора валідація вхідного запиту.
 */
public final class SensorQueryValidator {

    private static final Pattern DEVICE_ID = Pattern.compile("DEV-[A-Z0-9]{4,8}");

    private SensorQueryValidator() {
    }

    /**
     * Перевіряє запит і повертає відповідний {@link MetricType}.
     *
     * @throws IllegalArgumentException якщо запит або його поля некоректні
     */
    public static MetricType validate(SensorQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("SensorQuery cannot be null");
        }
        if (query.deviceId() == null || !DEVICE_ID.matcher(query.deviceId()).matches()) {
            throw new IllegalArgumentException(
                    "deviceId must match DEV-[A-Z0-9]{4,8}, got: " + query.deviceId());
        }
        if (query.metricType() == null) {
            throw new IllegalArgumentException("metricType cannot be null");
        }
        return Arrays.stream(MetricType.values())
                .filter(type -> type.name().equals(query.metricType()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "metricType must be one of " + Arrays.toString(MetricType.values())
                                + ", got: " + query.metricType()));
    }
}
