package smartlogin;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.util.Arrays;
import static smartlogin.Appearance.*;

final class AccountDialog extends JDialog {
    private final SiteBook book;
    private final Site original;
    private final JTextField name = new JTextField();
    private final JTextField primary = new JTextField();
    private final JTextField backup = new JTextField();
    private final JTextField username = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JCheckBox share = check("ใช้บัญชีนี้เข้าสู่เว็บสำรองด้วย");
    private final JCheckBox mute = check("ปิดเสียงทุกแท็บที่เปิดจากปุ่มนี้");
    private final JComboBox<Site.LoginMode> mode = new JComboBox<>(Site.LoginMode.values());
    private final JLabel hint = label(" ", 13, false, MUTED);
    private final JLabel error = label(" ", 14, false, RED);
    private String savedName;

    AccountDialog(Window owner, SiteBook book, Site site, boolean active) {
        super(owner, "SmartLogin  •  " + (site == null ? "เพิ่มเว็บ" : "ตั้งค่าเว็บ"), ModalityType.APPLICATION_MODAL);
        this.book = book;
        original = site;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setIconImage(logo(48));
        setResizable(false);
        setAlwaysOnTop(true);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(new EmptyBorder(17, 23, 16, 23));
        setContentPane(form);

        JLabel heading = label(site == null ? "เพิ่มเว็บ" : "ตั้งค่าปุ่มและเว็บไซต์", 20, true, INK);
        heading.setIcon(new ImageIcon(logo(34)));
        heading.setIconTextGap(10);
        row(form, heading, 0);
        field(form, "ชื่อปุ่ม", name);
        field(form, "URL หลัก  (http:// หรือ https://)", primary);
        field(form, "URL สำรอง  (ถ้ามี)", backup);
        row(form, share, 3);
        JPanel modeRow = new JPanel(new BorderLayout(10, 0));
        modeRow.setOpaque(false);
        modeRow.add(label("วิธีเข้าสู่ระบบ", 15, true, INK), BorderLayout.WEST);
        mode.setFont(UI);
        mode.setSelectedItem(site == null ? Site.LoginMode.AUTO : site.loginMode);
        modeRow.add(mode, BorderLayout.CENTER);
        row(form, modeRow, 5);
        row(form, label("เว็บที่มีปุ่มเดียวจะใช้ปุ่มนั้นเสมอ ถ้ามี HR และ CLLS จึงใช้ค่าที่เลือก", 13, false, MUTED), 2);
        row(form, new JSeparator(), 10);
        field(form, "ชื่อผู้ใช้  (เว้นว่างเพื่อเปิดเว็บอย่างเดียว)", username);
        field(form, "รหัสผ่าน", password);
        char mask = password.getEchoChar();
        JCheckBox reveal = check("แสดงรหัสที่พิมพ์");
        reveal.addActionListener(e -> password.setEchoChar(reveal.isSelected() ? (char) 0 : mask));
        JPanel options = new JPanel(new BorderLayout(8, 0));
        options.setOpaque(false);
        options.add(hint);
        options.add(reveal, BorderLayout.EAST);
        row(form, options, 3);
        row(form, mute, 6);
        row(form, label(active ? "ปิดหน้าต่างเว็บนี้แล้วเปิดใหม่เพื่อใช้ค่าที่แก้ไข"
                : "บัญชีจะถูกเข้ารหัสและเก็บไว้ใน Windows เครื่องนี้", 13, false, active ? BLUE : MUTED), 4);
        row(form, error, 3);

        JButton save = actionButton("บันทึก", Color.WHITE, BLUE);
        JButton cancel = actionButton("ยกเลิก", MUTED, Color.WHITE);
        JButton remove = actionButton("ลบปุ่ม", RED, Color.WHITE);
        JPanel footer = new JPanel(new BorderLayout());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        footer.setOpaque(false);
        actions.setOpaque(false);
        actions.add(cancel);
        actions.add(save);
        if (site != null && !active) footer.add(remove, BorderLayout.WEST);
        footer.add(actions, BorderLayout.EAST);
        row(form, footer, 4);

        mute.setSelected(site == null || site.muted);
        if (site != null) {
            name.setText(site.name);
            primary.setText(site.primary);
            backup.setText(site.backup);
            share.setSelected(site.backupLogin);
            if (site.credentials != null) {
                try (AccountStore.Account account = AccountStore.open(site.credentials)) {
                    savedName = account.username();
                    username.setText(savedName);
                } catch (IOException | RuntimeException e) {
                    error.setText("อ่านบัญชีเดิมไม่ได้ กรุณาตั้งค่าใหม่");
                }
            }
        }
        DocumentListener update = new DocumentListener() {
            private void change(DocumentEvent e) {
                if (e.getDocument() == backup.getDocument() || e.getDocument() == primary.getDocument()) {
                    share.setSelected(false);
                }
                updateHint();
            }
            @Override public void insertUpdate(DocumentEvent e) { change(e); }
            @Override public void removeUpdate(DocumentEvent e) { change(e); }
            @Override public void changedUpdate(DocumentEvent e) { change(e); }
        };
        for (JTextField field : new JTextField[]{username, primary, backup}) {
            field.getDocument().addDocumentListener(update);
        }
        updateHint();
        save.addActionListener(e -> save());
        cancel.addActionListener(e -> dispose());
        remove.addActionListener(e -> remove());
        getRootPane().setDefaultButton(save);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        pack();
        setLocationRelativeTo(owner);
    }

