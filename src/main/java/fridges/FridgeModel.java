package fridges;

import fridges.petri.NetDescription;
import fridges.petri.PnmlReader;
import fridges.petri.SimModel;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public final class FridgeModel {
    public static final String GENERATOR = "Generator", STOCK = "Stock", REVIEWER = "Reviewer", SUPPLIER = "Supplier";

    public static final NetDescription SCHEME = readScheme();

    private FridgeModel() {
    }

    private static NetDescription readScheme() {
        try (InputStream in = FridgeModel.class.getResourceAsStream("/model/fridges.pnml")) {
            if (in == null) throw new IllegalStateException("Не знайдено схему /model/fridges.pnml");
            return PnmlReader.read(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static NetDescription describe(Params p) {
        return SCHEME
                .withMarking(STOCK, "Z", p.stockLevel())
                .withArcWeight(REVIEWER, "K", "Order", p.threshold())
                .withDelay(REVIEWER, "Tick", p.reviewPeriod())
                .withDelay(SUPPLIER, "Delivery", p.leadTime())
                .withDelay(GENERATOR, "Arrival", p.demandMean())
                .withProbability(STOCK, "Loss", p.lossProbability())
                .withProbability(STOCK, "Backorder", 1 - p.lossProbability());
    }

    public static SimModel build(Params p, double warmUp) {
        return SimModel.build(describe(p)).window(warmUp).recordExitTimes(STOCK, "Loss");
    }

    public static RunResult run(Params p, double simTime, double warmUp) {
        SimModel m = build(p, warmUp);
        Verification.Rules rules = Verification.attach(m, p);
        m.run(simTime);
        List<String> v = Verification.violations(m, p, rules);
        if (!v.isEmpty()) throw new IllegalStateException("Порушено умови коректності для " + p + ": " + v);
        return result(m);
    }

    public static RunResult result(SimModel m) {
        double span = m.span();
        long demands = m.exitsInWindow(GENERATOR, "Arrival");
        long lost = m.exitsInWindow(STOCK, "Loss");
        long backordered = m.exitsInWindow(STOCK, "Backorder");
        long orders = m.exitsInWindow(REVIEWER, "Order");
        List<Double> t = m.exitTimes(STOCK, "Loss");
        // формула (2.6)
        double tau = t.size() < 2 ? Double.NaN : (t.get(t.size() - 1) - t.get(0)) / (t.size() - 1);
        return new RunResult(span,
                m.mean(STOCK, "Z"), m.std(STOCK, "Z"), m.min(STOCK, "Z"), m.max(STOCK, "Z"),
                m.mean(STOCK, "B"),
                demands, lost, backordered, orders,
                lost / span, tau, orders / (span / 52.0),
                demands == 0 ? 0 : (double) lost / demands,
                demands == 0 ? 0 : (double) backordered / demands);
    }
}
