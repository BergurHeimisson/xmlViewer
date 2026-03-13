# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Run

```sh
# Build fat JAR
mvn package

# Run from project root (dev)
./xmlviewer path/to/file.xml

# Run without a file (shows placeholder)
./xmlviewer

# Install system-wide to /usr/local/bin/xmlviewer
./install.sh

# Uninstall
sudo rm -rf /usr/local/lib/xmlviewer /usr/local/bin/xmlviewer
```

The fat JAR is written to `target/xmlviewer.jar` (via Maven Shade plugin). The `xmlviewer` launcher script finds it there automatically.

## Architecture

**Package:** `com.xmlviewer` | **Java 17** | **FlatLaf 3.7** (Dracula default theme)

### Source files

| File | Role |
|------|------|
| `App.java` | Entry point. Reads saved theme from Preferences, installs L&F, resolves CLI file arg, creates `MainWindow`. Holds all Dracula color constants, preference key constants, and the `lafForName(String)` factory. |
| `MainWindow.java` | Single `JFrame`. NORTH = top bar (history combo + theme combo). CENTER = `JSplitPane` (horizontal): left = `JTree`, right = `JTextArea`. Handles drag-and-drop, key bindings, window/divider prefs, recent-file history, animated theme switching. |
| `XmlParser.java` | Parses an XML `File` → `DefaultTreeModel` using `javax.xml.parsers.DocumentBuilder`. Each tree node's user object is a `NodeInfo` inner class with `type`, `tagName`, `attributes`, `textContent`. Whitespace-only text nodes are skipped. External entity/schema resolution is disabled (entity resolver returns empty content) to handle files with `xsi:schemaLocation`. |
| `XmlTreeCellRenderer.java` | Custom `DefaultTreeCellRenderer`. Colors nodes by type: ELEMENT=cyan, TEXT=green, COMMENT=comment-gray, CDATA=orange. |
| `FlatDraculaTheme.java` | Extends `FlatDarkLaf`. FlatLaf auto-loads `FlatDraculaTheme.properties` from the classpath. |
| `FlatDraculaTheme.properties` | Dracula color overrides for Swing components including `Tree.*` entries. |

### Data flow

1. `App.main()` → read saved theme → install L&F → `new MainWindow(prefs)` → optionally `window.openFile(file)`
2. `MainWindow.openFile(file)` → `ensureTreeViewportHasTree()` → `XmlParser.parse(file)` → `xmlTree.setModel(model)` → expand root → `saveToHistory(file)`
3. Tree selection → `NodeInfo` from `DefaultMutableTreeNode.getUserObject()` → formatted text in `detailArea`

### Top bar

- **Recent files** (`JComboBox`) — up to 10 files, most-recent first; stale paths auto-pruned. Backed by `Preferences` keys `history.count` / `history.0`…`history.9`.
- **Theme selector** (`JComboBox`) — switches theme with `FlatAnimatedLafChange` crossfade, then calls `applyThemeColors()` to update hardcoded component backgrounds. Selection saved to Preferences key `theme`.

Available themes: `Dracula`, `Flat Dark`, `Darcula`, `IntelliJ`, `Flat Light`.

### Key bindings

| Key | Action |
|-----|--------|
| Cmd/Ctrl+W or Escape | Quit |
| Cmd/Ctrl+O | Open file dialog |
| Cmd/Ctrl+R | Reload current file |
| Cmd/Ctrl+E | Expand all tree nodes |
| Cmd/Ctrl+Shift+E | Collapse all tree nodes |

### Preferences (stored via `java.util.prefs.Preferences`)

Keys defined as constants in `App.java`: `window.x`, `window.y`, `window.width`, `window.height`, `split.divider`, `theme`, `history.count`, `history.0`…`history.9`.

### XML parsing notes

- `factory.setValidating(false)` + entity resolver returning empty `InputSource` prevents network calls for schemas referenced in `xsi:schemaLocation`.
- Each `setFeature` call is individually wrapped in try/catch — unsupported features are silently ignored.
- `ensureTreeViewportHasTree()` is called inside `openFile()` itself, so the placeholder label is always replaced regardless of how the file was opened (CLI arg, drag-and-drop, history, or file dialog).
