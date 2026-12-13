# Google sign-in build configuration

Google Cloud Sync uses Credential Manager with a Google **Web application OAuth client ID** as its server client ID. The app cannot create this ID automatically; it must come from the Google Cloud project that is configured as the Google identity provider for the Supabase project.

## Configure a local build

Add these entries to the untracked `local.properties` file at the repository root:

```properties
GOOGLE_WEB_CLIENT_ID=YOUR_WEB_APPLICATION_CLIENT_ID.apps.googleusercontent.com
SUPABASE_URL=https://YOUR_PROJECT.supabase.co
SUPABASE_ANON_KEY=YOUR_SUPABASE_PUBLISHABLE_OR_ANON_KEY
```

The Supabase URL and publishable/legacy anon key identify the project and are intended for client applications. Never use a Supabase `service_role` key here: it bypasses Row Level Security and must remain server-side.

The Gradle build accepts all three settings from Gradle properties, environment variables, or `local.properties`.

## Configure GitHub release builds

In the GitHub repository, open **Settings → Secrets and variables → Actions → New repository secret** and create:

Create all three repository secrets:

- `GOOGLE_WEB_CLIENT_ID`: the Web application OAuth client ID from Google Cloud Console (not the Android OAuth client ID, API key, or client secret).
- `SUPABASE_URL`: the project's HTTPS URL from Supabase → Project Settings → API.
- `SUPABASE_ANON_KEY`: the publishable key (or legacy anon public key) from Supabase → Project Settings → API. Do not use the service-role key.

The APK release workflow passes these secrets into the Gradle build:

- `GOOGLE_WEB_CLIENT_ID`
- `SUPABASE_URL`
- `SUPABASE_ANON_KEY`

The staging CI workflow uses the same three secrets. If any are absent, builds still succeed, but the Google Cloud Sync card stays hidden until all three values are configured.

## Google Cloud / Supabase checks

1. In Google Cloud Console, select the same project used for Supabase Google authentication.
2. Create or identify an OAuth client of type **Web application**.
3. Ensure the authorized redirect URI matches the callback URL configured by the Supabase Google provider.
4. In Supabase Dashboard → Authentication → Providers → Google, enable Google and configure its Client ID and Client Secret.
5. Store only the Web client ID in this app's build configuration. Keep the Google client secret in Supabase; never put it in the APK or GitHub workflow.

The Web client ID is an identifier, not a secret. The Google client secret must never be committed or packaged.

## Account identity and data separation

2%TV authenticates the Google ID token with Supabase Auth. 2%Ai currently authenticates Google with Firebase Authentication. The same Google account can be used in both apps, but the Supabase user UUID and Firebase UID are different backend identities; this does not merge their databases or make either app's data visible to the other. Keep each app's cloud data in its own backend unless a separately designed shared service is introduced.

## Supabase security checks

- Enable the Google provider in Supabase Authentication and verify its Web client ID matches `GOOGLE_WEB_CLIENT_ID`.
- Apply `supabase/migrations/202612130001_cloud_sync.sql` in the Supabase SQL Editor (or through the Supabase CLI) before enabling sync. It creates the tables and timestamp merge function used by this app.
- Verify the migration completed successfully and that the seven client tables have Row Level Security enabled. The migration creates an owner-only policy requiring `user_id = auth.uid()` on every table.
- The migration deliberately does not create a service-role credential or expose any cross-user access.
- The settings sync payload contains app preferences only; account tokens and third-party API credentials are not part of that syncable-settings allowlist.
- Never add a service-role key, Google client secret, or private signing material to `local.properties`, Gradle properties committed to source control, or an APK.
