# Pilo: alarm tujuan anti kebablasan

Aplikasi Android untuk penumpang kereta dan bus. Pilih tujuan, lalu tidur. Pilo membunyikan alarm keras saat Anda hampir sampai.

## Cara build di GitHub (tanpa Android Studio)

1. Buat repo baru di GitHub.
   - **Public** (disarankan): fitur "Periksa pembaruan" di dalam aplikasi berfungsi.
   - Private juga bisa, tetapi pembaruan harus diunduh manual dari tab **Releases**.
2. Ekstrak file zip ini, lalu unggah **seluruh isinya** ke repo (Add file > Upload files), tepat di akar repo.
3. Pastikan folder `.github/workflows/` ikut terunggah. Folder berawalan titik sering terlewat di HP.
   - Jika tidak ada: pilih Add file > Create new file, ketik nama `.github/workflows/build-apk.yml`, lalu tempel isi `WORKFLOW-build-apk.yml.txt`.
4. Setelah commit, buka tab **Actions**. Build berjalan otomatis (sekitar 5 menit).
5. Jika sudah hijau, buka tab **Releases**, unduh **Pilo.apk**, lalu pasang di HP Android.
   - Izinkan "Pasang aplikasi dari sumber ini" saat diminta.

## Pembaruan tanpa uninstall

- Nama paket tetap (`id.pilo.app`) dan kunci tanda tangan tetap (`app/pilo.jks`).
- Nomor versi naik otomatis tiap build (nomor run GitHub Actions).
- Setiap kali Anda mengubah file di repo, build baru terbit di Releases. APK baru menimpa yang lama, data tetap.
- Jika repo Public, aplikasi memeriksa rilis baru saat dibuka dan menawarkan tombol **Perbarui**.
- **Jangan hapus atau ganti `app/pilo.jks`.** Jika kunci berubah, Android menolak pembaruan dan Anda harus uninstall.

## Cara memakai

1. Buka Pilo, izinkan lokasi (dan notifikasi).
2. Cari tujuan atau ketuk peta.
3. Atur alarm: tahap 1 (bangunkan) dan tahap 2 (siap-siap turun), berdasarkan jarak atau waktu, mana yang lebih dulu tercapai. Isi 0 pada tahap 1 untuk mematikannya.
4. Tekan **Mulai perjalanan**. Izinkan pengecualian baterai bila diminta.
5. Matikan layar dan tidur. Alarm berbunyi di jalur suara alarm, tetap keras walau HP silent.

## Mencari lokasi dengan Google Maps

Ada dua cara, pilih salah satu atau keduanya:

1. **Bagikan dari aplikasi Google Maps (tanpa kunci, tanpa biaya).** Cari tempat di Google Maps, tekan **Bagikan**, pilih **Pilo**. Lokasi langsung masuk sebagai tujuan atau titik awal, sesuai tombol yang sedang aktif.
2. **Pencarian Google di dalam Pilo (butuh kunci API).** Di Google Cloud Console buat proyek, aktifkan **Places API (New)**, buat API key, lalu batasi key hanya untuk Places API. Google meminta akun penagihan, tetapi ada kuota gratis bulanan. Tempel key di Pilo lewat tombol **Kunci Google** di bagian bawah layar. Key tersimpan hanya di HP, tidak masuk repo.

Tanpa kunci, pencarian memakai OpenStreetMap (gratis). Jika pencarian Google gagal, Pilo otomatis beralih ke OpenStreetMap.

## Titik awal

Tombol **Atur tujuan** dan **Atur titik awal** menentukan apa yang diisi oleh pencarian, ketukan peta, atau lokasi yang dibagikan. Bila titik awal dipilih, peta menampilkan garis dan jarak lurus ke tujuan. Bila tidak dipilih, titik awal adalah lokasi GPS Anda saat ini. Alarm tetap dihitung dari posisi GPS yang sebenarnya.

## Mode hemat baterai

1. 10 menit pertama: GPS aktif untuk mengukur kecepatan mendekati tujuan.
2. GPS dimatikan. Pilo menghitung perkiraan waktu tiba dan menjadwalkan bangun.
3. Setiap 10 menit ada cek lokasi singkat (sekitar 45 detik) untuk memperbaiki perkiraan.
4. GPS aktif terus 30 menit sebelum tiba (60 menit bila perjalanan lebih dari 2 jam).
5. Alarm cadangan berbunyi di perkiraan waktu tiba bila GPS tidak memberi lokasi (misalnya di terowongan).

Perjalanan pendek atau tujuan dekat otomatis tetap memakai GPS terus.

## Catatan

- Peta memakai OpenStreetMap, pencarian memakai Nominatim. Gratis, tanpa API key.
- ETA dihitung dari jarak lurus ke tujuan, jadi bisa meleset pada rute berliku. Pilo sengaja bangun lebih awal.
- Matikan penghematan baterai untuk Pilo dan izinkan lokasi saat aplikasi dipakai agar alarm andal.
- Kode belum pernah diuji di perangkat nyata. Uji dulu dengan perjalanan pendek, dan jangan jadikan satu-satunya alarm pada perjalanan penting.

## Jika build gagal

Buka Actions > build yang merah > salin pesan error, lalu kirim ke Claude untuk diperbaiki.
