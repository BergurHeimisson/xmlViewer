#!/bin/sh
# install.sh — build and install xmlViewer system-wide
#
# Installs to:
#   /usr/local/lib/xmlviewer/xmlviewer.jar  (the fat JAR)
#   /usr/local/bin/xmlviewer               (symlink to the launcher script)
#
# Requires: Java 17+, Maven 3.6+
# Uninstall: sudo rm -rf /usr/local/lib/xmlviewer /usr/local/bin/xmlviewer

set -e

LIB_DIR="/usr/local/lib/xmlviewer"
BIN_DIR="/usr/local/bin"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

echo "==> Building xmlViewer..."
cd "$SCRIPT_DIR"
mvn -q package

# Prompt once with a clear label; subsequent sudo calls reuse the cached token
sudo -v -p "Root Password: "

echo "==> Installing to $LIB_DIR..."
sudo mkdir -p "$LIB_DIR"
sudo cp target/xmlviewer.jar "$LIB_DIR/xmlviewer.jar"
sudo cp xmlviewer "$LIB_DIR/xmlviewer"
sudo chmod +x "$LIB_DIR/xmlviewer"

echo "==> Linking to $BIN_DIR/xmlviewer..."
sudo ln -sf "$LIB_DIR/xmlviewer" "$BIN_DIR/xmlviewer"

echo ""
echo "Done. Run:  xmlviewer path/to/file.xml"
echo "Uninstall: sudo rm -rf $LIB_DIR $BIN_DIR/xmlviewer"
