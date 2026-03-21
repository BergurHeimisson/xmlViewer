package com.xmlviewer;

import com.formdev.flatlaf.*;
import com.formdev.flatlaf.extras.FlatAnimatedLafChange;
import com.formdev.flatlaf.util.SystemFileChooser;

import javax.swing.*;
import javax.swing.text.*;
import javax.swing.tree.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.dnd.*;
import java.awt.event.*;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * The single application window.
 *
 * Layout (BorderLayout):
 *   NORTH  — topBar (history + theme) + xpathBar (XPath of selected node)
 *   CENTER — JSplitPane (horizontal)
 *     LEFT  — JScrollPane wrapping JTree (XML structure)
 *     RIGHT — JScrollPane wrapping JTextPane (syntax-highlighted subtree XML)
 */
public class MainWindow extends JFrame {

    private static final int DEFAULT_WIDTH   = 1100;
    private static final int DEFAULT_HEIGHT  = 700;
    private static final int DEFAULT_DIVIDER = 440;

    private final Preferences prefs;
    private final XmlParser   xmlParser;

    private final JTree       xmlTree;
    private final JTextPane   detailPane;
    private final JSplitPane  splitPane;
    private final JScrollPane treeScrollPane;
    private final JScrollPane detailScrollPane;
    private final JComboBox<String> historyCombo;
    private final JComboBox<String> themeCombo;
    private final JTextField  xpathField;

    private static final String[] THEME_NAMES =
            { "Dracula", "Flat Dark", "Darcula", "IntelliJ", "Flat Light" };

    /** Guard flag — prevents history/theme listeners from re-firing during combo updates. */
    private boolean updatingHistory = false;

    /** Currently loaded file (may be null). */
    private File currentFile;

