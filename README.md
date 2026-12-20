# Edge Glow (Xposed / LSPosed / Vector module)

Press Volume Up, Volume Down or Power and the screen edge **next to that physical button**
glows for a moment, in your **Monet** accent colour or any custom colour.

* Works in every app and on the lock screen, never touches or blocks input.
* Follows rotation: the glow stays on the physical side of the phone where the button is.
* Zero idle cost: no service, no receiver, no polling, no window kept alive. One small
  overlay window is added on a key press, animated ~0.5 s, then removed.

## Install

1. Create a GitHub repo and upload everything in this folder (keep `.github/` and `gradlew`).
2. Open the **Actions** tab, run **Build APK** (it also runs on every push), download the
   `EdgeGlow-apk` artifact, unzip, install `app-release.apk`.
3. In **Vector / LSPosed** manager: Modules, enable **Edge Glow**, scope = **System Framework**.
4. Reboot once. Open the app to tune position, size, colour, fade time.

Settings apply instantly (no reboot). Use the **Preview** buttons, or just press the real
buttons while the app is open and drag the sliders.

## Tuning the position

Each button has an edge (right/left) and a position (% from the top of the phone in portrait).
Defaults are Vol Up 27 %, Vol Down 37 %, Power 50 %. Move the sliders until the glow sits
exactly over your buttons.

## Colour

* **Monet - live**: read from the system accent when you press a button.
* **Monet - saved by this app**: use this if the live colour does not follow your wallpaper on
  your ROM. The app stores the current Monet colour whenever you open it.
* **Custom**: presets or any `#RRGGBB`.

## Compatibility notes

* Uses the legacy Xposed API (rev 82), which Vector, LSPosed and EdXposed all support.
* Hooks `PhoneWindowManager.interceptKeyBeforeQueueing(KeyEvent, int)` in system_server
  (Android 10 to 16). The hook only reads the event; key handling is never changed.
* Power press while the screen is **off** shows nothing (the display is off anyway).
* Default display only (no per-display glow on external/cover screens).
* The CI APK is debug-signed with a throwaway key, so a later CI build can't update an
  earlier install in place. Uninstall first, or add your own `signingConfig` in `app/build.gradle`.
* `xposed-stub/` holds compile-only copies of the few Xposed API signatures used. They are
  `compileOnly`, so they are not packaged; the real classes come from Vector/LSPosed.

## Troubleshooting

* Nothing happens: confirm scope is *System Framework* and you rebooted. The Vector/LSPosed
  log should contain `EdgeGlow: hooked PhoneWindowManager.interceptKeyBeforeQueueing`.
* Glow is on the wrong edge or height: adjust *Which edge* and *Position* for that button.
* Colours don't change after editing: open the app once (it is the config source), then press a button.
