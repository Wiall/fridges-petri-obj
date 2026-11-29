package fridges;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

public final class GridMain {
    static final double[] LOSS_BOUNDS = {0.05, 0.02, 0.01};
    static final int CONTROL_POINTS = 25;
    static final long CONTROL_SEED = 20261128L;

    public static void main(String[] args) throws IOException {
        List<Params.Range> factors = Params.FACTORS;
        List<Series.Cell> cells = new ArrayList<>();
        Table grid = new Table("grid", "S", "s", "R", "runs", "Z", "ZCi95", "lambda", "lambdaCi95", "tau", "lostShare",
                "ordersPerYear", "lostCount", "meetsEpsilon");
        for (double a : Params.RANGE_S.levels()) for (double b : Params.RANGE_s.levels()) for (double c : Params.RANGE_R.levels()) {
            Params p = Params.base().with("S", a).with("s", b).with("R", c);
            if (!p.inRegion()) continue;
            Series.Cell q = Series.evaluate(p);
            cells.add(q);
            grid.add(a, b, c, q.runs(), q.z(), q.zCi(), q.lambda(), q.lambdaCi(), q.tau(), q.lostShare(), q.orders(),
                    q.lost(), q.meetsEps());
        }
        grid.save(false);

        double[][] x = cells.stream().map(q -> new double[]{q.p().stockLevel(), q.p().reorderPoint(), q.p().reviewPeriod()})
                .toArray(double[][]::new);
        Regression rz = new Regression(factors, x, cells.stream().mapToDouble(Series.Cell::z).toArray());
        Regression rl = new Regression(factors, x, cells.stream().mapToDouble(Series.Cell::lambda).toArray());
        Table coef = new Table("regression", "response", "term", "coefficient");
        String[] terms = Regression.termNames(factors);
        for (int i = 0; i < terms.length; i++) coef.add("Z", terms[i], rz.coefficients()[i]);
        for (int i = 0; i < terms.length; i++) coef.add("lambda", terms[i], rl.coefficients()[i]);
        coef.save(false);
        new Table("regression_index", "response", "points", "correlationIndex")
                .add("Z", cells.size(), rz.correlationIndex()).add("lambda", cells.size(), rl.correlationIndex()).save();
        control(rz, rl);
        regressionChart(cells, rz, rl);

        double baseShare = cells.stream().filter(q -> q.p().equals(Params.base())).findFirst().orElseThrow().lostShare();
        Map<String, Params> proposals = new LinkedHashMap<>();
        Table opt = new Table("grid_optimum", "Rfixed", "lostShareBound", "found", "S", "s", "R", "Z", "lostShare", "ordersPerYear");
        double[] bounds = {baseShare, LOSS_BOUNDS[0], LOSS_BOUNDS[1], LOSS_BOUNDS[2]};
        for (boolean fixedR : new boolean[]{true, false}) {
            for (double bound : bounds) {
                Series.Cell best = null;
                for (Series.Cell q : cells) {
                    if (fixedR && q.p().reviewPeriod() != Params.base().reviewPeriod()) continue;
                    if (q.lostShare() <= bound && (best == null || q.z() < best.z())) best = q;
                }
                if (best == null) {
                    opt.add(fixedR, bound, false, "", "", "", "", "", "");
                    continue;
                }
                opt.add(fixedR, bound, true, best.p().stockLevel(), best.p().reorderPoint(), best.p().reviewPeriod(),
                        best.z(), best.lostShare(), best.orders());
                String code = (fixedR ? "R4" : "R") + "_" + (bound == baseShare ? "base" : String.valueOf(Math.round(bound * 100)));
                if (!proposals.containsValue(best.p())) proposals.put(code, best.p());
            }
        }
        opt.save();
        improvements(proposals, cells);
    }

    private static void control(Regression rz, Regression rl) throws IOException {
        SplittableRandom rnd = new SplittableRandom(CONTROL_SEED);
        Table t = new Table("regression_control", "S", "s", "R", "Z", "Zpredicted", "lambda", "lambdaPredicted");
        double ez = 0, el = 0, mz = 0, ml = 0;
        int n = 0;
        while (n < CONTROL_POINTS) {
            int sv = (int) Math.round(24 + rnd.nextDouble() * 72), sp = (int) Math.round(6 + rnd.nextDouble() * 30);
            double r = Math.round((1 + rnd.nextDouble() * 4) * 10) / 10.0;
            Params p = Params.base().with("S", sv).with("s", sp).with("R", r);
            if (!p.inRegion() || (sv % 12 == 0 && sp % 6 == 0 && r == Math.rint(r))) continue;
            Series.Cell q = Series.evaluate(p);
            double[] f = {sv, sp, r};
            double pz = rz.predict(f), pl = rl.predict(f);
            t.add(sv, sp, r, q.z(), pz, q.lambda(), pl);
            ez += (pz - q.z()) * (pz - q.z());
            el += (pl - q.lambda()) * (pl - q.lambda());
            mz += q.z() / CONTROL_POINTS;
            ml += q.lambda() / CONTROL_POINTS;
            n++;
        }
        t.save(false);
        new Table("regression_control_summary", "response", "points", "rmse", "meanResponse", "relativeRmse")
                .add("Z", n, Math.sqrt(ez / n), mz, Math.sqrt(ez / n) / mz)
                .add("lambda", n, Math.sqrt(el / n), ml, Math.sqrt(el / n) / ml).save();
    }

