# Log-In

Aplikasi Android **100% offline** untuk membatasi media sosial dan game berbasis jadwal mingguan, timer durasi sesi/harian, dan PIN dinamis harian. Dibangun dengan **Kotlin + Jetpack Compose + SQLite murni** untuk pemakaian pribadi (sideload APK) sekaligus purwarupa portofolio.

*Status: Dalam tahap pengembangan awal (pondasi native Android & skema SQLite v1 siap).*

## Fitur Utama

- **Jadwal mingguan & timer durasi:** Atur jendela jam diizinkan per hari (`start < end`; lintas tengah malam dipecah per hari). Tanpa baris jadwal: isi timer untuk mode *timer-only*, atau kosongkan keduanya untuk blokir penuh 24/7. Timer sesi dan harian memakai `SystemClock.elapsedRealtime()` dengan jeda reset sesi tetap 5 menit.
- **Deteksi & penutupan event-driven:** Tanpa background polling. Menggunakan `AccessibilityService` (`TYPE_WINDOW_STATE_CHANGED`) dan `AlarmManager.setExactAndAllowWhileIdle` untuk mengeksekusi `GLOBAL_ACTION_HOME` lalu membuka native full-screen `LockActivity` (<500 ms).
- **PIN dinamis harian & proteksi aturan:**
  - PIN harian 6 angka (`0-9`) dihitung deterministik lewat `HMAC-SHA256(seed, YYYY-MM-DD)` (`javax.crypto.Mac`) dan berganti otomatis setiap 00:00 waktu lokal.
  - PIN valid memberi bypass sementara 15 menit per aplikasi (pemakaian tetap dicatat).
  - Layar **Intip PIN Hari Ini** memverifikasi Master PIN 6 angka dengan jeda tunggu foreground-only 45 detik (batal saat layar ditinggalkan) dan lockout 10 detik setelah 5x gagal.
  - Mengubah, menonaktifkan toggle, atau menghapus aturan yang sudah ada wajib memverifikasi PIN harian; menambah aplikasi baru tetap bebas.
- **Log aktivitas lokal:** Riwayat sesi pemakaian harian (`HH:mm–HH:mm`) dan jumlah percobaan membuka aplikasi terblokir disimpan lokal di SQLite.

## Arsitektur

```mermaid
flowchart LR
    UI["Jetpack Compose UI (ui/)"] --> CORE["Core Domain & Crypto (core/)"]
    UI --> DB["SqliteBridge (SQLiteOpenHelper WAL)"]
    OS["Android OS (Events / Alarm)"] --> SYS["System Bridge (system/)"]
    SYS --> CORE
    SYS --> DB
    CORE --> KS["KeystoreSecretStore (AES/GCM)"]
```

| Layer | Tanggung Jawab |
| :--- | :--- |
| **UI (`ui/`)** | Layar Jetpack Compose Material 3 (`Onboarding`, `Dashboard`, `RuleEditor`, `PeekPin`, `ActivityLog`) + native `LockActivity`. |
| **Core Domain & Crypto (`core/`)** | Pure Kotlin tanpa ketergantungan Android framework: `PolicyEngine`, `DailyPin` (`HMAC-SHA256`), `MasterPin` (`PBKDF2-HMAC-SHA256`). |
| **Data (`data/` & `sql/`)** | SQLite murni (`login.db`, mode WAL, `foreign_keys = ON`, tanpa ORM) via `SqliteBridge` + Android Keystore (`AES/GCM/NoPadding`). |
| **System (`system/`)** | `AccessibilityService`, `TimerTracker` (`elapsedRealtime`), `AlarmManager`, `BootReceiver`. |

## Batasan Teknis

- **Offline-only:** Nol permission `INTERNET` di seluruh build (debug maupun release).
- **Non-root:** Aplikasi pihak ketiga tidak bisa menjalankan `force-stop` level kernel. Mitigasi memakai `GLOBAL_ACTION_HOME` + `LockActivity`; layanan audio background tetap mengikuti kebijakan OS.
- **Target perangkat:** Android 10+ (`minSdk = 29`, `targetSdk = 35`), sideload pribadi.

## Prasyarat & Perintah Build

- OpenJDK `21`
- Android SDK `35`

```powershell
# Unit test (JUnit + Robolectric) & lint Android
.\gradlew.bat testDebugUnitTest lintDebug

# Build APK debug untuk sideload pribadi
.\gradlew.bat assembleDebug
```

## Lisensi

MIT
