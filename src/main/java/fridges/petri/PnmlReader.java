package fridges.petri;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PnmlReader {
    private PnmlReader() {
    }

    public static NetDescription read(InputStream in) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document doc = f.newDocumentBuilder().parse(in);
            Element net = first(doc.getDocumentElement(), "net");
            List<Element> pages = children(net, "page");

            // власник кожної позиції (для спільних позицій)
            Map<String, String> ownerOfPlace = new HashMap<>();
            for (Element page : pages) {
                for (Element p : children(page, "place")) ownerOfPlace.put(p.getAttribute("id"), name(page));
            }

            List<NetDescription.PetriObject> objects = new ArrayList<>();
            for (Element page : pages) objects.add(object(page, ownerOfPlace));
            return new NetDescription(name(net), objects);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Не вдалося прочитати схему PNML", e);
        }
    }

    private static NetDescription.PetriObject object(Element page, Map<String, String> ownerOfPlace) {
        String objectName = name(page);
        Element info = first(first(page, "toolspecific"), "petriObject");
        int priority = info == null || info.getAttribute("priority").isEmpty() ? 0 : Integer.parseInt(info.getAttribute("priority"));

        List<NetDescription.Place> places = new ArrayList<>();
        List<NetDescription.Fusion> fusions = new ArrayList<>();
        for (Element p : children(page, "place", "referencePlace")) {
            String id = p.getAttribute("id");
            int marking = (int) number(first(p, "initialMarking"), 0);
            places.add(new NetDescription.Place(id, name(p), marking));
            if (p.getTagName().equals("referencePlace")) {
                String ref = p.getAttribute("ref");
                String owner = ownerOfPlace.get(ref);
                if (owner == null) throw new IllegalArgumentException("Позиція-посилання " + id + " на невідому позицію " + ref);
                fusions.add(new NetDescription.Fusion(id, owner, ref));
            }
        }

        List<NetDescription.Transition> transitions = new ArrayList<>();
        for (Element t : children(page, "transition")) {
            Element ts = first(t, "toolspecific");
            String distribution = text(first(ts, "distribution"));
            double delay = number(first(ts, distribution == null ? "timeDelay" : "delayMeanValue"),
                    number(first(ts, "timeDelay"), 0));
            int prio = (int) number(first(ts, "priority"), 0);
            double prob = number(first(ts, "probability"), 1.0);
            transitions.add(new NetDescription.Transition(t.getAttribute("id"), name(t), delay, distribution, prio, prob));
        }

        List<String> placeIds = places.stream().map(NetDescription.Place::id).toList();
        List<String> transitionIds = transitions.stream().map(NetDescription.Transition::id).toList();
        List<NetDescription.Arc> arcs = new ArrayList<>();
        for (Element a : children(page, "arc")) {
            String source = a.getAttribute("source"), target = a.getAttribute("target");
            boolean input = placeIds.contains(source);
            String place = input ? source : target, transition = input ? target : source;
            if (!placeIds.contains(place) || !transitionIds.contains(transition)) {
                throw new IllegalArgumentException("Дуга " + a.getAttribute("id") + " не з'єднує позицію і перехід об'єкта " + objectName);
            }
            int weight = (int) number(first(a, "inscription"), 1);
            boolean informational = "true".equalsIgnoreCase(text(first(first(a, "toolspecific"), "informational")));
            if (informational && !input) throw new IllegalArgumentException("Інформаційна дуга може бути лише вхідною");
            arcs.add(new NetDescription.Arc(a.getAttribute("id"), place, transition, input, weight, informational));
        }
        return new NetDescription.PetriObject(objectName, priority, places, transitions, arcs, fusions);
    }

    private static String name(Element e) {
        String n = text(first(e, "name"));
        if (n == null) throw new IllegalArgumentException("Елемент " + e.getAttribute("id") + " без назви");
        return n;
    }

    private static String text(Element e) {
        if (e == null) return null;
        Element t = first(e, "text");
        return (t != null ? t : e).getTextContent().trim();
    }

    private static double number(Element e, double defaultValue) {
        String s = text(e);
        return s == null || s.isEmpty() ? defaultValue : Double.parseDouble(s);
    }

    private static Element first(Element parent, String tag) {
        if (parent == null) return null;
        List<Element> c = children(parent, tag);
        return c.isEmpty() ? null : c.get(0);
    }

    private static List<Element> children(Element parent, String... tags) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e) {
                for (String tag : tags) {
                    if (e.getTagName().equals(tag)) {
                        out.add(e);
                        break;
                    }
                }
            }
        }
        return out;
    }
}
