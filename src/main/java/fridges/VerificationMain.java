package fridges;

import fridges.petri.SimModel;
import ua.stetsenkoinna.petriobj.FiringPhase;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import static fridges.FridgeModel.GENERATOR;
import static fridges.FridgeModel.REVIEWER;
import static fridges.FridgeModel.STOCK;
import static fridges.FridgeModel.SUPPLIER;

public final class VerificationMain {
    static final double T = 2000;
    static final double Z_CRITICAL = 3.29; // рівень значущості 0,001 для статистичних перевірок

    private static final Table CHECKS = new Table("verification_checks", "id", "check", "relation", "expected", "observed", "pass");
    private static final Table SCENARIOS = new Table("verification_scenarios", "id", "S", "s", "R", "L", "demandMean", "pLoss",
            "T", "demands", "lost", "backordered", "orders", "Z", "B", "violations");
    private static int failed;

    private record Output(String name, String title, ToDoubleFunction<RunResult> f, Map<String, Integer> expected) { }

    private static final List<Output> OUTPUTS = List.of(
            new Output("Z", "Середній запас, шт.", RunResult::zMean,
                    Map.of("S", 1, "s", 1, "R", 0, "L", -1, "demandMean", 1, "pLoss", 0)),
            new Output("tau", "Середній час між втратами, тиждень", RunResult::tauLost,
                    Map.of("S", 1, "s", 1, "R", -1, "L", -1, "demandMean", 1, "pLoss", -1)),
            new Output("lambda", "Втрачені продажі, 1/тиждень", RunResult::lostPerWeek,
                    Map.of("S", -1, "s", -1, "R", 1, "L", 1, "demandMean", -1, "pLoss", 1)),
            new Output("B", "Покупці, що чекають, осіб", RunResult::bMean,
                    Map.of("S", -1, "s", -1, "R", 1, "L", 1, "demandMean", -1, "pLoss", -1)),
            new Output("ordersPerYear", "Замовлення магазину, 1/рік", RunResult::ordersPerYear,
                    Map.of("S", -1, "s", 1, "R", -1, "L", 0, "demandMean", -1, "pLoss", 0)),
            new Output("lostShare", "Частка втрачених продажів", RunResult::lostShare,
                    Map.of("S", -1, "s", -1, "R", 1, "L", 1, "demandMean", -1, "pLoss", 1)),
            new Output("backorderedShare", "Частка покупців, що чекали", RunResult::backorderedShare,
                    Map.of("S", -1, "s", -1, "R", 1, "L", 1, "demandMean", -1, "pLoss", -1)));

    public static void main(String[] args) throws IOException {
        Files.createDirectories(Path.of("results"));
        oneAtATime();
        scenarios();
        conflictsAndTiming();
        protocol();
        SCENARIOS.save(false);
        CHECKS.save(false);
        System.out.println("checks;" + CHECKS.size() + ";failed;" + failed);
    }

    private static void oneAtATime() throws IOException {
        Table values = new Table("verification_oat", "input", "level", "output", "mean", "ci95", "runs", "T");
        Table checks = new Table("verification_oat_checks", "input", "output", "expectedSign", "firstLevelMean",
                "lastLevelMean", "difference", "significant", "reversals", "pass");
        List<Chart> zCharts = new ArrayList<>(), lCharts = new ArrayList<>();
        for (Params.Range in : Params.INPUTS) {
            double[] levels = in.levels();
            List<Stat[]> stats = new ArrayList<>();
            for (double level : levels) {
                Params p = Params.base().with(in.name(), level);
                List<RunResult> runs = Experiment.replicate(p, Plan.WARM_UP + Plan.VERIFICATION_OBSERVATION, Plan.WARM_UP,
                        Plan.VERIFICATION_RUNS);
                Stat[] s = new Stat[OUTPUTS.size()];
                for (int k = 0; k < s.length; k++) {
                    s[k] = new Stat();
                    for (RunResult r : runs) {
                        double v = OUTPUTS.get(k).f().applyAsDouble(r);
                        if (!Double.isNaN(v)) s[k].add(v);
                    }
                    values.add(in.name(), level, OUTPUTS.get(k).name(), s[k].mean(), s[k].halfWidth(), runs.size(),
                            Plan.WARM_UP + Plan.VERIFICATION_OBSERVATION);
                }
                stats.add(s);
            }
            for (int k = 0; k < OUTPUTS.size(); k++) {
                Output o = OUTPUTS.get(k);
                int sign = o.expected().get(in.name());
                Stat first = stats.get(0)[k], last = stats.get(stats.size() - 1)[k];
                double diff = last.mean() - first.mean();
                boolean significant = Math.abs(diff) > 2 * se(first, last);
                int reversals = 0;
                for (int j = 1; j < levels.length; j++) {
                    Stat a = stats.get(j - 1)[k], b = stats.get(j)[k];
                    double d = b.mean() - a.mean();
                    if (sign != 0 && Math.signum(d) == -sign && Math.abs(d) > 2 * se(a, b)) reversals++;
                }
                // перевіряється загальний напрямок зміни; злами між сусідніми рівнями наводяться окремо
                boolean pass = sign == 0 || (significant && Math.signum(diff) == sign);
                checks.add(in.name(), o.name(), sign, first.mean(), last.mean(), diff, significant, reversals, pass);
                if (!pass) failed++;
            }
            zCharts.add(chart(in, levels, stats, 0));
            lCharts.add(chart(in, levels, stats, 2));
        }
        values.save(false);
        checks.save(false);
        Chart.saveGrid("fig_verification_Z", 2, zCharts);
        Chart.saveGrid("fig_verification_lambda", 2, lCharts);
    }

