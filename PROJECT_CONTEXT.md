# xmlViewer — Project Context

Java Swing XML viewer with tree navigation, syntax-highlighted detail pane, XPath display, recent files history, and theme switching.

## Stack

- Java 17 + Maven Shade (fat JAR → `target/xmlviewer.jar`)
- FlatLaf 3.7 + flatlaf-extras 3.7 (Dracula default, animated theme switching)
- `javax.xml.parsers.DocumentBuilder` (DOM parsing, entity resolver disabled for offline use)
- `java.util.prefs.Preferences` (window state, divider, theme, recent files)

## Run / Install

```sh
./xmlviewer [file.xml]   # dev run
./install.sh             # install to /usr/local/bin/xmlviewer
```

## Key Decisions

- **Color scheme**: Brackets `<>` muted (#6272a4), tag names cyan, attr names green, attr values yellow, text content foreground-white. Muting *only* structural chrome (not all colors) is the right balance.
- **XPath bar**: Read-only field showing path to selected node + Copy button
- **History**: Preferences-backed, up to 10 files, stale paths auto-pruned
- **XML parsing**: `setValidating(false)` + empty EntityResolver prevents network calls for `xsi:schemaLocation`

<!-- handoff:start -->
## SESSION_HANDOFF

### 2026-03-21
- Calibrated Dracula color scheme: muted brackets, kept semantic colors
- App is feature-complete; no open bugs
- GitHub: pushed to BergurHeimisson/xmlViewer
<!-- handoff:end -->
