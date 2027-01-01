package com.paybot.core.qr;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Zero-dependency pure-Java SVG rasterizer tailored for img.vietqr.io vector responses.
 * Supports nested &lt;g transform&gt;, &lt;rect&gt;, and &lt;path&gt; with all SVG commands
 * (M/m, L/l, H/h, V/v, C/c, S/s, Q/q, T/t, A/a, Z/z), preserving full RGB colors such as the
 * crimson VietQR heart logo.
 */
public final class VietQrSvgRasterizer {

    private static final Pattern NUMBER_OR_CMD = Pattern.compile(
            "[MmLlHhVvCcSsQqTtAaZz]|[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?"
    );
    private static final Pattern TRANSFORM_FN = Pattern.compile(
            "(translate|scale|rotate|matrix)\\s*\\(([^)]*)\\)"
    );
    private static final Pattern NUMBER_ONLY = Pattern.compile(
            "[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?"
    );

    private VietQrSvgRasterizer() {}

    /**
     * Returns true if the supplied text payload looks like an SVG document.
     */
    public static boolean looksLikeSvg(String content) {
        if (content == null) {
            return false;
        }
        String head = content.substring(0, Math.min(content.length(), 512)).toLowerCase(Locale.ROOT);
        return head.contains("<svg");
    }

    /**
     * Rasterizes an SVG XML string into an ARGB/RGB BufferedImage sized around targetMaxDim.
     */
    public static BufferedImage rasterize(String svgXml, int targetMaxDim) {
        if (!looksLikeSvg(svgXml)) {
            return null;
        }
        try {
            double[] dims = parseSvgDimensions(svgXml);
            double vbX = dims[0];
            double vbY = dims[1];
            double vbW = dims[2];
            double vbH = dims[3];
            if (vbW <= 0 || vbH <= 0) {
                vbW = 500;
                vbH = 500;
            }
            int maxDim = Math.max(128, Math.min(1024, targetMaxDim));
            double scale = maxDim / Math.max(vbW, vbH);
            int outW = Math.max(1, (int) Math.round(vbW * scale));
            int outH = Math.max(1, (int) Math.round(vbH * scale));

            BufferedImage img = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2d = img.createGraphics();
            g2d.setColor(Color.WHITE);
            g2d.fillRect(0, 0, outW, outH);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2d.scale(scale, scale);
            g2d.translate(-vbX, -vbY);

            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            try {
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            } catch (Throwable ignored) {
                // Some minimal JDK XML implementations ignore optional Xerces feature names.
            }

            factory.newSAXParser().parse(new InputSource(new StringReader(svgXml)), new SvgHandler(g2d));
            g2d.dispose();
            return img;
        } catch (Throwable t) {
            return null;
        }
    }

    private static double[] parseSvgDimensions(String svgXml) {
        double vbX = 0, vbY = 0, vbW = 0, vbH = 0;
        Matcher vbMatcher = Pattern.compile("viewBox\\s*=\\s*\"([^\"]+)\"").matcher(svgXml);
        if (vbMatcher.find()) {
            double[] nums = parseNumbers(vbMatcher.group(1));
            if (nums.length >= 4) {
                return new double[]{nums[0], nums[1], nums[2], nums[3]};
            }
        }
        Matcher wMatcher = Pattern.compile("<svg[^>]*\\bwidth\\s*=\\s*\"([0-9.]+)").matcher(svgXml);
        Matcher hMatcher = Pattern.compile("<svg[^>]*\\bheight\\s*=\\s*\"([0-9.]+)").matcher(svgXml);
        if (wMatcher.find()) vbW = parseDoubleSafe(wMatcher.group(1), 500);
        if (hMatcher.find()) vbH = parseDoubleSafe(hMatcher.group(1), 500);
        return new double[]{vbX, vbY, vbW, vbH};
    }

    private static final class StyleState {
        AffineTransform transform;
        Color fill;
        Color stroke;
        double strokeWidth;

        StyleState(AffineTransform transform, Color fill, Color stroke, double strokeWidth) {
            this.transform = new AffineTransform(transform);
            this.fill = fill;
            this.stroke = stroke;
            this.strokeWidth = strokeWidth;
        }

        StyleState copy() {
            return new StyleState(transform, fill, stroke, strokeWidth);
        }
    }

    private static final class SvgHandler extends DefaultHandler {
        private final Graphics2D g2d;
        private final List<StyleState> stack = new ArrayList<>();

        SvgHandler(Graphics2D g2d) {
            this.g2d = g2d;
            this.stack.add(new StyleState(g2d.getTransform(), Color.BLACK, null, 1.0));
        }

