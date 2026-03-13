package com.xmlviewer;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.*;
import java.util.Map;

/**
 * Custom tree cell renderer that styles XML nodes with Dracula colours.
 *
 * Node colour scheme:
 *   ELEMENT  — cyan  (#8be9fd)
 *   TEXT     — green (#50fa7b), italic
 *   COMMENT  — comment colour (#6272a4), italic
 *   CDATA    — orange (#ffb86c)
 *
 * Background is always Dracula background (#282a36);
 * selected rows use Dracula selection (#44475a).
 */
public class XmlTreeCellRenderer extends DefaultTreeCellRenderer {

    private static final Color COLOR_BG        = Color.decode(App.COLOR_BG);
    private static final Color COLOR_SELECTION = Color.decode(App.COLOR_CURRENT);
    private static final Color COLOR_CYAN      = Color.decode(App.COLOR_CYAN);
    private static final Color COLOR_GREEN     = Color.decode(App.COLOR_GREEN);
    private static final Color COLOR_COMMENT   = Color.decode(App.COLOR_COMMENT);
    private static final Color COLOR_ORANGE    = Color.decode(App.COLOR_ORANGE);
    private static final Color COLOR_FG        = Color.decode(App.COLOR_FG);

    private static final Font PLAIN_FONT  = new Font(Font.MONOSPACED, Font.PLAIN,  13);
    private static final Font ITALIC_FONT = new Font(Font.MONOSPACED, Font.ITALIC, 13);

    /** Maximum characters shown in the element attributes summary. */
    private static final int ATTRS_MAX_CHARS = 60;
    /** Maximum characters shown for text / comment content in the label. */
    private static final int TEXT_MAX_CHARS  = 50;

    public XmlTreeCellRenderer() {
        // Ensure no default icons interfere with the clean label-only style
        setLeafIcon(null);
        setOpenIcon(null);
        setClosedIcon(null);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree,
                                                   Object value,
                                                   boolean selected,
                                                   boolean expanded,
                                                   boolean leaf,
                                                   int row,
                                                   boolean hasFocus) {
        // Let super set up the label component, then override colours/font/text
        super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);

        if (!(value instanceof DefaultMutableTreeNode treeNode)) {
            return this;
        }

        Object userObj = treeNode.getUserObject();
        if (!(userObj instanceof XmlParser.NodeInfo info)) {
            return this;
        }

        // Dracula background — always override what super set
        setBackgroundNonSelectionColor(COLOR_BG);
        setBackgroundSelectionColor(COLOR_SELECTION);
        setBackground(selected ? COLOR_SELECTION : COLOR_BG);
        setBorderSelectionColor(COLOR_SELECTION);

        switch (info.type) {
            case ELEMENT -> {
                setFont(PLAIN_FONT);
                setForeground(COLOR_CYAN);
                setText(buildElementLabel(info));
            }
            case TEXT -> {
                setFont(ITALIC_FONT);
                setForeground(COLOR_GREEN);
                setText(truncate(info.textContent, TEXT_MAX_CHARS));
            }
            case COMMENT -> {
                setFont(ITALIC_FONT);
                setForeground(COLOR_COMMENT);
                setText("<!-- " + truncate(info.textContent, TEXT_MAX_CHARS) + " -->");
            }
            case CDATA -> {
                setFont(PLAIN_FONT);
                setForeground(COLOR_ORANGE);
                setText("<![CDATA[" + truncate(info.textContent, TEXT_MAX_CHARS) + "]]>");
            }
        }

        return this;
    }

    /**
     * Builds the label string for an ELEMENT node:
     * {@code <tagName attr1="val1" attr2="val2">} truncated at ATTRS_MAX_CHARS.
     */
    private String buildElementLabel(XmlParser.NodeInfo info) {
        if (info.attributes.isEmpty()) {
            return "<" + info.tagName + ">";
        }

        StringBuilder sb = new StringBuilder("<").append(info.tagName);
        for (Map.Entry<String, String> entry : info.attributes.entrySet()) {
            sb.append(' ').append(entry.getKey()).append("=\"").append(entry.getValue()).append('"');
            if (sb.length() > ATTRS_MAX_CHARS) {
                sb.setLength(ATTRS_MAX_CHARS);
                sb.append("...>");
                return sb.toString();
            }
        }
        sb.append('>');
        return sb.toString();
    }

    /** Truncates {@code s} to at most {@code max} characters, appending "..." if cut. */
    private String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max) + "...";
    }
}
