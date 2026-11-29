package fridges;

import java.util.ArrayList;
import java.util.List;

final class Regression {
    private final List<Params.Range> ranges;
    private final double[] b;
    private final double correlationIndex;

    Regression(List<Params.Range> ranges, double[][] x, double[] y) {
        this.ranges = ranges;
        int n = x.length, m = terms(ranges.size());
        double[][] a = new double[m][m + 1]; // метод найменших квадратів, формула (4.8)
        for (int i = 0; i < n; i++) {
            double[] f = features(x[i]);
            for (int p = 0; p < m; p++) {
                for (int q = 0; q < m; q++) a[p][q] += f[p] * f[q];
                a[p][m] += f[p] * y[i];
            }
        }
        b = solve(a, m);
        double mean = 0, res = 0, tot = 0;
        for (double v : y) mean += v / n;
        for (int i = 0; i < n; i++) {
            double e = y[i] - predict(x[i]);
            res += e * e;
            tot += (y[i] - mean) * (y[i] - mean);
        }
        correlationIndex = Math.sqrt(Math.max(0, 1 - res / tot));
    }

    static String[] termNames(List<Params.Range> ranges) {
        List<String> n = new ArrayList<>();
        n.add("1");
        for (Params.Range r : ranges) n.add("x" + r.name());
        for (Params.Range r : ranges) n.add("x" + r.name() + "^2");
        for (int i = 0; i < ranges.size(); i++)
            for (int j = i + 1; j < ranges.size(); j++) n.add("x" + ranges.get(i).name() + "*x" + ranges.get(j).name());
        return n.toArray(new String[0]);
    }

    private static int terms(int k) {
        return 1 + 2 * k + k * (k - 1) / 2;
    }

    // нормалізація (4.6) і доданки полінома (4.7)
    private double[] features(double[] raw) {
        int k = raw.length;
        double[] z = new double[k];
        for (int j = 0; j < k; j++) {
            Params.Range r = ranges.get(j);
            z[j] = (raw[j] - (r.max() + r.min()) / 2) / ((r.max() - r.min()) / 2);
        }
        double[] f = new double[terms(k)];
        int c = 0;
        f[c++] = 1;
        for (int j = 0; j < k; j++) f[c++] = z[j];
        for (int j = 0; j < k; j++) f[c++] = z[j] * z[j];
        for (int i = 0; i < k; i++) for (int j = i + 1; j < k; j++) f[c++] = z[i] * z[j];
        return f;
    }

    double predict(double[] raw) {
        double[] f = features(raw);
        double s = 0;
        for (int i = 0; i < f.length; i++) s += b[i] * f[i];
        return s;
    }

    double[] coefficients() {
        return b.clone();
    }

    double correlationIndex() {
        return correlationIndex;
    }

    private static double[] solve(double[][] a, int m) {
        for (int c = 0; c < m; c++) {
            int piv = c;
            for (int r = c + 1; r < m; r++) if (Math.abs(a[r][c]) > Math.abs(a[piv][c])) piv = r;
            double[] t = a[c];
            a[c] = a[piv];
            a[piv] = t;
            for (int r = 0; r < m; r++) {
                if (r == c) continue;
                double f = a[r][c] / a[c][c];
                for (int q = c; q <= m; q++) a[r][q] -= f * a[c][q];
            }
        }
        double[] res = new double[m];
        for (int i = 0; i < m; i++) res[i] = a[i][m] / a[i][i];
        return res;
    }
}
