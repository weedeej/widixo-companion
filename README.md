<img src="docs/icon.png" width="72" height="72" alt="Widixo">

# Widixo Companion

[![All-time downloads · View the latest Widixo Companion release](https://img.shields.io/github/downloads/weedeej/widixo-companion/total?label=all-time%20downloads)](https://github.com/weedeej/widixo-companion/releases/latest "View the latest Widixo Companion release")

The Android app and installable web companion control a paired [Widixo desktop](https://github.com/weedeej/widixo-desktop). The host stores the project and handles assistant work, media analysis, custom scripts and renders. The standalone browser editor is a separate application.

Download the APK or the complete Windows host kit from the [latest Companion release](https://github.com/weedeej/widixo-companion/releases/latest). An existing Desktop installation can pair with the APK. The kit also hosts the PWA and signed editor updates.

The companion uses the provider selected on Desktop. You can change the active model from the composer. Manage API connections on Desktop or Web. Provider keys never travel to the paired phone.

In Assistant, tap **New Line** to insert a line break and **Send** to submit. The first playable change opens the timeline's **Agent** tab. You can switch tabs while the edit continues. Scroll up in chat and choose **Load older conversation** to read earlier messages.

## Build

Check out [widixo-core](https://github.com/weedeej/widixo-core) beside this repository. Both clients build with Companion and Core alone. Use Node.js 22.16 or newer and repeat `npm ci` after Core changes.

    npm ci
    npm run build

The build writes the shared Companion editor to `dist/ui` and the installable web shell to `dist/web`. The PWA uses the editor assets from `dist/ui/assets`. Both clients connect to a running Desktop host for editing.

For Android, install JDK 21, Android SDK platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME`. For development, run `./gradlew :app:assembleDebug` in `android/` after the UI build. Gradle uses its own debug signing key. Use a separate device or emulator for debug builds because the release app has the same package ID and a different signature.

## Updates

**Moving from a test APK** requires a one-time reinstall. Android rejects in-place updates across different signing identities. Uninstall the test APK, install the release APK and pair again. Uninstalling removes local Companion data, including saved pairings. Projects remain on Desktop.

The release app checks GitHub for the latest stable APK when it opens, even before pairing. You can go directly from an older release to the latest one. Widixo verifies the signed manifest, APK digest, package ID, Android version code and signing certificate. Approve the update and confirm installation in Android. If GitHub is unavailable, a paired kit host can still offer its signed APK. Debug builds use the paired host for editor updates.

For Windows kit updates, see [Desktop update paths](https://github.com/weedeej/widixo-desktop#update-paths). Reload the PWA after updating its host.

Run `npm run android` to create `release/Widixo-Companion.apk`. Sideload builds require the dedicated Android release key and certificate. The default PKCS12 keystore is `~/.cutline/signing/companion.p12` with alias `widixo-companion`. On Windows, the npm command reads `~/.cutline/signing/companion.dpapi` when no Android signing overrides are set. This file holds the store password protected by PowerShell's `ConvertFrom-SecureString` using the current Windows user's DPAPI credentials.

For another build machine, direct Gradle calls or custom signing settings, supply `WIDIXO_ANDROID_STORE_PASSWORD` through a secret manager. Set `WIDIXO_ANDROID_KEYSTORE` and `WIDIXO_ANDROID_KEY_ALIAS` to override the file and alias. The key password defaults to the store password unless `WIDIXO_ANDROID_KEY_PASSWORD` is set.

Back up the keystore and its passwords separately outside Git. The DPAPI file is tied to the Windows profile. Restore the dedicated release key on a new machine. Sideload builds check the certificate even when the path or alias changes. Use `apksigner verify --print-certs release/Widixo-Companion.apk` to confirm the signer certificate SHA-256 digest matches `524ec69f5a2962b38e96f3be55d2048e4db0001f9f9a75da6026f3957096b79a`. Development builds use `:app:assembleDebug` and do not require this key.

To distribute the PWA and signed Android updates with a Desktop host, increase `cutline.androidVersionCode` for every new published APK in both projects and run `npm run companion` in the sibling Desktop checkout. The update manifests use a separate signing key shared by both projects through `WIDIXO_RELEASE_KEY` or the shared default in the user profile. Keep that key unchanged when migrating Android signing. Android checks for a signed UI update after pairing and uses its bundled or previously verified editor when the host has no update. Follow the [release steps](AGENTS.md#build-and-release) to publish the APK, manifest and kit together.

## Web companion (PWA)

Use a Desktop host that includes the PWA. Start the web companion in desktop Settings, open the address shown on the trusted network and approve the matching code on the host. Use the browser install action to add the app to the home screen.

For a trusted external host, use the dedicated HTTPS address configured on the desktop with `WIDIXO_COMPANION_WEB_ORIGIN`. The companion still requires a live paired server. The desktop guide covers [reverse proxy setup](https://github.com/weedeej/widixo-desktop#external-hosts).

Manage **Skills** and **MCP servers** from Settings on either companion. For package installs, connections, reconnects and new tool grants, review the request on the desktop. The host stores credentials and handles OAuth sign-in.

Tap the puzzle piece or open **Settings → Libraries**. Find `sculta-3d` under **Recommended** or search npm for a package. Tap a package name to visit its npm page. You can install a version, toggle it or uninstall it. Approve changes on Desktop. The active desktop profile shares its libraries across projects. Type `@` in Assistant to choose an enabled library.

Under **Library → Templates**, choose a template and enter a prompt to start without media. Save exact library versions in **Required libraries** and ask Assistant to update an existing template by name. [Desktop's template and library guide](https://github.com/weedeej/widixo-desktop/blob/main/docs/template-libraries.md) describes the shared behavior and proposed Web port.

See [Android setup and editing](android/README.md) for pairing details. The [desktop guide](https://github.com/weedeej/widixo-desktop#web-companion-pwa) covers certificates.

## License

The [MIT license](LICENSE) covers Widixo Companion’s original code. Third-party dependencies and assets retain their own licenses.
