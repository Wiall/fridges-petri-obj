package fridges;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Chart {
    static final Path DIR = Path.of("results", "figures");
    private static final Color[] PALETTE = {
            new Color(0x1f4e9c), new Color(0xc0392b), new Color(0x2e8b57), new Color(0xd68910),
            new Color(0x7d3c98), new Color(0x17202a), new Color(0x2c9fa8)};
    private static final int W = 900, H = 620;

    private enum Style { LINE, POINTS, LINE_POINTS }

    private record Series(String name, double[] x, double[] y, double[] err, Style style, Color color, float width) { }

    private record Mark(double value, String label, boolean vertical) { }

    private final String title, xLabel, yLabel;
    private final List<Series> series = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private boolean logY;
    private double[] yRange;

    Chart(String title, String xLabel, String yLabel) {
        this.title = title;
        this.xLabel = xLabel;
        this.yLabel = yLabel;
    }

    private Color next() {
        return PALETTE[series.size() % PALETTE.length];
    }

    Chart line(String name, double[] x, double[] y) {
        series.add(new Series(name, x, y, null, Style.LINE, next(), 1.6f));
        return this;
    }

    Chart thinLine(String name, double[] x, double[] y) {
        series.add(new Series(name, x, y, null, Style.LINE, next(), 0.9f));
        return this;
    }

    Chart linePoints(String name, double[] x, double[] y, double[] err) {
        series.add(new Series(name, x, y, err, Style.LINE_POINTS, next(), 1.6f));
        return this;
    }

    Chart points(String name, double[] x, double[] y) {
        series.add(new Series(name, x, y, null, Style.POINTS, next(), 1f));
        return this;
    }

    Chart hline(double y, String label) {
        marks.add(new Mark(y, label, false));
        return this;
    }

    Chart vline(double x, String label) {
        marks.add(new Mark(x, label, true));
        return this;
    }

    Chart logY() {
        logY = true;
        return this;
    }

    Chart yRange(double lo, double hi) {
        yRange = new double[]{lo, hi};
        return this;
    }

    void save(String file) throws IOException {
        saveGrid(file, 1, List.of(this));
    }

    static void saveGrid(String file, int cols, List<Chart> charts) throws IOException {
        int rows = (charts.size() + cols - 1) / cols;
        BufferedImage img = new BufferedImage(W * cols, H * rows, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int i = 0; i < charts.size(); i++) charts.get(i).draw(g, (i % cols) * W, (i / cols) * H);
        g.dispose();
        Files.createDirectories(DIR);
        ImageIO.write(img, "png", DIR.resolve(file + ".png").toFile());
    }

    private void draw(Graphics2D g, int ox, int oy) {
        g.setStroke(new BasicStroke(1f));
        Font font = new Font("Arial", Font.PLAIN, 26), small = new Font("Arial", Font.PLAIN, 23);
        int left = ox + 130, right = ox + W - 30, top = oy + (title.isEmpty() ? 30 : 70), bottom = oy + H - 105;

        double[] xr = range(true), yr = yRange != null ? yRange : range(false);
        double[] xt = ticks(xr[0], xr[1], false), yt = ticks(yr[0], yr[1], logY);
        xr = new double[]{Math.min(xr[0], xt[0]), Math.max(xr[1], xt[xt.length - 1])};
        if (yRange == null) yr = new double[]{Math.min(yr[0], yt[0]), Math.max(yr[1], yt[yt.length - 1])};
        final double[] fx = xr, fy = yr;
        Mapper m = new Mapper() {
            public double x(double v) { return left + (v - fx[0]) / (fx[1] - fx[0]) * (right - left); }
            public double y(double v) {
                double a = logY ? Math.log10(v) : v, lo = logY ? Math.log10(fy[0]) : fy[0], hi = logY ? Math.log10(fy[1]) : fy[1];
                return bottom - (a - lo) / (hi - lo) * (bottom - top);
            }
        };

        g.setFont(small);
        FontMetrics fm = g.getFontMetrics();
        for (double v : xt) {
            int x = (int) Math.round(m.x(v));
            g.setColor(new Color(0xe5e5e5));
            g.drawLine(x, top, x, bottom);
            g.setColor(Color.DARK_GRAY);
            String s = fmt(v);
            g.drawString(s, x - fm.stringWidth(s) / 2, bottom + 30);
        }
        for (double v : yt) {
            if (v < yr[0] - 1e-12 || v > yr[1] + 1e-12) continue;
            int y = (int) Math.round(m.y(v));
            g.setColor(new Color(0xe5e5e5));
            g.drawLine(left, y, right, y);
            g.setColor(Color.DARK_GRAY);
            String s = fmt(v);
            g.drawString(s, left - 10 - fm.stringWidth(s), y + 8);
        }
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1f));
        g.drawRect(left, top, right - left, bottom - top);

        g.setFont(font);
        fm = g.getFontMetrics();
        g.drawString(xLabel, (left + right) / 2 - fm.stringWidth(xLabel) / 2, bottom + 75);
        AffineTransform at = g.getTransform();
        g.rotate(-Math.PI / 2, ox + 30, (top + bottom) / 2.0);
        g.drawString(yLabel, ox + 30 - fm.stringWidth(yLabel) / 2, (top + bottom) / 2 + 8);
        g.setTransform(at);
        if (!title.isEmpty()) {
            g.setFont(font.deriveFont(Font.BOLD));
            fm = g.getFontMetrics();
            g.drawString(title, (left + right) / 2 - fm.stringWidth(title) / 2, oy + 45);
        }

        g.setFont(small);
        fm = g.getFontMetrics();
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{7, 5}, 0));
        g.setColor(new Color(0x555555));
        for (Mark k : marks) {
            if (k.vertical()) {
                int x = (int) Math.round(m.x(k.value()));
                g.drawLine(x, top, x, bottom);
                if (!k.label().isEmpty()) g.drawString(k.label(), x + 6, top + 26);
            } else {
                int y = (int) Math.round(m.y(k.value()));
                g.drawLine(left, y, right, y);
                if (!k.label().isEmpty()) g.drawString(k.label(), left + 8, y - 7);
            }
        }

        java.awt.Shape clip = g.getClip();
        g.setClip(left, top, right - left + 1, bottom - top + 1);
        for (Series s : series) {
            g.setColor(s.color());
            g.setStroke(new BasicStroke(s.width()));
            if (s.style() != Style.POINTS) {
                Path2D path = new Path2D.Double();
                boolean started = false;
                for (int i = 0; i < s.x().length; i++) {
                    if (!finite(s.y()[i])) {
                        started = false;
                        continue;
                    }
                    double px = m.x(s.x()[i]), py = m.y(s.y()[i]);
                    if (started) path.lineTo(px, py);
                    else path.moveTo(px, py);
                    started = true;
                }
                g.draw(path);
            }
            if (s.style() != Style.LINE) {
                for (int i = 0; i < s.x().length; i++) {
                    if (!finite(s.y()[i])) continue;
                    int px = (int) Math.round(m.x(s.x()[i])), py = (int) Math.round(m.y(s.y()[i]));
                    if (s.err() != null && finite(s.err()[i])) {
                        int y1 = (int) Math.round(m.y(s.y()[i] - s.err()[i])), y2 = (int) Math.round(m.y(s.y()[i] + s.err()[i]));
                        g.drawLine(px, y1, px, y2);
                        g.drawLine(px - 4, y1, px + 4, y1);
                        g.drawLine(px - 4, y2, px + 4, y2);
                    }
                    int r = s.style() == Style.POINTS ? 5 : 6;
                    g.fillOval(px - r, py - r, 2 * r, 2 * r);
                }
            }
        }
        g.setClip(clip);

        List<Series> named = series.stream().filter(s -> !s.name().isEmpty()).toList();
        if (!named.isEmpty()) {
            int lw = 0;
            for (Series s : named) lw = Math.max(lw, fm.stringWidth(s.name()));
            int bw = lw + 60, bh = named.size() * 31 + 12, bx = right - bw - 10, by = top + 10;
            g.setColor(new Color(255, 255, 255, 235));
            g.fillRect(bx, by, bw, bh);
            g.setColor(Color.GRAY);
            g.setStroke(new BasicStroke(1));
            g.drawRect(bx, by, bw, bh);
            for (int i = 0; i < named.size(); i++) {
                Series s = named.get(i);
                int y = by + 29 + i * 31;
                g.setColor(s.color());
                g.setStroke(new BasicStroke(2));
                if (s.style() != Style.POINTS) g.drawLine(bx + 8, y - 8, bx + 38, y - 8);
                if (s.style() != Style.LINE) g.fillOval(bx + 18, y - 13, 10, 10);
                g.setColor(Color.BLACK);
                g.drawString(s.name(), bx + 48, y);
            }
        }
    }

    private interface Mapper {
        double x(double v);

        double y(double v);
    }

    private static boolean finite(double v) {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    private double[] range(boolean xAxis) {
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (Series s : series) {
            double[] v = xAxis ? s.x() : s.y();
            for (int i = 0; i < v.length; i++) {
                if (!finite(v[i]) || (!xAxis && logY && v[i] <= 0)) continue;
                double e = !xAxis && s.err() != null && finite(s.err()[i]) ? s.err()[i] : 0;
                lo = Math.min(lo, v[i] - e);
                hi = Math.max(hi, v[i] + e);
            }
        }
        for (Mark k : marks) {
            if (k.vertical() == xAxis) {
                lo = Math.min(lo, k.value());
                hi = Math.max(hi, k.value());
            }
        }
        if (!xAxis && logY) lo = Math.max(lo, 1e-12);
        if (lo == hi) {
            lo -= 1;
            hi += 1;
        }
        return new double[]{lo, hi};
    }

    private static double[] ticks(double lo, double hi, boolean log) {
        if (log) {
            int a = (int) Math.floor(Math.log10(lo)), b = (int) Math.ceil(Math.log10(hi));
            double[] t = new double[b - a + 1];
            for (int i = 0; i <= b - a; i++) t[i] = Math.pow(10, a + i);
            return t;
        }
        double raw = (hi - lo) / 6, p = Math.pow(10, Math.floor(Math.log10(raw))), f = raw / p;
        double step = (f < 1.5 ? 1 : f < 3 ? 2 : f < 7 ? 5 : 10) * p;
        double start = Math.floor(lo / step) * step, end = Math.ceil(hi / step) * step;
        int n = (int) Math.round((end - start) / step) + 1;
        double[] t = new double[n];
        for (int i = 0; i < n; i++) t[i] = start + i * step;
        return t;
    }

    private static final DecimalFormat FMT = new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("uk-UA")));
    private static final DecimalFormat SCI = new DecimalFormat("0.#E0", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("uk-UA")));

    static String fmt(double v) {
        if (Math.abs(v) < 1e-12) return "0";
        if (Math.abs(v) < 1e-3 || Math.abs(v) >= 1e7) return SCI.format(v);
        synchronized (FMT) {
            return FMT.format(v).replace(' ', ' ');
        }
    }
}
