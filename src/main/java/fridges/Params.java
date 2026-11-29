package fridges;

import java.util.List;

public record Params(int stockLevel, int reorderPoint, double reviewPeriod, double leadTime,
                     double demandMean, double lossProbability) {
    public Params {
        if (stockLevel < 0) throw new IllegalArgumentException("S < 0");
        if (reviewPeriod <= 0) throw new IllegalArgumentException("R <= 0");
        if (leadTime < 0) throw new IllegalArgumentException("L < 0");
        if (demandMean <= 0) throw new IllegalArgumentException("Середній інтервал попиту <= 0");
        if (lossProbability < 0 || lossProbability > 1) throw new IllegalArgumentException("Ймовірність поза [0; 1]");
    }

    public static Params base() {
        return new Params(72, 18, 4.0, 3.0, 0.2, 0.8);
    }

    public int threshold() {
        return Math.max(1, stockLevel - reorderPoint);
    }

    public record Range(String name, String title, double min, double max, double step) {
        public double[] levels() {
            int n = (int) Math.round((max - min) / step) + 1;
            double[] v = new double[n];
            for (int i = 0; i < n; i++) v[i] = Math.round((min + i * step) * 1e9) / 1e9;
            return v;
        }

        public boolean contains(double v) {
            return v >= min - 1e-9 && v <= max + 1e-9;
        }
    }

    public static final Range RANGE_S = new Range("S", "Контрольний рівень S, шт.", 24, 96, 12);
    public static final Range RANGE_s = new Range("s", "Точка замовлення s, шт.", 6, 36, 6);
    public static final Range RANGE_R = new Range("R", "Період перегляду R, тиждень", 1, 5, 1);
    public static final Range RANGE_L = new Range("L", "Час доставки L, тиждень", 1, 5, 1);
    public static final Range RANGE_DEMAND = new Range("demandMean", "Середній інтервал попиту, тиждень", 0.1, 0.3, 0.05);
    public static final Range RANGE_LOSS = new Range("pLoss", "Ймовірність відходу покупця", 0.6, 1.0, 0.1);
    public static final List<Range> INPUTS = List.of(RANGE_S, RANGE_s, RANGE_R, RANGE_L, RANGE_DEMAND, RANGE_LOSS);
    public static final List<Range> FACTORS = List.of(RANGE_S, RANGE_s, RANGE_R);

    public boolean inRegion() {
        return RANGE_S.contains(stockLevel) && RANGE_s.contains(reorderPoint) && RANGE_R.contains(reviewPeriod)
                && RANGE_L.contains(leadTime) && RANGE_DEMAND.contains(demandMean) && RANGE_LOSS.contains(lossProbability)
                && reorderPoint < stockLevel;
    }

    public double get(String name) {
        return switch (name) {
            case "S" -> stockLevel;
            case "s" -> reorderPoint;
            case "R" -> reviewPeriod;
            case "L" -> leadTime;
            case "demandMean" -> demandMean;
            case "pLoss" -> lossProbability;
            default -> throw new IllegalArgumentException(name);
        };
    }

    public Params with(String name, double v) {
        return switch (name) {
            case "S" -> new Params((int) Math.round(v), reorderPoint, reviewPeriod, leadTime, demandMean, lossProbability);
            case "s" -> new Params(stockLevel, (int) Math.round(v), reviewPeriod, leadTime, demandMean, lossProbability);
            case "R" -> new Params(stockLevel, reorderPoint, v, leadTime, demandMean, lossProbability);
            case "L" -> new Params(stockLevel, reorderPoint, reviewPeriod, v, demandMean, lossProbability);
            case "demandMean" -> new Params(stockLevel, reorderPoint, reviewPeriod, leadTime, v, lossProbability);
            case "pLoss" -> new Params(stockLevel, reorderPoint, reviewPeriod, leadTime, demandMean, v);
            default -> throw new IllegalArgumentException(name);
        };
    }
}
