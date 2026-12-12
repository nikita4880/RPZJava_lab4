package ua.kpi.comsys.vthreads;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Допустимі типи метрик і діапазони значень, які генерують репліки.
 */
public enum MetricType {
    TEMPERATURE(-40.0, 85.0),
    HUMIDITY(0.0, 100.0),
    PRESSURE(900.0, 1100.0),
    VOLTAGE(3.0, 24.0);

    private final double min;
    private final double max;

    MetricType(double min, double max) {
        this.min = min;
        this.max = max;
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    public double randomValue() {
        return ThreadLocalRandom.current().nextDouble(min, max);
    }
}