    private static JCheckBox check(String text) {
        JCheckBox box = new JCheckBox(text);
        box.setOpaque(false);
        box.setForeground(INK);
        box.setFont(UI.deriveFont(14f));
        return box;
    }

    private boolean canKeepPassword() {
        return username.getText().trim().equals(savedName) && original != null
                && primary.getText().trim().equals(original.primary);
    }

    private void updateHint() {
        boolean hasUser = !username.getText().trim().isEmpty();
        share.setEnabled(!backup.getText().trim().isEmpty() && hasUser);
        if (!share.isEnabled()) share.setSelected(false);
        hint.setText(!hasUser ? "เปิดเว็บโดยไม่กรอกบัญชี" : canKeepPassword()
                ? "เว้นว่างเพื่อใช้รหัสผ่านเดิม" : "กรอกรหัสผ่านของบัญชีนี้");
    }

    private static void row(JPanel parent, Component component, int gap) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(gap, 0, 0, 0);
        parent.add(component, c);
    }

    private static void field(JPanel parent, String caption, JTextField field) {
        JLabel label = label(caption, 15, true, INK);
        label.setLabelFor(field);
        row(parent, label, 8);
        field.setFont(UI.deriveFont(16f));
        field.setForeground(INK);
        field.setPreferredSize(new Dimension(424, 36));
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(LINE), new EmptyBorder(4, 10, 4, 10)));
        row(parent, field, 5);
    }


    private boolean approveHttpLogin(Site changed, boolean newAccount) {
        if (changed.credentials == null) return true;
        boolean httpMain = changed.primary.startsWith("http://") && newAccount;
        boolean httpSpare = changed.backupLogin && changed.backup.startsWith("http://")
                && (newAccount || original == null || !original.backupLogin || !original.backup.equals(changed.backup));
        if (!httpMain && !httpSpare) return true;
        String hosts = (httpMain ? "\nเว็บหลัก  " + java.net.URI.create(changed.primary).getAuthority() : "")
                + (httpSpare ? "\nเว็บสำรอง  " + java.net.URI.create(changed.backup).getAuthority() : "");
        String message = "HTTP ไม่เข้ารหัสข้อมูลระหว่างทาง ผู้ที่เข้าถึงเครือข่ายอาจอ่านรหัสผ่านได้"
                + hosts + "\n\nอนุญาตให้กรอกบัญชีอัตโนมัติที่เว็บนี้หรือไม่?";
        Object[] options = {"กลับไปแก้ไข", "ยืนยันและบันทึก"};
        return JOptionPane.showOptionDialog(this, message, "ยืนยันการใช้ HTTP",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]) == 1;
    }

    private void save() {
        char[] value = password.getPassword();
        try {
            String user = username.getText().trim();
            String address = Site.address(primary.getText());
            byte[] secret = null;
            if (user.isEmpty()) {
                if (value.length != 0) throw new IllegalArgumentException("กรุณาใส่ชื่อผู้ใช้ด้วย");
            } else if (canKeepPassword() && value.length == 0) {
                secret = original.credentials;
            } else {
                if (value.length == 0) throw new IllegalArgumentException("เมื่อเปลี่ยนเว็บหรือชื่อผู้ใช้ ให้กรอกรหัสผ่านใหม่");
                if (address.contains("/portal-athena/") && (user.length() > 30 || value.length > 128)) {
                    throw new IllegalArgumentException("Athena รับชื่อผู้ใช้ 1–30 และรหัสผ่าน 1–128 ตัวอักษร");
                }
                secret = AccountStore.seal(new AccountStore.Account(user, value));
            }
            Site changed = new Site(original == null ? null : original.id, name.getText(), address,
                    backup.getText(), share.isSelected(), mute.isSelected(), secret,
                    (Site.LoginMode) mode.getSelectedItem());
            if (!approveHttpLogin(changed, !canKeepPassword() || value.length > 0)) return;
            if (secret == null && original != null && original.credentials != null
                    && !confirm("ลบบัญชีที่บันทึกไว้สำหรับปุ่มนี้หรือไม่?")) return;
            book.save(changed);
            dispose();
        } catch (IllegalArgumentException e) {
            error.setText(e.getMessage());
        } catch (IOException | RuntimeException e) {
            error.setText("บันทึกไม่ได้ กรุณาตรวจสอบสิทธิ์ของ Windows");
        } finally {
            Arrays.fill(value, (char) 0);
        }
    }

    private boolean confirm(String text) {
        return JOptionPane.showConfirmDialog(this, text, "SmartLogin",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    private void remove() {
        if (!confirm("ลบปุ่ม " + original.name + " พร้อมข้อมูลบัญชีที่บันทึกไว้หรือไม่?")) return;
        try {
            book.remove(original);
            dispose();
        } catch (IOException | RuntimeException e) {
            error.setText("ลบไม่ได้ กรุณาตรวจสอบสิทธิ์ของ Windows");
        }
    }

    @Override public void dispose() {
        password.setText("");
        super.dispose();
    }
}
