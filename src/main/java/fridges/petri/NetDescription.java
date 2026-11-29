package fridges.petri;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

public final class NetDescription {
    public record Place(String id, String name, int marking) { }

    public record Transition(String id, String name, double delay, String distribution, int priority,
                             double probability) { }

    public record Arc(String id, String placeId, String transitionId, boolean input, int weight,
                      boolean informational) { }

    public record Fusion(String placeId, String owner, String ownerPlaceId) { }

    public record PetriObject(String name, int priority, List<Place> places, List<Transition> transitions,
                              List<Arc> arcs, List<Fusion> fusions) {
        public PetriObject {
            places = List.copyOf(places);
            transitions = List.copyOf(transitions);
            arcs = List.copyOf(arcs);
            fusions = List.copyOf(fusions);
        }

        public Place place(String name) {
            return places.stream().filter(p -> p.name().equals(name)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Немає позиції " + this.name + "." + name));
        }

        public Transition transition(String name) {
            return transitions.stream().filter(t -> t.name().equals(name)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Немає переходу " + this.name + "." + name));
        }
    }

    private final String name;
    private final List<PetriObject> objects;

    public NetDescription(String name, List<PetriObject> objects) {
        this.name = name;
        this.objects = List.copyOf(objects);
    }

    public String name() {
        return name;
    }

    public List<PetriObject> objects() {
        return objects;
    }

    public PetriObject object(String name) {
        return objects.stream().filter(o -> o.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Немає Петрі-об'єкта " + name));
    }

    public NetDescription withMarking(String object, String place, int marking) {
        if (marking < 0) throw new IllegalArgumentException("Маркування не може бути від'ємним");
        return replace(object, o -> {
            String id = o.place(place).id();
            List<Place> ps = new ArrayList<>(o.places());
            ps.replaceAll(p -> p.id().equals(id) ? new Place(p.id(), p.name(), marking) : p);
            return new PetriObject(o.name(), o.priority(), ps, o.transitions(), o.arcs(), o.fusions());
        });
    }

    public NetDescription withDelay(String object, String transition, double delay) {
        if (delay < 0) throw new IllegalArgumentException("Затримка не може бути від'ємною");
        return withTransition(object, transition,
                t -> new Transition(t.id(), t.name(), delay, t.distribution(), t.priority(), t.probability()));
    }

    public NetDescription withProbability(String object, String transition, double probability) {
        if (probability < 0 || probability > 1) throw new IllegalArgumentException("Ймовірність поза [0; 1]");
        return withTransition(object, transition,
                t -> new Transition(t.id(), t.name(), t.delay(), t.distribution(), t.priority(), probability));
    }

    public NetDescription withArcWeight(String object, String place, String transition, int weight) {
        if (weight < 1) throw new IllegalArgumentException("Кратність дуги має бути не менше 1");
        return replace(object, o -> {
            String p = o.place(place).id(), t = o.transition(transition).id();
            List<Arc> as = new ArrayList<>(o.arcs());
            boolean found = false;
            for (int i = 0; i < as.size(); i++) {
                Arc a = as.get(i);
                if (a.placeId().equals(p) && a.transitionId().equals(t)) {
                    as.set(i, new Arc(a.id(), a.placeId(), a.transitionId(), a.input(), weight, a.informational()));
                    found = true;
                }
            }
            if (!found) throw new IllegalArgumentException("Немає дуги " + object + "." + place + " - " + transition);
            return new PetriObject(o.name(), o.priority(), o.places(), o.transitions(), as, o.fusions());
        });
    }

    private NetDescription withTransition(String object, String transition, UnaryOperator<Transition> change) {
        return replace(object, o -> {
            String id = o.transition(transition).id();
            List<Transition> ts = new ArrayList<>(o.transitions());
            ts.replaceAll(t -> t.id().equals(id) ? change.apply(t) : t);
            return new PetriObject(o.name(), o.priority(), o.places(), ts, o.arcs(), o.fusions());
        });
    }

    private NetDescription replace(String object, UnaryOperator<PetriObject> change) {
        object(object);
        List<PetriObject> os = new ArrayList<>(objects);
        os.replaceAll(o -> o.name().equals(object) ? change.apply(o) : o);
        return new NetDescription(name, os);
    }
}
