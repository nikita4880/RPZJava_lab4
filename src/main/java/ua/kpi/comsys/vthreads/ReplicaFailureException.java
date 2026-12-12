package ua.kpi.comsys.vthreads;

/**
 * Імітований мережевий збій окремої репліки.
 */
public class ReplicaFailureException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ReplicaFailureException(String replicaNode) {
        super("Replica " + replicaNode + " is unavailable");
    }
}
