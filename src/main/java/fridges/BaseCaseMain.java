package fridges;

import java.io.IOException;
import java.util.List;
import java.util.function.ToDoubleFunction;

public final class BaseCaseMain {
    public static void main(String[] args) throws IOException {
        Params p = Params.base();
        List<RunResult> runs = Experiment.replicate(p, Plan.SIM_TIME, Plan.WARM_UP, Plan.REPLICATIONS);

        new Table("base_case_config", "S", "s", "R", "L", "demandMean", "pLoss", "W", "observation", "runs")
                .add(p.stockLevel(), p.reorderPoint(), p.reviewPeriod(), p.leadTime(), p.demandMean(), p.lossProbability(),
                        Plan.WARM_UP, Plan.OBSERVATION, runs.size()).save();

        Table est = new Table("base_case_estimates", "characteristic", "unit", "mean", "std", "min", "max", "ci95", "relative");
        Stat z = row(est, "Z", "шт.", runs, RunResult::zMean);
        Stat tau = row(est, "tau", "тиждень", runs, RunResult::tauLost);
        row(est, "lambda", "1/тиждень", runs, RunResult::lostPerWeek);
        row(est, "zStdInTime", "шт.", runs, RunResult::zStd);
        row(est, "zMin", "шт.", runs, RunResult::zMin);
        row(est, "zMax", "шт.", runs, RunResult::zMax);
        row(est, "B", "осіб", runs, RunResult::bMean);
        row(est, "ordersPerYear", "1/рік", runs, RunResult::ordersPerYear);
        row(est, "lostShare", "частка", runs, RunResult::lostShare);
        row(est, "backorderedShare", "частка", runs, RunResult::backorderedShare);
        est.save();

        // формула (4.2)
        new Table("base_case_replications", "characteristic", "mean", "sigma", "epsilonRelative", "pFormula35", "used")
                .add("Z", z.mean(), z.std(), Plan.REL_EPS, Series.formula35(z, Plan.REL_EPS), runs.size())
                .add("tau", tau.mean(), tau.std(), Plan.REL_EPS, Series.formula35(tau, Plan.REL_EPS), runs.size()).save();

        Table out = new Table("base_case_runs", "run", "zMean", "zStd", "tau", "lambda", "bMean", "ordersPerYear",
                "lostShare", "backorderedShare");
        int i = 1;
        for (RunResult r : runs) {
            out.add(i++, r.zMean(), r.zStd(), r.tauLost(), r.lostPerWeek(), r.bMean(), r.ordersPerYear(),
                    r.lostShare(), r.backorderedShare());
        }
        out.save(false);
    }

    private static Stat row(Table t, String name, String unit, List<RunResult> runs, ToDoubleFunction<RunResult> f) {
        Stat s = new Stat();
        for (RunResult r : runs) s.add(f.applyAsDouble(r));
        t.add(name, unit, s.mean(), s.std(), s.min(), s.max(), s.halfWidth(), s.relHalfWidth());
        return s;
    }
}
