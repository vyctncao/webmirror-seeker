# WebMirror Seeker — independent phone-only display fork

This fork retains WebMirror's upstream MIT attribution, mirror capture, browser player,
pairing, HTTP(S), certificates and hotspot networking. Its application ID is
`app.webmirror.android.seeker`; self-updates from upstream are disabled in **both**
store variants. Do not install an upstream APK over this fork.

## What second-display mode actually does

Android **14 or later** and Shizuku API/server 13+ started as **shell through wireless
debugging** are required. No root, computer, global simulated overlay display,
smallest-width change, phone-screen crop, stretching or main-display rotation
change is used. The foreground service uses `specialUse`, not a fake MediaProjection.
The user explicitly starts and stops it. Mirror mode still has its own Android
capture-consent flow. Stop before changing modes. Missing/revoked Shizuku fails
closed; there is **no fallback to phone mirroring**.

The scoped, non-daemon Shizuku user service creates a PUBLIC + OWN_CONTENT_ONLY
VirtualDisplay with touch, trusted, independent display group/own focus and
DESTROY_CONTENT_ON_REMOVAL flags. It uses the shell-attributed DisplayManager
constructor path used by scrcpy, and a display-specific WindowManager rotation
freeze. Failure of the OEM's hidden API, display allocation, rotation isolation or
injection probe is a startup error. No fallback modifies display 0.

The app transfers the upstream encoder Surface over AIDL Binder. Second-display capture uses WebMirror's existing hardware-codec negotiation and
VideoEncoder (H.264/HEVC/VP9/AV1 where both device and browser support it). Existing
presets select video FPS/bitrate and JPEG FPS/quality; their width limits do **not**
replace the independent browser viewport. JPEG is the initial/no-codec compatibility
path and explicit encoder-failure fallback; it never falls back to mirroring.

The independent worker samples the upstream ThermalMonitor and ThermalPolicy and
runs the upstream BitrateController every 500 ms. Moderate/headroom-warning heat
caps video at 30 fps, severe caps bitrate at 2.5 Mbit/s, and critical caps at 15 fps
and 1.5 Mbit/s. JPEG quality is also capped (60/45/35 by thermal level), with FPS
subject to the same thermal limits. A lower thermal level needs the upstream
60-second uninterrupted recovery window. Congestion lowers bitrate/JPEG quality
through FrameEncoder.setTarget after the upstream grace/streak/settle checks;
calm recovery is bounded by the current thermal ceiling. Turning adaptive bitrate
off never disables heat protection. FPS changes rebuild/reattach only the encoder
on the same virtual display; no viewport, DPI or physical-phone setting changes.
The separate mirror-mode FpsGovernor's decoder-driven 60-to-30 retry policy is not
used here; independent FPS follows the selected preset plus thermal caps.

## Phone-only setup

1. Install Shizuku from its official distribution and enable Android Developer
   options → Wireless debugging. Pair **inside Shizuku** using Android's pairing
   code/notification workflow. Do not publish or share that pairing code.
2. Start Shizuku with wireless debugging, not root. After each reboot start
   Shizuku again; Android/OEM/network changes can require pairing again.
3. Open WebMirror Seeker and accept the safety notice. In **Second display**,
   tap **Authorize Shizuku** and explicitly allow this fork in Shizuku's dialog.
   Authorization does not start a display until you tap **Start second display**.
4. Allow Android local-network access when requested (Android 17+). Keep the
   existing hotspot/Tesla connection, certificate and virtual-address setup from
   WebMirror's README. For Tesla HTTPS requirements, use the existing certificate
   wizard. This fork does not bypass browser certificate validation.
5. Tap **Start second display**. It does not show a MediaProjection prompt or
   ask to capture microphone audio. The UI reports helper startup errors rather
   than silently switching modes. First authorize and bind the helper, then the
   encoder can produce frames.
6. Connect Tesla's browser to the phone URL and enter the existing pairing PIN.
   Second-display mode **requires pairing**, even if mirror mode previously had
   it disabled. Existing paired tokens work. The PIN card shows the PIN. Pairing
   cannot be disabled while second-display mode is active.
7. In the browser enable Control, open Menu → Choose app, select a safe app and
   tap Launch on second display. This list/launch protocol is authenticated and
   control-owner gated. Alternatively in the phone UI choose **Launch non-sensitive app on second display**. Only
   exported launcher activities are offered; wallet/banking/password/security,
   payment, shell, settings and matching sensitive names are filtered again in
   the helper. This is a conservative name filter, **not a security classifier**:
   do not choose any sensitive app even if it is not recognized by the filter.
8. Enable browser Control. Touch (up to ten pointers) and mapped keys/text are
   injected with the owned secondary display ID. The explicit Keyboard button
   opens the browser keyboard; focus must already be in the intended app field.
   Press Stop in WebMirror or the notification when finished.

## Geometry, ownership and teardown

Only an admitted (paired/token-authenticated) viewer can report CSS viewport +
DPR. The first valid reporting viewer owns geometry until disconnect. Others
cannot resize it. Browser visualViewport/window resize/orientation/DPR changes
are deduplicated and debounced; reconnect resends after authenticated hello.
Reports are finite/bounded, aspect ratio 0.4–4, DPR 0.5–4, dimensions 200–10000 CSS
pixels. Server rate limits reports to one per 400 ms and coalesces them for 500 ms.
The encoded long side is capped at 1920, dimensions are even and DPI is bounded
120–480 **on that virtual display only**. Small alignment differences (one pixel)
and the minimum DPI can change app layout slightly. Browser zoom/keyboard UI
may change the reported usable viewport. No phone-wide width settings are written.

