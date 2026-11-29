package fridges.petri;

import ua.stetsenkoinna.petriobj.FiringPhase;
import ua.stetsenkoinna.petriobj.PetriNet;
import ua.stetsenkoinna.petriobj.PetriP;
import ua.stetsenkoinna.petriobj.PetriSim;
import ua.stetsenkoinna.petriobj.PetriT;
import ua.stetsenkoinna.petriobj.SimulationStatisticCollector;

import java.util.ArrayList;
import java.util.List;

public final class TimeAverages implements SimulationStatisticCollector {
    private final PetriP[] places;
    private final int n;
    private double windowStart, endTime;
    private double checkpointStep;

    private double last = Double.NaN;           // момент попереднього виклику
    private final int[] markAtLast;             // маркування, що діяло від моменту last
    private final double[] sum, sumSq;          // Σ M·Δt та Σ M²·Δt від нуля
    private final double[] sumAtWindow, sumSqAtWindow;
    private final int[] min, max;               // найменше та найбільше маркування у вікні
    private boolean windowStarted;
    private double nextCheckpoint;
    private final List<double[]> checkpoints = new ArrayList<>();
    private final List<Double> checkpointTimes = new ArrayList<>();

    TimeAverages(PetriP[] distinctPlaces) {
        places = distinctPlaces;
        n = places.length;
        markAtLast = new int[n];
        sum = new double[n];
        sumSq = new double[n];
        sumAtWindow = new double[n];
        sumSqAtWindow = new double[n];
        min = new int[n];
        max = new int[n];
        java.util.Arrays.fill(min, Integer.MAX_VALUE);
        java.util.Arrays.fill(max, Integer.MIN_VALUE);
    }

    void configure(double windowStart, double endTime, double checkpointStep) {
        this.windowStart = windowStart;
        this.endTime = endTime;
        this.checkpointStep = checkpointStep;
        this.nextCheckpoint = checkpointStep > 0 ? checkpointStep : Double.POSITIVE_INFINITY;
        this.windowStarted = windowStart <= 0;
    }

    @Override
    public boolean shouldCollect(double currentTime) {
        return true;
    }

    @Override
    public void onTimeStep(double currentTime, PetriNet net, int petriObjId) {
        // маркування читається безпосередньо з позицій у flush
    }

    @Override
    public void flush(double currentTime) {
        advance(currentTime);
        for (int i = 0; i < n; i++) markAtLast[i] = places[i].getMark();
        if (windowStarted) trackMinMax();
    }

    interface FiringHandler {
        void onFiring(PetriT transition, FiringPhase phase, double time);
    }

    private FiringHandler firingHandler;

    void setFiringHandler(FiringHandler handler) {
        this.firingHandler = handler;
    }

    @Override
    public void onFiringPhase(double time, FiringPhase phase, PetriT transition, Iterable<PetriSim> objects) {
        if (firingHandler != null) firingHandler.onFiring(transition, phase, time);
    }

    @Override
    public void onSimulationEnd(double simulationEndTime, Iterable<PetriSim> objects) {
        advance(endTime);
    }

    @Override
    public void shutdown() {
    }

    private void advance(double to) {
        to = Math.min(to, endTime);
        if (Double.isNaN(last)) {
            last = 0;
            return;
        }
        while (true) {
            double stop = Math.min(to, Math.min(nextCheckpoint, windowStarted ? Double.POSITIVE_INFINITY : windowStart));
            add(stop - last);
            last = Math.max(last, stop);
            if (!windowStarted && last >= windowStart) {
                windowStarted = true;
                System.arraycopy(sum, 0, sumAtWindow, 0, n);
                System.arraycopy(sumSq, 0, sumSqAtWindow, 0, n);
                trackMinMax();
            }
            if (last >= nextCheckpoint) {
                checkpoints.add(sum.clone());
                checkpointTimes.add(nextCheckpoint);
                nextCheckpoint += checkpointStep;
            }
            if (last >= to) return;
        }
    }

    private void add(double dt) {
        if (dt <= 0) return;
        for (int i = 0; i < n; i++) {
            double m = markAtLast[i];
            sum[i] += m * dt;          // чисельник (2.4)
            sumSq[i] += m * m * dt;    // для (2.5)
        }
    }

    private void trackMinMax() {
        for (int i = 0; i < n; i++) {
            int m = markAtLast[i];
            if (m < min[i]) min[i] = m;
            if (m > max[i]) max[i] = m;
        }
    }

    double span() {
        return endTime - windowStart;
    }

    // формула (2.4)
    double mean(int i) {
        return (sum[i] - sumAtWindow[i]) / span();
    }

    // формула (2.5)
    double std(int i) {
        double m = mean(i);
        double m2 = (sumSq[i] - sumSqAtWindow[i]) / span();
        return Math.sqrt(Math.max(0, m2 - m * m));
    }

    int min(int i) {
        return min[i];
    }

    int max(int i) {
        return max[i];
    }

    List<Double> checkpointTimes() {
        return checkpointTimes;
    }

    double[] checkpointSums(int i) {
        double[] out = new double[checkpoints.size()];
        for (int k = 0; k < out.length; k++) out[k] = checkpoints.get(k)[i];
        return out;
    }
}
