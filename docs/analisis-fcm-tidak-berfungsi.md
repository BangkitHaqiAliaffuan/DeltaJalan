# Analisis Mendalam — Mengapa Notifikasi FCM Tidak Berjalan

Tanggal analisis: 29 Nov 2026 · Lingkup: `android-native/`, `backend_POSTGRESQL/`
Metode: penelusuran rantai penuh (token → simpan → kirim → terima) + verifikasi API library di `vendor/`

---

## 1. Ringkasan eksekutif

Rantai FCM punya **6 simpul**. Setelah diperiksa satu per satu:

| # | Simpul | Status | Bukti |
|---|---|---|---|
| 1 | Firebase disuntik ke APK (`google-services` plugin + `google-services.json`) | **BENAR** | `app/build.gradle.kts:11`, project `deltajalan`, package `com.jalankita.app` |
| 2 | Service penerima + channel notifikasi | **BENAR** | `AndroidManifest.xml:71-74, 96-102`; `MainActivity.kt:153-165` (channel `delta_jalan_general`, IMPORTANCE_HIGH) |
| 3 | Ambil token + kirim ke server | **BENAR tapi bisu** | `AuthViewModel.kt:491-496` (hanya `addOnSuccessListener`), `FcmRepository.kt:27-31` (semua error ditelan) |
| 4 | Endpoint & tabel penyimpanan token | **BENAR** | `routes/api.php:362-363`, `PushSubscriptionController:57-96`, migrasi `type/fcm_token/device_info` ada |
| 5 | Channel notifikasi Laravel + service account | **BENAR di kode, TIDAK TERBUKTI di prod** | `AppServiceProvider.php:31-40`; `FcmPushService.php:20-33` mensyaratkan file kredensial yang **tidak ada di repo** dan **tidak dibuat oleh CI/deploy** |
| 6 | Pemanggilan notifikasi di alur bisnis | **BOLONG** | `NativeInspectionController` **tidak memanggil notifikasi sama sekali** (grep kosong) |

**Kesimpulan:** Firebase di sisi aplikasi memang lengkap. Yang tidak lengkap ada di sisi
server dan di alur bisnis. Ada 3 kegagalan yang **pasti** (terbukti dari kode) dan 3 yang
**perlu bukti runtime produksi** (tidak bisa dipastikan dari repo).

---

## 2. Peta rantai FCM (dengan lokasi kode)

```
[Login berhasil]
   AuthViewModel.uploadFcmToken()                       AuthViewModel.kt:491
        └─ FirebaseMessaging.getInstance().token        (butuh FIS + Google Play Services)
        └─ FcmRepository.upload(token)                  FcmRepository.kt:27
             └─ POST /api/push/fcm-token                ApiService.kt:77
                  └─ PushSubscriptionController::storeFcmToken
                     └─ push_subscriptions (type='fcm')  ← token per perangkat, maks 5/user

[Event bisnis: laporan disetujui, tugas baru, patroli, dst.]
   $user->notify(new XxxNotification(...))             ReportController.php:2221 dst, ReportObserver.php:38
        └─ via() = ['database','webpush','fcm']        (18 notification, semua konsisten)
             └─ Notification::resolved → extend('fcm') AppServiceProvider.php:37
                  └─ FcmChannel::send()                Channels/FcmChannel.php:17
                       └─ FcmPushService::sendToUser() FcmPushService.php:79
                            └─ query push_subscriptions WHERE type='fcm'
                                 └─ Firebase Cloud Messaging HTTP v1 (kreait/firebase-php 8.2.0)
                                      └─ FcmPushService::sendToTokens()   FcmPushService.php:120

[Perangkat]
   DeltaJalanMessagingService.onMessageReceived()      DeltaJalanMessagingService.kt:43
        └─ NotificationManagerCompat.notify(channel delta_jalan_general)
```

---

## 3. Temuan yang PASTI (terbukti dari kode)

