package code.filipesz.docshelper.services;

import code.filipesz.docshelper.dto.NoteDocument;
import code.filipesz.docshelper.dto.NoteDocument.DrawingTool;
import code.filipesz.docshelper.dto.NoteDocument.Page;
import code.filipesz.docshelper.dto.NoteDocument.Point;
import code.filipesz.docshelper.dto.NoteDocument.Stroke;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

final class NotebookPageRenderer {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 620;

    private NotebookPageRenderer() {}

    static byte[] renderPng(Page page, String paperColor) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(parseHexColor(paperColor, Color.decode(NoteDocument.DEFAULT_PAPER_COLOR)));
            g.fillRect(0, 0, WIDTH, HEIGHT);

            for (Stroke stroke : page.strokes()) {
                List<Point> points = stroke.points();
                if (points == null || points.isEmpty()) continue;

                if (stroke.tool() == DrawingTool.IMAGE) {
                    drawImage(g, stroke);
                    continue;
                }
                if (stroke.tool() == DrawingTool.TEXT) {
                    drawText(g, stroke);
                    continue;
                }

                float strokeWidth = stroke.width().floatValue();
                float alpha = stroke.tool() == DrawingTool.HIGHLIGHTER ? 0.34f : 1.0f;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                g.setColor(parseHexColor(stroke.color(), Color.DARK_GRAY));
                g.setStroke(new BasicStroke(strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

                Point first = points.get(0);
                double startX = first.x().doubleValue() * WIDTH;
                double startY = first.y().doubleValue() * HEIGHT;

                if (points.size() == 1) {
                    double r = strokeWidth / 2.0;
                    g.fill(new Ellipse2D.Double(startX - r, startY - r, strokeWidth, strokeWidth));
                } else {
                    Path2D.Double path = new Path2D.Double();
                    path.moveTo(startX, startY);
                    for (int i = 1; i < points.size(); i++) {
                        Point pt = points.get(i);
                        path.lineTo(pt.x().doubleValue() * WIDTH, pt.y().doubleValue() * HEIGHT);
                    }
                    g.draw(path);
                }
            }
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Nie udało się wyrenderować strony zeszytu.", e);
        }
    }

    private static void drawText(Graphics2D g, Stroke stroke) {
        if (stroke.text() == null || stroke.text().isBlank()) return;
        Point origin = stroke.points().get(0);
        int size = Math.max(8, stroke.width().intValue());
        g.setComposite(AlphaComposite.SrcOver);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(parseHexColor(stroke.color(), Color.DARK_GRAY));
        g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, size));
        int x = (int) Math.round(origin.x().doubleValue() * WIDTH);
        double y = origin.y().doubleValue() * HEIGHT + g.getFontMetrics().getAscent();
        for (String line : stroke.text().split("\n", -1)) {
            g.drawString(line, x, (float) y);
            y += size * 1.25;
        }
    }

    private static void drawImage(Graphics2D g, Stroke stroke) {
        String data = stroke.image();
        if (data == null || stroke.points().size() < 2) return;
        int comma = data.indexOf(',');
        if (comma < 0) return;
        try {
            byte[] bytes = java.util.Base64.getDecoder().decode(data.substring(comma + 1));
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (img == null) return;
            Point a = stroke.points().get(0);
            Point b = stroke.points().get(1);
            int x = (int) Math.round(a.x().doubleValue() * WIDTH);
            int y = (int) Math.round(a.y().doubleValue() * HEIGHT);
            int w = (int) Math.round((b.x().doubleValue() - a.x().doubleValue()) * WIDTH);
            int h = (int) Math.round((b.y().doubleValue() - a.y().doubleValue()) * HEIGHT);
            if (w <= 0 || h <= 0) return;
            g.setComposite(AlphaComposite.SrcOver);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, x, y, w, h, null);
        } catch (IllegalArgumentException | IOException ignored) {
            // Uszkodzony obraz pomijamy przy renderowaniu strony.
        }
    }

    private static Color parseHexColor(String hex, Color fallback) {
        if (hex == null || !hex.matches("#[0-9a-fA-F]{6}")) {
            return fallback;
        }
        return Color.decode(hex);
    }
}
