# Custom Streams and Account Links

- Custom Links screen: add a named HTTP(S) M3U8 source, optional notes, test its HLS header, and hand playback to the existing Media3 player.
- Accounts & Notes: save a site/account name, multiple URLs, and comments; each URL has a one-tap copy action.
- Entries persist locally across app restarts and can be deleted.
- Apply the Supabase migration to create per-user RLS-protected cloud tables.

Important integration status: this screen is local-first. The Supabase tables are prepared for private cloud storage, but the existing cloud sync coordinator must be wired to these tables before cross-device sync is available. Do not enter passwords, API keys, cookies, or other secrets in comments. A successful playlist header test does not guarantee that provider authorization, DRM, or geo-restrictions will permit playback.
