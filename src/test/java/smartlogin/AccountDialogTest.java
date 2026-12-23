package smartlogin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

@EnabledOnOs(OS.WINDOWS)
class AccountDialogTest {
    private static Stream<Component> components(Container parent) {
        return Arrays.stream(parent.getComponents()).flatMap(child ->
                child instanceof Container ? Stream.concat(Stream.of(child), components((Container) child)) : Stream.of(child));
    }

    private static SmartLogin dock(Path dir) {
        try { return new SmartLogin(dir); }
        catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    private static JButton saveButton(AccountDialog dialog) {
        return components(dialog).filter(JButton.class::isInstance)
                .map(JButton.class::cast).filter(b -> "บันทึก".equals(b.getText()))
                .findFirst().orElseThrow(AssertionError::new);
    }

    @Test void editFromSettings(@TempDir Path dir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SiteBookTest.seed(dir);
        AccountStore store = new AccountStore(dir);
        store.save(new AccountStore.Account("demo", "before".toCharArray()));
        SiteBook book = new SiteBook(dir);
        SwingUtilities.invokeAndWait(() -> {
            SmartLogin dock = dock(dir);
            AccountDialog dialog = new AccountDialog(dock, book, book.all().get(0), false);
            try {
                List<JTextField> fields = components(dialog).filter(JTextField.class::isInstance)
                        .map(JTextField.class::cast).collect(Collectors.toList());
                JButton save = saveButton(dialog);
                fields.get(0).setText("Main ZTE");
                JTextField username = fields.get(3);
                JPasswordField password = (JPasswordField) fields.get(4);
                assertEquals("demo", username.getText());
                assertTrue(password.echoCharIsSet());
                assertEquals(0, password.getPassword().length);
                username.setText("other");
                save.doClick();
                assertTrue(dialog.isDisplayable(), "A new user must enter their own password");
                password.setText("after");
                save.doClick();
                assertFalse(dialog.isDisplayable());
                assertEquals(0, password.getPassword().length);
            } finally {
                dialog.dispose();
                dock.dispose();
            }
        });
        Site updated = new SiteBook(dir).all().get(0);
        assertEquals("Main ZTE", updated.name);
        try (AccountStore.Account account = AccountStore.open(updated.credentials)) {
            assertEquals("other", account.username());
            assertArrayEquals("after".toCharArray(), account.password());
        }
    }

    @Test void addAndMuteIndependently(@TempDir Path dir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SiteBookTest.seed(dir);
        SiteBook book = new SiteBook(dir);
        SwingUtilities.invokeAndWait(() -> {
            SmartLogin dock = dock(dir);
            AccountDialog dialog = new AccountDialog(dock, book, null, false);
            try {
                List<JTextField> fields = components(dialog).filter(JTextField.class::isInstance)
                        .map(JTextField.class::cast).collect(Collectors.toList());
                fields.get(0).setText("ระบบที่สี่");
                fields.get(1).setText("https://primary.example");
                fields.get(2).setText("https://backup.example");
                JCheckBox mute = components(dialog).filter(JCheckBox.class::isInstance)
                        .map(JCheckBox.class::cast).filter(b -> b.getText().startsWith("ปิดเสียง"))
                        .findFirst().orElseThrow(AssertionError::new);
                mute.doClick();
                saveButton(dialog).doClick();
                assertFalse(dialog.isDisplayable());
            } finally { dialog.dispose(); dock.dispose(); }
        });
        List<Site> all = new SiteBook(dir).all();
        assertEquals(4, all.size());
        assertEquals("ระบบที่สี่", all.get(3).name);
        assertEquals("https://backup.example/", all.get(3).backup);
        assertTrue(all.get(0).muted);
        assertFalse(all.get(3).muted);
        assertFalse(all.get(3).autoLogin(false));
    }

    @Test void saveHttpPairAndLoginMode(@TempDir Path dir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SiteBookTest.seed(dir);
        SiteBook book = new SiteBook(dir);
        SwingUtilities.invokeAndWait(() -> {
            SmartLogin dock = dock(dir);
            AccountDialog dialog = new AccountDialog(dock, book, null, false);
            try {
                List<JTextField> fields = components(dialog).filter(JTextField.class::isInstance)
                        .map(JTextField.class::cast).collect(Collectors.toList());
                fields.get(0).setText("TUAR");
                fields.get(1).setText("http://tuar.example/");
                fields.get(2).setText("http://backup.example/");
                JComboBox<?> mode = (JComboBox<?>) components(dialog).filter(JComboBox.class::isInstance)
                        .findFirst().orElseThrow(AssertionError::new);
                assertTrue(mode.getParent().isVisible());
                assertEquals(Site.LoginMode.AUTO, mode.getSelectedItem());
                mode.setSelectedItem(Site.LoginMode.CLLS);
                saveButton(dialog).doClick();
                assertFalse(dialog.isDisplayable());
            } finally { dialog.dispose(); dock.dispose(); }
        });
        Site saved = new SiteBook(dir).all().get(3);
        assertEquals("http://tuar.example/", saved.primary);
        assertEquals("http://backup.example/", saved.backup);
        assertEquals(Site.LoginMode.CLLS, saved.mute(false).loginMode);
        assertEquals(Site.LoginMode.HR, saved.withLoginMode(Site.LoginMode.HR).loginMode);
        assertFalse(saved.autoLogin(false));
    }

    @Test void hideLeavesOnlyAClickableKeyAndRestoresPosition(@TempDir Path dir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SiteBookTest.seed(dir);
        SwingUtilities.invokeAndWait(() -> {
            SmartLogin dock = dock(dir);
            try {
                dock.showPanel();
                JButton hide = components(dock).filter(JButton.class::isInstance)
                        .map(JButton.class::cast).filter(b -> "Hide".equals(b.getText()))
                        .findFirst().orElseThrow(AssertionError::new);
                assertTrue(hide.isShowing());
                assertEquals(2, hide.getParent().getComponentCount());
                java.awt.Rectangle original = dock.getBounds();
                hide.doClick(0);
                assertTrue(dock.isShowing());
                assertFalse(hide.isShowing());
                JButton icon = (JButton) dock.getContentPane();
                assertNotNull(icon.getIcon());
                assertTrue(icon.getText() == null || icon.getText().isEmpty());
                assertEquals(36, dock.getWidth());
                assertEquals(36, dock.getHeight());
                assertEquals(original.x + original.width, dock.getX() + dock.getWidth());
                assertEquals(original.y + original.height, dock.getY() + dock.getHeight());
                icon.doClick(0);
                assertTrue(hide.isShowing());
                assertEquals(original, dock.getBounds());
                assertEquals(3, components(dock).filter(SiteRow.class::isInstance).count());
                hide.doClick(0);
                dock.setVisible(false);
                dock.showPanel();
                assertTrue(hide.isShowing());
                assertEquals(original, dock.getBounds());
            } finally { dock.dispose(); }
        });
    }

    @Test void draggingKeyMovesThePanelWithoutOpeningIt(@TempDir Path dir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SiteBookTest.seed(dir);
        SwingUtilities.invokeAndWait(() -> {
            SmartLogin dock = dock(dir);
            try {
                dock.showPanel();
                java.awt.Rectangle original = dock.getBounds();
                JButton hide = components(dock).filter(JButton.class::isInstance)
                        .map(JButton.class::cast).filter(b -> "Hide".equals(b.getText()))
                        .findFirst().orElseThrow(AssertionError::new);
                hide.doClick(0);
                JButton icon = (JButton) dock.getContentPane();
                dragLeft(dock, icon);
                assertTrue(icon.isShowing());
                icon.doClick(0);
                original.translate(-50, 0);
                assertEquals(original, dock.getBounds());
                SmartLogin next = dock(dir);
                try { assertEquals(original, next.getBounds()); }
                finally { next.dispose(); }
            } finally { dock.dispose(); }
        });
    }

    private static void dragLeft(SmartLogin dock, JButton button) {
        java.awt.Point start = dock.getLocation();
        for (int type : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_RELEASED}) {
            int offset = type == MouseEvent.MOUSE_PRESSED ? 0 : -50;
            button.dispatchEvent(new MouseEvent(button, type, System.currentTimeMillis(),
                    MouseEvent.BUTTON1_DOWN_MASK, 15, 15, start.x + 15 + offset, start.y + 15, 1, false,
                    MouseEvent.BUTTON1));
        }
    }

    @Test void dragAndRestore(@TempDir Path dir) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SiteBookTest.seed(dir);
        SwingUtilities.invokeAndWait(() -> {
            SmartLogin dock = dock(dir);
            try {
                JButton button = components(dock).filter(SiteRow.class::isInstance).map(SiteRow.class::cast)
                        .findFirst().orElseThrow(AssertionError::new).open;
                for (java.awt.event.ActionListener listener : button.getActionListeners()) button.removeActionListener(listener);
                button.addActionListener(e -> fail("Dragging must not submit credentials"));
                java.awt.Point start = dock.getLocation();
                dragLeft(dock, button);
                assertEquals(start.x - 50, dock.getX());
                SmartLogin next = dock(dir);
                try { assertEquals(dock.getLocation(), next.getLocation()); }
                finally { next.dispose(); }
            } finally {
                dock.dispose();
            }
        });
    }
}
