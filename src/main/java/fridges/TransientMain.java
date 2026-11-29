package fridges;

import fridges.petri.SimModel;

import java.io.IOException;
import java.util.List;

public final class TransientMain {
    static final double[] REL_EPS = {0.005, 0.01, 0.02, 0.05, 0.1};
    static final int TRIAL_RUNS = 8;
    static final double TRIAL_TIME = 20000, TRIAL_STEP = 10;
    static final int ENSEMBLE_RUNS = 10000;
    static final double ENSEMBLE_TIME = 400;
    static final double TOLERANCE = 0.02;
    static final int REF_RUNS = 40;
    static final double REF_WARM_UP = 200, REF_OBSERVATION = 10400;
    static final int PILOT_RUNS = 100;
    static final double[] OBSERVATIONS = {2000, 5000, 10400};

    public static void main(String[] args) throws IOException {
        Params p = Params.base();

        List<RunResult> ref = Experiment.replicate(p, REF_WARM_UP + REF_OBSERVATION, REF_WARM_UP, REF_RUNS);
        Stat zRef = new Stat(), lamRef = new Stat(), tauRef = new Stat();
        ref.forEach(r -> {
            zRef.add(r.zMean());
            lamRef.add(r.lostPerWeek());
            tauRef.add(r.tauLost());
        });
        new Table("transient_reference", "runs", "warmUp", "observation", "Z", "lambda", "tau")
                .add(REF_RUNS, REF_WARM_UP, REF_OBSERVATION, zRef.mean(), lamRef.mean(), tauRef.mean()).save();

        runLength(p, zRef.mean(), tauRef.mean());
        double w = warmUp(p, zRef.mean(), lamRef.mean());
        replications(p);
        System.out.println("W;" + w);
    }

    private static void runLength(Params p, double zRef, double tauRef) throws IOException {
        List<double[][]> runs = Experiment.parallel(TRIAL_RUNS, i -> {
            SimModel m = FridgeModel.build(p, 0).checkpoints(TRIAL_STEP).run(TRIAL_TIME);
            double[] sums = m.checkpointSums(FridgeModel.STOCK, "Z");
            List<Double> times = m.checkpointTimes(), loss = m.exitTimes(FridgeModel.STOCK, "Loss");
            double[] t = new double[sums.length], z = new double[sums.length], tau = new double[sums.length];
            int j = 0;
            for (int k = 0; k < sums.length; k++) {
                t[k] = times.get(k);
                z[k] = sums[k] / t[k];                               // формула (2.4) на [0; t]
                while (j < loss.size() && loss.get(j) <= t[k]) j++;
                tau[k] = j < 2 ? Double.NaN : (loss.get(j - 1) - loss.get(0)) / (j - 1);
            }
            return new double[][]{t, z, tau};
        });
        int len = runs.get(0)[0].length;
        double[] t = runs.get(0)[0];

        Table crit = new Table("transient_criterion", "response", "epsilonRelative", "epsilonAbsolute", "runsCompared", "T", "reached");
        for (double rel : REL_EPS) {
            for (int m : new int[]{4, 8}) {
                criterion(crit, "Z", rel, rel * zRef, m, runs, 1, t);
                criterion(crit, "tau", rel, rel * tauRef, m, runs, 2, t);
            }
        }
        crit.save();

        Table out = new Table("transient_running_means", "t", "z1", "z2", "z3", "z4", "tau1", "tau2", "tau3", "tau4");
        for (int k = 0; k < len; k++) {
            if (k >= 100 && k % 10 != 0) continue;
            out.add(t[k], runs.get(0)[1][k], runs.get(1)[1][k], runs.get(2)[1][k], runs.get(3)[1][k],
                    runs.get(0)[2][k], runs.get(1)[2][k], runs.get(2)[2][k], runs.get(3)[2][k]);
        }
        out.save(false);

        Chart cz = new Chart("", "Час моделювання t, тиждень", "Поточне середнє запасу, шт.");
        Chart ct = new Chart("", "Час моделювання t, тиждень", "Поточний середній час між втратами, тиждень");
        for (int i = 0; i < 4; i++) {
            cz.line("Прогін " + (i + 1), t, runs.get(i)[1]);
            ct.line("Прогін " + (i + 1), t, runs.get(i)[2]);
        }
        cz.hline(zRef * 1.01, "+1 %").hline(zRef * 0.99, "−1 %").yRange(zRef * 0.9, zRef * 1.1);
        ct.hline(tauRef * 1.05, "+5 %").hline(tauRef * 0.95, "−5 %").yRange(tauRef * 0.7, tauRef * 1.3);
        Chart.saveGrid("fig_running_means", 2, List.of(cz, ct));
    }

