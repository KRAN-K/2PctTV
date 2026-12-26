# 2%TV for Windows

A Windows version of 2%TV built with Electron. It has live scores, movie and show browsing, Stremio add-ons, a player with subtitles, My List and Continue watching.

- `npm ci`, then `npm start` to run it
- `npm test` for the logic tests, `npm run test:app` to drive the real app
- `npm run build` makes `dist/2PctTV-Windows-Setup-<version>.exe`

To publish, raise `version` in `package.json` and merge to `main`. The workflow builds on Windows, tests the installed app, then adds the installer to the newest GitHub release. It does not create its own release, because the Android app's updater expects an APK in every release.

The Android app's torrent playback, scrapers, downloads, and Trakt, Simkl and Google sign-in are not in this version. The installer is not code signed, so Windows shows a warning the first time.
