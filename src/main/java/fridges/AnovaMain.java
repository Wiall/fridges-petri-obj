package fridges;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class AnovaMain {
    static final double ALPHA = 0.05;

    public static void main(String[] args) throws IOException {
        Table res = new Table("anova", "response", "factor", "q", "p", "SSfactor", "SSresidual", "dfFactor", "dfResidual",
                "Dfactor", "Dresidual", "F", "Fcritical", "pValue", "eta2", "significant");
        Table lv = new Table("anova_levels", "factor", "level", "runs", "Z", "ZCi95", "lambda", "lambdaCi95", "lostShare", "ordersPerYear");
        List<Chart> zc = new ArrayList<>(), lc = new ArrayList<>();
        for (Params.Range f : Params.FACTORS) {
            double[] levels = f.levels();
            List<Params> points = new ArrayList<>();
            for (double v : levels) points.add(Params.base().with(f.name(), v));
            Series.Cell[] cells = Series.balanced(points);
            double[][] z = new double[cells.length][], l = new double[cells.length][];
            double[] zm = new double[cells.length], ze = new double[cells.length], lm = new double[cells.length], le = new double[cells.length];
            for (int j = 0; j < cells.length; j++) {
                Series.Cell c = cells[j];
                z[j] = c.zRuns();
                l[j] = c.lambdaRuns();
                zm[j] = c.z();
                ze[j] = c.zCi();
                lm[j] = c.lambda();
                le[j] = c.lambdaCi();
                lv.add(f.name(), levels[j], c.runs(), c.z(), c.zCi(), c.lambda(), c.lambdaCi(), c.lostShare(), c.orders());
            }
            oneWay(res, "Z", f.name(), z);
            oneWay(res, "lambda", f.name(), l);
            zc.add(new Chart("", f.title(), "Середній запас Z, шт.").linePoints("", levels, zm, ze)
                    .vline(Params.base().get(f.name()), "завдання"));
            lc.add(new Chart("", f.title(), "Втрачені продажі λ, 1/тиждень").linePoints("", levels, lm, le)
                    .vline(Params.base().get(f.name()), "завдання"));
        }
        res.save();
        lv.save(false);
        List<Chart> all = new ArrayList<>();
        for (int i = 0; i < zc.size(); i++) {
            all.add(zc.get(i));
            all.add(lc.get(i));
        }
        Chart.saveGrid("fig_anova_effects", 2, all);
    }

    // формули (4.3)-(4.5)
    static void oneWay(Table t, String response, String factor, double[][] y) {
        int q = y.length, p = y[0].length;
        double[] mean = new double[q];
        double grand = 0;
        for (int j = 0; j < q; j++) {
            for (double v : y[j]) mean[j] += v / p;
            grand += mean[j] / q;
        }
        double ssF = 0, ssR = 0;
        for (int j = 0; j < q; j++) {
            ssF += p * (mean[j] - grand) * (mean[j] - grand);
            for (double v : y[j]) ssR += (v - mean[j]) * (v - mean[j]);
        }
        int dfF = q - 1, dfR = q * (p - 1);
        double dF = ssF / dfF, dR = ssR / dfR, f = dR > 0 ? dF / dR : Double.POSITIVE_INFINITY;
        double fCrit = Special.fCritical(ALPHA, dfF, dfR);
        t.add(response, factor, q, p, ssF, ssR, dfF, dfR, dF, dR, f, fCrit, Table.pValue(Special.fSurvival(f, dfF, dfR)),
                ssF / (ssF + ssR), f > fCrit);
    }
}