    public MainWindow(Preferences prefs) {
        super(App.APP_TITLE);
        this.prefs     = prefs;
        this.xmlParser = new XmlParser();

        // ------------------------------------------------------------------ //
        // XPath field — initialized first because the tree selection listener
        // references it via a lambda capture before xpathField's full setup block.
        // ------------------------------------------------------------------ //
        xpathField = new JTextField();

        // ------------------------------------------------------------------ //
        // Detail pane (right panel) — syntax-highlighted XML of selected node
        // Must be initialized before the tree selection listener.
        // ------------------------------------------------------------------ //
        detailPane = new JTextPane();
        detailPane.setEditable(false);
        detailPane.setBackground(Color.decode(App.COLOR_BG));
        detailPane.setForeground(Color.decode(App.COLOR_FG));
        detailPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        detailPane.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        initDetailStyles();

        // ------------------------------------------------------------------ //
        // XML tree (left panel)
        // ------------------------------------------------------------------ //
        xmlTree = new JTree(new DefaultTreeModel(null));
        xmlTree.setCellRenderer(new XmlTreeCellRenderer());
        xmlTree.setRootVisible(true);
        xmlTree.setShowsRootHandles(true);
        xmlTree.setBackground(Color.decode(App.COLOR_BG));
        xmlTree.setForeground(Color.decode(App.COLOR_FG));
        xmlTree.setFocusable(true);

        // On selection: render subtree XML + update XPath bar
        xmlTree.addTreeSelectionListener(e -> {
            DefaultMutableTreeNode node =
                    (DefaultMutableTreeNode) xmlTree.getLastSelectedPathComponent();
            if (node == null) {
                clearDetailPane();
                xpathField.setText("");
                return;
            }
            renderSubtreeXml(node);
            xpathField.setText(computeXPath(xmlTree.getSelectionPath()));
        });

        treeScrollPane = new JScrollPane(xmlTree);
        treeScrollPane.setBorder(BorderFactory.createEmptyBorder());
        treeScrollPane.getViewport().setBackground(Color.decode(App.COLOR_BG));
        treeScrollPane.setBackground(Color.decode(App.COLOR_BG));
        treeScrollPane.getVerticalScrollBar().setUnitIncrement(16);

        detailScrollPane = new JScrollPane(detailPane);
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
        splitPane.setUI(new javax.swing.plaf.basic.BasicSplitPaneUI() {
            @Override
            public javax.swing.plaf.basic.BasicSplitPaneDivider createDefaultDivider() {
                javax.swing.plaf.basic.BasicSplitPaneDivider d = super.createDefaultDivider();
                d.setBackground(Color.decode(App.COLOR_CURRENT));
                return d;
            }
        });

        // ------------------------------------------------------------------ //
        // History combo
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
                saveToHistory(null);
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
        themePanel.add(themeLabel, BorderLayout.WEST);
        themePanel.add(themeCombo, BorderLayout.CENTER);

        JPanel topBar = new JPanel(new BorderLayout(6, 0));
        topBar.setBackground(Color.decode(App.COLOR_CURRENT));
        topBar.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        topBar.add(recentLabel,  BorderLayout.WEST);
        topBar.add(historyCombo, BorderLayout.CENTER);
        topBar.add(themePanel,   BorderLayout.EAST);

        // ------------------------------------------------------------------ //
        // XPath bar
        // ------------------------------------------------------------------ //
        xpathField.setEditable(false);
        xpathField.setBackground(Color.decode(App.COLOR_BG));
        xpathField.setForeground(Color.decode(App.COLOR_CYAN));
        xpathField.setCaretColor(Color.decode(App.COLOR_CYAN));
        xpathField.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        xpathField.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));

        JButton copyBtn = new JButton("Copy");
        copyBtn.setFocusable(false);
        copyBtn.setToolTipText("Copy XPath to clipboard");
        copyBtn.addActionListener(e -> {
            String text = xpathField.getText();
            if (!text.isEmpty()) {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                       .setContents(new StringSelection(text), null);
            }
        });

        JLabel xpathLabel = new JLabel(" XPath: ");
        xpathLabel.setForeground(Color.decode(App.COLOR_COMMENT));
        xpathLabel.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));

        JPanel xpathBar = new JPanel(new BorderLayout(4, 0));
        xpathBar.setBackground(Color.decode(App.COLOR_BG));
        xpathBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                Color.decode(App.COLOR_CURRENT)));
        xpathBar.add(xpathLabel, BorderLayout.WEST);
        xpathBar.add(xpathField, BorderLayout.CENTER);
        xpathBar.add(copyBtn,    BorderLayout.EAST);

        // ------------------------------------------------------------------ //
        // Root panel
        // ------------------------------------------------------------------ //
        JPanel northSection = new JPanel(new BorderLayout());
        northSection.add(topBar,   BorderLayout.NORTH);
        northSection.add(xpathBar, BorderLayout.SOUTH);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Color.decode(App.COLOR_BG));
        root.add(northSection, BorderLayout.NORTH);
        root.add(splitPane,    BorderLayout.CENTER);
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

    public void openFile(File file) {
        final File absFile = file.getAbsoluteFile();
        if (!absFile.isFile()) return;

        SwingUtilities.invokeLater(() -> {
            ensureTreeViewportHasTree();
            try {
                DefaultTreeModel model = xmlParser.parse(absFile);
                currentFile = absFile;

                xmlTree.setModel(model);
                xmlTree.expandRow(0);
                xmlTree.setSelectionRow(0); // fires selection listener → renders detail + xpath

                setTitle(absFile.getName() + " \u2014 " + App.APP_TITLE);
                saveToHistory(absFile);

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                        "Could not parse XML file:\n" + ex.getMessage(),
                        "Parse Error", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    // ======================================================================= //
    // Syntax-highlighted subtree renderer
    // ======================================================================= //

    /** Creates named styles on the detail pane's StyledDocument. */
    private void initDetailStyles() {
        StyledDocument doc = detailPane.getStyledDocument();
        addStyle(doc, "normal",  App.COLOR_FG,      false);
        addStyle(doc, "bracket", App.COLOR_COMMENT, false);
        addStyle(doc, "tag",     App.COLOR_CYAN,    false);
        addStyle(doc, "attrName",App.COLOR_GREEN,   false);
        addStyle(doc, "attrVal", App.COLOR_YELLOW,  false);
        addStyle(doc, "comment", App.COLOR_COMMENT, true);
        addStyle(doc, "cdata",   App.COLOR_FG,      false);
    }

    private void addStyle(StyledDocument doc, String name, String hex, boolean italic) {
        Style s = doc.addStyle(name, null);
        StyleConstants.setForeground(s, Color.decode(hex));
        StyleConstants.setFontFamily(s, Font.MONOSPACED);
        StyleConstants.setFontSize(s, 13);
        StyleConstants.setItalic(s, italic);
    }

    /** Clears the detail pane. */
    private void clearDetailPane() {
        try {
            detailPane.getStyledDocument().remove(0, detailPane.getStyledDocument().getLength());
        } catch (BadLocationException ignored) {}
    }

    /** Renders the full subtree of {@code treeNode} as syntax-highlighted XML. */
    private void renderSubtreeXml(DefaultMutableTreeNode treeNode) {
        StyledDocument doc = detailPane.getStyledDocument();
        try {
            doc.remove(0, doc.getLength());
            appendNode(doc, treeNode, 0);
            detailPane.setCaretPosition(0);
        } catch (BadLocationException ignored) {}
    }

    private void appendNode(StyledDocument doc, DefaultMutableTreeNode node, int indent)
            throws BadLocationException {
        if (!(node.getUserObject() instanceof XmlParser.NodeInfo info)) return;
        String pad = "  ".repeat(indent);

        switch (info.type) {
            case ELEMENT -> {
                ins(doc, pad, "normal");
                ins(doc, "<", "bracket");
                ins(doc, info.tagName, "tag");
                for (Map.Entry<String, String> attr : info.attributes.entrySet()) {
                    ins(doc, " ", "normal");
                    ins(doc, attr.getKey(), "attrName");
                    ins(doc, "=", "normal");
                    ins(doc, "\"" + attr.getValue() + "\"", "attrVal");
                }
                if (node.isLeaf()) {
                    ins(doc, "/>", "bracket");
                    ins(doc, "\n", "normal");
                } else {
                    ins(doc, ">", "bracket");
                    ins(doc, "\n", "normal");
                    for (int i = 0; i < node.getChildCount(); i++) {
                        appendNode(doc, (DefaultMutableTreeNode) node.getChildAt(i), indent + 1);
                    }
                    ins(doc, pad, "normal");
                    ins(doc, "</", "bracket");
                    ins(doc, info.tagName, "tag");
                    ins(doc, ">", "bracket");
                    ins(doc, "\n", "normal");
                }
            }
            case TEXT -> ins(doc, pad + info.textContent + "\n", "normal");
            case COMMENT -> ins(doc, pad + "<!-- " + info.textContent + " -->\n", "comment");
            case CDATA -> ins(doc, pad + "<![CDATA[" + info.textContent + "]]>\n", "cdata");
        }
    }

    private void ins(StyledDocument doc, String text, String style) throws BadLocationException {
        doc.insertString(doc.getLength(), text, doc.getStyle(style));
    }

    // ======================================================================= //
    // XPath computation
    // ======================================================================= //

    /**
     * Computes the XPath for the given tree selection path.
     * Handles sibling disambiguation with positional predicates (e.g. {@code [2]}).
     */
    private String computeXPath(TreePath path) {
        if (path == null) return "";
        StringBuilder sb = new StringBuilder();

        for (Object obj : path.getPath()) {
            if (!(obj instanceof DefaultMutableTreeNode node)) continue;
            if (!(node.getUserObject() instanceof XmlParser.NodeInfo info)) continue;
            if (info.type != XmlParser.NodeType.ELEMENT) continue;

            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                sb.append("/").append(info.tagName);
                continue;
            }
            // Count siblings with the same tag name to decide if [n] is needed
            int position = 0, total = 0;
            for (int i = 0; i < parent.getChildCount(); i++) {
                DefaultMutableTreeNode sib = (DefaultMutableTreeNode) parent.getChildAt(i);
                if (sib.getUserObject() instanceof XmlParser.NodeInfo sibInfo
                        && sibInfo.type == XmlParser.NodeType.ELEMENT
                        && sibInfo.tagName.equals(info.tagName)) {
                    total++;
                    if (sib == node) position = total;
                }
            }
            sb.append("/").append(info.tagName);
            if (total > 1) sb.append("[").append(position).append("]");
        }

        // Append axis suffix for non-element leaf selections
        Object last = path.getLastPathComponent();
        if (last instanceof DefaultMutableTreeNode lastNode
                && lastNode.getUserObject() instanceof XmlParser.NodeInfo lastInfo
                && lastInfo.type != XmlParser.NodeType.ELEMENT) {
            sb.append(switch (lastInfo.type) {
                case COMMENT -> "/comment()";
                default      -> "/text()";
            });
        }

        return sb.isEmpty() ? "/" : sb.toString();
    }

    // ======================================================================= //
    // History — recent files
    // ======================================================================= //

    private void loadHistory() {
        updatingHistory = true;
        try {
            historyCombo.removeAllItems();
            historyCombo.addItem("\u2014 Recent Files \u2014");
            int count = prefs.getInt(App.PREF_HISTORY_COUNT, 0);
            for (int i = 0; i < count; i++) {
                String p = prefs.get(App.PREF_HISTORY_PREFIX + i, null);
                if (p != null && new File(p).exists()) historyCombo.addItem(p);
            }
        } finally {
            updatingHistory = false;
        }
    }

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
        for (int i = 0; i < list.size(); i++) prefs.put(App.PREF_HISTORY_PREFIX + i, list.get(i));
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
        xmlTree.setModel(new DefaultTreeModel(null));
        clearDetailPane();
        xpathField.setText("");
        setTitle(App.APP_TITLE);
        currentFile = null;

        JLabel label = new JLabel("Drop an XML file here");
        label.setForeground(Color.decode(App.COLOR_COMMENT));
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        label.setVerticalAlignment(SwingConstants.CENTER);
        treeScrollPane.setViewportView(label);
        treeScrollPane.getViewport().setBackground(Color.decode(App.COLOR_BG));
    }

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
            @Override public void dragEnter(DropTargetDragEvent dtde) {
                if (isXmlDrop(dtde.getCurrentDataFlavors())) {
                    dtde.acceptDrag(DnDConstants.ACTION_COPY);
                    splitPane.setBorder(BorderFactory.createLineBorder(
                            Color.decode(App.COLOR_PURPLE), 2));
                } else { dtde.rejectDrag(); }
            }
            @Override public void dragExit(DropTargetEvent dte) {
                splitPane.setBorder(BorderFactory.createEmptyBorder());
            }
            @Override public void drop(DropTargetDropEvent dtde) {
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
                            JOptionPane.showMessageDialog(MainWindow.this,
                                    "Only .xml files are supported.",
                                    "Unsupported file type", JOptionPane.WARNING_MESSAGE);
                        }
                    }
                    dtde.dropComplete(true);
                } catch (Exception ex) { dtde.dropComplete(false); }
            }
        };
        new DropTarget(treeScrollPane,   DnDConstants.ACTION_COPY_OR_MOVE, adapter, true);
        new DropTarget(detailScrollPane, DnDConstants.ACTION_COPY_OR_MOVE, adapter, true);
    }

    private boolean isXmlDrop(DataFlavor[] flavors) {
        for (DataFlavor f : flavors)
            if (DataFlavor.javaFileListFlavor.equals(f)) return true;
        return false;
    }

    // ======================================================================= //
    // Key bindings
    // ======================================================================= //

    private void registerKeyBindings() {
        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

        ActionListener quit = e -> { savePreferences(); dispose(); System.exit(0); };
        getRootPane().registerKeyboardAction(quit,
                KeyStroke.getKeyStroke(KeyEvent.VK_W, shortcut), JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().registerKeyboardAction(quit,
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        getRootPane().registerKeyboardAction(e -> openFileDialog(),
                KeyStroke.getKeyStroke(KeyEvent.VK_O, shortcut), JComponent.WHEN_IN_FOCUSED_WINDOW);

        getRootPane().registerKeyboardAction(e -> {
            if (currentFile != null) { ensureTreeViewportHasTree(); openFile(currentFile); }
        }, KeyStroke.getKeyStroke(KeyEvent.VK_R, shortcut), JComponent.WHEN_IN_FOCUSED_WINDOW);

        getRootPane().registerKeyboardAction(e -> expandAll(),
                KeyStroke.getKeyStroke(KeyEvent.VK_E, shortcut), JComponent.WHEN_IN_FOCUSED_WINDOW);

        getRootPane().registerKeyboardAction(e -> collapseAll(),
                KeyStroke.getKeyStroke(KeyEvent.VK_E, shortcut | InputEvent.SHIFT_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private void expandAll() {
        for (int i = 0; i < xmlTree.getRowCount(); i++) xmlTree.expandRow(i);
    }

    private void collapseAll() {
        for (int i = xmlTree.getRowCount() - 1; i > 0; i--) xmlTree.collapseRow(i);
    }

    private void openFileDialog() {
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle("Open XML File");
        chooser.setFileFilter(new SystemFileChooser.FileNameExtensionFilter(
                "XML files (*.xml)", "xml"));
        if (currentFile != null) chooser.setCurrentDirectory(currentFile.getParentFile());
        if (chooser.showOpenDialog(this) == SystemFileChooser.APPROVE_OPTION) {
            ensureTreeViewportHasTree();
            openFile(chooser.getSelectedFile());
        }
    }

    // ======================================================================= //
    // Theme switching
    // ======================================================================= //

    private void switchTheme(String name) {
        FlatAnimatedLafChange.showSnapshot();
        try {
            UIManager.setLookAndFeel(App.lafForName(name));
        } catch (UnsupportedLookAndFeelException ex) { return; }
        FlatLaf.updateUI();
        applyThemeColors();
    }

    private void applyThemeColors() {
        Color bg = UIManager.getColor("Panel.background");
        Color fg = UIManager.getColor("Label.foreground");

        xmlTree.setBackground(bg);
        xmlTree.setForeground(fg);
        treeScrollPane.getViewport().setBackground(bg);
        treeScrollPane.setBackground(bg);

        detailPane.setBackground(bg);
        detailPane.setForeground(fg);
        detailScrollPane.getViewport().setBackground(bg);
        detailScrollPane.setBackground(bg);

        splitPane.setBackground(bg);
        SwingUtilities.updateComponentTreeUI(getRootPane());
    }

    // ======================================================================= //
    // Preferences
    // ======================================================================= //

    private void restorePreferences() {
        int x       = prefs.getInt(App.PREF_X, -1);
        int y       = prefs.getInt(App.PREF_Y, -1);
        int w       = prefs.getInt(App.PREF_WIDTH,  DEFAULT_WIDTH);
        int h       = prefs.getInt(App.PREF_HEIGHT, DEFAULT_HEIGHT);
        int divider = prefs.getInt(App.PREF_SPLIT_DIVIDER, DEFAULT_DIVIDER);
        setSize(w, h);
        if (x < 0 || y < 0) { setLocationRelativeTo(null); }
        else { setLocation(x, y); ensureOnScreen(); }
        SwingUtilities.invokeLater(() -> splitPane.setDividerLocation(divider));
    }

    private void savePreferences() {
        prefs.putInt(App.PREF_X,             getX());
        prefs.putInt(App.PREF_Y,             getY());
        prefs.putInt(App.PREF_WIDTH,         getWidth());
        prefs.putInt(App.PREF_HEIGHT,        getHeight());
        prefs.putInt(App.PREF_SPLIT_DIVIDER, splitPane.getDividerLocation());
        try { prefs.flush(); } catch (Exception ignored) {}
    }

    private void ensureOnScreen() {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        Rectangle screen = ge.getMaximumWindowBounds();
        int x = Math.max(screen.x, Math.min(getX(), screen.x + screen.width  - getWidth()));
        int y = Math.max(screen.y, Math.min(getY(), screen.y + screen.height - getHeight()));
        setLocation(x, y);
    }
}