    private static double se(Stat a, Stat b) {
        return Math.sqrt(a.std() * a.std() / a.n() + b.std() * b.std() / b.n());
    }

    private static Chart chart(Params.Range in, double[] levels, List<Stat[]> stats, int k) {
        double[] m = new double[levels.length], e = new double[levels.length];
        for (int j = 0; j < levels.length; j++) {
            m[j] = stats.get(j)[k].mean();
            e[j] = stats.get(j)[k].halfWidth();
        }
        return new Chart("", in.title(), OUTPUTS.get(k).title())
                .linePoints("", levels, m, e).vline(Params.base().get(in.name()), "завдання");
    }

    private record Run(SimModel m, RunResult r, Verification.Rules rules) { }

    private static Run run(String id, Params p, double time) {
        SimModel m = FridgeModel.build(p, 0).recordExitTimes(REVIEWER, "Tick").recordExitTimes(SUPPLIER, "Delivery");
        Verification.Rules rules = Verification.attach(m, p);
        m.run(time);
        RunResult r = FridgeModel.result(m);
        List<String> v = Verification.violations(m, p, rules);
        SCENARIOS.add(id, p.stockLevel(), p.reorderPoint(), p.reviewPeriod(), p.leadTime(), p.demandMean(), p.lossProbability(),
                time, r.demands(), r.lost(), r.backordered(), r.orders(), r.zMean(), r.bMean(), v.size());
        eq(id, "порушення балансу маркерів, стану запасу та правил конфліктів", 0, v.size(), 0);
        return new Run(m, r, rules);
    }

    private static void scenarios() {
        Params base = Params.base();
        Run r = run("V01", base.with("demandMean", 1e9), T);
        eq("V01", "кількість замовлень покупців (попиту немає)", 0, r.r().demands(), 0);
        eq("V01", "середній запас дорівнює початковому S", base.stockLevel(), r.r().zMean(), 1e-9);
        eq("V01", "кількість замовлень магазину", 0, r.r().orders(), 0);
        eq("V01", "кількість переглядів запасу = T / R", Math.floor(T / base.reviewPeriod()), r.m().exits(REVIEWER, "Tick"), 0);

        r = run("V02", base.with("pLoss", 1.0), T);
        eq("V02", "покупців, що чекають партії (усі йдуть)", 0, r.r().backordered(), 0);
        eq("V02", "середня кількість покупців, що чекають", 0, r.r().bMean(), 1e-9);
        gt("V02", "кількість втрачених продажів", 0, r.r().lost());

        r = run("V03", base.with("pLoss", 0.0), T);
        eq("V03", "кількість втрачених продажів (усі чекають)", 0, r.r().lost(), 0);
        gt("V03", "кількість покупців, що чекали партії", 0, r.r().backordered());

        r = run("V04", base.with("s", -1_000_000).with("pLoss", 1.0), T);
        eq("V04", "кількість замовлень магазину (поріг недосяжний)", 0, r.m().exits(REVIEWER, "Order"), 0);
        eq("V04", "продано холодильників = початковий запас S", base.stockLevel(), r.m().exits(STOCK, "Sale"), 0);
        eq("V04", "втрачено = попит - S", r.m().exits(GENERATOR, "Arrival") - base.stockLevel(), r.m().exits(STOCK, "Loss"), 0);
        eq("V04", "запас наприкінці", 0, r.m().mark(STOCK, "Z"), 0);

        r = run("V05", base.with("S", 1_000_000), T);
        eq("V05", "втрачені продажі (запас необмежений)", 0, r.r().lost(), 0);
        eq("V05", "замовлення магазину", 0, r.r().orders(), 0);
        eq("V05", "запас наприкінці = S - попит", 1_000_000 - r.m().exits(GENERATOR, "Arrival"), r.m().mark(STOCK, "Z"), 0);

        double tv = T + 0.25; // момент T не збігається з переглядом
        r = run("V06", base.with("R", 0.5), tv);
        eq("V06", "кількість переглядів = T / R", Math.floor(tv / 0.5), r.m().exits(REVIEWER, "Tick"), 0);

        r = run("V07", base.with("L", 0.0), T);
        lt("V07", "частка втрачених продажів при миттєвій доставці", 0.01, r.r().lostShare());

        // збіг моментів перегляду і доставки (R і L цілі): коректність не залежить від порядку подій
        for (Params p : List.of(base.with("L", 4), base.with("R", 2).with("L", 4), base.with("R", 1))) run("V08", p, T);
    }

