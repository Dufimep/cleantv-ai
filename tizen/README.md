# CleanTV AI — Tizen (Samsung)

Ini app Tizen terpisah untuk Samsung Smart TV. **Bukan** versi Android dan **bukan** debloater.

## Yang bisa dilakukan

- Dashboard model, firmware, tipe jaringan, dan IP TV.
- Panduan DNS AdGuard untuk memblokir iklan level jaringan.
- Panduan Device Care untuk membersihkan TV.
- AI chat: mode lokal (jawaban bawaan) atau cloud (OpenAI-compatible, API key disimpan di localStorage TV).
- UI D-pad, fokus jelas, cocok untuk remote Samsung.

## Yang tidak bisa (batasan Tizen)

- Menghapus iklan di dalam app seperti YouTube.
- Menghapus cache app lain.
- Menonaktifkan app sistem.
- Menggantikan launcher/home Samsung.

Tizen membatasi app pihak ketiga pada sandbox-nya. Tidak ada ADB, tidak ada `pm disable-user`.

## Build

Butuh **Tizen Studio** dengan ekstensi **TV** (Samsung).

```bash
# 1. Buat sertifikat (sekali)
tizen certificate -a CleanTV -p password -f ~/tizen-author.p12
tizen security-profiles add -n CleanTV -a ~/tizen-author.p12 -p password

# 2. Build widget
cd tizen
tizen build-web -e .
tizen package -t wgt -s CleanTV -- .buildResult

# 3. Pasang ke TV
# Di TV: Apps → tekan 12345 → Developer mode ON → masukkan IP komputer
sdb connect <IP_TV>:26101
sdb install .buildResult/CleanTVAI.wgt
```

Atau buka folder ini di Tizen Studio (File → Import → Tizen Project) lalu Run As → Tizen Web Application.

## Catatan

- App ID: `cleantvai01.cleantv` (ubah di `config.xml` bila perlu, harus unik).
- `icon.png` bisa diganti; ukuran disarankan 512×512.
- Untuk TV Samsung lama (Tizen 4/5), `webapis.network.getIp()` mungkin tidak tersedia;
  app tetap jalan dan menampilkan “-”.
- Sertifikat Tizen berbeda dari sertifikat Android. Tanpa sertifikat yang valid,
  `.wgt` tidak bisa dipasang.
