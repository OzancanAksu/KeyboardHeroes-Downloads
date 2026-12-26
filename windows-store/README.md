# Keyboard Heroes in the Microsoft Store

The Store package is a second way to get the Windows app. The website download
(`windows-publish/`) stays as it is and keeps updating itself.

- `StoreLauncher.cs`: the app. Same launcher page and game as the website app, but no
  updater and no downloads, because games in the Store may be updated only by the Store
  (policy 10.2.5). It never compares its version with the server, so a newer website
  version does not lock Store players out.
- Its user agent carries `KeyboardHeroesStore/`. The game uses that to leave out other
  shops (policy 10.8.1) and app downloads, and to show the terms, privacy and
  account deletion links.
- `identity.json`: the values Partner Center shows under *Product identity* after the name
  is reserved. They are public, not secret. Until they are filled in
  (`fromPartnerCenter: true`) the package can be tested but not uploaded.
- `build.ps1` makes the unsigned `.msix`; Microsoft signs it. `test.ps1` installs it with a
  throw-away certificate, plays through it and removes it; `certify.ps1` runs the Windows App
  Certification Kit. The workflow "Windows package for the Microsoft Store" does all three.
- `art/assets.py` draws the tiles from `art/icon-512.png`.

A new upload needs a higher version: change `Version` and `AssemblyVersion` in
`StoreLauncher.cs`. Game content comes from the server, so content releases need no upload.
