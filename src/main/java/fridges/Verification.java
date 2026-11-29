package fridges;

import fridges.petri.SimModel;
import ua.stetsenkoinna.petriobj.FiringPhase;

import java.util.ArrayList;
import java.util.List;

import static fridges.FridgeModel.REVIEWER;
import static fridges.FridgeModel.STOCK;
import static fridges.FridgeModel.SUPPLIER;

public final class Verification {
    private Verification() {
    }

    public static final class Rules implements SimModel.Observer {
        private final SimModel m;
        private final int threshold;
        private final List<String> violations = new ArrayList<>();
        private long checked;

        Rules(SimModel m, Params p) {
            this.m = m;
            this.threshold = p.threshold();
        }

        @Override
        public void onFiring(String object, String transition, FiringPhase phase, double time) {
            if (phase != FiringPhase.AFTER_ACT_IN) return;
            String rule = switch (object + "." + transition) {
                case STOCK + ".Deficit" -> m.mark(STOCK, "Z") == 0 ? null : "Deficit при Z > 0";
                case STOCK + ".Restock" -> m.mark(STOCK, "B") == 0 ? null : "Restock при B > 0";
                case REVIEWER + ".Order" -> m.mark(STOCK, "K") >= threshold ? null : "Order при K < S - s";
                case REVIEWER + ".NoOrder" -> m.mark(STOCK, "K") < threshold ? null : "NoOrder при K >= S - s";
                case REVIEWER + ".Finish" -> m.mark(STOCK, "K") == 0 ? null : "Finish при K > 0";
                default -> "";
            };
            if (rule == null) checked++;
            else if (!rule.isEmpty() && violations.size() < 10) violations.add("t=" + time + ": " + rule);
        }

        public List<String> violations() {
            return violations;
        }

        public long checked() {
            return checked;
        }
    }

    public static Rules attach(SimModel m, Params p) {
        Rules r = new Rules(m, p);
        m.addObserver(r);
        return r;
    }

    static long onOrder(SimModel m) {
        return m.buffer(REVIEWER, "Transfer") + m.mark(REVIEWER, "Ordered") + m.buffer(SUPPLIER, "Delivery")
                + m.mark(STOCK, "Arrived") + m.buffer(STOCK, "Restock");
    }

    static long stockPosition(SimModel m) {
        return m.mark(STOCK, "Z") + m.buffer(STOCK, "Sale") + onOrder(m) - m.mark(STOCK, "B");
    }

    public static List<String> violations(SimModel m, Params p, Rules rules) {
        List<String> v = new ArrayList<>(m.tokenBalanceViolations());
        long position = stockPosition(m);
        if (p.stockLevel() - m.mark(STOCK, "K") != position) {
            v.add("S - K = " + (p.stockLevel() - m.mark(STOCK, "K")) + ", стан запасу = " + position);
        }
        v.addAll(rules.violations());
        return v;
    }
}
