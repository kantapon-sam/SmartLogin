package smartlogin;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.FutureTask;
import static smartlogin.Appearance.*;

public final class SmartLogin extends JDialog {
    private static final int ICON_SIZE = 36;
    private final JButton showIcon = new JButton(new ImageIcon(logo(ICON_SIZE)));
    private JPanel panel;
    private final SiteBook book;
    private final SiteTls tls;
    private final Path positionFile;
    private final Map<String, SiteRow> rows = new HashMap<>();
    private final Map<String, BrowserSession> sessions = new HashMap<>();
    private final Map<String, String> states = new HashMap<>();
    private boolean exiting;
    private boolean checking, installing;
    private Releases.Release available;
    private TrayIcon tray;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.put("OptionPane.messageFont", UI);
                UIManager.put("OptionPane.buttonFont", UI);
                UIManager.put("ToolTip.font", UI.deriveFont(14f));
                Path directory = Paths.get(System.getenv("LOCALAPPDATA"), "SmartLogin");
                Files.createDirectories(directory);
                FileChannel channel = FileChannel.open(directory.resolve("running.lock"),
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                FileLock lock = channel.tryLock();
                if (lock == null) {
                    channel.close();
                    Files.write(directory.resolve("show"), new byte[0]);
                    return;
                }
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try { lock.release(); channel.close(); } catch (IOException ignored) {}
                }));
                SmartLogin panel = new SmartLogin(directory);
                panel.installTray();
                panel.showPanel();
                panel.checkUpdates(false);
                // Let Playwright unpack its bundled driver before the first click. No site is opened.
                Thread warmup = new Thread(() -> {
                    try (com.microsoft.playwright.Playwright ignored = Athena.driver()) {
                        // Playwright keeps the extracted driver for this JVM.
                    } catch (RuntimeException ignored) {
                        // A user-initiated launch will report any persistent error.
                    }
                }, "SmartLogin-prepare");
                warmup.setDaemon(true);
                warmup.start();
                new Timer(1000, e -> {
                    try {
                        if (Files.deleteIfExists(directory.resolve("show"))) panel.showPanel();
                    } catch (IOException ignored) {}
                }).start();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, "เปิด SmartLogin ไม่ได้ กรุณาตรวจสอบสิทธิ์ของ Windows",
                        "SmartLogin", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }

    SmartLogin(Path directory) throws IOException {
        super((Frame) null, "SmartLogin", false);
        book = new SiteBook(directory);
        tls = new SiteTls(directory, this::approveCertificate);
        positionFile = directory.resolve("position.txt");
        setUndecorated(true);
        setType(Type.UTILITY);
        setAlwaysOnTop(true);
        setAutoRequestFocus(false);
        setBackground(new Color(0, true));
        setIconImage(logo(40));
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { exit(); }
        });

        showIcon.setContentAreaFilled(false);
        showIcon.setBorder(BorderFactory.createEmptyBorder());
        showIcon.setFocusPainted(false);
        showIcon.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        showIcon.setToolTipText("คลิกเพื่อแสดงปุ่มทั้งหมด • ลากเพื่อย้าย");
        showIcon.getAccessibleContext().setAccessibleName("Show SmartLogin");
        showIcon.addActionListener(e -> showPanel());
        addDragHandler(null, showIcon);
        rebuild();
        restorePosition();
    }

    private void rebuild() {
        panel = new JPanel(new BorderLayout(0, 5));
        panel.setOpaque(false);
        JPanel buttons = new JPanel(new GridLayout(0, 1, 0, 5));
        buttons.setOpaque(false);
        rows.clear();
        for (Site site : book.all()) {
            SiteRow row = new SiteRow(site, currentState(site));
            row.open.addActionListener(e -> launch(site, false));
            row.edit.addActionListener(e -> configure(site));
            rows.put(site.id, row);
            buttons.add(row);
            addDragHandler(site, row.open, row.edit);
        }
        int count = book.all().size();
        int maxRows = Math.max(1, (workArea(getGraphicsConfiguration().getDevice()).height - 80) / 65);
        if (count > maxRows) {
            JScrollPane scroll = new JScrollPane(buttons, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                    JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(null);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setUnitIncrement(65);
            scroll.setPreferredSize(new Dimension(SiteRow.ROW_WIDTH + scroll.getVerticalScrollBar().getPreferredSize().width,
                    maxRows * 65 - 5));
            panel.add(scroll);
        } else if (count > 0) panel.add(buttons);

        JPanel footer = new JPanel(new GridLayout(1, 2, 5, 0));
        footer.setOpaque(false);
        footer.setPreferredSize(new Dimension(SiteRow.ROW_WIDTH, 34));
        JButton add = actionButton("+  เพิ่มเว็บ", Color.WHITE, INK);
        add.setBorder(BorderFactory.createEmptyBorder());
        add.addActionListener(e -> configure(null));
        JButton hide = actionButton("Hide", Color.WHITE, new Color(0x274469));
        hide.setBorder(BorderFactory.createEmptyBorder());
        hide.setIcon(hideIcon());
        hide.setIconTextGap(7);
        hide.setToolTipText("ย่อเหลือไอคอนกุญแจ • คลิกไอคอนเพื่อแสดงอีกครั้ง");
        hide.addActionListener(e -> collapsePanel());
        addDragHandler(null, add, hide);
        footer.add(add);
        footer.add(hide);
        panel.add(footer, BorderLayout.SOUTH);
        setContentPane(panel);
        pack();
        if (isShowing() && !isOnScreen(getLocation())) resetPosition();
        repaint();
    }

    private String currentState(Site site) {
        if (states.containsKey(site.id)) return states.get(site.id);
        return site.credentials == null ? "เปิดเว็บไซต์" : "เข้าสู่ระบบ";
    }

    private void update(String id, String status) {
        if (status == null) states.remove(id);
        else states.put(id, status);
        for (Site site : book.all()) {
            if (site.id.equals(id)) rows.get(id).update(currentState(site));
        }
    }

    private boolean active(Site site) {
        return site != null && sessions.containsKey(site.id);
    }

    private void configure(Site site) {
        if (exiting || installing) return;
        new AccountDialog(this, book, site, active(site)).setVisible(true);
        rebuild();
    }

    private <T> T prompt(java.util.function.Supplier<T> question, T cancelled) {
        FutureTask<T> ask = new FutureTask<>(() -> exiting ? cancelled : question.get());
        SwingUtilities.invokeLater(ask);
        try { return ask.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return cancelled; }
        catch (java.util.concurrent.ExecutionException e) { return cancelled; }
    }

    private boolean approveCertificate(String origin, String fingerprint) {
        return prompt(() -> JOptionPane.showConfirmDialog(this, new Object[]{
                        "โปรดยืนยันใบรับรองของ " + origin,
                        "ตรวจสอบค่า SHA-256 กับผู้ดูแลระบบก่อนยอมรับ",
                        fingerprint.substring(0, 32) + "  " + fingerprint.substring(32),
                        "ยืนยันและจำใบรับรองนี้เฉพาะเว็บนี้หรือไม่?"
                }, "SmartLogin", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION, false);
    }

    private Site.LoginMode chooseMode(Site site) {
        return prompt(() -> {
            Object[] options = {"HR", "CLLS", "ยกเลิก"};
            int choice = JOptionPane.showOptionDialog(this, "เลือกวิธีเข้าสู่ระบบ", site.name,
                    JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
            if (choice == 0) return Site.LoginMode.HR;
            if (choice == 1) return Site.LoginMode.CLLS;
            return Site.LoginMode.AUTO;
        }, Site.LoginMode.AUTO);
    }

    private void launch(Site site, boolean backup) {
        if (exiting || installing || (backup && site.backup.isEmpty())) return;
        String key = site.id;
        BrowserSession current = sessions.get(key);
        if (current != null) {
            current.bringToFront();
            return;
        }
        update(site.id, "กำลังตรวจเว็บ…");
        BrowserSession session = new BrowserSession(site, tls, backup, () -> chooseMode(site),
                text -> update(site.id, text), failure -> {
            sessions.remove(key);
            update(site.id, null);
            if (exiting) {
                if (sessions.isEmpty()) System.exit(0);
                return;
            }
            if (failure != null) JOptionPane.showMessageDialog(this, failure, site.name, JOptionPane.WARNING_MESSAGE);
        });
        sessions.put(key, session);
        new Thread(session, "SmartLogin-browser").start();
    }

    private void exit() {
        if (installing) return;
        if (sessions.isEmpty()) System.exit(0);
        if (JOptionPane.showConfirmDialog(this, "ปิด SmartLogin และหน้าต่างเว็บทั้งหมดที่โปรแกรมเปิดไว้?",
                "ออกจากโปรแกรม", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            exiting = true;
            for (BrowserSession session : sessions.values()) session.close();
        }
    }

    private void checkUpdates(boolean manual) {
        if (checking || installing || exiting) return;
        if (Releases.CURRENT == null) {
            if (manual) JOptionPane.showMessageDialog(this, "กรุณาเปิดโปรแกรมจากไฟล์ SmartLogin.jar");
            return;
        }
        checking = true;
        new SwingWorker<Releases.Release, Void>() {
            @Override protected Releases.Release doInBackground() throws IOException {
                return Releases.latest(Releases.CURRENT);
            }
            @Override protected void done() {
                checking = false;
                if (exiting) return;
                try { available = get(); }
                catch (Exception error) {
                    if (manual) JOptionPane.showMessageDialog(SmartLogin.this,
                            "ตรวจรุ่นจาก GitHub ไม่ได้ กรุณาลองใหม่ภายหลัง");
                    return;
                }
                if (available == null) {
                    if (manual) JOptionPane.showMessageDialog(SmartLogin.this,
                            "SmartLogin " + Releases.CURRENT + " เป็นรุ่นล่าสุดแล้ว");
                } else {
                    if (manual && !sessions.isEmpty()) JOptionPane.showMessageDialog(SmartLogin.this,
                            "มีรุ่น " + available.version + " เมื่อปิดเว็บที่เปิดจาก SmartLogin ครบแล้ว โปรแกรมจะถามอีกครั้ง");
                    offerUpdate();
                }
            }
        }.execute();
    }

    private void offerUpdate() {
        if (available == null || installing || exiting) return;
        if (!sessions.isEmpty() || !isVisible() || java.util.Arrays.stream(getOwnedWindows())
                .anyMatch(w -> w instanceof Dialog && w.isShowing())) {
            Timer later = new Timer(4000, e -> offerUpdate());
            later.setRepeats(false);
            later.start();
            return;
        }
        Releases.Release next = available;
        available = null;
        if (JOptionPane.showOptionDialog(this,
                "SmartLogin " + Releases.CURRENT + "  →  " + next.version
                        + "\nดาวน์โหลดจาก GitHub ตรวจสอบไฟล์ และเปิดโปรแกรมใหม่\nปุ่มและบัญชีเดิมจะยังอยู่ในเครื่อง",
                "มีรุ่นใหม่", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null,
                new String[]{"อัปเดตตอนนี้", "ภายหลัง"}, "อัปเดตตอนนี้") != 0) return;
        if (exiting || !sessions.isEmpty()) return;
        installing = true;
        JDialog progress = new JDialog(this, "SmartLogin", true);
        progress.setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
        body.add(label("กำลังดาวน์โหลดและตรวจสอบรุ่น " + next.version + "…", 15, true, INK));
        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(true);
        body.add(bar, BorderLayout.SOUTH);
        progress.setContentPane(body);
        progress.pack();
        progress.setLocationRelativeTo(null);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws IOException {
                UpdateInstaller.prepare(next);
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    UpdateInstaller.start(next);
                    System.exit(0);
                } catch (Exception e) {
                    installing = false;
                    progress.dispose();
                    JOptionPane.showMessageDialog(SmartLogin.this,
                            "ดาวน์โหลดหรือตรวจสอบไฟล์ไม่สำเร็จ ยังคงใช้รุ่นเดิม");
                }
            }
        }.execute();
        progress.setVisible(true);
    }

    private void collapsePanel() {
        int x = getX() + getWidth() - ICON_SIZE;
        int y = getY() + getHeight() - ICON_SIZE;
        setContentPane(showIcon);
        setBounds(x, y, ICON_SIZE, ICON_SIZE);
        validate();
        repaint();
    }

    // Keep the lower right corner fixed, even after dragging the icon to another screen.
    private Point panelPosition() {
        if (getContentPane() != showIcon) return getLocation();
        int x = getX() + getWidth() - panel.getWidth();
        int y = getY() + getHeight() - panel.getHeight();
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle area = workArea(device);
            if (area.contains(getBounds())) {
                return new Point(Math.max(area.x, x), Math.max(area.y, y));
            }
        }
        return new Point(x, y);
    }

    void showPanel() {
        if (getContentPane() == showIcon) {
            Point position = panelPosition();
            setContentPane(panel);
            setBounds(new Rectangle(position, panel.getSize()));
            validate();
            repaint();
        }
        if (!isOnScreen(getLocation())) resetPosition();
        setVisible(true);
        toFront();
    }

    private void installTray() {
        if (!SystemTray.isSupported()) return;
        PopupMenu menu = new PopupMenu();
        MenuItem show = new MenuItem("Show SmartLogin");
        MenuItem account = new MenuItem("Add website");
        MenuItem quit = new MenuItem("Exit");
        menu.add(show);
        menu.add(account);
        MenuItem updates = new MenuItem("Check for updates");
        updates.addActionListener(e -> { showPanel(); checkUpdates(true); });
        menu.add(updates);
        menu.addSeparator();
        menu.add(quit);
        show.addActionListener(e -> showPanel());
        account.addActionListener(e -> { showPanel(); configure(null); });
        quit.addActionListener(e -> exit());
        tray = new TrayIcon(logo(32), "SmartLogin", menu);
        tray.setImageAutoSize(true);
        tray.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && (!isVisible() || getContentPane() == showIcon)) showPanel();
            }
        });
        tray.addActionListener(e -> showPanel());
        try { SystemTray.getSystemTray().add(tray); }
        catch (AWTException e) { tray = null; }
    }

    private void showMenu(Site site, MouseEvent event) {
        JPopupMenu menu = new JPopupMenu();
        if (site != null) {
            menu.add(active(site) ? "กลับไปที่หน้าต่างเว็บ" : "เปิดเว็บหลัก").addActionListener(e -> launch(site, false));
            if (!active(site) && site.usesTuar() && site.autoLogin(false)) {
                menu.add("เข้า TUAR แบบ HR").addActionListener(e -> launch(site.withLoginMode(Site.LoginMode.HR), false));
                menu.add("เข้า TUAR แบบ CLLS").addActionListener(e -> launch(site.withLoginMode(Site.LoginMode.CLLS), false));
            }
            if (!active(site) && !site.backup.isEmpty()) menu.add("เปิดเว็บสำรอง").addActionListener(e -> launch(site, true));
            JCheckBoxMenuItem mute = new JCheckBoxMenuItem("ปิดเสียงเมื่อเปิดเว็บ", site.muted);
            mute.addActionListener(e -> {
                try {
                    book.save(site.mute(mute.isSelected()));
                    rebuild();
                    if (active(site)) JOptionPane.showMessageDialog(this, "ค่าจะมีผลเมื่อปิดเว็บนี้แล้วเปิดใหม่");
                } catch (IOException | RuntimeException failed) {
                    JOptionPane.showMessageDialog(this, "บันทึกการตั้งค่าเสียงไม่ได้");
                }
            });
            menu.add(mute);
            menu.add("ตั้งค่าปุ่มและเว็บไซต์").addActionListener(e -> configure(site));
            menu.addSeparator();
        }
        if (getContentPane() == showIcon) {
            menu.add("แสดงปุ่มทั้งหมด").addActionListener(e -> showPanel());
        } else {
            menu.add("เพิ่มเว็บ").addActionListener(e -> configure(null));
        }
        menu.add("ย้ายกลับด้านขวา").addActionListener(e -> { resetPosition(); savePosition(); });
        if (tray != null) menu.add("ซ่อนทั้งหมด").addActionListener(e -> setVisible(false));
        JMenuItem updates = menu.add((checking ? "กำลังตรวจรุ่น…" : "ตรวจสอบอัปเดต")
                + (Releases.CURRENT == null ? "" : "  ·  " + Releases.CURRENT));
        updates.setEnabled(!checking && !installing);
        updates.addActionListener(e -> checkUpdates(true));
        menu.addSeparator();
        menu.add("ออกจากโปรแกรม").addActionListener(e -> exit());
        for (Component item : menu.getComponents()) item.setFont(UI);
        menu.show(event.getComponent(), event.getX(), event.getY());
    }

    private void addDragHandler(Site site, JButton... buttons) {
        MouseAdapter drag = new MouseAdapter() {
            private Point start, origin;
            private boolean moving;
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) { showMenu(site, e); return; }
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                start = e.getLocationOnScreen();
                origin = getLocation();
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (start == null || !moving && start.distance(e.getLocationOnScreen()) < 5) return;
                moving = true;
                ButtonModel model = ((JButton) e.getSource()).getModel();
                model.setArmed(false);
                model.setPressed(false);
                setLocation(origin.x + e.getXOnScreen() - start.x, origin.y + e.getYOnScreen() - start.y);
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (moving) {
                    if (!isOnScreen(getLocation())) resetPosition();
                    savePosition();
                }
                moving = false;
                start = null;
            }
        };
        for (JButton button : buttons) {
            button.addMouseListener(drag);
            button.addMouseMotionListener(drag);
        }
    }

    private static Rectangle workArea(GraphicsDevice device) {
        GraphicsConfiguration gc = device.getDefaultConfiguration();
        Rectangle r = gc.getBounds();
        Insets i = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(r.x + i.left, r.y + i.top, r.width - i.left - i.right, r.height - i.top - i.bottom);
    }

    private boolean isOnScreen(Point point) {
        Rectangle panel = new Rectangle(point.x, point.y, getWidth(), getHeight());
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            if (workArea(device).contains(panel)) return true;
        }
        return false;
    }

    private void resetPosition() {
        Rectangle r = workArea(GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice());
        int rightMargin = Math.round(r.width * .055f);
        setLocation(r.x + r.width - getWidth() - rightMargin,
                r.y + Math.min(r.height - getHeight(), Math.max(0, Math.round(r.height * .58f) - getHeight() / 2)));
    }

    private void restorePosition() {
        try {
            String[] xy = new String(Files.readAllBytes(positionFile), StandardCharsets.UTF_8).trim().split(",");
            if (xy.length == 2) {
                Point p = new Point(Integer.parseInt(xy[0]), Integer.parseInt(xy[1]));
                if (isOnScreen(p)) { setLocation(p); return; }
            }
        } catch (IOException | NumberFormatException ignored) {}
        resetPosition();
    }

    private void savePosition() {
        Point position = panelPosition();
        try { Files.write(positionFile, (position.x + "," + position.y).getBytes(StandardCharsets.UTF_8)); }
        catch (IOException ignored) {}
    }
}
