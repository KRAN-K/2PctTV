# 2%TV for Windows

A Windows version of 2%TV built with Electron. It has live scores, movie and show browsing, Stremio add-ons, a player with subtitles, My List and Continue watching. Google sign-in (through the same Supabase project as the Android app) and Trakt keep them in step across devices.

- `npm ci`, then `npm start` to run it
- `npm test` for the logic tests, `npm run test:app` to drive the real app
- `npm run build` makes `dist/2PctTV-Windows-Setup-<version>.exe`

To publish, raise `version` in `package.json` and merge to `main`. The workflow builds on Windows, tests the installed app, then adds the installer to the newest GitHub release. It does not create its own release, because the Android app's updater expects an APK in every release.

The Android app's torrent playback, scrapers, downloads and Simkl are not in this version. The installer is not code signed, so Windows shows a warning the first time.

## Sign-in settings

The build includes sign-in settings from these repository secrets. Any that are missing can be entered in the app under **Account**.

- `SUPABASE_URL` and `SUPABASE_ANON_KEY` (the publishable or anon key, never the service-role key). In Supabase, turn on the Google provider, apply `supabase/migrations`, and add `http://127.0.0.1:47825/signed-in` to Authentication, URL Configuration, Redirect URLs.
- `TRAKT_CLIENT_ID` and `TRAKT_CLIENT_SECRET`, from an app made at trakt.tv/oauth/applications with the redirect address `urn:ietf:wg:oauth:2.0:oob`. Anything built into a desktop app can be read out of it, so use a Trakt app made only for this.

Sign-in tokens are encrypted with Windows' own protection and never reach the app's page. Only titles with an IMDb ID sync.
