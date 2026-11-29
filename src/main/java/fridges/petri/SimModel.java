package fridges.petri;

import ua.stetsenkoinna.petriobj.ArcIn;
import ua.stetsenkoinna.petriobj.ArcOut;
import ua.stetsenkoinna.petriobj.ExceptionInvalidTimeDelay;
import ua.stetsenkoinna.petriobj.FiringPhase;
import ua.stetsenkoinna.petriobj.PetriNet;
import ua.stetsenkoinna.petriobj.PetriObjModel;
import ua.stetsenkoinna.petriobj.PetriP;
import ua.stetsenkoinna.petriobj.PetriSim;
import ua.stetsenkoinna.petriobj.PetriT;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SimModel {
    private static final Object BUILD_LOCK = new Object();

    @FunctionalInterface
    public interface Observer {
        void onFiring(String object, String transition, FiringPhase phase, double time);
    }

    private final NetDescription description;
    private final PetriObjModel model;
    private final Map<String, PetriSim> objects = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> placeIndex = new LinkedHashMap<>();
    private final Map<String, Map<String, PetriT>> transitions = new LinkedHashMap<>();
    private final IdentityHashMap<PetriT, long[]> counts = new IdentityHashMap<>(); // входи, виходи, виходи у вікні
    private final IdentityHashMap<PetriT, String> ownerOf = new IdentityHashMap<>();
    private final IdentityHashMap<PetriT, List<Double>> exitTimes = new IdentityHashMap<>();
    private final IdentityHashMap<PetriP, Integer> distinct = new IdentityHashMap<>();
    private final TimeAverages averages;
    private final List<Observer> observers = new ArrayList<>();
    private double windowStart, checkpointStep;
    private boolean finished;

    private SimModel(NetDescription d) throws ExceptionInvalidTimeDelay {
        this.description = d;
        ArrayList<PetriSim> list = new ArrayList<>();
        for (NetDescription.PetriObject o : d.objects()) {
            PetriSim sim = new PetriSim(net(o));
            sim.setPriority(o.priority());
            list.add(sim);
            objects.put(o.name(), sim);
        }
        model = new PetriObjModel(list);
        // спільні позиції: позиція об'єкта замінюється позицією об'єкта-власника
        for (NetDescription.PetriObject o : d.objects()) {
            for (NetDescription.Fusion f : o.fusions()) {
                model.linkObjectsCombiningPlaces(indexOf(o.name()), localIndex(o, f.placeId()),
                        indexOf(f.owner()), localIndex(d.object(f.owner()), f.ownerPlaceId()));
            }
        }
        model.validateStructure();

        // спільна позиція враховується у статистиці один раз
        for (String name : objects.keySet()) {
            for (PetriP p : objects.get(name).getNet().getListP()) distinct.putIfAbsent(p, distinct.size());
        }
        PetriP[] ps = new PetriP[distinct.size()];
        distinct.forEach((p, i) -> ps[i] = p);
        averages = new TimeAverages(ps);

        for (Map.Entry<String, PetriSim> e : objects.entrySet()) {
            Map<String, PetriT> byName = new LinkedHashMap<>();
            for (PetriT t : e.getValue().getNet().getListT()) {
                byName.put(t.getName(), t);
                counts.put(t, new long[3]);
                ownerOf.put(t, e.getKey());
            }
            transitions.put(e.getKey(), byName);
        }
        model.setIsProtokol(false);
        model.setIsStatistics(true);
        // колектор отримує і кроки часу, і фази запусків переходів
        averages.setFiringHandler((t, phase, time) -> onFiring(ownerOf.get(t), t, phase, time));
        model.setStatisticCollector(averages);
    }

    public static SimModel build(NetDescription d) {
        synchronized (BUILD_LOCK) {
            try {
                return new SimModel(d);
            } catch (ExceptionInvalidTimeDelay e) {
                throw new IllegalStateException("Некоректна структура мережі: " + e.getMessage(), e);
            }
        }
    }

    private PetriNet net(NetDescription.PetriObject o) throws ExceptionInvalidTimeDelay {
        ArrayList<PetriP> ps = new ArrayList<>();
        Map<String, Integer> pIdx = new LinkedHashMap<>(), pByName = new LinkedHashMap<>();
        for (NetDescription.Place p : o.places()) {
            PetriP place = new PetriP(p.id(), p.name(), p.marking());
            place.setNumber(ps.size());
            pIdx.put(p.id(), ps.size());
            pByName.put(p.name(), ps.size());
            ps.add(place);
        }
        placeIndex.put(o.name(), pByName);
        ArrayList<PetriT> ts = new ArrayList<>();
        Map<String, Integer> tIdx = new LinkedHashMap<>();
        for (NetDescription.Transition t : o.transitions()) {
            PetriT tr = new PetriT(t.id(), t.name(), t.delay());
            if (t.distribution() != null) tr.setDistribution(t.distribution(), t.delay());
            tr.setPriority(t.priority());
            tr.setProbability(t.probability());
            tr.setNumber(ts.size());
            tIdx.put(t.id(), ts.size());
            ts.add(tr);
        }
        ArrayList<ArcIn> in = new ArrayList<>();
        ArrayList<ArcOut> out = new ArrayList<>();
        for (NetDescription.Arc a : o.arcs()) {
            int p = pIdx.get(a.placeId()), t = tIdx.get(a.transitionId());
            if (a.input()) {
                ArcIn arc = new ArcIn(a.id(), p, t, a.weight());
                arc.setInf(a.informational());
                in.add(arc);
            } else {
                out.add(new ArcOut(a.id(), t, p, a.weight()));
            }
        }
        return new PetriNet(o.name(), ps, ts, in, out);
    }

    private int indexOf(String object) {
        return new ArrayList<>(objects.keySet()).indexOf(object);
    }

    private static int localIndex(NetDescription.PetriObject o, String placeId) {
        for (int i = 0; i < o.places().size(); i++) if (o.places().get(i).id().equals(placeId)) return i;
        throw new IllegalArgumentException("Немає позиції " + placeId + " в об'єкті " + o.name());
    }

    private void onFiring(String object, PetriT t, FiringPhase phase, double time) {
        long[] c = counts.get(t);
        if (phase == FiringPhase.AFTER_ACT_IN) c[0]++;
        if (phase == FiringPhase.AFTER_ACT_OUT) {
            c[1]++;
            if (time >= windowStart) {
                c[2]++;
                List<Double> times = exitTimes.get(t);
                if (times != null) times.add(time);
            }
        }
        for (Observer o : observers) o.onFiring(object, t.getName(), phase, time);
    }

    public SimModel window(double start) {
        this.windowStart = start;
        return this;
    }

    public SimModel checkpoints(double step) {
        this.checkpointStep = step;
        return this;
    }

    public SimModel recordExitTimes(String object, String transition) {
        exitTimes.put(transition(object, transition), new ArrayList<>());
        return this;
    }

    public SimModel addObserver(Observer o) {
        observers.add(o);
        return this;
    }

    public SimModel run(double simulationTime) {
        if (finished) throw new IllegalStateException("Модель уже промодельована");
        if (windowStart < 0 || windowStart >= simulationTime) throw new IllegalArgumentException("Потрібно 0 <= W < T");
        averages.configure(windowStart, simulationTime, checkpointStep);
        model.go(simulationTime);
        finished = true;
        return this;
    }

    public NetDescription description() {
        return description;
    }

    public double windowStart() {
        return windowStart;
    }

    public double span() {
        return averages.span();
    }

    private PetriP place(String object, String place) {
        Integer i = placeIndex.getOrDefault(object, Map.of()).get(place);
        if (i == null) throw new IllegalArgumentException("Немає позиції " + object + "." + place);
        return objects.get(object).getNet().getListP()[i];
    }

    private PetriT transition(String object, String transition) {
        PetriT t = transitions.getOrDefault(object, Map.of()).get(transition);
        if (t == null) throw new IllegalArgumentException("Немає переходу " + object + "." + transition);
        return t;
    }

    public int mark(String object, String place) {
        return place(object, place).getMark();
    }

    public double mean(String object, String place) {
        return averages.mean(distinct.get(place(object, place)));
    }

    public double std(String object, String place) {
        return averages.std(distinct.get(place(object, place)));
    }

    public int min(String object, String place) {
        return averages.min(distinct.get(place(object, place)));
    }

    public int max(String object, String place) {
        return averages.max(distinct.get(place(object, place)));
    }

    public List<Double> checkpointTimes() {
        return averages.checkpointTimes();
    }

    public double[] checkpointSums(String object, String place) {
        return averages.checkpointSums(distinct.get(place(object, place)));
    }

    public long entries(String object, String transition) {
        return counts.get(transition(object, transition))[0];
    }

    public long exits(String object, String transition) {
        return counts.get(transition(object, transition))[1];
    }

    public long exitsInWindow(String object, String transition) {
        return counts.get(transition(object, transition))[2];
    }

    public int buffer(String object, String transition) {
        return transition(object, transition).getBuffer();
    }

    public List<Double> exitTimes(String object, String transition) {
        List<Double> t = exitTimes.get(transition(object, transition));
        if (t == null) throw new IllegalStateException("Моменти виходу не записувались: " + object + "." + transition);
        return t;
    }

    public List<String> tokenBalanceViolations() {
        IdentityHashMap<PetriP, long[]> balance = new IdentityHashMap<>(); // маркування за рівнянням балансу
        Map<PetriP, String> names = new IdentityHashMap<>();
        for (NetDescription.PetriObject o : description.objects()) {
            PetriP[] ps = objects.get(o.name()).getNet().getListP();
            for (int i = 0; i < o.places().size(); i++) {
                PetriP p = ps[i];
                NetDescription.Place place = o.places().get(i);
                names.putIfAbsent(p, o.name() + "." + place.name());
                boolean isFusion = o.fusions().stream().anyMatch(f -> f.placeId().equals(place.id()));
                long[] b = balance.computeIfAbsent(p, k -> new long[1]);
                if (!isFusion) b[0] += place.marking(); // початкове маркування спільної позиції задає її власник
            }
            for (NetDescription.Arc a : o.arcs()) {
                if (a.informational()) continue;
                PetriP p = ps[localIndex(o, a.placeId())];
                String tName = o.transitions().stream().filter(t -> t.id().equals(a.transitionId())).findFirst().orElseThrow().name();
                long[] c = counts.get(transition(o.name(), tName));
                balance.get(p)[0] += a.input() ? -a.weight() * c[0] : a.weight() * c[1];
            }
        }
        List<String> v = new ArrayList<>();
        balance.forEach((p, b) -> {
            if (p.getMark() != b[0]) v.add(names.get(p) + ": M=" + p.getMark() + ", за балансом " + b[0]);
        });
        return v;
    }
}
