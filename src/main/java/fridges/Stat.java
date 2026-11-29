package fridges;

public final class Stat {
    private static final int[] DF = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20,
            21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 40, 60, 120};
    private static final double[] T975 = {12.706, 4.303, 3.182, 2.776, 2.571, 2.447, 2.365, 2.306, 2.262, 2.228,
            2.201, 2.179, 2.160, 2.145, 2.131, 2.120, 2.110, 2.101, 2.093, 2.086,
            2.080, 2.074, 2.069, 2.064, 2.060, 2.056, 2.052, 2.048, 2.045, 2.042, 2.021, 2.000, 1.980};

    private long n;
    private double mean, m2;
    private double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;

    public void add(double x) {
        n++;
        double d = x - mean;
        mean += d / n;
        m2 += d * (x - mean);
        if (x < min) min = x;
        if (x > max) max = x;
    }

    public long n() { return n; }
    public double mean() { return mean; }
    public double min() { return min; }
    public double max() { return max; }

    public double std() {
        return n < 2 ? Double.NaN : Math.sqrt(m2 / (n - 1));
    }

    public static double t975(long df) {
        if (df < 1) return Double.NaN;
        double t = 1.960;
        for (int i = 0; i < DF.length; i++) {
            if (DF[i] <= df) t = T975[i];
        }
        return df >= 1000 ? 1.962 : (df > 120 ? 1.980 : t);
    }

    public double halfWidth() {
        return n < 2 ? Double.NaN : t975(n - 1) * std() / Math.sqrt(n);
    }

    public double relHalfWidth() {
        return halfWidth() / Math.abs(mean);
    }
}
