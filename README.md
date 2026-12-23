<img src="docs/icon.png" width="72" height="72" alt="Widixo">

# Widixo Companion

The Android app and installable web companion control a paired [Widixo desktop](https://github.com/weedeej/widixo-desktop). The host stores the project and handles assistant work, media analysis, custom scripts and renders. The standalone browser editor is a separate application.

The companion uses the provider selected on Desktop. You can change the active model from the composer. Manage API connections on Desktop or Web. Provider keys never travel to the paired phone.

In Assistant, tap **New Line** to insert a line break and **Send** to submit. The first playable change opens the timeline's **Agent** tab. You can switch tabs while the edit continues. Scroll up in chat and choose **Load older conversation** to read earlier messages.

## Build

Check out [widixo-core](https://github.com/weedeej/widixo-core) beside this repository. Both clients build with Companion and Core alone. Use Node.js 22.16 or newer and repeat `npm ci` after Core changes.

    npm ci
    npm run build

The build writes the shared Companion editor to `dist/ui` and the installable web shell to `dist/web`. The PWA uses the editor assets from `dist/ui/assets`. Both clients connect to a running Desktop host for editing.

For Android, install JDK 21, Android SDK platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME`, then run `npm run android`. Find the result in `release/Widixo-Companion.apk`.

## Updates

Keep the existing Android application ID and signing key for upgrades. Set `WIDIXO_ANDROID_KEYSTORE` to the existing local test keystore before building on another checkout. Without an override, new development installations generate an ignored `android/.signing/debug.jks`. This sideload configuration is for testing.

To distribute the PWA and signed Android updates with a Desktop host, run `npm run companion` in the sibling Desktop checkout. For updates, both projects must use the same `WIDIXO_RELEASE_KEY` or the shared default in the user profile. Android checks for a signed UI update after pairing and uses its bundled or previously verified editor when the host has no update.

## Web companion (PWA)

Use a Desktop host that includes the PWA. Start the web companion in desktop Settings, open the address shown on the trusted network and approve the matching code on the host. Use the browser install action to add the app to the home screen.

For a trusted external host, use the dedicated HTTPS address configured on the desktop with `WIDIXO_COMPANION_WEB_ORIGIN`. The companion still requires a live paired server. The desktop guide covers [reverse proxy setup](https://github.com/weedeej/widixo-desktop#external-hosts).

Manage **Skills** and **MCP servers** from Settings on either companion. For package installs, connections, reconnects and new tool grants, review the request on the desktop. The host stores credentials and handles OAuth sign-in.

Tap the puzzle piece or open **Settings → Libraries**. Find Sculta WASM under **Recommended** or search npm for a package. Tap a package name to visit its npm page. You can install a version, toggle it or uninstall it. Approve changes on Desktop. The active desktop profile shares its libraries across projects. Type `@` in Assistant to choose an enabled library.

Under **Library → Templates**, choose a template and enter a prompt to start without media. Save exact library versions in **Required libraries** and ask Assistant to update an existing template by name. [Desktop's template and library guide](https://github.com/weedeej/widixo-desktop/blob/main/docs/template-libraries.md) describes the shared behavior and proposed Web port.

See [Android setup and editing](android/README.md) for pairing details. The [desktop guide](https://github.com/weedeej/widixo-desktop#web-companion-pwa) covers certificates.
