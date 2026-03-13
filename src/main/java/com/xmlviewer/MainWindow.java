package com.xmlviewer;

import com.formdev.flatlaf.*;
import com.formdev.flatlaf.extras.FlatAnimatedLafChange;
import com.formdev.flatlaf.util.SystemFileChooser;

import javax.swing.*;
import javax.swing.tree.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.*;
import java.awt.event.*;
import java.io.File;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * The single application window.
 *
 * Layout (BorderLayout):
 *   CENTER — JSplitPane (horizontal)
 *     LEFT  — JScrollPane wrapping JTree (XML structure)
 *     RIGHT — JScrollPane wrapping JTextArea (node detail)
 *
 * Drag-and-drop is registered on both panels so the entire window
 * surface acts as a drop target for .xml files.
 */
public class MainWindow extends JFrame {

    private static final int DEFAULT_WIDTH  = 1100;
    private static final int DEFAULT_HEIGHT = 700;
    // Divider at ~40% of default width
    private static final int DEFAULT_DIVIDER = 440;

    private final Preferences prefs;
    private final XmlParser   xmlParser;

    private final JTree      xmlTree;
    private final JTextArea  detailArea;
    private final JSplitPane splitPane;
    private final JScrollPane treeScrollPane;
    private final JScrollPane detailScrollPane;
    private final JComboBox<String> historyCombo;
    private final JComboBox<String> themeCombo;

    private static final String[] THEME_NAMES =
            { "Dracula", "Flat Dark", "Darcula", "IntelliJ", "Flat Light" };

    /** Guard flag — prevents the history action listener from re-firing while we update the combo. */
    private boolean updatingHistory = false;

    /** Currently loaded file (may be null). */
    private File currentFile;

    public MainWindow(Preferences prefs) {
        super(App.APP_TITLE);
        this.prefs     = prefs;
        this.xmlParser = new XmlParser();

        // ------------------------------------------------------------------ //
        // Detail area (right panel) — must be initialized before the tree
        // selection listener, which references detailArea
        // ------------------------------------------------------------------ //
        detailArea = new JTextArea();
        detailArea.setEditable(false);
        detailArea.setBackground(Color.decode(App.COLOR_BG));
        detailArea.setForeground(Color.decode(App.COLOR_FG));
        detailArea.setCaretColor(Color.decode(App.COLOR_FG));
        detailArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        detailArea.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        detailArea.setLineWrap(true);
        detailArea.setWrapStyleWord(true);

        // ------------------------------------------------------------------ //
        // XML tree (left panel)
        // ------------------------------------------------------------------ //
        xmlTree = new JTree(new DefaultTreeModel(null));
        xmlTree.setCellRenderer(new XmlTreeCellRenderer());
        xmlTree.setRootVisible(true);
        xmlTree.setShowsRootHandles(true);
        xmlTree.setBackground(Color.decode(App.COLOR_BG));
        xmlTree.setForeground(Color.decode(App.COLOR_FG));
        // Remove default row highlight border on focus — Dracula handles it
        xmlTree.setFocusable(true);

        // Show node details on selection change
        xmlTree.addTreeSelectionListener(e -> {
            DefaultMutableTreeNode node =
                    (DefaultMutableTreeNode) xmlTree.getLastSelectedPathComponent();
            if (node == null) {
                detailArea.setText("");
                return;
            }
            Object userObj = node.getUserObject();
            if (userObj instanceof XmlParser.NodeInfo info) {
                detailArea.setText(buildDetailText(info));
                detailArea.setCaretPosition(0);
            }
        });

        treeScrollPane = new JScrollPane(xmlTree);
        treeScrollPane.setBorder(BorderFactory.createEmptyBorder());
        treeScrollPane.getViewport().setBackground(Color.decode(App.COLOR_BG));
        treeScrollPane.setBackground(Color.decode(App.COLOR_BG));
        treeScrollPane.getVerticalScrollBar().setUnitIncrement(16);

        detailScrollPane = new JScrollPane(detailArea);
        detailScrollPane.setBorder(BorderFactory.createEmptyBorder());
        detailScrollPane.getViewport().setBackground(Color.decode(App.COLOR_BG));
        detailScrollPane.setBackground(Color.decode(App.COLOR_BG));
        detailScrollPane.getVerticalScrollBar().setUnitIncrement(16);

        // ------------------------------------------------------------------ //
        // Split pane
        // ------------------------------------------------------------------ //
        splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeScrollPane, detailScrollPane);
        splitPane.setDividerLocation(DEFAULT_DIVIDER);
        splitPane.setBackground(Color.decode(App.COLOR_BG));
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        // Make the divider itself dark
        splitPane.setUI(new javax.swing.plaf.basic.BasicSplitPaneUI() {
            @Override
            public javax.swing.plaf.basic.BasicSplitPaneDivider createDefaultDivider() {
                javax.swing.plaf.basic.BasicSplitPaneDivider divider =
                        super.createDefaultDivider();
                divider.setBackground(Color.decode(App.COLOR_CURRENT));
                return divider;
            }
        });

