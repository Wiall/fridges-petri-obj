package fridges;

import fridges.petri.NetDescription;
import fridges.petri.SimModel;
import org.junit.Test;

import static fridges.FridgeModel.GENERATOR;
import static fridges.FridgeModel.REVIEWER;
import static fridges.FridgeModel.STOCK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ModelRulesTest {
    private static final Params NO_DEMAND = Params.base().with("demandMean", 1e12);

    private static SimModel run(NetDescription d, double time) {
        SimModel m = SimModel.build(d);
        m.run(time);
        assertTrue(m.tokenBalanceViolations().toString(), m.tokenBalanceViolations().isEmpty());
        return m;
    }

    @Test
    public void schemeIsReadFromEditorFile() {
        NetDescription d = FridgeModel.SCHEME;
        assertEquals(4, d.objects().size());
        assertEquals(72, d.object(STOCK).place("Z").marking());
        assertEquals(54, d.object(REVIEWER).arcs().stream().filter(NetDescription.Arc::informational)
                .mapToInt(NetDescription.Arc::weight).max().orElse(0));
        assertEquals(3, d.object(STOCK).transition("Sale").priority());
        assertEquals(0.8, d.object(STOCK).transition("Loss").probability(), 0);
    }

    @Test
    public void delaysFollowTheTask() {
        NetDescription d = FridgeModel.SCHEME;
        assertEquals("exp", d.object(GENERATOR).transition("Arrival").distribution());
        assertEquals(0.2, d.object(GENERATOR).transition("Arrival").delay(), 1e-12);
        assertEquals(null, d.object(REVIEWER).transition("Tick").distribution());
        assertEquals(4.0, d.object(REVIEWER).transition("Tick").delay(), 1e-12);
        assertEquals(null, d.object(FridgeModel.SUPPLIER).transition("Delivery").distribution());
        assertEquals(3.0, d.object(FridgeModel.SUPPLIER).transition("Delivery").delay(), 1e-12);
    }

    @Test
    public void thresholdIsStockLevelMinusReorderPoint() {
        assertEquals(54, Params.base().threshold());
        assertEquals(1, Params.base().with("s", 100).threshold()); // замовлення нульового розміру не розміщується
    }

    @Test
    public void orderIsPlacedAtThresholdAndBringsPositionToS() {
        Params p = NO_DEMAND;
        SimModel m = run(FridgeModel.describe(p).withMarking(STOCK, "K", p.threshold() + 6), p.reviewPeriod() + 0.5);
        assertEquals(1, m.mark(REVIEWER, "Orders"));
        assertEquals(p.threshold() + 6, m.mark(REVIEWER, "Dispatched"));
        assertEquals(0, m.mark(STOCK, "K"));
    }

    @Test
    public void noOrderBelowThreshold() {
        Params p = NO_DEMAND;
        SimModel m = run(FridgeModel.describe(p).withMarking(STOCK, "K", p.threshold() - 1), p.reviewPeriod() + 0.5);
        assertEquals(0, m.mark(REVIEWER, "Orders"));
        assertEquals(1, m.mark(REVIEWER, "Skipped"));
        assertEquals(p.threshold() - 1, m.mark(STOCK, "K"));
    }

    @Test
    public void deliveredUnitsServeWaitingCustomersFirst() {
        NetDescription d = FridgeModel.describe(NO_DEMAND).withMarking(STOCK, "Z", 0).withMarking(STOCK, "B", 3)
                .withMarking(STOCK, "K", 3).withMarking(STOCK, "Arrived", 5);
        SimModel m = run(d, 1.0);
        assertEquals(0, m.mark(STOCK, "B"));
        assertEquals(2, m.mark(STOCK, "Z"));
        assertEquals(3, m.mark(STOCK, "Sold"));
    }

    @Test
    public void demandIsSoldFromStock() {
        SimModel m = run(FridgeModel.describe(NO_DEMAND).withMarking(GENERATOR, "Demand", 1), 1.0);
        assertEquals(71, m.mark(STOCK, "Z"));
        assertEquals(1, m.mark(STOCK, "K"));
        assertEquals(1, m.mark(STOCK, "Sold"));
    }

    @Test
    public void customerWithoutStockLeavesOrWaits() {
        NetDescription leave = FridgeModel.describe(NO_DEMAND.with("pLoss", 1.0)).withMarking(STOCK, "Z", 0)
                .withMarking(GENERATOR, "Demand", 1);
        SimModel m = run(leave, 1.0);
        assertEquals(1, m.mark(STOCK, "Lost"));
        assertEquals(0, m.mark(STOCK, "K"));     // втрачений покупець не змінює стан запасу

        NetDescription wait = FridgeModel.describe(NO_DEMAND.with("pLoss", 0.0)).withMarking(STOCK, "Z", 0)
                .withMarking(GENERATOR, "Demand", 1);
        m = run(wait, 1.0);
        assertEquals(1, m.mark(STOCK, "B"));
        assertEquals(1, m.mark(STOCK, "K"));     // невдоволений попит зменшує стан запасу
        assertEquals(0, m.mark(STOCK, "Lost"));
    }
}