        private StyleState current() {
            return stack.get(stack.size() - 1);
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            String tag = qName.toLowerCase(Locale.ROOT);
            StyleState next = current().copy();

            String tr = attrs.getValue("transform");
            if (tr != null && !tr.isBlank()) {
                next.transform.concatenate(parseTransform(tr));
            }
            String fillAttr = attrs.getValue("fill");
            if (fillAttr != null && !fillAttr.isBlank()) {
                next.fill = parseColor(fillAttr, next.fill);
            }
            String strokeAttr = attrs.getValue("stroke");
            if (strokeAttr != null && !strokeAttr.isBlank()) {
                next.stroke = parseColor(strokeAttr, next.stroke);
            }
            String swAttr = attrs.getValue("stroke-width");
            if (swAttr != null && !swAttr.isBlank()) {
                next.strokeWidth = parseDoubleSafe(swAttr, next.strokeWidth);
            }

            stack.add(next);
            g2d.setTransform(next.transform);

            if ("rect".equals(tag)) {
                double x = parseDoubleSafe(attrs.getValue("x"), 0);
                double y = parseDoubleSafe(attrs.getValue("y"), 0);
                double w = parseDoubleSafe(attrs.getValue("width"), 0);
                double h = parseDoubleSafe(attrs.getValue("height"), 0);
                double rx = parseDoubleSafe(attrs.getValue("rx"), 0);
                double ry = parseDoubleSafe(attrs.getValue("ry"), rx);
                if (w > 0 && h > 0) {
                    java.awt.Shape shape = (rx > 0 || ry > 0)
                            ? new RoundRectangle2D.Double(x, y, w, h, rx * 2, ry * 2)
                            : new Rectangle2D.Double(x, y, w, h);
                    paintShape(shape, next);
                }
            } else if ("path".equals(tag)) {
                String d = attrs.getValue("d");
                if (d != null && !d.isBlank()) {
                    Path2D.Double path = parsePath(d);
                    paintShape(path, next);
                }
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            if (stack.size() > 1) {
                stack.remove(stack.size() - 1);
            }
            g2d.setTransform(current().transform);
        }

        private void paintShape(java.awt.Shape shape, StyleState state) {
            if (state.fill != null) {
                g2d.setColor(state.fill);
                // Smooth antialiased rendering for colored logo shapes; crisp edges for dark QR bars
                boolean isQrDark = state.fill.getRed() < 40 && state.fill.getGreen() < 40 && state.fill.getBlue() < 40;
                g2d.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        isQrDark ? RenderingHints.VALUE_ANTIALIAS_OFF : RenderingHints.VALUE_ANTIALIAS_ON
                );
                g2d.fill(shape);
            }
            if (state.stroke != null && state.strokeWidth > 0) {
                g2d.setColor(state.stroke);
                g2d.setStroke(new BasicStroke((float) state.strokeWidth));
                g2d.draw(shape);
            }
        }
    }

    private static AffineTransform parseTransform(String raw) {
        AffineTransform at = new AffineTransform();
        Matcher m = TRANSFORM_FN.matcher(raw);
        while (m.find()) {
            String fn = m.group(1).toLowerCase(Locale.ROOT);
            double[] args = parseNumbers(m.group(2));
            switch (fn) {
                case "translate" -> {
                    double tx = args.length >= 1 ? args[0] : 0;
                    double ty = args.length >= 2 ? args[1] : 0;
                    at.translate(tx, ty);
                }
                case "scale" -> {
                    double sx = args.length >= 1 ? args[0] : 1;
                    double sy = args.length >= 2 ? args[1] : sx;
                    at.scale(sx, sy);
                }
                case "rotate" -> {
                    double deg = args.length >= 1 ? args[0] : 0;
                    if (args.length >= 3) {
                        at.rotate(Math.toRadians(deg), args[1], args[2]);
                    } else {
                        at.rotate(Math.toRadians(deg));
                    }
                }
                case "matrix" -> {
                    if (args.length >= 6) {
                        at.concatenate(new AffineTransform(args[0], args[1], args[2], args[3], args[4], args[5]));
                    }
                }
                default -> {}
            }
        }
        return at;
    }

