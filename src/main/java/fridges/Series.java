package fridges;

import java.util.ArrayList;
import java.util.List;

final class Series {
    private Series() {
    }

    record Cell(Params p, int runs, double z, double zCi, double lambda, double lambdaCi, double lostShare,
                double orders, long lost, boolean meetsEps, double[] zRuns, double[] lambdaRuns) {
        double tau() {
            return lost == 0 ? Double.NaN : runs * Plan.SERIES_OBSERVATION / lost;
        }
    }

    static List<RunResult> runs(Params p, int n) {
        return Experiment.replicate(p, Plan.SERIES_SIM_TIME, Plan.WARM_UP, n);
    }

    // формула (4.2)
    static double formula35(Stat s, double relEps) {
        if (s.n() < 2 || s.std() == 0) return 0;
        if (s.mean() == 0) return Double.POSITIVE_INFINITY;
        return 20 * Math.pow(s.std() / (relEps * s.mean()), 2);
    }

    private static int required(List<RunResult> r) {
        Stat z = new Stat(), l = new Stat();
        for (RunResult x : r) {
            z.add(x.zMean());
            l.add(x.lostPerWeek());
        }
        double need = Math.max(formula35(z, Plan.REL_EPS_Z), formula35(l, Plan.REL_EPS_LAMBDA));
        if (l.mean() == 0) need = Plan.MIN_RUNS_NO_LOSS; // втрат не спостерігалось: точність λ оцінити неможливо
        return (int) Math.min(Plan.MAX_SERIES_RUNS, Math.max(Plan.PILOT_RUNS, Math.ceil(need)));
    }

    static Cell evaluate(Params p) {
        List<RunResult> all = new ArrayList<>(runs(p, Plan.PILOT_RUNS));
        while (true) {
            int target = required(all);
            if (target <= all.size()) break;
            all.addAll(runs(p, target - all.size()));
        }
        return summarize(p, all);
    }

    static Cell[] balanced(List<Params> points) {
        int n = Plan.PILOT_RUNS;
        for (Params x : points) n = Math.max(n, required(runs(x, Plan.PILOT_RUNS)));
        Cell[] cells = new Cell[points.size()];
        for (int i = 0; i < cells.length; i++) cells[i] = summarize(points.get(i), runs(points.get(i), n));
        return cells;
    }

    static Cell summarize(Params p, List<RunResult> r) {
        Stat z = new Stat(), l = new Stat(), o = new Stat(), share = new Stat();
        long lost = 0;
        double[] zr = new double[r.size()], lr = new double[r.size()];
        for (int i = 0; i < r.size(); i++) {
            RunResult x = r.get(i);
            z.add(x.zMean());
            l.add(x.lostPerWeek());
            o.add(x.ordersPerYear());
            share.add(x.lostShare());
            lost += x.lost();
            zr[i] = x.zMean();
            lr[i] = x.lostPerWeek();
        }
        boolean meets = r.size() >= formula35(z, Plan.REL_EPS_Z) && (l.mean() == 0 || r.size() >= formula35(l, Plan.REL_EPS_LAMBDA));
        return new Cell(p, r.size(), z.mean(), z.halfWidth(), l.mean(), l.halfWidth(), share.mean(), o.mean(), lost,
                meets, zr, lr);
    }
}
