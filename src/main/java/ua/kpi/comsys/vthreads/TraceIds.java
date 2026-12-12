package ua.kpi.comsys.vthreads;

import java.util.UUID;

final class TraceIds {

    static final String PREFIX = "TRACE-IOT-";

    private TraceIds() {
    }

    static String next() {
        return PREFIX + UUID.randomUUID();
    }
}