    private static Color parseColor(String raw, Color fallback) {
        String c = raw.trim().toLowerCase(Locale.ROOT);
        if ("none".equals(c) || "transparent".equals(c)) {
            return null;
        }
        if (c.startsWith("#")) {
            try {
                if (c.length() == 4) {
                    int r = Integer.parseInt(c.substring(1, 2) + c.substring(1, 2), 16);
                    int g = Integer.parseInt(c.substring(2, 3) + c.substring(2, 3), 16);
                    int b = Integer.parseInt(c.substring(3, 4) + c.substring(3, 4), 16);
                    return new Color(r, g, b);
                }
                if (c.length() == 7 || c.length() == 9) {
                    int r = Integer.parseInt(c.substring(1, 3), 16);
                    int g = Integer.parseInt(c.substring(3, 5), 16);
                    int b = Integer.parseInt(c.substring(5, 7), 16);
                    return new Color(r, g, b);
                }
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return switch (c) {
            case "white" -> Color.WHITE;
            case "black" -> Color.BLACK;
            case "red" -> Color.RED;
            case "blue" -> Color.BLUE;
            case "green" -> new Color(0, 128, 0);
            default -> fallback;
        };
    }

    private static double[] parseNumbers(String s) {
        List<Double> list = new ArrayList<>();
        Matcher m = NUMBER_ONLY.matcher(s);
        while (m.find()) {
            list.add(parseDoubleSafe(m.group(), 0));
        }
        double[] out = new double[list.size()];
        for (int i = 0; i < list.size(); i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    private static double parseDoubleSafe(String s, double def) {
        if (s == null || s.isBlank()) {
            return def;
        }
        try {
            return Double.parseDouble(s.replaceAll("[^0-9.+\\-eE]", ""));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /**
     * Parses an SVG path data string including compact arc flags and implicit command repeats.
     */
    static Path2D.Double parsePath(String d) {
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        List<String> tokens = tokenizePath(d);

        double cx = 0, cy = 0;
        double startX = 0, startY = 0;
        double lastCtrlX = 0, lastCtrlY = 0;
        char cmd = ' ';
        char prevCmd = ' ';
        int i = 0;

        while (i < tokens.size()) {
            String tok = tokens.get(i);
            if (tok.length() == 1 && Character.isLetter(tok.charAt(0))) {
                cmd = tok.charAt(0);
                i++;
            }
            if (cmd == 'Z' || cmd == 'z') {
                path.closePath();
                cx = startX;
                cy = startY;
                prevCmd = cmd;
                continue;
            }
            switch (cmd) {
                case 'M', 'm' -> {
                    if (i + 1 >= tokens.size()) return path;
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'm') { x += cx; y += cy; }
                    path.moveTo(x, y);
                    cx = x; cy = y;
                    startX = x; startY = y;
                    prevCmd = cmd;
                    // Subsequent coordinate pairs after M/m are treated as implicit L/l
                    cmd = (cmd == 'm') ? 'l' : 'L';
                }
                case 'L', 'l' -> {
                    if (i + 1 >= tokens.size()) return path;
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'l') { x += cx; y += cy; }
                    path.lineTo(x, y);
                    cx = x; cy = y;
                    prevCmd = cmd;
                }
                case 'H', 'h' -> {
                    if (i >= tokens.size()) return path;
                    double x = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'h') { x += cx; }
                    path.lineTo(x, cy);
                    cx = x;
                    prevCmd = cmd;
                }
                case 'V', 'v' -> {
                    if (i >= tokens.size()) return path;
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'v') { y += cy; }
                    path.lineTo(cx, y);
                    cy = y;
                    prevCmd = cmd;
                }
                case 'C', 'c' -> {
                    if (i + 5 >= tokens.size()) return path;
                    double x1 = Double.parseDouble(tokens.get(i++));
                    double y1 = Double.parseDouble(tokens.get(i++));
                    double x2 = Double.parseDouble(tokens.get(i++));
                    double y2 = Double.parseDouble(tokens.get(i++));
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'c') {
                        x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy;
                    }
                    path.curveTo(x1, y1, x2, y2, x, y);
                    lastCtrlX = x2; lastCtrlY = y2;
                    cx = x; cy = y;
                    prevCmd = cmd;
                }
                case 'S', 's' -> {
                    if (i + 3 >= tokens.size()) return path;
                    double x1 = (prevCmd == 'C' || prevCmd == 'c' || prevCmd == 'S' || prevCmd == 's')
                            ? (2 * cx - lastCtrlX) : cx;
                    double y1 = (prevCmd == 'C' || prevCmd == 'c' || prevCmd == 'S' || prevCmd == 's')
                            ? (2 * cy - lastCtrlY) : cy;
                    double x2 = Double.parseDouble(tokens.get(i++));
                    double y2 = Double.parseDouble(tokens.get(i++));
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 's') { x2 += cx; y2 += cy; x += cx; y += cy; }
                    path.curveTo(x1, y1, x2, y2, x, y);
                    lastCtrlX = x2; lastCtrlY = y2;
                    cx = x; cy = y;
                    prevCmd = cmd;
                }
                case 'Q', 'q' -> {
                    if (i + 3 >= tokens.size()) return path;
                    double x1 = Double.parseDouble(tokens.get(i++));
                    double y1 = Double.parseDouble(tokens.get(i++));
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'q') { x1 += cx; y1 += cy; x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y);
                    lastCtrlX = x1; lastCtrlY = y1;
                    cx = x; cy = y;
                    prevCmd = cmd;
                }
                case 'T', 't' -> {
                    if (i + 1 >= tokens.size()) return path;
                    double x1 = (prevCmd == 'Q' || prevCmd == 'q' || prevCmd == 'T' || prevCmd == 't')
                            ? (2 * cx - lastCtrlX) : cx;
                    double y1 = (prevCmd == 'Q' || prevCmd == 'q' || prevCmd == 'T' || prevCmd == 't')
                            ? (2 * cy - lastCtrlY) : cy;
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 't') { x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y);
                    lastCtrlX = x1; lastCtrlY = y1;
                    cx = x; cy = y;
                    prevCmd = cmd;
                }
                case 'A', 'a' -> {
                    if (i + 6 >= tokens.size()) return path;
                    double rx = Math.abs(Double.parseDouble(tokens.get(i++)));
                    double ry = Math.abs(Double.parseDouble(tokens.get(i++)));
                    double rot = Double.parseDouble(tokens.get(i++));
                    boolean largeArc = Double.parseDouble(tokens.get(i++)) != 0.0;
                    boolean sweep = Double.parseDouble(tokens.get(i++)) != 0.0;
                    double x = Double.parseDouble(tokens.get(i++));
                    double y = Double.parseDouble(tokens.get(i++));
                    if (cmd == 'a') { x += cx; y += cy; }
                    appendArc(path, cx, cy, rx, ry, rot, largeArc, sweep, x, y);
                    cx = x; cy = y;
                    prevCmd = cmd;
                }
                default -> i++;
            }
        }
        return path;
    }

    private static List<String> tokenizePath(String d) {
        List<String> out = new ArrayList<>();
        Matcher m = NUMBER_OR_CMD.matcher(d);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    private static void appendArc(Path2D.Double path, double x0, double y0, double rx, double ry,
                                  double xAxisRotationDeg, boolean largeArcFlag, boolean sweepFlag,
                                  double x, double y) {
        if (x0 == x && y0 == y) return;
        if (rx == 0 || ry == 0) {
            path.lineTo(x, y);
            return;
        }
        double dx2 = (x0 - x) / 2.0;
        double dy2 = (y0 - y) / 2.0;
        double angle = Math.toRadians(xAxisRotationDeg % 360.0);
        double cosAngle = Math.cos(angle);
        double sinAngle = Math.sin(angle);

        double x1 = cosAngle * dx2 + sinAngle * dy2;
        double y1 = -sinAngle * dx2 + cosAngle * dy2;

        double prx = rx * rx;
        double pry = ry * ry;
        double px1 = x1 * x1;
        double py1 = y1 * y1;

        double radiiCheck = px1 / prx + py1 / pry;
        if (radiiCheck > 1.0) {
            double factor = Math.sqrt(radiiCheck);
            rx *= factor;
            ry *= factor;
            prx = rx * rx;
            pry = ry * ry;
        }

        double sign = (largeArcFlag == sweepFlag) ? -1.0 : 1.0;
        double sq = ((prx * pry) - (prx * py1) - (pry * px1)) / ((prx * py1) + (pry * px1));
        sq = Math.max(0.0, sq);
        double coef = sign * Math.sqrt(sq);
        double cx1 = coef * ((rx * y1) / ry);
        double cy1 = coef * -((ry * x1) / rx);

        double sx2 = (x0 + x) / 2.0;
        double sy2 = (y0 + y) / 2.0;
        double cx = sx2 + (cosAngle * cx1 - sinAngle * cy1);
        double cy = sy2 + (sinAngle * cx1 + cosAngle * cy1);

        double ux = (x1 - cx1) / rx;
        double uy = (y1 - cy1) / ry;
        double vx = (-x1 - cx1) / rx;
        double vy = (-y1 - cy1) / ry;

        double n = Math.hypot(ux, uy);
        double angleStart = Math.toDegrees((uy < 0 ? -1.0 : 1.0) * Math.acos(Math.max(-1.0, Math.min(1.0, ux / n))));

        double n2 = Math.hypot(ux, uy) * Math.hypot(vx, vy);
        double p = ux * vx + uy * vy;
        double angleExtent = Math.toDegrees(((ux * vy - uy * vx) < 0 ? -1.0 : 1.0) * Math.acos(Math.max(-1.0, Math.min(1.0, p / n2))));
        if (!sweepFlag && angleExtent > 0) angleExtent -= 360.0;
        else if (sweepFlag && angleExtent < 0) angleExtent += 360.0;

        Arc2D.Double arc = new Arc2D.Double(cx - rx, cy - ry, rx * 2.0, ry * 2.0, -angleStart, -angleExtent, Arc2D.OPEN);
        AffineTransform rotate = AffineTransform.getRotateInstance(angle, cx, cy);
        path.append(rotate.createTransformedShape(arc), true);
    }
}
