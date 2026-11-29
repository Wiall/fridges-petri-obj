package fridges;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Table {
    static final Path DIR = Path.of("results");
    private final String name;
    private final String[] header;
    private final List<String> rows = new ArrayList<>();

    Table(String name, String... header) {
        this.name = name;
        this.header = header;
    }

    Table add(Object... cells) {
        if (cells.length != header.length) {
            throw new IllegalArgumentException(name + ": " + cells.length + " cells for " + header.length + " columns");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(format(cells[i]));
        }
        rows.add(sb.toString());
        return this;
    }

    static String format(Object o) {
        if (o instanceof Double d) {
            if (Double.isNaN(d)) return "";
            if (Double.isInfinite(d)) return d > 0 ? "inf" : "-inf";
            return String.format(Locale.ROOT, "%.6g", d);
        }
        if (o instanceof Boolean b) return b ? "1" : "0";
        return String.valueOf(o);
    }

    static Object pValue(double p) {
        return p < 1e-300 ? "<1e-300" : (Object) p;
    }

    int size() {
        return rows.size();
    }

    Table save(boolean print) throws IOException {
        Files.createDirectories(DIR);
        try (PrintWriter w = new PrintWriter(DIR.resolve(name + ".csv").toFile(), "UTF-8")) {
            w.print('﻿');
            w.println(String.join(";", header));
            rows.forEach(w::println);
        }
        if (print) {
            System.out.println("# " + name);
            System.out.println(String.join(";", header));
            rows.forEach(System.out::println);
        }
        return this;
    }

    Table save() throws IOException {
        return save(true);
    }
}
