# Widixo Companion

Work here on the Android shell, pairing UI and installable web companion. Both clients send editing, analysis and rendering work to the paired desktop. The standalone browser editor lives in widixo-web.

Use the sibling widixo-core checkout for shared UI and editing contracts. Refresh the installed copy with npm ci when core changes. Coordinate host protocol changes with widixo-desktop. Keep the Android application ID, signing identity and signed UI update path compatible.

Run npm run android to build the sideload APK. The local signing key defaults to android/.signing/debug.jks. Keep that key private and preserve it across upgrades.

## Testing

Run only targeted behavior checks for the change at hand. Do not run or save a full test suite or its output. Select individual test cases or a focused test file. Keep successful output to a short summary and inspect only the relevant failure details. Reuse passing results while the behavior and its dependencies are unchanged.