    private static void regressionChart(List<Series.Cell> cells, Regression rz, Regression rl) throws IOException {
        Chart cz = new Chart("R = 4 тижні", "Контрольний рівень S, шт.", "Середній запас Z, шт.");
        Chart cl = new Chart("R = 4 тижні", "Контрольний рівень S, шт.", "Втрачені продажі λ, 1/тиждень");
        for (double s : new double[]{6, 18, 30}) {
            List<Series.Cell> row = cells.stream().filter(q -> q.p().reviewPeriod() == 4 && q.p().reorderPoint() == s).toList();
            double[] xs = row.stream().mapToDouble(q -> q.p().stockLevel()).toArray();
            cz.points("s = " + (int) s + ": експеримент", xs, row.stream().mapToDouble(Series.Cell::z).toArray());
            cl.points("s = " + (int) s + ": експеримент", xs, row.stream().mapToDouble(Series.Cell::lambda).toArray());
            double[] gx = new double[50], gz = new double[50], gl = new double[50];
            for (int i = 0; i < 50; i++) {
                gx[i] = Math.max(s + 6, 24) + i * (96 - Math.max(s + 6, 24)) / 49.0;
                gz[i] = rz.predict(new double[]{gx[i], s, 4});
                gl[i] = rl.predict(new double[]{gx[i], s, 4});
            }
            cz.line("s = " + (int) s + ": регресія", gx, gz);
            cl.line("s = " + (int) s + ": регресія", gx, gl);
        }
        Chart.saveGrid("fig_regression", 2, List.of(cz, cl));
    }

    private static void improvements(Map<String, Params> proposals, List<Series.Cell> cells) throws IOException {
        Table t = new Table("improvements", "variant", "S", "s", "R", "runs", "Z", "ZCi95", "ZChangePercent", "tau", "tauCi95",
                "lambda", "lostShare", "lostShareChangePercent", "ordersPerYear", "ordersChangePercent");
        Map<String, Params> all = new LinkedHashMap<>();
        all.put("task", Params.base());
        all.putAll(proposals);
        double[] base = null;
        List<double[]> chosen = new ArrayList<>();
        for (Map.Entry<String, Params> e : all.entrySet()) {
            Params p = e.getValue();
            List<RunResult> rs = Experiment.replicate(p, Plan.SIM_TIME, Plan.WARM_UP, Plan.REPLICATIONS);
            Stat z = new Stat(), tau = new Stat(), l = new Stat(), share = new Stat(), ord = new Stat();
            for (RunResult r : rs) {
                z.add(r.zMean());
                if (!Double.isNaN(r.tauLost())) tau.add(r.tauLost());
                l.add(r.lostPerWeek());
                share.add(r.lostShare());
                ord.add(r.ordersPerYear());
            }
            if (base == null) base = new double[]{z.mean(), share.mean(), ord.mean()};
            t.add(e.getKey(), p.stockLevel(), p.reorderPoint(), p.reviewPeriod(), rs.size(), z.mean(), z.halfWidth(),
                    100 * (z.mean() / base[0] - 1), tau.mean(), tau.halfWidth(), l.mean(), share.mean(),
                    100 * (share.mean() / base[1] - 1), ord.mean(), 100 * (ord.mean() / base[2] - 1));
            chosen.add(new double[]{z.mean(), 100 * share.mean()});
        }
        t.save();

        List<Series.Cell> r4 = cells.stream().filter(q -> q.p().reviewPeriod() == 4).toList();
        Chart c = new Chart("", "Середній запас Z, шт.", "Частка втрачених продажів, %")
                .points("Варіанти S, s при R = 4", r4.stream().mapToDouble(Series.Cell::z).toArray(),
                        r4.stream().mapToDouble(q -> 100 * q.lostShare()).toArray());
        c.points("Варіант завдання", new double[]{chosen.get(0)[0]}, new double[]{chosen.get(0)[1]});
        double[] px = chosen.stream().skip(1).mapToDouble(v -> v[0]).toArray(), py = chosen.stream().skip(1).mapToDouble(v -> v[1]).toArray();
        c.points("Запропоновані варіанти", px, py);
        c.save("fig_improvements");
    }
}
