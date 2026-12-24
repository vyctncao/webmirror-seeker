# WebMirror Seeker and Tesdroid

Both projects bring Android apps to the Tesla browser. [Tesdroid](https://tesdroid.com/) runs its own Android system on dedicated hardware. WebMirror Seeker uses a compatible Android phone to host an independent display. The browser shows that display while the phone remains usable on its regular home screen.

## Apps and accounts

Tesdroid has its own installed apps and app data. WebMirror Seeker runs apps installed on the phone, using the same Android profile and app data. Apps can refuse to open on a secondary display or restrict what can be streamed. The single-APK development build includes a Lawnchair-based workspace and app drawer for the secondary display.

## Setup and startup

Tesdroid is a dedicated plug-in device. WebMirror Seeker runs on Android 14 or later and needs Android Wireless Debugging to start its display helper. The version currently on GitHub’s main branch uses Shizuku. The single-APK development build includes the helper and pairs directly through Android’s Wireless Debugging settings. Once started, that build’s display session can continue after Wireless Debugging is turned off.

## Audio and navigation

Tesdroid advertises lossless browser audio and vehicle GPS sharing. WebMirror Seeker’s second-display mode currently has no browser audio or Tesla GPS integration. Navigation apps can use the phone’s location if they have permission.

## Verification

On a physical Solana Seeker running Android 16, an earlier single-APK build streamed the independent display over Wi-Fi and opened Calculator there while Clock stayed active on the phone. The final Lawnchair build was installed on the Seeker and its workspace, app drawer, touch controls, and display teardown were verified in an Android 16 emulator. Launching the final build on the Seeker and testing in the Tesla browser are still pending.

See the [independent display guide](SEEKER-INDEPENDENT-DISPLAY.md) for setup and limitations.
