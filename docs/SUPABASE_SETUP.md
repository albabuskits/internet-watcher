# NetScope Telemetry, Feedback & Admin App Setup (Supabase)

NetScope uses a **privacy-minimal, strictly opt-in** Supabase backend:

- **Automatic telemetry is OFF by default.** Users only send pings if they turn on **Share Anonymous Diagnostics** in Settings.
- **Data sent (only when opted in):** random app-generated UUID, app version, device manufacturer/model, Android OS version/SDK, country code (from device locale — no GPS), timezone ID, and first/last-seen timestamps.
- **Never sent:** GPS coordinates, Wi-Fi SSIDs/BSSIDs, installed/used app lists, browsing history, or hardware identifiers (IMEI / Android ID / MAC).
- **In-app feedback** is submitted only when a user taps **Send Feedback** in Settings.
- **Security:** `anon` clients can only call `record_install_ping(...)` and insert into `user_feedback`. Only authenticated accounts explicitly listed in `public.admin_users` can read analytics or feedback.

## 1. Create a free Supabase project

1. Sign in at https://supabase.com and create a new project.
2. Open **SQL Editor → New Query**, paste the full contents of [`docs/supabase_schema.sql`](./supabase_schema.sql), and click **Run**.

## 2. Create your Admin account

1. Open **Authentication → Users → Add User** and create your admin email + password (check **Auto Confirm User**).
2. Copy the newly created user's **UUID**.
3. Run this in **SQL Editor**:
   ```sql
   insert into public.admin_users (user_id)
   values ('YOUR-ADMIN-USER-UUID-HERE')
   on conflict (user_id) do nothing;
   ```

## 3. Connect GitHub Actions (so APKs have your server pre-configured)

1. In Supabase, open **Project Settings → API** and copy:
   - **Project URL** (e.g. `https://abcdefgh.supabase.co`)
   - **anon public** key (never use the `service_role` key!)
2. In your GitHub repo, open **Settings → Secrets and variables → Actions** and add:
   - `SUPABASE_URL` = your Project URL
   - `SUPABASE_ANON_KEY` = your anon public key
3. Re-run the `Build NetScope Android APKs` workflow (or push a new commit). Both `netscope-<version>.apk` and `netscope-admin-<version>.apk` will be built with those values.

> You can also enter or override the Supabase URL and anon key directly on the login screen of the **NetScope Admin** app without rebuilding it.
