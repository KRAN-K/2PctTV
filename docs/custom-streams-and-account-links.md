# Custom Streams and Account Links

## User experience
- Settings → Custom Links → M3U8 Streams: add a name, direct HTTP(S) `.m3u8` URL and optional note.
- Test makes a lightweight playlist-header request; Play delegates to the app's existing Media3 direct-stream route.
- Settings → Custom Links → Accounts & Notes: save a site/account name, one or more URLs and free-text comments.
- Every saved URL has a one-tap copy action.
- Entries persist locally, support deletion, and local preferences are scoped to the signed-in Supabase user.
- When signed in, the screen pulls existing cloud entries and uploads local entries. Additions and deletions are sent to the same authenticated user's cloud rows.

## Database setup
Apply `supabase/migrations/202612270001_custom_links.sql` to the configured Supabase project before cloud sync can work. The tables use authenticated-user row-level security and are keyed to `auth.uid()`. If the migration has not been applied, local saving remains available but cloud operations will fail and the screen reports a sync warning.

## Safety
Do not enter passwords, API keys, cookies, or other credentials in comments. A playlist test only checks reachability and the HLS header; it does not guarantee that DRM, geo-restrictions, or provider authorization will allow playback.
