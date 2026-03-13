package com.xmlviewer;

import com.formdev.flatlaf.*;

import javax.swing.*;
import java.io.File;
import java.util.prefs.Preferences;

/**
 * Entry point for the xmlViewer application.
 * Handles L&F setup, preference restoration, and command-line file argument.
 */
public class App {

    // Preference keys for persisting window state
    static final String PREF_X             = "window.x";
    static final String PREF_Y             = "window.y";
    static final String PREF_WIDTH         = "window.width";
    static final String PREF_HEIGHT        = "window.height";
    static final String PREF_SPLIT_DIVIDER  = "split.divider";
    static final String PREF_THEME          = "theme";
    static final String PREF_HISTORY_COUNT  = "history.count";
    static final String PREF_HISTORY_PREFIX = "history.";
    static final int    HISTORY_MAX         = 10;

    // Dracula colour palette
    static final String COLOR_BG        = "#282a36";
    static final String COLOR_CURRENT   = "#44475a";
    static final String COLOR_FG        = "#f8f8f2";
    static final String COLOR_COMMENT   = "#6272a4";
    static final String COLOR_CYAN      = "#8be9fd";
    static final String COLOR_GREEN     = "#50fa7b";
    static final String COLOR_ORANGE    = "#ffb86c";
    static final String COLOR_PINK      = "#ff79c6";
    static final String COLOR_PURPLE    = "#bd93f9";
    static final String COLOR_RED       = "#ff5555";
    static final String COLOR_YELLOW    = "#f1fa8c";

    static final String APP_TITLE = "xmlViewer";

    /** Returns the FlatLaf LookAndFeel instance for the given display name. */
    static LookAndFeel lafForName(String name) {
        return switch (name) {
            case "Flat Dark"  -> new FlatDarkLaf();
            case "Darcula"    -> new FlatDarculaLaf();
            case "IntelliJ"   -> new FlatIntelliJLaf();
            case "Flat Light" -> new FlatLightLaf();
            default           -> new FlatDraculaTheme();
        };
    }

    public static void main(String[] args) {
        // Resolve file argument before touching the EDT
        final File initialFile;
        if (args.length > 0) {
            File candidate = new File(args[0]);
            initialFile = candidate.exists() ? candidate : null;
        } else {
            initialFile = null;
        }

        // Use native file chooser whenever the platform supports it
        System.setProperty("flatlaf.useSystemFileChooser", "true");

        // Install FlatLaf — honour saved theme preference, default to Dracula
        FlatLaf.registerCustomDefaultsSource("com.xmlviewer");
        Preferences startupPrefs = Preferences.userNodeForPackage(App.class);
        String savedTheme = startupPrefs.get(PREF_THEME, "Dracula");
        try {
            UIManager.setLookAndFeel(lafForName(savedTheme));
        } catch (UnsupportedLookAndFeelException e) {
            FlatDarkLaf.setup();
        }

        SwingUtilities.invokeLater(() -> {
            Preferences prefs = Preferences.userNodeForPackage(App.class);

            MainWindow window = new MainWindow(prefs);
            window.setVisible(true);

            if (initialFile != null) {
                window.openFile(initialFile);
            }
        });
    }
}
