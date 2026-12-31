# SecureVPN Android Client

Production-ready Android VPN client built with **Kotlin**, **Jetpack Compose (Material 3 Dark Mode)**, **Supabase Free Tier** (Activation Code + Device ID licensing), full **IPv4/IPv6** & **DNS** management, concurrent **TCP Ping** testing, **Sorting/Filtering**, and automated **GitHub Actions** APK builds.

## Repository Structure

```text
.
├── .github/workflows/build-apk.yml
├── .gitignore
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── local.properties.example
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
├── supabase/
│   └── schema.sql
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/
        │   ├── drawable/ic_launcher_foreground.xml
        │   └── values/
        │       ├── strings.xml
        │       └── themes.xml
        └── java/com/securevpn/client/
            ├── SecureVpnApp.kt
            ├── MainActivity.kt
            ├── data/
            │   ├── ActivationApi.kt
            │   ├── DeviceIdManager.kt
            │   ├── SubscriptionParser.kt
            │   └── model/Models.kt
            ├── network/
            │   └── NetworkUtils.kt
            ├── vpn/
            │   ├── SecureVpnService.kt
            │   └── VpnCoreEngine.kt
            └── ui/
                ├── MainViewModel.kt
                ├── theme/Theme.kt
                └── screens/
                    ├── ActivationScreen.kt
                    ├── MainVpnScreen.kt
                    ├── ServerListScreen.kt
                    └── SettingsScreen.kt
```

## 1. Supabase Setup
1. Create a free Supabase project.
2. Open **SQL Editor → New Query** and run [`supabase/schema.sql`](supabase/schema.sql).
3. Insert activation codes via SQL Editor (never inside the app):
   ```sql
   insert into public.activation_codes (code, vpn_link, expires_at, is_active)
   values ('DEMO-2026-ABCD', 'https://panel.example.com/sub/token', now() + interval '30 days', true);
   ```

## 2. GitHub Secrets for CI/CD
In your GitHub repository go to **Settings → Secrets and variables → Actions** and add:
- `SUPABASE_URL` — e.g. `https://xyzcompany.supabase.co`
- `SUPABASE_ANON_KEY` — your project's public `anon` key

On every push to `main` (or manual run via **Actions → Build Android APK → Run workflow**), GitHub Actions builds and uploads `SecureVPN-debug-apk`.

## 3. Integrating a Real VPN Core (`sing-box` / `Xray-core`)
1. Place `libbox.aar` (sing-box) or `libv2ray.aar` (Xray-core) inside `app/libs/`.
2. Uncomment the `fileTree` dependency line in `app/build.gradle.kts`.
3. Implement `start()`, `stop()`, and `querySpeedBytesPerSec()` inside `app/src/main/java/com/securevpn/client/vpn/VpnCoreEngine.kt`.
