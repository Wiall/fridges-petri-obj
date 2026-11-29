package fridges;

public final class Plan {
    private Plan() {
    }

    public static final double WARM_UP = 100;
    public static final double OBSERVATION = 10400;
    public static final double SIM_TIME = WARM_UP + OBSERVATION;
    public static final int REPLICATIONS = 300;
    public static final double REL_EPS = 0.01;

    public static final double SERIES_OBSERVATION = 5000;
    public static final double SERIES_SIM_TIME = WARM_UP + SERIES_OBSERVATION;
    public static final double REL_EPS_Z = 0.01;
    public static final double REL_EPS_LAMBDA = 0.05;
    public static final int PILOT_RUNS = 20;
    public static final int MAX_SERIES_RUNS = 1000;
    public static final int MIN_RUNS_NO_LOSS = 100;

    public static final int VERIFICATION_RUNS = 20;
    public static final double VERIFICATION_OBSERVATION = 2000;
}
