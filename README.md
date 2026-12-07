<div align="center">

<img src="app/src/main/res/drawable/ic_landrop_logo_1796605639900.jpg" alt="LanDrop Logo" width="112" height="112" style="border-radius: 24px;" />

# LanDrop

**Transfer file lokal peer-to-peer berkecepatan tinggi melalui Wi-Fi atau Mobile Hotspot — tanpa internet, tanpa login, tanpa kompresi, dan tanpa batas ukuran.**

![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-0284C7?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Min SDK](https://img.shields.io/badge/Min%20SDK-24%20(Android%207.0)-0F172A?style=for-the-badge)
![Privacy](https://img.shields.io/badge/Privasi-100%25%20Lokal%20%7C%200%20Telemetri-0D9488?style=for-the-badge)

</div>

---

## Ringkasan

**LanDrop** memudahkan pemindahan file berukuran besar — seperti video mentah 4K, foto RAW, folder proyek, arsip ZIP, hingga file APK — langsung antarperangkat dalam satu jaringan Wi-Fi lokal atau Mobile Hotspot Android.

Berbeda dari layanan cloud atau aplikasi chat yang menghabiskan kuota, membatasi ukuran file, dan menurunkan kualitas media, LanDrop mengalirkan data **bit-per-bit sesuai aslinya** secara langsung antarperangkat melalui protokol HTTP/HTTPS lokal tanpa server perantara.

### Mengapa LanDrop?

| Masalah Umum | Solusi LanDrop |
| :--- | :--- |
| Cloud & chat menghabiskan kuota & mengompresi foto/video | 100% lokal (LAN / Hotspot), tanpa kompresi, tanpa batas ukuran |
| Kabel USB tidak praktis atau driver MTP bermasalah | Nirkabel berkecepatan penuh mengikuti bandwidth router lokal |
| Perangkat kantor/PC tidak bisa menginstal aplikasi baru | **Mode Web Share**: cukup buka `http://<IP>:53317` di browser apa saja |
| Khawatir file besar (multi-GB) membuat HP crash / OOM | **Streaming chunk 64 KB** konstan sehingga penggunaan RAM tetap minim |
| Privasi data di server pihak ketiga | Nol akun, nol telemetri, nol analitik, semua log tersimpan di SQLite lokal |

---

## Fitur Utama

### 1. Penemuan Perangkat Otomatis (Radar LAN)
- **Dual Auto-Discovery**: Menggabungkan **UDP Multicast** (`224.0.0.167:53317`) dan **Android NSD / mDNS** (`_landrop._tcp.`) untuk mendeteksi perangkat sekitar secara cepat.
- **Radar Interaktif Real-Time**: Visualisasi sonar hidup yang menampilkan identitas perangkat Anda beserta node perangkat lain yang terdeteksi.
- **Identitas Unik & Kustom**: Otomatis membuat nama panggilan acak yang mudah dikenali (contoh: `Pixel - Elang Biru`) dan ikon jenis perangkat (*Ponsel, Tablet, Laptop, PC Desktop*) yang bisa diubah kapan saja.
- **Koneksi Fallback**: Dilengkapi **Pindai Subnet `/24`** otomatis dan input **IP Address + Port / URL manual** untuk jaringan kampus atau kantor yang memblokir paket multicast, plus **Kode QR** yang dapat dipindai langsung.

### 2. Pengiriman & Penerimaan Multi-Tipe
- **Foto & Video (Resolusi Asli)**: Menggunakan *Android Photo Picker* tanpa izin penyimpanan luas.
- **File & Dokumen**: Kirim satu file maupun banyak file sekaligus (*batch*).
- **Seluruh Folder**: Memindai isi folder secara rekursif sambil menjaga struktur subfolder aslinya.
- **Ekstraksi APK**: Memilih aplikasi terinstal dan mengirim file `.apk` langsung dari perangkat.
- **Teks & Tautan (Clipboard Sharing)**: Kirim pesan, tautan, atau potongan kode dengan tombol tempel cepat.
- **Integrasi Share Sheet Android**: Terima konten langsung dari Galeri, File Manager, atau browser melalui `ACTION_SEND` dan `ACTION_SEND_MULTIPLE`.
- **Progres Real-Time**: Persentase, jumlah byte, kecepatan transfer (`MB/s`), estimasi waktu tersisa (`ETA`), dan tombol **Batal** instan.

### 3. Mode Berbagi via Browser (Web Share)
- Aktifkan satu sakelar untuk membuka antarmuka web modern langsung dari ponsel Anda (contoh: `http://192.168.1.15:53317`).
- Dapat diakses dari **Chrome, Edge, atau Safari** di Windows, macOS, Linux, maupun iPhone tanpa menginstal aplikasi apa pun.
- Mendukung **unduh file tanpa kompresi**, **salin teks**, serta **unggah file *drag-and-drop* & kirim teks** dari browser langsung ke folder `Download/LanDrop` di Android (dapat diaktifkan/nonaktifkan sesuai kebutuhan).
- Dilengkapi **Kode QR ISO/IEC 18004** (tanpa dependensi eksternal) untuk pemindaian instan dari kamera perangkat lain.

### 4. Keamanan, Enkripsi & Kontrol Penerimaan
- **Dialog Otorisasi**: Penerima melihat nama pengirim, IP, daftar file, dan total ukuran dengan tombol **Tolak** / **Terima**.
- **Perangkat Tepercaya (*Trusted Devices*)**: Tandai perangkat favorit agar transfer berikutnya langsung diterima otomatis (*Auto-Accept*).
- **PIN Keamanan (4–6 Digit)**: Lindungi penerimaan file LAN maupun akses halaman Web Share di Wi-Fi publik.
- **HTTPS (TLS Lokal Opsional)**: Menggunakan sertifikat *self-signed* RSA-2048 yang dibuat langsung di **AndroidKeyStore** lengkap dengan tampilan *fingerprint* SHA-256.
- **Proteksi Path Traversal**: Seluruh nama file dan jalur subfolder yang masuk disanitasi secara ketat sebelum ditulis ke penyimpanan.

### 5. Riwayat & Penyimpanan Lokal
- **Database SQLite Lokal (Room)**: Mencatat seluruh riwayat transfer (nama, ukuran, arah kirim/terima, perangkat lawan, kecepatan rata-rata, status, dan jalur penyimpanan).
- **Statistik, Pencarian & Filter**: Ringkasan total file selesai, data diterima, data terkirim, serta filter cepat (*Semua, Diterima, Terkirim, Teks, Gagal/Ditolak*).
- **Aksi Cepat**: Buka file langsung, bagikan ulang, salin teks riwayat, atau bersihkan log tanpa menghapus file asli.
- **Folder Tujuan Fleksibel**: Default tersimpan rapi di `Download/LanDrop` (via `MediaStore`), atau pilih folder kustom melalui *Storage Access Framework (SAF)*.

### 6. Antarmuka Adaptif & Nyaman
- Dibangun dengan **Material Design 3** dan dukungan tema **Terang, Gelap, dan Ikuti Sistem**.
- Tata letak responsif (*edge-to-edge*): otomatis beralih antara `NavigationBar` di ponsel dan `NavigationRail` pada layar lebar (tablet / *foldable*).
- Opsi **Layar Tetap Menyala** saat transfer berlangsung serta *Foreground Service* (`dataSync`) untuk menjaga stabilitas transfer multi-GB.

---

## Cara Menggunakan

### Transfer Antar-Perangkat (LanDrop ↔ LanDrop)
1. Hubungkan kedua perangkat ke **Wi-Fi yang sama** (atau aktifkan **Mobile Hotspot** di salah satu perangkat).
2. Buka tab **Kirim**, lalu pilih foto/video, file, folder, APK, atau teks.
3. Ketuk perangkat tujuan yang muncul di radar (atau gunakan **IP Manual** jika multicast diblokir router).
4. Ketuk **Terima** pada perangkat penerima — transfer berjalan langsung hingga 100% dan tercatat di tab **Riwayat**.

### Transfer ke PC / Mac / iPhone Tanpa Aplikasi (Web Share)
1. Buka tab **Web Share** lalu aktifkan sakelar **Mode Berbagi via Browser**.
2. Tambahkan file atau teks yang ingin dibagikan (opsional jika hanya ingin mengunggah dari PC).
3. Pindai **Kode QR** atau buka alamat URL lokal (mis. `http://192.168.1.15:53317`) di browser perangkat lain pada jaringan yang sama.

---

## Tech Stack & Arsitektur

Aplikasi menerapkan pola **MVVM (Model-View-ViewModel)** dengan aliran data reaktif berbasis **Kotlin Coroutines & Flow**.

| Lapisan | Teknologi |
| :--- | :--- |
| **Bahasa** | Kotlin |
| **UI & Desain** | Jetpack Compose, Material 3, Coil (thumbnail lokal) |
| **Tipografi** | Space Grotesk (Display), Plus Jakarta Sans (Body), JetBrains Mono (IP/Port/Telemetry) |
| **Database Lokal** | Room (SQLite) + KSP |
| **Preferensi** | Jetpack DataStore Preferences |
| **Server Lokal** | Embedded HTTP/HTTPS `ServerSocket` / `SSLServerSocket` streaming (chunk 64 KB) |
| **Klien HTTP** | OkHttp dengan `RequestBody` streaming |
| **Penemuan LAN** | UDP Multicast (`224.0.0.167:53317`), Android `NsdManager` (mDNS), HTTP Subnet Scanner |
| **Keamanan TLS** | AndroidKeyStore (RSA-2048 self-signed X.509) |
| **QR Code** | Encoder murni Kotlin ISO/IEC 18004 (Versi 1–6, EC Level M, Reed-Solomon) |
| **Latar Belakang** | Android Foreground Service (`foregroundServiceType="dataSync"`) |

---

## Ringkasan Protokol API Lokal

Server lokal berjalan secara default di port **`53317`** (dapat diubah di **Pengaturan**, dengan *auto-fallback* jika port sedang dipakai).

| Method | Endpoint | Fungsi |
| :--- | :--- | :--- |
| `GET` | `/api/landrop/v1/info` | Mengambil metadata identitas perangkat, protokol, dan status PIN |
| `POST` | `/api/landrop/v1/prepare-upload` | Mengajukan sesi transfer & menunggu otorisasi / verifikasi PIN |
| `POST` | `/api/landrop/v1/upload` | Mengalirkan byte file biner per item dengan token sesi |
| `POST` | `/api/landrop/v1/cancel` | Membatalkan sesi transfer yang sedang berlangsung |
| `GET` | `/` | Halaman dashboard interaktif **Mode Web Share** |
| `GET` | `/api/web/items` | Daftar file & teks yang dipublikasikan di Web Share |
| `GET` | `/api/web/download/{id}` | Mengunduh file Web Share secara streaming |
| `POST` | `/api/web/upload` | Mengunggah file dari browser ke folder tujuan Android |
| `POST` | `/api/web/text` | Mengirim teks/tautan dari browser ke riwayat clipboard Android |

---

## Privasi & Izin Aplikasi

LanDrop menerapkan prinsip **izin minimal (*least privilege*)**:
- **Tanpa izin penyimpanan luas**: Tidak meminta `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, atau `READ_MEDIA_VIDEO` (menggunakan *Android Photo Picker*, `MediaStore`, dan *SAF*).
- **Tanpa `QUERY_ALL_PACKAGES`**: Pemilih APK hanya menanyakan aplikasi yang dapat diluncurkan melalui deklarasi `<queries>` standar (`MAIN`/`LAUNCHER`).
- **Izin Jaringan Lokal**: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, dan `CHANGE_WIFI_MULTICAST_STATE` hanya digunakan untuk komunikasi socket LAN/Hotspot dan penerimaan paket multicast lokal.
- **Notifikasi (Opsional, Android 13+)**: `POST_NOTIFICATIONS` untuk menampilkan status server Web Share dan progres transfer besar di latar belakang.

---

## Instalasi & Build

### Prasyarat
- Android Studio terbaru dengan **JDK 11+**
- Android SDK API 36 (`compileSdk = 36`, `minSdk = 24`)

### Langkah Build
1. Clone repositori ini:
   ```bash
   git clone https://github.com/<username>/LanDrop.git
   cd LanDrop
   ```
2. Buka folder proyek di **Android Studio** dan tunggu sinkronisasi Gradle selesai, atau jalankan dari terminal:
   ```bash
   ./gradlew :app:assembleDebug
   ```
3. Pasang APK ke perangkat Android melalui Android Studio atau ADB (tidak memerlukan API key maupun konfigurasi cloud apa pun).

### Build Otomatis via GitHub Actions (Download APK Publik)
Repositori ini sudah dilengkapi workflow **Build Android APK (Debug & Release)** yang otomatis berjalan setiap *push* ke `main`/`master`, *push* tag `v*`, atau manual lewat tab **Actions → Run workflow**.

- **Unduh Langsung di Menu Releases (Publik)**: Setiap build di branch `main`/`master` otomatis menerbitkan & memperbarui rilis **`Latest`** di halaman **Releases** (`draft: false`) lengkap dengan file **`LanDrop-release.apk`**, **`LanDrop-debug.apk`**, dan **`SHA256SUMS.txt`** yang dapat diunduh langsung tanpa login (pastikan visibilitas repositori GitHub disetel ke **Public**).
  - Tautan unduh langsung Release: `https://github.com/<username>/LanDrop/releases/latest/download/LanDrop-release.apk`
  - Tautan unduh langsung Debug: `https://github.com/<username>/LanDrop/releases/latest/download/LanDrop-debug.apk`
- **Rilis Versi Tetap (Tag)**: *Push* tag versi (mis. `git tag v1.0.0 && git push origin v1.0.0`) atau isi `release_tag` saat *Run workflow* manual untuk membuat arsip rilis versi terpisah.
- **Cadangan di Artifacts**: Kedua APK juga tetap diunggah ke bagian **Artifacts** di halaman *workflow* (tersimpan 30 hari).
- **Signing Release Resmi (Opsional)**: Secara default, APK Release ditandatangani dengan *keystore* sementara agar bisa langsung diunduh & diinstal. Untuk tanda tangan rilis permanen (alias `upload`), tambahkan 3 *secrets* di **Settings → Secrets and variables → Actions**:
  - `RELEASE_KEYSTORE_BASE64` — isi file `.jks` dalam format Base64 (`base64 -w 0 my-upload-key.jks`)
  - `STORE_PASSWORD` — kata sandi *keystore*
  - `KEY_PASSWORD` — kata sandi *key* alias `upload`

---

## Struktur Proyek

```text
app/src/main/java/com/example/
├── MainActivity.kt              # Host Compose edge-to-edge, navigasi adaptif & share intent
├── data/
│   ├── local/                   # Room Database, DAO, Entity, DataStore Preferences & Repository
│   └── model/                   # Model domain (LanPeer, QueuedItem, ActiveTransferState, dll.)
├── network/
│   ├── LanProtocol.kt           # Konstanta multicast, NSD, buffer & endpoint REST
│   ├── LanDiscoveryManager.kt   # UDP Multicast, mDNS (NSD) & subnet HTTP scanner
│   ├── LanHttpServer.kt         # Server HTTP/HTTPS streaming & endpoint Web Share
│   ├── LanTransferClient.kt     # Klien OkHttp streaming & probe peer manual
│   └── WebShareHtmlBuilder.kt   # Halaman web HTML5/CSS/JS bawaan untuk Web Share
├── service/
│   └── TransferForegroundService.kt  # Foreground service (dataSync)
├── ui/
│   ├── components/              # RadarView, ScannableQrCode, Dialog & ApkPickerBottomSheet
│   ├── screens/                 # Receive, Send, WebShare, History & Settings
│   └── theme/                   # Palette M3, tipografi lokal & bentuk
├── util/                        # FormatUtils, NetworkUtils, FileHelper, LocalTlsHelper, QrCodeEncoder
└── viewmodel/
    └── LanDropViewModel.kt      # Pengelola state & orkestrasi transfer
```

---

## Roadmap

- [x] Penemuan perangkat otomatis (UDP Multicast + mDNS + fallback Pindai Subnet & IP Manual)
- [x] Transfer file, media, folder, APK, dan teks dua arah secara streaming (64 KB chunk)
- [x] Mode Web Share via browser + Kode QR bawaan
- [x] Riwayat transfer & daftar Perangkat Tepercaya berbasis SQLite (Room)
- [x] Enkripsi HTTPS TLS lokal (AndroidKeyStore) & PIN keamanan
- [ ] Sinkronisasi folder dua arah (*Folder Sync*)
- [ ] Klien desktop pendamping untuk Windows, macOS, dan Linux

---

## Kontribusi & Lisensi

Kontribusi, laporan *bug*, dan saran fitur sangat terbuka melalui *Issues* maupun *Pull Request*.  
Silakan tambahkan file `LICENSE` (misalnya MIT atau Apache-2.0) sesuai kebutuhan distribusi repositori Anda.
