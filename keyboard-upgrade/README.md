# Dev Keyboard experimental binary upgrade

Requires the original dev-keyboard-cycle1.apk, Java, Python 3, Android SDK 35 and build-tools 35.0.0. Run bash build.sh /absolute/path/to/dev-keyboard-cycle1.apk. Original APK is not in Git: upload it to the Codespace from your private Drive or transfer it over SSH.

The patch keeps the existing DEX implementation and injects lifecycle callbacks and a clipboard / dock-float toolbar. Clipboard text and pins are held in memory only (no persistence across process restarts), capped at 25 each, with password and sensitive-clip filtering where Android exposes it. Clipboard access is only while input view is active. The toolbar is experimental and may overlap existing geometry; verify all keys remain accessible in both modes. It is not a complete Gboard clone.

Build outputs are signed with a local test key. Existing packages signed with another key must be removed first (which deletes their settings). Verify installation, enable and select keyboard, open a text field, rotate, switch apps, test dock/float, copy/paste/pin/delete and password fields. No device testing has been done. The patch does not change original layout algorithms.