    private static void conflictsAndTiming() {
        Params p = Params.base();
        double time = 10400;
        Run r = run("V09", p, time);
        gt("V09", "перевірено запусків Deficit, Restock, Order, NoOrder, Finish", 0, r.rules().checked());
        eq("V09", "порушень правил розв'язання конфліктів", 0, r.rules().violations().size(), 0);

        long lost = r.m().exits(STOCK, "Loss"), back = r.m().exits(STOCK, "Backorder"), n = lost + back;
        double zStat = (lost - p.lossProbability() * n) / Math.sqrt(n * p.lossProbability() * (1 - p.lossProbability()));
        lt("V09", "|z| частки покупців, що пішли, серед тих, хто не застав запасу (p = 0,8)", Z_CRITICAL, Math.abs(zStat));

        double maxReview = 0, maxDelivery = 0;
        List<Double> ticks = r.m().exitTimes(REVIEWER, "Tick");
        for (int i = 0; i < ticks.size(); i++) maxReview = Math.max(maxReview, Math.abs(ticks.get(i) - (i + 1) * p.reviewPeriod()));
        for (double t : r.m().exitTimes(SUPPLIER, "Delivery")) {
            double k = (t - p.leadTime()) / p.reviewPeriod(); // замовлення розміщено в момент перегляду t - L
            maxDelivery = Math.max(maxDelivery, Math.abs(k - Math.rint(k)) * p.reviewPeriod());
        }
        eq("V10", "відхилення моментів перегляду від kR, тиждень", 0, maxReview, 1e-9);
        eq("V10", "відхилення моменту доставки від (момент перегляду + L), тиждень", 0, maxDelivery, 1e-9);
        eq("V10", "кількість доставлених = кількість замовлених холодильників",
                r.m().exits(REVIEWER, "Transfer"), r.m().exits(SUPPLIER, "Delivery") + r.m().buffer(SUPPLIER, "Delivery")
                        + r.m().mark(REVIEWER, "Ordered"), 0);
    }

    private static void protocol() throws IOException {
        Params p = new Params(10, 3, 4.0, 3.0, 0.2, 0.8);
        List<String> lines = new ArrayList<>();
        for (int attempt = 1; attempt <= 500; attempt++) {
            lines.clear();
            SimModel m = FridgeModel.build(p, 0);
            List<String> log = lines;
            log.add(String.format(Locale.ROOT, "t=%8.4f | %-9s | %-10s | %-3s | Z=%d B=%d K=%d", 0.0, "Model", "Init", "",
                    m.mark(STOCK, "Z"), m.mark(STOCK, "B"), m.mark(STOCK, "K")));
            m.addObserver((object, transition, phase, time) -> {
                if (phase != FiringPhase.AFTER_ACT_IN && phase != FiringPhase.AFTER_ACT_OUT) return;
                log.add(String.format(Locale.ROOT, "t=%8.4f | %-9s | %-10s | %-3s | Z=%d B=%d K=%d", time, object, transition,
                        phase == FiringPhase.AFTER_ACT_IN ? "in" : "out", m.mark(STOCK, "Z"), m.mark(STOCK, "B"), m.mark(STOCK, "K")));
            });
            m.run(9.0);
            String all = String.join("\n", lines);
            if (all.contains("Backorder") && all.contains("Fulfil") && all.contains("Restock") && all.contains("| Order ")) break;
        }
        Files.write(Path.of("results", "protocol_fragment.txt"), lines);
    }

    private static void add(String id, String check, String relation, double expected, double observed, boolean ok) {
        if (!ok) failed++;
        CHECKS.add(id, check, relation, expected, observed, ok);
    }

    private static void eq(String id, String check, double expected, double observed, double tol) {
        add(id, check, "=", expected, observed, Math.abs(observed - expected) <= tol);
    }

    private static void gt(String id, String check, double bound, double observed) {
        add(id, check, ">", bound, observed, observed > bound);
    }

    private static void lt(String id, String check, double bound, double observed) {
        add(id, check, "<", bound, observed, observed < bound);
    }
}