    // критерій (4.1)
    private static void criterion(Table t, String name, double rel, double eps, int m, List<double[][]> runs, int row, double[] times) {
        int len = times.length, last = -1;
        for (int k = 0; k < len; k++) {
            double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
            boolean nan = false;
            for (int i = 0; i < m; i++) {
                double v = runs.get(i)[row][k];
                if (Double.isNaN(v)) nan = true;
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
            if (nan || hi - lo >= eps) last = k;
        }
        boolean reached = last < len - 1;
        t.add(name, rel, eps, m, reached ? times[last + 1] : times[len - 1], reached);
    }

    private static double warmUp(Params p, double zRef, double lamRef) throws IOException {
        double step = p.reviewPeriod();
        List<double[][]> runs = Experiment.parallel(ENSEMBLE_RUNS, i -> {
            SimModel m = FridgeModel.build(p, 0).checkpoints(step).run(ENSEMBLE_TIME);
            double[] sums = m.checkpointSums(FridgeModel.STOCK, "Z");
            List<Double> loss = m.exitTimes(FridgeModel.STOCK, "Loss");
            int cycles = sums.length;
            double[] z = new double[cycles], lam = new double[cycles];
            int j = 0;
            for (int k = 0; k < cycles; k++) {
                z[k] = (sums[k] - (k == 0 ? 0 : sums[k - 1])) / step;  // середній запас на k-му циклі перегляду
                int c = 0;
                while (j < loss.size() && loss.get(j) <= (k + 1) * step) {
                    j++;
                    c++;
                }
                lam[k] = c / step;
            }
            return new double[][]{z, lam};
        });
        int cycles = runs.get(0)[0].length;
        double[] start = new double[cycles], z = new double[cycles], lam = new double[cycles];
        Stat[] zs = new Stat[cycles];
        for (int k = 0; k < cycles; k++) {
            start[k] = k * step;
            zs[k] = new Stat();
            Stat l = new Stat();
            for (double[][] r : runs) {
                zs[k].add(r[0][k]);
                l.add(r[1][k]);
            }
            z[k] = zs[k].mean();
            lam[k] = l.mean();
        }
        // допуск: 2 % сталого значення, але не менше трьох стандартних похибок
        double se = 0;
        for (int k = cycles / 2; k < cycles; k++) se = Math.max(se, zs[k].std() / Math.sqrt(ENSEMBLE_RUNS));
        double tol = Math.max(TOLERANCE * zRef, 3 * se);
        int last = -1;
        for (int k = 0; k < cycles; k++) if (Math.abs(z[k] - zRef) > tol) last = k;
        double w = (last + 1) * step;

        Table cyc = new Table("transient_cycles", "cycleStart", "Zcycle", "lambdaCycle");
        for (int k = 0; k < cycles; k++) cyc.add(start[k], z[k], lam[k]);
        cyc.save(false);
        new Table("transient_summary", "ensembleRuns", "horizon", "cycle", "Zsteady", "lambdaSteady", "tolerance",
                "standardError", "wFound", "planWarmUp")
                .add(ENSEMBLE_RUNS, ENSEMBLE_TIME, step, zRef, lamRef, tol, se, w, Plan.WARM_UP).save();

        double[] mid = new double[cycles];
        for (int k = 0; k < cycles; k++) mid[k] = start[k] + step / 2;
        Chart cz = new Chart("", "Час моделювання t, тиждень", "Середній запас за цикл перегляду, шт.")
                .linePoints("Середнє за " + ENSEMBLE_RUNS + " прогонами", mid, z, null)
                .hline(zRef + tol, "стале значення ± допуск").hline(zRef - tol, "").vline(Plan.WARM_UP, "W = " + Chart.fmt(Plan.WARM_UP));
        Chart cl = new Chart("", "Час моделювання t, тиждень", "Втрачені продажі за цикл, 1/тиждень")
                .linePoints("Середнє за " + ENSEMBLE_RUNS + " прогонами", mid, lam, null)
                .hline(lamRef, "стале значення").vline(Plan.WARM_UP, "W = " + Chart.fmt(Plan.WARM_UP));
        Chart.saveGrid("fig_transient", 2, List.of(cz, cl));
        return w;
    }

    // формула (4.2)
    private static void replications(Params p) throws IOException {
        Table t = new Table("transient_replications", "observation", "warmUp", "Zmean", "sigmaZ", "pZ",
                "tauMean", "sigmaTau", "pTau", "p");
        for (double obs : OBSERVATIONS) {
            List<RunResult> pilot = Experiment.replicate(p, Plan.WARM_UP + obs, Plan.WARM_UP, PILOT_RUNS);
            Stat z = new Stat(), tau = new Stat();
            for (RunResult r : pilot) {
                z.add(r.zMean());
                tau.add(r.tauLost());
            }
            double pz = Series.formula35(z, Plan.REL_EPS), pt = Series.formula35(tau, Plan.REL_EPS);
            t.add(obs, Plan.WARM_UP, z.mean(), z.std(), pz, tau.mean(), tau.std(), pt, Math.ceil(Math.max(pz, pt)));
        }
        t.save();
    }
}