### 3.1 Alur inspeksi petugas tidak pernah mengirim notifikasi apa pun

`backend_POSTGRESQL/app/Http/Controllers/NativeInspectionController.php` — hasil
`grep -n "notify\|Notification\|Fcm"` **kosong**. Endpoint yang dipakai aplikasi Android
untuk mengirim hasil inspeksi (`queue()`) mengantrekan laporan tanpa memberi tahu
siapa pun: tidak ada notifikasi in-app, tidak ada FCM.

Ini sudah tercatat sebelumnya di `docs/plan-eksekusi-dual-track.md` §12.4 dan **belum
dikerjakan**. Artinya: kalau pengujian FCM dilakukan dengan skenario "petugas mengirim
hasil inspeksi lalu menunggu notifikasi di HP supervisor", **tidak ada notifikasi yang
dikirim oleh sistem** — bukan FCM-nya yang rusak.

### 3.2 Dua notifikasi mengirim nilai `null` ke payload data FCM → pesan ditolak FCM (HTTP 400)

`SurveyTaskCancelledNotification.php:11` dan `SurveyTaskCompletedNotification.php:11`:

```php
'team_name' => $this->task->team?->name,   // bisa null (shift tanpa tim)
```

`kreait/firebase-php` 8.2.0 tidak meng-cast nilai data menjadi string:
`MessageData::fromArray()` hanya memeriksa kunci dan data biner
(`vendor/kreait/firebase-php/src/Messaging/MessageData.php:28-48`). Nilai `null`
lolos ke JSON sebagai `null`, dan FCM HTTP v1 menolak payload karena `data` wajib
`map<string,string>` → **seluruh pesan** gagal, bukan hanya field itu.
Efeknya terbatas pada 2 jenis notifikasi tersebut, tapi keduanya di saluran patroli
yang sering dipakai.

Notifikasi lain aman: semua nilai data berasal dari UUID (`Report` memakai `HasUuids`,
`Report.php:36`) atau string, jadi lolos aturan string-only.

### 3.3 Kegagalan FCM tidak pernah terlihat oleh siapa pun

- `FcmPushService::sendToToken/sendToTokens` menangkap `\Throwable` dan hanya
  `Log::warning/error` (`FcmPushService.php:52-73, 138-144`). Tidak ada exception,
  tidak ada retry, tidak ada antrean, tidak ada permintaan ulang saat perangkat
  kembali online. HTTP request pembuat laporan tetap 200 → **dari sisi aplikasi
  gejalanya persis "tidak ada notifikasi"**, tanpa pesan apa pun.
- Di klien, `FcmRepository.upload()` menelan semua exception (`FcmRepository.kt:29`),
  dan `AuthViewModel.uploadFcmToken()` hanya memasang `addOnSuccessListener`
  (`AuthViewModel.kt:492-495`). Kalau pengambilan token gagal (FIS error, tidak ada
  jaringan, perangkat tanpa Google Play Services), **tidak ada log, tidak ada retry,
  dan server tidak pernah menerima token** — pengguna tetap melihat aplikasi normal.

---

## 4. Temuan yang PERLU bukti runtime produksi (tidak bisa dipastikan dari repo)

### P1. File service account Firebase kemungkinan besar tidak ada di server (probabilitas tertinggi)

`config/firebase.php:4` → `env('FIREBASE_CREDENTIALS', storage_path('app/firebase-service-account.json'))`
dan `FcmPushService::messaging()` (`:22-27`) melempar `RuntimeException` bila file tidak ada.

Fakta yang mendukung dugaan ini:
- `git ls-files | grep -i firebase` **tidak** memuat file JSON service account → file
  itu tidak ikut `git pull`.
- Tidak ada langkah pembuatannya di `.github/workflows/deploy-backend.yml`,
  `scripts/deploy-laravel.sh`, maupun `docs/setup-ubuntu-fresh.md` (grep kosong).
