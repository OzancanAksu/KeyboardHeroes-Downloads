# Keyboard Heroes — Android phone & tablet (beta)

## One version, on Google Play only

The website no longer offers an APK (since 2026-12-31). The last one, 4.51.0, keeps working because the game itself comes from the server, but it gets no new app version. It is signed with another key than the Google Play version, so a player who has it must **uninstall it once** before installing from Google Play. Accounts and progress are on the server and stay.

A bundle comes from **Actions → Android Google Play Bundle → Run workflow** on `main`; give each one a version code higher than every one before it (30 was the last one built here before 4.65.0, which is 40 to leave room for bundles built elsewhere).

Phones play sideways. Displays with a short side of 600 dp or more turn and resize freely (`turnForScreen`), so the manifest holds no orientation. `layout-smoke.sh` checks both, and the workflow refuses window calls that Android 15 retired.

Independent **Android Studio / Gradle** source project. Gameplay stays on the official Keyboard Heroes HTTPS server; the APK is a secure Android WebView container, **not** an offline reimplementation or a Windows EXE conversion.

- Android 8.0+ (API 26), phone portrait menus, landscape full-screen combat, scrollable bot lobby and inventory, touch controls, Android 8.0+.
- Same registered user accounts and authoritative multiplayer server as Windows.
- Touch joystick, tap-to-aim canvas, virtual Q/W/E/R and potion controls are provided by `android-controls.js` on the web server.
- Only HTTPS keyboardheroes.com.tr is loaded internally; external links open the system browser.
- JS bridge accepts an allowlisted set of launcher commands; no file access or cleartext networking.
- Run locally: open this directory in Android Studio and build `app:assembleDebug`.
- CI: `.github/workflows/android-tablet-apk.yml` checks a debug build on Android 14. Production signing and release-key setup: [`android/SIGNING.md`](SIGNING.md).

**Important:** Android debug signing keys are not appropriate for a production release. For store distribution and seamless future APK upgrades, configure a persistent private release keystore in encrypted CI secrets, switch to `assembleRelease` with that keystore, and increment `versionCode`. Different debug signing keys prevent direct installation over an older APK. APK install may require Android's 'Install unknown apps' permission.

Android source is isolated under `android/` in the existing KeyboardHeroes-Downloads repository; it can be moved unchanged to a dedicated KeyboardHeroes-Android repository.

## v0.5.0 phone experience
- Portrait startup and scrolling bot/lobby/loadout screens, landscape only during fight (and between rounds).
- Compact portrait gear choices, sticky bot start button, smaller joystick and combat buttons for narrow landscape screens.
- Bot-match pause/resume button on screen; voice or keyboard not required.
- If Android cannot update v0.1.0 because the debug signatures differ across CI jobs, **uninstall the v0.1.0 beta first**. Account data and saved server-side builds remain linked to the login; local app cache is removed.

## v0.5.0 — phone touch controls
- Joystick direction now maps to isometric world coordinates; short anchored steering goals reduce route jitter.
- Skill Q/W/E/R: tap for immediate nearest-target cast; swipe from skill button to aim direction, then release to cast. No second arena tap.
- Larger 2x2 skill pad, visible cooldown overlays and tap-to-lock enemy hit areas.
- Full-width two-column weapon inventory; tap one item to open its own ability/equip screen, with a Back to Items control.
- Canvas drawing is limited to 60 FPS on high-refresh phones while simulation/input continues at native rate and original art detail.
- Windows gameplay code is unaffected: Android-only user-agent activation.

## v0.5.0 — Redmi Note 13 mobile UX cleanup
- Live analog joystick movement with immediate direction reversal in bot matches; collision resolver retained.
- Clearer 1/2/3 potion targets (48–52 CSS px) show remaining charges and cooldown; healing at full HP explains why use is blocked.
- Canvas minimap is hidden for mobile so it no longer paints behind QWER/potion buttons; player health moves to a compact top-left overlay.
- Draft hides desktop quick slot strips and collapses Build Arsenal / presets behind an accessible toggle.
- Equip button stays at the actual bottom edge of the phone; draft gains enough inset and scroll space so cards remain tappable.
- Mobile Chrome smoke checks landscape, bot start, inventory navigation, Q, potions and right-to-left joystick reversal.
- Debug-signed beta v0.5.0: uninstall earlier beta first when signatures differ. Server-side user data is not stored in the APK.

