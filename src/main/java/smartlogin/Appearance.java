package smartlogin;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

final class Appearance {
    static final Color INK = new Color(0x162741);
    static final Color MUTED = new Color(0x536783);
    static final Color BLUE = new Color(0x1856C9);
    static final Color RED = new Color(0xB12B3E);
    static final Color LINE = new Color(0xD4DEEA);
    static final Font UI = new Font("Leelawadee UI", Font.PLAIN, 15);

    static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    static BufferedImage logo(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        smooth(g);
        g.scale(size / 40d, size / 40d);
        g.setPaint(new GradientPaint(4, 1, new Color(0x36B9F5), 33, 39, new Color(0x2C55EE)));
        g.fill(new RoundRectangle2D.Double(0, 0, 40, 40, 22, 22));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Double(18, 9, 13, 13));
        g.drawLine(20, 20, 10, 30);
        g.drawLine(11, 29, 14, 32);
        g.drawLine(15, 25, 18, 28);
        g.dispose();
        return img;
    }

    static Icon hideIcon() {
        BufferedImage image = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        smooth(g);
        g.setColor(new Color(0xDEEBFF));
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawPolyline(new int[]{4, 9, 14}, new int[]{5, 10, 5}, 3);
        g.drawLine(3, 14, 15, 14);
        g.dispose();
        return new ImageIcon(image);
    }

    static void gear(Graphics2D g, int x, int y) {
        g.translate(x, y);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Ellipse2D.Double(-7, -7, 14, 14));
        g.draw(new Ellipse2D.Double(-2.3, -2.3, 4.6, 4.6));
        for (int i = 0; i < 8; i++) {
            g.draw(new Line2D.Double(7, 0, 9.5, 0));
            g.rotate(Math.PI / 4);
        }
    }

    static JLabel label(String text, int size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(UI.deriveFont(bold ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    static JButton actionButton(String title, Color text, Color fill) {
        JButton button = new JButton(title) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                smooth(g);
                g.setColor(getModel().isPressed() ? fill.darker()
                        : getModel().isRollover() ? (fill == Color.WHITE ? new Color(0xF2F5FA) : fill.darker())
                        : fill);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 15, 15);
                if (isFocusOwner()) {
                    g.setColor(new Color(0x7DA5FD));
                    g.setStroke(new BasicStroke(2));
                    g.drawRoundRect(2, 2, getWidth() - 4, getHeight() - 4, 12, 12);
                }
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setForeground(text);
        button.setFont(UI.deriveFont(Font.BOLD, 15f));
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(8, 16, 8, 16));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    private Appearance() {}
}