- `backend_POSTGRESQL/.env.example:84-88` hanya memuat **komentar** (baris
  `FIREBASE_CREDENTIALS=` sengaja dikomentari).

Berarti file tersebut hanya ada di prod kalau pernah diunggah manual. Bila tidak ada:
setiap percobaan kirim berakhir di `catch (\Throwable)` → log `FCM: Unexpected error.
Firebase service account not found at: ...` → **tidak ada notifikasi, tanpa error ke app**.

### P2. Tabel `push_subscriptions` mungkin tidak berisi token `type='fcm'`

`FcmPushService::sendToUser()` langsung `return` bila hasil query kosong
(`FcmPushService.php:84-86`) — **tanpa log sama sekali**. Kombinasi dengan §3.3 (klien
bisu) membuat "token tidak pernah terunggah" dan "kredensial server hilang" menghasilkan
gejala yang identik: sunyi total. Penyebab token tidak terunggah antara lain:
pengguna tidak pernah login ulang setelah install, `POST_NOTIFICATIONS` ditolak,
atau perangkat tanpa Google Play Services.

### P3. Kunci service account tidak berizin / FCM API belum diaktifkan / proyek berbeda

Tiga varian yang semuanya berakhir sebagai `MessagingException` (log warning saja):
- **Firebase Cloud Messaging API (V1)** belum diaktifkan di Google Cloud project
  → HTTP 403 `PERMISSION_DENIED`.
- Service account tidak punya peran *Firebase Admin SDK Administrator Service Agent*
  → HTTP 403.
- Service account milik project lain daripada `project_id: deltajalan` di
  `google-services.json` → HTTP 400 `SENDER_ID_MISMATCH` / `Third-party auth error`.

### P4. Penekanan di sisi perangkat

- Izin `POST_NOTIFICATIONS` ditolak (Android 13+): `DeltaJalanMessagingService:69-74`
  menangkap `SecurityException` dan **melewati tanpa log**. Channel
  `delta_jalan_general` juga bisa dimatikan pengguna di pengaturan sistem.
- OEM agresif (Xiaomi/Oppo/Vivo): setelah aplikasi di-*force stop*, FCM **tidak
  dikirim** sampai aplikasi dibuka lagi — perilaku Android, bukan bug.
- Pesan dengan payload `notification` saat app di background ditangani sistem
  memakai `default_notification_channel_id` (`AndroidManifest.xml:71-74`) yang
  **sudah** cocok dengan channel di `MainActivity`. Aman.

---

## 5. Yang sudah diperiksa dan TERBUKTI BUKAN penyebab

| Dugaan umum | Hasil pemeriksaan |
|---|---|
| Kode memakai API kreait yang tidak ada di v8 | **Salah.** `sendMulticast`, `AndroidConfig::fromArray`, `Notification::create`, `withAndroidConfig`, `withToken` semuanya ada di `vendor/kreait/firebase-php` 8.2.0 |
| Channel `fcm` tidak terdaftar di Laravel | **Salah.** `AppServiceProvider.php:37` → `$manager->extend('fcm', ...)` di dalam `Notification::resolved` |
| Notification tidak memakai channel fcm | **Salah.** 18 notification, semuanya `['database','webpush','fcm']` |
| Kolom tabel kurang (mis. `device_info`) | **Salah.** Migrasi `2026_06_15_025555` menambah `type`, `fcm_token`, `device_info` |
| `endpoint` NOT NULL memblokir insert FCM | **Salah.** Migrasi `2026_06_24_235959` men-drop NOT NULL; di PostgreSQL banyak `NULL` tetap boleh pada indeks unik |
| ID laporan dikirim sebagai angka (dilarang FCM) | **Salah.** `Report` memakai `HasUuids` → `report_id` berupa string |
| `google-services.json` salah paket / tidak terdaftar | **Salah.** Paket `com.jalankita.app` cocok dengan `applicationId` |
| Plugin `google-services` tidak dipasang | **Salah.** Terpasang di `app/build.gradle.kts:11` |
| Service FCM tidak terdaftar di manifest | **Salah.** `AndroidManifest.xml:96-102` |

