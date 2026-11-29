package fridges;

public record RunResult(double span, double zMean, double zStd, int zMin, int zMax, double bMean,
                        long demands, long lost, long backordered, long orders,
                        double lostPerWeek, double tauLost, double ordersPerYear,
                        double lostShare, double backorderedShare) {
}