No desktop is created at a guessed initial size. An authorized helper initially
waits for the first valid authenticated browser viewport, including if that report
arrives while Binder binding is in progress. Control readiness stays false until
display creation succeeds. A phone-side app choice before that point is queued
(one latest choice only) and launched after creation/resize; pending geometry is
flushed before an active-session launch. Disconnect drops any pending app choice.

The same VirtualDisplay is resized/re-attached to a new encoder Surface; old
pointer state is cancelled before resize. Stale frame geometry input is rejected.
All Binder/encoder work is serialized off main; surfaces, display, encoder and
pointer state are released on stop/error or geometry-owner disconnect. After
that disconnect the server remains available and authenticated reconnect creates
a **fresh** display; the app must be launched again. This avoids orphan desktops.
An app-process Binder death releases the shell-owned display. Shizuku death or
revocation stops capture with an error; the helper is unbound/removed on close.
A permission watchdog also checks while idle. No TCP helper or generic shell
command execution API exists. Binder caller UID is restricted to this fork;
input, launches and geometry are scoped to its current nonzero display ID.

## Audio, IME, app and OEM limits

* **No second-display browser audio capture.** No microphone, mixed phone
  playback or unrelated phone audio is silently streamed. Per-display isolated
  playback capture is not implemented. Phone/Bluetooth audio routing remains
  Android/app-dependent; the fork makes no isolation claim.
* Text uses Android KeyCharacterMap events, not clipboard contents or accessibility
  inspection of fields. Some Unicode/emoji and IMEs cannot be represented and
  report an explicit error. The keyboard button is explicit because the helper
  does not inspect focused fields, passwords, or accessibility trees.
* Apps can reject secondary displays, have single-task behaviors, redirect to
  their existing task, require primary-screen dialogs, or draw black DRM/secure
  content. The fork does not bypass DRM or secure-window protections. Launch
  request success is not proof an OEM placed every subsequent activity there.
* Display allocation, trusted own-focus, per-display rotation and input hidden
  APIs vary by OEM/version. Unsupported paths stop with the reflected/platform
  error. No hardware/OEM/Tesla acceptance has been performed on this runner.
* The optional original accessibility service is **not used** for independent
  display input. Do not enable it just to fix an independent-helper error.

## Local verification

With JDK 17+ and Android SDK 37 configured:

```sh
./gradlew --no-daemon :app:assembleGithubDebug :app:testGithubDebugUnitTest
node --test --test-reporter=junit app/src/test/js/*.test.js
```

Unit tests cover invalid geometry, aspect/DPR/even-sizing/DPI bounds and ownership.
Browser tests cover authenticated report gating, usable viewport, deduplication,
debounce and reconnect resend, as well as upstream layout/audio/typing/FPS tests.
A standalone SDK-free policy runner is also provided:

```sh
scripts/test-independent-policies.sh /path/to/jdk/bin/java /path/to/gradle-9.9.0/lib /tmp/webmirror-policy-tests
```

It invokes the Kotlin compiler jars directly, **not Gradle or the Android SDK**.
Checks exercise actual independent adaptation/session classes plus upstream thermal
hysteresis and congestion policies. They are **not device integration tests**.

## Manual acceptance (must be run on authorized hardware)

- [ ] Deny permission, stop Shizuku, revoke permission idle/active, kill helper;
      verify explicit errors and no projection prompt or main-screen fallback.
- [ ] Pair a browser; verify unpaired clients cannot resize/control; test a second
      viewer cannot fight geometry. Forget tokens and verify disconnection.
- [ ] Launch a non-sensitive maps/demo app; inspect `dumpsys display` through an
      authorized debug workflow to confirm nonzero display ID, independent DPI
      and OWN_CONTENT_ONLY. No wallet, seed, password or bank app testing.
- [ ] While browser app remains usable, use a different app on physical phone;
      verify both displays independently update. Rotate physical phone and check
      second display remains fixed; resize browser and check phone geometry does
      not change. Inspect phone settings before/after for no global changes.
- [ ] Tap, drag, pinch, release outside picture; test keyboard letters/backspace/
      arrows/enter. Check no events reach physical phone, including during resize,
      stale-frame events, reconnect and after stop.
- [ ] Resize/orient browser repeatedly, zoom/change DPR, reload/reconnect; verify
      one coalesced size, no storms, fresh display and relaunch after disconnect.
- [ ] Toggle audio settings: second display must stay silent in browser, no mic
      capture. Confirm UI explains missing isolated audio.
- [ ] Stop, swipe/kill app, disconnect browser and stop helper; inspect that no
      display/task/surface remains. Test repeated start/stop and mode switching.
- [ ] Mirror mode still requests projection and preserves upstream functionality;
      second-display mode never changes primary rotation or smallest width.

Reference techniques (not bundled source copies):
- scrcpy `server/.../wrappers/DisplayManager.java`, `FakeContext.java`,
  `wrappers/ActivityManager.java`, `wrappers/WindowManager.java`,
  `video/NewDisplayCapture.java` (Genymobile/scrcpy).
- Official RikkaApps/Shizuku-API demo `service/UserService.java` and UserService
  documentation (scoped binding, API-13 Context constructor, destroy transaction).