---

## 6. Urutan diagnosis yang disarankan

### Langkah 1 — bukti di server (paling menentukan, butuh persetujuan SSH)

```bash
# di server produksi, dari root proyek Laravel
ls -l storage/app/firebase-service-account.json          # P1: harus ada
php artisan tinker --execute="echo App\Models\PushSubscription::where('type','fcm')->count();"   # P2: harus > 0
grep -c 'FCM:' storage/logs/laravel.log                  # P1/P3: jejak percobaan kirim
grep 'FCM:' storage/logs/laravel.log | tail -n 30        # jenis kegagalan persis
```

Interpretasi:
- `file not found` → **P1** (penyebab utama).
- File ada, hitungan token `0` → **P2** (token tidak pernah terunggah; lihat Langkah 2).
- File ada, token ada, log berisi `Send failed ... 403` → **P3**.
- Log berisi `Token not found (unregistered)` → token basi, klien perlu upload ulang.
- Log **kosong** sama sekali → tidak ada notifikasi yang pernah dipicu (**P4/§3.1**).

### Langkah 2 — bukti di perangkat (tanpa SSH)

1. Pastikan login ulang setelah APK baru terpasang (token hanya diunggah saat login
   atau saat `onNewToken`; `DeltaJalanMessagingService.kt:38`).
2. Setelan Android → Aplikasi → DeltaJalan → Notifikasi: izin dan channel
   "Notifikasi Umum" harus aktif.
3. Picu notifikasi yang **sudah pasti** memanggil FCM: supervisor menyetujui laporan
   (`ReportController.php:2221`) atau petugas membuat laporan
   (`ReportObserver.php:38`). Jangan memakai alur inspeksi (§3.1).
4. `adb logcat | grep -i firebase` (butuh izin per-sesi per `AGENTS.md`) → cari
   `Missing Default FirebaseApp` / `SERVICE_NOT_AVAILABLE`.

---

## 7. Rekomendasi perbaikan (berurutan)

| Prio | Perbaikan | Alasan |
|---|---|---|
| 1 | Dokumentasikan + otomatiskan penempatan `firebase-service-account.json` di prod (langkah deploy terpisah, tidak lewat git), dan tambahkan pemeriksaan kesehatan | Menutup P1 yang paling mungkin |
| 2 | Buat perintah `php artisan fcm:doctor {email}`: cetak path kredensial, jumlah token user, lalu kirim 1 pesan uji dan tampilkan respons FCM | Mengubah diagnosis dari "menebak" menjadi 1 perintah |
| 3 | Cast semua nilai `toFcm()['data']` ke string (`array_map('strval', ...)`) di `FcmChannel` | Menutup §3.2 (nilai `null` → 400) |
| 4 | Tambahkan notifikasi pada `NativeInspectionController::queue()` (mis. `SurveyTaskCompletedNotification` ke supervisor) | Menutup §3.1 |
| 5 | Ganti penelanan error: minimal `Log::info('FCM: no tokens')`, tambah `addOnFailureListener` di `uploadFcmToken()`, dan kembalikan status kirim ke pemanggil | Agar kegagalan tidak lagi tak terlihat |
| 6 | Simpan pesan yang gagal ke antrean (retry saat jaringan kembali) | FCM sekarang fire-and-forget |

---

## 8. Batas analisis ini

- Analisis berbasis kode, `vendor/`, dan konfigurasi repo. **Tidak ada akses** ke
  `storage/logs/laravel.log`, isi tabel `push_subscriptions`, maupun `.env` produksi —
  ketiganya diperlukan untuk memastikan P1/P2/P3.
- Tidak ada verifikasi pada perangkat nyata (tidak ada izin per-sesi untuk `adb`/logcat).
