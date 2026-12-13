# Modified upstream patch (noncommercial)

This patch modifies py-clash-bot v3.3.2 (ae9fa18cdb657486e461c4bff633b60e0d0b0d85). Copyright Matthew Miglio, Martin Miglio and contributors. Original source: https://github.com/pyclashbot/py-clash-bot/tree/v3.3.2. The patch is licensed under the original NC-CL-1.0 terms; full license included. Modifications: preserve actual Android display overrides and remove unconditional startup taps (including popup-specific taps); the operator can stop or manually close dialogs. Existing menu recognition is unchanged. This is not a replacement executable and does not fix recognition of new game menus. Intended for controlled testing. No user recordings or credentials included.

## Check and apply to a separate v3.3.2 source checkout
`git apply --check path/to/adb-startup-safety.patch`

`git apply path/to/adb-startup-safety.patch`

Verified by exact unique matching against upstream file; no runtime or physical device test yet. Existing size requirements remain; restoration can fail if USB is disconnected. Review before using.
