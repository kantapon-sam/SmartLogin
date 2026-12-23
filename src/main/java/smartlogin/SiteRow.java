package smartlogin;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import static smartlogin.Appearance.*;

final class SiteRow extends JPanel {
    static final int ROW_WIDTH = 212, ROW_HEIGHT = 60, SPLIT = ROW_WIDTH - 42;
    private static final BufferedImage KEY = logo(40);
    final JButton open = button();
    final JButton edit = button();
    private final Site site;
    private String status;

    SiteRow(Site site, String status) {
        super(null);
        this.site = site;
        this.status = status;
        setOpaque(false);
        setPreferredSize(new Dimension(ROW_WIDTH, ROW_HEIGHT));
        open.setBounds(0, 0, SPLIT, ROW_HEIGHT);
        edit.setBounds(SPLIT, 0, ROW_WIDTH - SPLIT, ROW_HEIGHT);
        open.setToolTipText(site.name + "  •  " + java.net.URI.create(site.primary).getHost()
                + (site.muted ? "  •  ปิดเสียง" : "  •  เปิดเสียง") + "  •  คลิกขวาเพื่อเปิดเมนู");
        open.getAccessibleContext().setAccessibleName(site.name);
        edit.setToolTipText("ตั้งค่า " + site.name);
        edit.getAccessibleContext().setAccessibleName(edit.getToolTipText());
        add(open);
        add(edit);
    }

    private JButton button() {
        JButton button = new JButton();
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.getModel().addChangeListener(e -> repaint());
        return button;
    }

    private static String fit(FontMetrics font, String name) {
        int limit = SPLIT - 65;
        if (font.stringWidth(name) <= limit) return name;
        while (!name.isEmpty() && font.stringWidth(name + "…") > limit) {
            name = name.substring(0, name.offsetByCodePoints(name.length(), -1));
        }
        return name + "…";
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        smooth(g);
        g.setPaint(new GradientPaint(0, 0, new Color(0x1B3459), ROW_WIDTH, ROW_HEIGHT, new Color(0x0F1E37)));
        g.fillRoundRect(0, 0, ROW_WIDTH, ROW_HEIGHT, 34, 34);
        g.setColor(new Color(255, 255, 255, 95));
        g.draw(new RoundRectangle2D.Double(.5, .5, ROW_WIDTH - 1, ROW_HEIGHT - 1, 33, 33));
        if (open.getModel().isRollover() || edit.getModel().isRollover()) {
            boolean overGear = edit.getModel().isRollover();
            g.setColor(new Color(255, 255, 255, 28));
            g.fillRoundRect(overGear ? SPLIT + 3 : 4, 5, overGear ? 34 : SPLIT - 8, 50, 22, 22);
        }
        g.drawImage(KEY, 10, 10, null);
        if (site.muted) {
            g.setColor(INK);
            g.fillOval(34, 34, 20, 20);
            g.setColor(new Color(0xB8E4FF));
            g.fillPolygon(new int[]{37,40,43,43,40,37},new int[]{42,42,39,49,46,46},6);
            g.setStroke(new BasicStroke(1.5f));
            g.drawLine(46, 42, 50, 46);
            g.drawLine(46, 46, 50, 42);
        }
        g.setColor(Color.WHITE);
        g.setFont(UI.deriveFont(Font.BOLD, 16f));
        for (float size = 15f; size >= 13f && g.getFontMetrics().stringWidth(site.name) > SPLIT - 65; size--) {
            g.setFont(UI.deriveFont(Font.BOLD, size));
        }
        g.drawString(fit(g.getFontMetrics(), site.name), 59, 26);
        g.setColor(new Color(0x9FE7FA));
        g.setFont(UI.deriveFont(13f));
        g.drawString(fit(g.getFontMetrics(), status), 59, 45);
        g.setColor(new Color(0x485E80));
        g.drawLine(SPLIT, 15, SPLIT, 45);
        g.setColor(new Color(0xDEEBFF));
        gear(g, SPLIT + 20, 30);
        g.dispose();
    }

    void update(String text) {
        status = text;
        repaint();
    }
}
