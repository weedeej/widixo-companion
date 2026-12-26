# Widixo Companion

Work here on the Android shell, pairing UI and installable web companion. Both clients send editing, analysis and rendering work to the paired desktop. The standalone browser editor lives in widixo-web.

Use the sibling widixo-core checkout for shared UI and editing contracts. Refresh the installed copy with npm ci when core changes. Coordinate host protocol changes with widixo-desktop. Keep the Android application ID, signing identity and signed UI update path compatible.

Run `npm run android` to build the sideload APK with the dedicated Android release identity. Follow [Android signing](README.md#updates) for the external PKCS12 keystore and credentials. Debug keys are for development only. The first release using the dedicated key replaces the test signer. Users must uninstall the test APK and pair again. Preserve the dedicated key for every subsequent release. The Desktop and editor update key remains separate and unchanged.

Always follow the current design scheme for UI primitives and components. Reuse the shared components, theme tokens and interaction styles in both light and dark modes.

## Build and release

For a completed product change, deliver a verified build unless the user narrows the scope. Skip version bumps, builds and restarts for documentation, instructions or tests alone unless requested.

After every build, keep only the latest verified local artifacts for each target. Remove older APKs only after checking signature continuity and verifying the replacement. Preserve the current `Widixo-Companion.apk` alias, files in use, user data, signing keys and published releases.

1. Coordinate the next unused patch version and lockfiles with ../widixo-desktop. Match the version, `cutline.androidVersionCode` and `cutline.bridge` in both manifests. Increase the Android code for every new published APK. Bump the bridge when the editor needs an incompatible native API.
2. Refresh changed sibling packages with `npm ci` in affected consumers, companion before desktop. Confirm the existing Android keystore and shared update signing key are available before building.
3. Follow ../widixo-desktop/AGENTS.md for the complete release. Its `npm run companion` command builds the APK here and packages the signed host and PWA. Create the companion ZIP separately. Use `npm run android` here for an APK-only request.
4. Verify the APK certificate against the dedicated release keystore. On the initial migration confirm it differs from the former test certificate. On subsequent releases also match it against the previous release APK. Verify the changed pairing, UI or update behavior. Check that the kit includes the matching APK and complete host folder. State whether a physical device was tested.

Review and commit task changes separately in each affected repo. Push to the configured branches, verify the remote commits and check working trees for leftover changes. Preserve unrelated edits and repository visibility. Link verified deliverables and report any unfinished checks. Include the APK, versioned Windows launcher and kit ZIP for a combined release.

For every approved Desktop or Companion release, unless the user narrows the scope, publish a public `widixo-companion` GitHub Release tagged `v<version>` at the verified Companion commit. Run `node scripts/companion-release.mjs` in Desktop after assembling the kit. Attach `Widixo-Companion-<version>.apk`, `Widixo-Companion-Kit-<version>.zip` and the host's signed `companion-update.json`. Append the exact signed comment from Desktop's `release/Widixo-Companion-Update-<version>.md` once to the release notes. Verify all uploaded names, sizes and SHA-256 digests against the local build and link both downloads. Mark the verified release as latest stable and check that older compatible clients can discover and verify it without credentials or intermediate installs.

## Testing

For each change, add, retain, modify or run only targeted tests of the affected features’ observable behavior. Leave unrelated tests untouched. Do not test implementation details such as private methods, internal call order or source structure.

Change an existing test’s expectations only when the feature’s intended behavior changes. If unchanged behavior regresses, fix the implementation. Never weaken, skip, remove or rewrite a test just to make it pass.

Do not run or save a full test suite or its output. Select individual test cases or a focused test file. Keep successful output to a short summary and inspect only the relevant failure details. Reuse passing results while the behavior and its dependencies are unchanged.
