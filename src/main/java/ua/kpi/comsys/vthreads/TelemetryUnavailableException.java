package ua.kpi.comsys.vthreads;

/**
 * Жодна з реплік не повернула успішну відповідь (збій I/O або переривання).
 */
public class TelemetryUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TelemetryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
