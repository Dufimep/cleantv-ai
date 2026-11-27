# CleanTV AI

[![Build](https://github.com/Dufimep/cleantv-ai/actions/workflows/build.yml/badge.svg)](https://github.com/Dufimep/cleantv-ai/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/Dufimep/cleantv-ai?label=APK)](https://github.com/Dufimep/cleantv-ai/releases/latest)

Launcher bersih + pembersih + perisai iklan + **AI agent** untuk **Android TV / Google TV**.
Terinspirasi [CleanYourTV](https://cleanyour.tv), tapi dibungkus jadi satu aplikasi TV yang punya
asisten AI dan bisa dipulihkan kapan saja.

> **Samsung Smart TV memakai Tizen, bukan Android.** APK ini tidak bisa dipasang di Samsung.
> Versi Tizen ada di folder [`tizen/`](tizen/) — kemampuannya terbatas dan dijelaskan di bawah.

---

## Unduh APK

APK terbaru dibuat otomatis oleh GitHub Actions:

**https://github.com/Dufimep/cleantv-ai/releases/latest**

Nama file: `CleanTV-AI-1.0.0.apk` (debug-signed, siap sideload).

### Pasang tanpa laptop (dari HP)

Pilih salah satu:

1. **Downloader by AFTVnews** (paling mudah)
   - Pasang *Downloader* di TV dari Play Store.
   - Buka Downloader → masukkan URL langsung:
     `https://github.com/Dufimep/cleantv-ai/releases/download/v1.0.0/CleanTV-AI-1.0.0.apk`
   - Install → izinkan *Install unknown apps*.

2. **Send Files to TV**
   - Pasang di HP dan TV, kirim APK dari HP, lalu buka di TV.

3. **ADB dari HP** (Bugjaeger / ADB TV)
   - Aktifkan *USB debugging* / *Network debugging* di TV.
   - `adb connect <IP_TV>:5555` → `adb install -r CleanTV-AI-1.0.0.apk`.

---

## Fitur

| Fitur | Tanpa izin | Dengan izin ADB | Root / Device Owner |
|---|---|---|---|
| Launcher bersih (HOME + Leanback) | ✅ | ✅ | ✅ |
| Pembersih cache app sendiri + tutup proses latar | ✅ | ✅ | ✅ |
| Blokir iklan level jaringan (Private DNS) | – | ✅ | ✅ |
| Deteksi bloat/iklan bawaan | ✅ | ✅ | ✅ |
| Nonaktifkan bloat langsung dari TV | – | – | ✅ |
| AI agent lokal (offline) | ✅ | ✅ | ✅ |
| AI cloud (OpenAI-compatible, tool calling) | ✅ | ✅ | ✅ |
| Pemulihan satu tombol | ✅ | ✅ | ✅ |

### 1. Launcher bersih
- Bisa dijadikan **Home** TV (menggantikan launcher penuh iklan).
- Baris aplikasi, status penyimpanan/RAM/DNS, akses cepat.
- Navigasi D-pad dengan fokus besar dan animasi halus.

### 2. Pembersih
- Menghapus cache milik app ini, cache kode, dan cache eksternal.
- Menutup proses latar pihak ketiga (`killBackgroundProcesses`).
- Menampilkan perkiraan RAM yang dibebaskan.

### 3. Perisai iklan
- Memakai **Private DNS** (Android 9+): `dns.adguard-dns.com`.
- Berlaku untuk semua app dan bertahan setelah reboot.
- Bisa diganti host lain di Pengaturan.
- **Tidak** menghapus iklan di dalam YouTube/Netflix (iklan itu dari server mereka).

### 4. Debloat
- Mendeteksi kandidat dari nama paket (PatchWall, ads, promo, telemetry, rekomendasi, toko).
- Paket sistem inti **tidak pernah** disarankan.
- Tiga jalur:
  - **Root** → `pm disable-user` langsung dari TV.
  - **Device Owner** → `setPackagesSuspended` (aman, reversibel).
  - **Tanpa akses** → app menyusun perintah ADB untuk dijalankan dari komputer/HP.
- Semua paket yang dinonaktifkan dicatat dan bisa dipulihkan.

### 5. AI Agent
- **Mode lokal (offline):** perintah bahasa Indonesia/Inggris tanpa API key.
  - “bersihkan tv”, “blokir iklan”, “status”, “debloat”, “buka youtube”, “pengaturan”.
- **Mode cloud:** isi API key OpenAI-compatible (OpenAI, OpenRouter, Groq, Ollama).
  - Model bisa memanggil tool: `device_status`, `clean_device`, `set_ad_blocking`,
    `open_app`, `launch_screen`, `list_bloat`.
  - API key disimpan di SharedPreferences lokal (tidak dikirim ke mana pun selain endpoint yang kamu isi).

---

## Izin sekali lewat ADB (disarankan)

Tanpa root, dua perintah ini membuka hampir semua fitur:

```bash
adb connect <IP_TV>:5555

# Blokir iklan (Private DNS)
adb shell pm grant com.cleantv.ai android.permission.WRITE_SECURE_SETTINGS

# Opsional: jadikan CleanTV AI home
adb shell cmd package set-home-activity com.cleantv.ai/.MainActivity
```

### Debloat tanpa root (Device Owner)

Paling andal pada TV yang baru di-reset dan belum punya akun:

```bash
adb shell dpm set-device-owner com.cleantv.ai/.AdminReceiver
```

Kalau TV sudah dipakai, perintah ini biasanya ditolak sistem. Alternatifnya script ADB di bawah.

### Script pendamping (dari HP via Termux / komputer)

```bash
python3 tools/cleantv.py doctor --host <IP_TV>
python3 tools/cleantv.py scan   --host <IP_TV>
python3 tools/cleantv.py apply  --host <IP_TV> --yes
python3 tools/cleantv.py restore --host <IP_TV>
```

Script otomatis membuat backup di `~/.cleantv/` sebelum mengubah apa pun.
Tidak ada paket yang di-uninstall.

---

## Keamanan & reversibilitas

- Tidak ada root, flashing, atau uninstall.
- Paket hanya **dinonaktifkan** (`pm disable-user`) atau **ditangguhkan** (Device Owner).
- Backup dibuat sebelum perubahan; `restore` mengembalikan semuanya.
- Kalau TV bermasalah, Settings → Apps di TV juga bisa mengaktifkan paket kembali.
- Debug APK ini tidak untuk Play Store; tanda tangan debug.

---

## Batasan (jujur)

- **Iklan di dalam app** (YouTube, Netflix, Vidio) tidak bisa dihapus app pihak ketiga.
  Yang dibersihkan: iklan/row/rekomendasi milik sistem TV dan tracker level DNS.
- **Cache app lain** hanya bisa dibersihkan sistem atau root.
- **Private DNS** butuh Android 9+.
- **Samsung/LG/Roku** tidak punya ADB → tidak bisa debloat seperti Android TV.
- Deteksi bloat berbasis nama paket; selalu periksa sebelum menonaktifkan.

---

## Samsung (Tizen)

Folder [`tizen/`](tizen/) berisi app Tizen terpisah: dashboard perangkat, panduan DNS,
dan AI chat. Ini yang **bisa** dilakukan di Tizen:

| Bisa | Tidak bisa |
|---|---|
| Menampilkan model, firmware, jaringan | Menghapus iklan app lain |
| Panduan DNS AdGuard untuk Samsung | Clear cache app lain |
| AI chat (cloud) | Menonaktifkan app sistem |
| UI TV yang bersih | Menjadi launcher pengganti |

Cara paling efektif untuk Samsung: **Settings → Network → DNS Settings → Manual**
lalu isi `94.140.14.14` (AdGuard) atau `dns.adguard-dns.com` (Private DNS bila tersedia).
Iklan YouTube tetap tidak hilang.

Build Tizen butuh Tizen Studio + sertifikat; lihat [`tizen/README.md`](tizen/README.md).

---

## Build dari source

```bash
git clone https://github.com/Dufimep/cleantv-ai
cd cleantv-ai
./gradlew :app:assembleDebug
```

Butuh JDK 17 dan Android SDK 34. APK di `app/build/outputs/apk/debug/`.

CI: setiap push ke `main` membangun APK dan memperbarui Release `v1.0.0`
(`.github/workflows/build.yml`).

---

## Struktur

```
app/                      Aplikasi Android TV (Kotlin, minSdk 23)
  src/main/java/com/cleantv/ai/
    MainActivity.kt       Launcher + dashboard
    AgentActivity.kt      Chat AI (lokal + cloud, tool calling)
    DebloatActivity.kt    Deteksi & nonaktifkan bloat
    SettingsActivity.kt   API key, DNS, pemulihan
    GuideActivity.kt      Panduan ADB
    Sys.kt                Storage, RAM, DNS, root, cleaner
    BloatDb.kt            Aturan & proteksi paket
    Debloater.kt          Root / Device Owner
    CloudClient.kt        OpenAI-compatible HTTP
    LocalAgent.kt         Intent parser offline
    Tools.kt              Tool calling untuk AI cloud
tools/cleantv.py          Pendamping ADB (scan/backup/apply/restore)
tizen/                    App Tizen untuk Samsung
.github/workflows/        Build + release APK otomatis
```

---

## Roadmap

- [ ] Hosts-based VPN ad blocker (tanpa perlu Private DNS)
- [ ] Daftar bloat per merek (Xiaomi, TCL, Hisense, Sony, Philips)
- [ ] Dukungan Shizuku (debloat tanpa root di TV yang sudah dipakai)
- [ ] Tizen: build `.wgt` otomatis di CI + sertifikat
- [ ] Suara dua arah (TTS) untuk agent

---

## Lisensi

MIT. Proyek independen, tidak berafiliasi dengan pembuat TV mana pun.
Nama merek hanya dipakai untuk menjelaskan kompatibilitas.
