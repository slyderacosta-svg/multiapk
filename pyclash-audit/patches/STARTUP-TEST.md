# Modified py-clash-bot: startup-only test
Noncommercial test build of upstream v3.3.2 (ae9fa18cdb657486e461c4bff633b60e0d0b0d85).
Copyright Matthew Miglio, Martin Miglio and contributors. Original license included.
Changes: startup taps removed; effective display overrides saved and restored; worker restricted to ADB display setup and read-only menu recognition, never starts the app or dispatches any game jobs; cooperative cleanup before forced termination; separate MSI identity; no requested administrator elevation. Existing menu recognizer is unchanged.
This test still temporarily changes Android display size and density. Open the screen manually; press Stop or wait for the bounded test to finish. If USB disconnects or the process is killed, restoration may fail; use Android display settings or adb shell wm size reset / adb shell wm density reset. App settings may be shared with the original installation. Do not run both programs at once. No promise of current game compatibility. No automated gameplay.
Corresponding modified source is provided in the build artifact under the upstream license.