## v0.5.0 — full inventory visibility and skill drag-to-aim
- Save & Close is now at the bottom of the scrollable equipment contents; it no longer floats over item cards.
- Equipment category filters wrap into four columns, with no horizontally clipped category tabs.
- Status bar safe margins for the mobile back/exit control.
- Short tap Q/W/E/R retains nearest-enemy auto-cast. Hold for 160ms or drag >14px to preview in-world range, trajectory and area-of-effect. Release to fire; canceled touches do not cast.
- Existing phone movement, enlarged potions and 60 FPS paint throttle retained.
- Note: This is a debug-signed beta APK; uninstall a previous Android beta if Android reports a signing incompatibility when updating.

## v0.6.0 — official Keyboard Heroes KH app icon
- Replaces Android's generic default launcher icon with the new original gold KH shield and crossed swords emblem.
- Android 8+ adaptive icon with safe inset, dark teal backing, and round/standard launcher mask support.
- Uses a compact optimized original-art WebP resource for minimal APK size; no runtime image download or external icon service.
- App version bumped to 0.6.0 (versionCode 6); all v0.5.0 touch and inventory fixes remain unchanged.

## v0.6.0 — Deathmatch + Armağan hybrid mode
- Choose the ⚔️🎁 Ölüm Maçı + Armağan option in the bot match or online game-type picker.
- FFA deathmatch with 8 fighters, 7-second safe respawns, individual kill ranking, 20-kill default/adjustable match goal.
- Armağan Koridorları' connected large maze produces one randomly located gift every 20 seconds (max 3); automatic proximity pickup grants heal, power, armor or speed until death.
- Shared Windows/Android server-authoritative mechanics; debug-signed APK versionCode 7. No additional permissions or paid services.
- Continues to use the original KH gold shield Android launcher icon and the touch-aim optimizations from v0.5.x.

## Persistent signing and trusted distribution
The v0.6.0 APK is a debug-signed beta and must not be described as publisher verified. A **separate, manually triggered or push-triggered** `android-production-signing.yml` workflow creates the v0.6.3 release only when the owner has provisioned an offline-backed, persistent signing keystore in encrypted GitHub secrets. It fails before publishing if credentials are absent; its APK signature is verified with `apksigner` and a public SHA-256 file is attached. Read [SIGNING.md](SIGNING.md) for safe local generation, encrypted secret setup, and the Android Developer Verification steps. Never commit or share the keystore/private key.

## v0.6.2 — Match result controls
- Victory / defeat / draw now show Replay (online: Rematch), Main Menu and Match Statistics.
- Stats show kills, deaths, assists, authoritative damage and duration.
- Result screen covers the old battle HUD on short landscape displays and keeps touch buttons accessible.
- Updated WebView launcher versionCode 9; live game assets require official server deployment.
- Public debug beta: android-v0.6.2-beta. Persistent-key signing: android-v0.6.2, only if existing encrypted signing secrets are configured; otherwise publishing fails safely.

## v0.6.3 — Native APK update checking
- On launch, the official GitHub Android release channel is checked in the background (maximum once per hour unless manually requested).
- Manual update check button, optional download, progress and SHA-256/package/versionCode verification.
- Android's system installer always asks the user to approve installation, including install-from-this-source permission when needed.
- Web gameplay files still update automatically from keyboardheroes.com.tr; only native changes need APK replacement.
- Debug beta builds use ephemeral certificates and can fail to update over a previous debug APK. A permanent signing key is needed for regular in-place Android upgrades, as documented in SIGNING.md.
- Native version 0.6.3, versionCode 10. Beta tag android-v0.6.3-beta; production tag android-v0.6.3.

## v0.6.4 — Competitive 4v4 and OXY admin
- Shared online game offers ranked 4v4 (Domination / Moving Hill) via the same live server for Android and Windows.
- Separate normal/competitive leaderboards and OXY-only refresh/reset in the public download site.
- Demo ranking for seven players is labelled DEMO and never counts as real matches.
- Native shell version 0.6.4, code 11, Android updater remains opt-in and verifies APK SHA-256.
- Debug beta signing identity is not persistent across CI builds. A one-time uninstall may still be required to install; stable key must be configured for seamless upgrades.

## Premium outfits (Google Play version only)
- `src/play/.../Store.java` opens Google's purchase window (Play Billing Library 9) and hands the proof of purchase to the game page as a `kh-store` event. `src/site/.../Store.java` is empty: the website APK sells nothing.
- The game server checks every purchase with Google, stores it on the game account and acknowledges it, so the outfit is also there on the computer. Nothing in the app decides who owns what.
- Product ids are sent by the game page, so new outfits need no new app version.