        // ------------------------------------------------------------------ //
        // History combo (recent files dropdown)
        // ------------------------------------------------------------------ //
        historyCombo = new JComboBox<>();
        historyCombo.setBackground(Color.decode(App.COLOR_CURRENT));
        historyCombo.setForeground(Color.decode(App.COLOR_FG));
        historyCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof String path && !path.startsWith("\u2014")) {
                    setText(new File(path).getName());
                    setToolTipText(path);
                } else {
                    setToolTipText(null);
                }
                setBackground(isSelected ? Color.decode(App.COLOR_PURPLE)
                                         : Color.decode(App.COLOR_CURRENT));
                setForeground(Color.decode(App.COLOR_FG));
                setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
                return this;
            }
        });
        historyCombo.addActionListener(e -> {
            if (updatingHistory) return;
            int idx = historyCombo.getSelectedIndex();
            if (idx <= 0) return;
            String path = (String) historyCombo.getSelectedItem();
            if (path == null) return;
            File f = new File(path);
            if (f.exists()) {
                ensureTreeViewportHasTree();
                openFile(f);
            } else {
                JOptionPane.showMessageDialog(this,
                        "File no longer exists:\n" + path,
                        "File Not Found", JOptionPane.WARNING_MESSAGE);
                saveToHistory(null); // rebuild list without the missing file
            }
        });

        JLabel recentLabel = new JLabel("Recent: ");
        recentLabel.setForeground(Color.decode(App.COLOR_COMMENT));
        recentLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));

        // ------------------------------------------------------------------ //
        // Theme combo
        // ------------------------------------------------------------------ //
        themeCombo = new JComboBox<>(THEME_NAMES);
        themeCombo.setMaximumSize(new Dimension(130, 28));

        themeCombo.addActionListener(e -> {
            if (updatingHistory) return;
            String name = (String) themeCombo.getSelectedItem();
            if (name != null) {
                prefs.put(App.PREF_THEME, name);
                try { prefs.flush(); } catch (Exception ignored) {}
                switchTheme(name);
            }
        });

        JLabel themeLabel = new JLabel("Theme: ");
        themeLabel.setForeground(Color.decode(App.COLOR_COMMENT));
        themeLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));

        JPanel themePanel = new JPanel(new BorderLayout(4, 0));
        themePanel.setOpaque(false);
        themePanel.add(themeLabel,  BorderLayout.WEST);
        themePanel.add(themeCombo,  BorderLayout.CENTER);

        JPanel topBar = new JPanel(new BorderLayout(6, 0));
        topBar.setBackground(Color.decode(App.COLOR_CURRENT));
        topBar.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        topBar.add(recentLabel,  BorderLayout.WEST);
        topBar.add(historyCombo, BorderLayout.CENTER);
        topBar.add(themePanel,   BorderLayout.EAST);

        // ------------------------------------------------------------------ //
        // Root panel
        // ------------------------------------------------------------------ //
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Color.decode(App.COLOR_BG));
        root.add(topBar,    BorderLayout.NORTH);
        root.add(splitPane, BorderLayout.CENTER);
        setContentPane(root);

        // ------------------------------------------------------------------ //
        // Window setup
        // ------------------------------------------------------------------ //
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                savePreferences();
                dispose();
                System.exit(0);
            }
        });

        restorePreferences();

        // Reflect saved theme in the combo without triggering the action listener
        updatingHistory = true;
        themeCombo.setSelectedItem(prefs.get(App.PREF_THEME, "Dracula"));
        updatingHistory = false;

        showPlaceholder();
        registerDropTarget();
        registerKeyBindings();
        loadHistory();
    }

    // ======================================================================= //
    // Public API
    // ======================================================================= //

    /**
     * Parses and displays the given XML file.
     * Safe to call from any thread — marshals to the EDT internally.
     */
    public void openFile(File file) {
        final File absFile = file.getAbsoluteFile();
        if (!absFile.isFile()) return;

        SwingUtilities.invokeLater(() -> {
            ensureTreeViewportHasTree();
            try {
                DefaultTreeModel model = xmlParser.parse(absFile);
                currentFile = absFile;

                xmlTree.setModel(model);

                // Expand the root so its direct children are immediately visible
                xmlTree.expandRow(0);

                // Clear and seed the detail area with root element info
                DefaultMutableTreeNode rootNode =
                        (DefaultMutableTreeNode) model.getRoot();
                if (rootNode != null && rootNode.getUserObject() instanceof XmlParser.NodeInfo info) {
                    detailArea.setText(buildDetailText(info));
                    detailArea.setCaretPosition(0);
                }

                // Select the root node
                xmlTree.setSelectionRow(0);

                setTitle(absFile.getName() + " \u2014 " + App.APP_TITLE);
                saveToHistory(absFile);

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(
                        this,
                        "Could not parse XML file:\n" + ex.getMessage(),
                        "Parse Error",
                        JOptionPane.ERROR_MESSAGE
                );
            }
        });
    }

    // ======================================================================= //
    // Detail text builder
    // ======================================================================= //

    /**
     * Formats a NodeInfo into a human-readable string for the detail panel.
     */
    private String buildDetailText(XmlParser.NodeInfo info) {
        return switch (info.type) {
            case ELEMENT -> {
                StringBuilder sb = new StringBuilder();
                sb.append("<").append(info.tagName).append(">\n");
                if (!info.attributes.isEmpty()) {
                    sb.append("\nAttributes:\n");
                    for (Map.Entry<String, String> entry : info.attributes.entrySet()) {
                        sb.append("  ").append(entry.getKey())
                          .append(" = ").append(entry.getValue()).append("\n");
                    }
                } else {
                    sb.append("\n(no attributes)");
                }
                yield sb.toString();
            }
            case TEXT    -> info.textContent;
            case COMMENT -> info.textContent;
            case CDATA   -> info.textContent;
        };
    }

    // ======================================================================= //
    // History — recent files
    // ======================================================================= //

    /** Reads saved history from Preferences and populates the combo. */
    private void loadHistory() {
        updatingHistory = true;
        try {
            historyCombo.removeAllItems();
            historyCombo.addItem("\u2014 Recent Files \u2014");
            int count = prefs.getInt(App.PREF_HISTORY_COUNT, 0);
            for (int i = 0; i < count; i++) {
                String path = prefs.get(App.PREF_HISTORY_PREFIX + i, null);
                if (path != null && new File(path).exists()) {
                    historyCombo.addItem(path);
                }
            }
        } finally {
            updatingHistory = false;
        }
    }

    /**
     * Adds {@code file} to the front of the recent-files list (or {@code null} to
     * just prune stale entries), persists to Preferences, and refreshes the combo.
     */
    private void saveToHistory(File file) {
        java.util.List<String> list = new java.util.ArrayList<>();
        if (file != null) list.add(file.getAbsolutePath());

        int count = prefs.getInt(App.PREF_HISTORY_COUNT, 0);
        for (int i = 0; i < count && list.size() < App.HISTORY_MAX; i++) {
            String p = prefs.get(App.PREF_HISTORY_PREFIX + i, null);
            if (p != null && new File(p).exists()
                    && (file == null || !p.equals(file.getAbsolutePath()))) {
                list.add(p);
            }
        }

        prefs.putInt(App.PREF_HISTORY_COUNT, list.size());
        for (int i = 0; i < list.size(); i++) {
            prefs.put(App.PREF_HISTORY_PREFIX + i, list.get(i));
        }
        try { prefs.flush(); } catch (Exception ignored) {}

        loadHistory();
        updatingHistory = true;
        historyCombo.setSelectedIndex(0);
        updatingHistory = false;
    }

    // ======================================================================= //
    // Placeholder
    // ======================================================================= //

    private void showPlaceholder() {
        // Show an empty tree and a prompt in the detail area
        xmlTree.setModel(new DefaultTreeModel(null));
        detailArea.setText("");
        setTitle(App.APP_TITLE);
        currentFile = null;

        // Draw a centred label in the tree scroll pane viewport
        JLabel label = new JLabel("Drop an XML file here");
        label.setForeground(Color.decode(App.COLOR_COMMENT));
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        label.setVerticalAlignment(SwingConstants.CENTER);
        treeScrollPane.setViewportView(label);
        treeScrollPane.getViewport().setBackground(Color.decode(App.COLOR_BG));
    }

    /**
     * Restores the tree scroll pane's viewport to the actual JTree
     * (called after the first successful file load, if the placeholder is showing).
     */
    private void ensureTreeViewportHasTree() {
        if (treeScrollPane.getViewport().getView() != xmlTree) {
            treeScrollPane.setViewportView(xmlTree);
            treeScrollPane.getViewport().setBackground(Color.decode(App.COLOR_BG));
        }
    }

    // ======================================================================= //
    // Drag and drop
    // ======================================================================= //

    private void registerDropTarget() {
        DropTargetAdapter adapter = new DropTargetAdapter() {
            @Override
            public void dragEnter(DropTargetDragEvent dtde) {
                if (isXmlDrop(dtde.getCurrentDataFlavors())) {
                    dtde.acceptDrag(DnDConstants.ACTION_COPY);
                    splitPane.setBorder(BorderFactory.createLineBorder(
                            Color.decode(App.COLOR_PURPLE), 2));
                } else {
                    dtde.rejectDrag();
                }
            }

            @Override
            public void dragExit(DropTargetEvent dte) {
                splitPane.setBorder(BorderFactory.createEmptyBorder());
            }

            @Override
            public void drop(DropTargetDropEvent dtde) {
                splitPane.setBorder(BorderFactory.createEmptyBorder());
                try {
                    dtde.acceptDrop(DnDConstants.ACTION_COPY);
                    @SuppressWarnings("unchecked")
                    List<File> files = (List<File>)
                            dtde.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (!files.isEmpty()) {
                        File dropped = files.get(0);
                        if (dropped.getName().toLowerCase().endsWith(".xml")) {
                            ensureTreeViewportHasTree();
                            openFile(dropped);
                        } else {
                            JOptionPane.showMessageDialog(
                                    MainWindow.this,
                                    "Only .xml files are supported.",
                                    "Unsupported file type",
                                    JOptionPane.WARNING_MESSAGE
                            );
                        }
                    }
                    dtde.dropComplete(true);
                } catch (Exception ex) {
                    dtde.dropComplete(false);
                }
            }
        };

        // Register on both sub-components so the full window surface is a target
        new DropTarget(treeScrollPane,  DnDConstants.ACTION_COPY_OR_MOVE, adapter, true);
        new DropTarget(detailScrollPane, DnDConstants.ACTION_COPY_OR_MOVE, adapter, true);
    }

    private boolean isXmlDrop(DataFlavor[] flavors) {
        for (DataFlavor f : flavors) {
            if (DataFlavor.javaFileListFlavor.equals(f)) return true;
        }
        return false;
    }

    // ======================================================================= //
    // Key bindings
    // ======================================================================= //

    private void registerKeyBindings() {
        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

        // Cmd/Ctrl+W or Escape — quit
        ActionListener quit = e -> {
            savePreferences();
            dispose();
            System.exit(0);
        };
        getRootPane().registerKeyboardAction(quit,
                KeyStroke.getKeyStroke(KeyEvent.VK_W, shortcut),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(quit,
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        // Cmd/Ctrl+O — open file dialog
        getRootPane().registerKeyboardAction(e -> openFileDialog(),
                KeyStroke.getKeyStroke(KeyEvent.VK_O, shortcut),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        // Cmd/Ctrl+R — reload current file
        getRootPane().registerKeyboardAction(e -> {
            if (currentFile != null) {
                ensureTreeViewportHasTree();
                openFile(currentFile);
            }
        }, KeyStroke.getKeyStroke(KeyEvent.VK_R, shortcut),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        // Cmd/Ctrl+E — expand all nodes
        getRootPane().registerKeyboardAction(e -> expandAll(),
                KeyStroke.getKeyStroke(KeyEvent.VK_E, shortcut),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        // Cmd/Ctrl+Shift+E — collapse all nodes (back to root only)
        getRootPane().registerKeyboardAction(e -> collapseAll(),
                KeyStroke.getKeyStroke(KeyEvent.VK_E, shortcut | InputEvent.SHIFT_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    /** Expands every row in the tree. */
    private void expandAll() {
        for (int i = 0; i < xmlTree.getRowCount(); i++) {
            xmlTree.expandRow(i);
        }
    }

    /** Collapses all rows except the root. */
    private void collapseAll() {
        // Collapse from the bottom up so parent collapse doesn't re-index children
        for (int i = xmlTree.getRowCount() - 1; i > 0; i--) {
            xmlTree.collapseRow(i);
        }
    }

    private void openFileDialog() {
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle("Open XML File");
        chooser.setFileFilter(new SystemFileChooser.FileNameExtensionFilter(
                "XML files (*.xml)", "xml"));
        if (currentFile != null) {
            chooser.setCurrentDirectory(currentFile.getParentFile());
        }
        if (chooser.showOpenDialog(this) == SystemFileChooser.APPROVE_OPTION) {
            ensureTreeViewportHasTree();
            openFile(chooser.getSelectedFile());
        }
    }

    // ======================================================================= //
    // Preferences — window size/position/split divider
    // ======================================================================= //
    // Theme switching
    // ======================================================================= //

    private void switchTheme(String name) {
        FlatAnimatedLafChange.showSnapshot();
        try {
            UIManager.setLookAndFeel(App.lafForName(name));
        } catch (UnsupportedLookAndFeelException ex) {
            return;
        }
        FlatLaf.updateUI();
        applyThemeColors();
    }

    /**
     * Re-applies colors to components with hardcoded overrides so they
     * stay consistent after a theme switch.
     */
    private void applyThemeColors() {
        Color bg        = UIManager.getColor("Panel.background");
        Color fg        = UIManager.getColor("Label.foreground");
        Color barBg     = UIManager.getColor("ToolBar.background");
        if (barBg == null) barBg = bg;

        xmlTree.setBackground(bg);
        xmlTree.setForeground(fg);
        treeScrollPane.getViewport().setBackground(bg);
        treeScrollPane.setBackground(bg);

        detailArea.setBackground(bg);
        detailArea.setForeground(fg);
        detailScrollPane.getViewport().setBackground(bg);
        detailScrollPane.setBackground(bg);

        splitPane.setBackground(bg);

        // Repaint to flush the old colors
        SwingUtilities.updateComponentTreeUI(getRootPane());
    }

    // ======================================================================= //

    private void restorePreferences() {
        int x       = prefs.getInt(App.PREF_X, -1);
        int y       = prefs.getInt(App.PREF_Y, -1);
        int w       = prefs.getInt(App.PREF_WIDTH,  DEFAULT_WIDTH);
        int h       = prefs.getInt(App.PREF_HEIGHT, DEFAULT_HEIGHT);
        int divider = prefs.getInt(App.PREF_SPLIT_DIVIDER, DEFAULT_DIVIDER);

        setSize(w, h);

        if (x < 0 || y < 0) {
            setLocationRelativeTo(null);
        } else {
            setLocation(x, y);
            ensureOnScreen();
        }

        // Restore divider after the frame is laid out
        SwingUtilities.invokeLater(() -> splitPane.setDividerLocation(divider));
    }

    private void savePreferences() {
        prefs.putInt(App.PREF_X,             getX());
        prefs.putInt(App.PREF_Y,             getY());
        prefs.putInt(App.PREF_WIDTH,         getWidth());
        prefs.putInt(App.PREF_HEIGHT,        getHeight());
        prefs.putInt(App.PREF_SPLIT_DIVIDER, splitPane.getDividerLocation());
        try {
            prefs.flush();
        } catch (Exception ignored) {}
    }

    /**
     * Moves the window back onto a visible screen area if it has drifted off.
     */
    private void ensureOnScreen() {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        Rectangle screen = ge.getMaximumWindowBounds();
        int x = Math.max(screen.x, Math.min(getX(), screen.x + screen.width  - getWidth()));
        int y = Math.max(screen.y, Math.min(getY(), screen.y + screen.height - getHeight()));
        setLocation(x, y);
    }
}
