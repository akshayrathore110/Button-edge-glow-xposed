# Edge Glow v3 (Xposed / LSPosed / Vector module)

Press a hardware button and the screen edge next to it reacts.

* **Volume keys - Ellipse + lightning** (default)
  * Panel closed: a very bright vertical ellipse appears at the pressed button, then morphs into the
    real volume panel's pill (area kept constant) while the real panel fades in underneath.
  * Panel already open: yellow-and-blue lightning from the button to the panel body (Vol Up -> upper
    part, Vol Down -> lower part) plus a rim flash on the panel.
  * Dark mode: neon-white ellipse with a Monet halo. Light mode: deep dark core, white rim, Monet halo.
* **Power key** (and volume keys in "Classic" mode): gradient edge glow with a bright edge line.
* Monet or custom colours, gradient presets, Material 3 settings app with live preview and
  "Preview ellipse" / "Preview lightning" buttons.
* Zero idle cost: no service, receiver or polling. A press adds one small overlay window for 0.2-0.5 s.

## Install

1. Upload `EdgeGlow.zip` (unzipped by the workflow) + `.github/workflows/build.yml` to a GitHub repo.
2. Actions -> Build APK -> download `EdgeGlow-apk` -> install `app-release.apk` (uninstall older builds first).
3. Vector / LSPosed -> Modules -> Edge Glow -> enable, tick BOTH **System Framework** and **System UI**.
4. Reboot once. Open the app, set each button's edge and position, then tune the effect.

## How it works

* system_server hooks `PhoneWindowManager.interceptKeyBeforeQueueing` (read-only) and draws the effects.
* System UI hooks `Dialog.show/dismiss/hide`, recognises the volume panel (class/title contains "volume",
  or a `volume_dialog` view), measures the pill and tells system_server through ContentResolver change
  notifications on the module's own provider. If System UI is not ticked, the ellipse morphs into a
  default pill and the real panel simply appears.

## If the morph target looks wrong

The Vector log has lines starting with `EdgeGlow:`. One of them is a one-time dump of the volume panel's
view tree with screen bounds. Send that dump and the pill detection can be matched to your ROM exactly.

## Notes

* Legacy Xposed API (rev 82): supported by Vector, LSPosed and EdXposed. Android 10 - 16.
* Power press while the screen is off shows nothing. Default display only.
* CI APK is debug-signed with a throwaway key: uninstall before installing a newer CI build.
* `xposed-stub/` holds compile-only copies of the few Xposed API signatures used (not packaged).
