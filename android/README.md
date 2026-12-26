# Widixo for Android

The companion runs the bundled editor and connects to a Widixo desktop for project storage, editing, analysis and rendering. It requires Android 8.0 or later with an up-to-date Android System WebView.

Open **Library → Templates** to reuse creative direction with new footage. **Make rough cut** uses the linked Codex account on the host. The phone can review the result, lock scenes, request revisions and apply the approved cut. Layered clips and sound levels can be adjusted in **Inspector**. Remotion and FFmpeg run on the Windows computer. Keep it awake while an edit or preview is processing.

## Build

Follow the [companion setup](../README.md) to build the Android package. The desktop project produces the signed combined release kit.

## Connect

1. Install the APK from the [latest Companion release](https://github.com/weedeej/widixo-companion/releases/latest) or its trusted kit. If you have a test APK, uninstall it first because the release APK uses a different signing certificate. This removes saved pairings and other local app data. Projects stay on Desktop. For subsequent releases choose **Update** over the existing release app. Reconnect to a kit host for signed editor updates or pair with a standalone Desktop host using the editor already on the phone.
2. Connect over a trusted network or private route. Close any older instance of Widixo, open the updated Windows host and select **Settings → Companion devices**. Select the adapter reachable by your phone and click **Start host**. The separate [web app](../README.md#web-companion-pwa) is optional. The Android app uses the Android address and requires no manual certificate installation.
3. Enter the displayed address on Android. You can also enter a DNS name, IPv4 address or bracketed IPv6 address reachable over a trusted connection. The default port is 49461. External routes must pass the original desktop TLS certificate through unchanged. Leave desktop Settings open. Compare the full ten-character code on both screens. If it matches, choose **Trust and connect** for future sessions or **Allow once**. A request expires after 90 seconds.
4. Leave the desktop running. Both devices see the same active project, including changes, history and assistant messages. The preview position, selection and active panel can differ. The paired phone can switch projects, change edits, access media and use the linked Codex account. Manage sign-in on the computer.
5. Enable **Start this host when Widixo opens** to restart the host automatically on the same adapter and IP. **Stop host** disables auto-start and retains trusted devices. **Forget** removes a specific trusted device. **Disconnect** on the phone forgets its host. Only one Android or web companion can be connected at a time. If the adapter or address changes, start the host manually and pair again as needed.

Guest and signed-in profiles have separate host settings and certificates. After switching profiles, start the host in the active profile. If you expected the switch, verify the address, tap **Connect** and compare the codes. Choose **Trust and connect** in each profile to reconnect automatically at the same address. If a certificate changes unexpectedly, verify the desktop before pairing. **Forget this host** clears the saved profiles on this phone.

If connection fails, check the address and adapter. A guest network may isolate devices. On Windows, check that the updated Widixo app can receive TCP connections on your trusted private network. Keep the host off public networks. Use TCP passthrough for a routed address. Android pins the exact desktop certificate, so a reverse proxy that terminates TLS will fail the pairing check.

## Updates

On launch and when connecting, release builds check the latest stable Companion release on GitHub in the background. You can go directly to the latest APK without installing intermediate versions. This check works before pairing and sends no desktop credentials. If GitHub is unavailable, the phone can use a signed update from a paired kit host. Development builds use the local host for editor updates and do not offer APKs signed with the production certificate.

Approve the download, allow installation from Widixo in Android settings if prompted, then confirm the Android installer. The phone verifies the signed manifest, APK hash, package name, signing identity and version. Ordinary editor updates do not request installation permission.

After connecting, the phone checks the host for a newer editor signed by the same release key. It reuses unchanged files, verifies the rest, then tries the new editor. The update becomes active only when a project opens. If the candidate fails, Widixo falls back to the previous editor or the one in the APK. A rejected revision needs a newer release.

## Assistant

For requests that need creative direction, Codex can ask five questions based on your prompt, recent conversation and a project overview. This preparation uses tokens. Tap an option if offered, type an answer or tap **Skip**. **Use your judgment** skips the brief. **Use answers so far** starts the edit with a partial brief. Straightforward instructions can proceed immediately.

Type a correction while the assistant works. **Stop** changes to **Send** when you enter text. Clear the message to see **Stop** again. You can use `/` commands, `$` skills and `@` media, clip or MCP mentions during the edit. Completed timeline edits remain undoable.

Assistant can start up to three [background subagents](https://github.com/weedeej/widixo-desktop#background-tasks-and-reviews) for tasks such as drafting captions or planning beat cuts. They can inspect assigned samples and Remotion guides. The main editor checks and applies results. These tasks use additional tokens. **Stop** cancels unfinished assignments.

Try “Select the three opening shots,” “Show the second clip in the Inspector” or “Save this edit as a template called Slow mornings.” Saved templates carry creative rules across projects. Source files, observations and story notes stay with the original project. For an exact copy of the timeline within the project, save a checkpoint. See [Creative templates and production](https://github.com/weedeej/widixo-desktop#creative-templates-and-production).

Use `$` to select an enabled skill and `@` to choose media, clips or an approved MCP server for a request. In **Settings → Skills**, create a skill, import a Markdown file from Android or install a package on the desktop. The native Markdown picker and external host addresses require the updated APK.

In **Settings → MCP servers**, choose **Add server** and enter an HTTPS endpoint or desktop program. Approve the connection on the desktop and complete any OAuth sign-in there. Select tools and approve access on the desktop to enable the server. Both screens share the library. The phone can supply a bearer token or replace custom headers, but saved secrets and program details stay on the host. Package installs, reconnects and new tool grants also need desktop approval.

Tap the gear in the Assistant message box to open model, reasoning and speed controls on the right. Tap **Save** to apply them on both devices. Tap **+** for commands, skills and mentions.

The access mode appears below the message box. Only the desktop can change it. **Request approval** asks on the desktop before each custom script or composition. **Full access** skips these prompts, including for paired requests. Install Node.js and npm on the host for custom compositions. Standard timeline rendering does not need Docker.

Review assistant HTTP requests on the desktop, including requests from a paired phone. Choose **Allow once** for the displayed request or **Allow always** to let the assistant send future requests to the same origin without asking again. This covers all paths on that protocol, hostname and port for the active desktop profile. To reset all remembered origins, choose **Settings → Data sharing → Clear HTTP approvals** on the desktop.

Use **Library → Media → Import URL** to add a direct HTTPS audio, video or image link. The desktop downloads a copy into the project. Assistant can also import signed media links from mentioned MCP tools.

Repeated assistant actions share a count. Tap the row for details. On the timeline, tap a track label to edit the whole track or a gold keyframe to jump to its Motion settings.

## Media and export

Tap a media card outside selection mode to play a video or audio file, or view a photo, without inserting a clip. If the phone cannot decode the source, Widixo prepares a compatible preview on the desktop.

In **Library → Media**, tap **Select** and pick sources in order. Each thumbnail shows its number. Tap again to remove a pick. Search and use **All shown** to add matching files while keeping earlier picks. **Add to timeline** appends the batch to its video and audio tracks in one undoable edit. Tap **Assistant** to send the ordered selection with a prompt, or open **Templates** to use it for a rough cut.

**Library → Media → Compose music** creates an instrumental on the computer. Try an optional prompt such as “Upbeat funk in G major at 115 BPM.” **Key** and **Mode** default to **Auto**. Manual choices take priority over the prompt. Tap the finished track to listen or save a WAV to your phone. Use **+** to add it to the timeline. The linked assistant can also [compose music and check beat sync](https://github.com/weedeej/widixo-desktop#compose-music).

**Library → Media → YouTube** imports one public video or Short. Choose MP4 video or MP3, M4A or WAV audio. To import an excerpt, enter the start and end in seconds. The computer downloads and converts the recording, then keeps a copy under `projects/downloads/<projectId>`. You can also ask Assistant to search YouTube on the desktop by title or description. The chat activity identifies the search source. See [Import from YouTube](https://github.com/weedeej/widixo-desktop#import-from-youtube) for availability and setup.

The monitor plays 30-second sections. It can pause briefly while the host prepares the next section. Seeking works within and between sections. To run the Android stream regression tests from the repository root on Windows, run `android\gradlew.bat -p android :app:testDebugUnitTest` after the UI build.

**Library → Import** uses the Android document picker and copies selected files into the host profile under `projects/uploads`. Files must be supported media up to 8 GiB each. Keep the computer awake and the app open for large transfers. The phone retains its originals. Remove and relink operations leave uploaded copies on the computer.

**Export → Save to device** renders on the host under `projects/exports`, then opens the Android save picker. The MP4 is self-contained. OpenTimelineIO references the source files on the computer. Project JSON and generated preview files stay on the host.

The Android WebView serves only bundled or verified app-private editor assets. Native HTTPS carries commands, signed updates, event polling and media streams. The phone uses Android Keystore to protect its saved connection. Only the Android document picker grants access to files for uploads and saves.
