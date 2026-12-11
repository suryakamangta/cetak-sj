# Surat Jalan SK — Aplikasi Android

APK untuk web app **Surat Jalan Container** PT. Surya Kamangta (https://suryakamangta.co.id/cetak-sj/).

**Download:** https://github.com/suryakamangta/cetak-sj/releases/download/latest/CetakSJ.apk

## Cara kerja pembaruan
- **Tampilan & fitur selalu terbaru** — aplikasi memuat web app langsung dari server. Setiap kali `APP_VER` di `cetak-sj/api.php` dinaikkan, aplikasi otomatis membersihkan cache WebView lalu memuat ulang (dicek saat aplikasi dibuka, paling sering tiap 15 menit).
- **APK baru otomatis** — aplikasi membaca `version.json` di rilis `latest`. Jika `versionCode` lebih besar dari yang terpasang, APK baru langsung diunduh di latar belakang lalu muncul tombol **Pasang** (Android mewajibkan pengguna mengetuk Pasang).

## Merilis APK versi baru
1. Edit `version.json`: naikkan `versionCode` (+1), ubah `versionName`, isi `catatan`.
2. Commit & push ke `main` → GitHub Actions membuat `CetakSJ.apk` dan memperbarui rilis `latest`.

Perubahan web app saja **tidak perlu** rilis APK — cukup naikkan `APP_VER` di `api.php`.

## Secret yang dibutuhkan (Settings → Secrets and variables → Actions)
Gunakan keystore yang sama dengan Absensi SK: `SK_KEYSTORE_B64`, `SK_KEYSTORE_PASSWORD`, `SK_KEY_ALIAS`, `SK_KEY_PASSWORD`.

## Fitur aplikasi
- Login nama + PIN Absensi (sama seperti web)
- Buka PDF Surat Jalan di aplikasi PDF; **Kirim / Bagikan** langsung ke WA (versi polos & kop sekaligus)
- Upload foto SJ bertanda tangan dari kamera / galeri
- Halaman "Tidak ada koneksi" dengan tombol Coba lagi
