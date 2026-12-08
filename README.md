# yomi-ffmpeg

Build FFmpegKitNext untuk app Yomi: satu file AAR **arm64-v8a**, lisensi **LGPL v3**, tanpa library eksternal.
Dibuild lewat GitHub Actions dari HP (Termux). Terakhir diperbarui: 2026-12-09.

Tanda yang dipakai:
- **[terverifikasi]** = dari log build atau error compile nyata.
- **[dugaan]** = belum dibuktikan.
- ✅ = terverifikasi dari log. ✅\* = dilaporkan lolos oleh pemilik, potongan log belum dilampirkan. ⬜ = belum dites.

## 1. Ringkasan hasil

| Hal | Nilai |
|---|---|
| Sumber | https://github.com/arthenica/ffmpeg-kit-next, tag `v9.0.2` (FFmpeg 9.0.2) |
| Hasil | `ffmpeg-kit-next-9.0.2-arm64-v8a.aar` (8.078.394 byte), `.pom` |
| Koordinat | `com.arthenica:ffmpeg-kit-next:9.0.2`, package `com.arthenica.ffmpegkit` |
| minSdk | 24 (dari AndroidManifest AAR) |
| ABI | hanya `arm64-v8a` |
| Lisensi | LGPL v3 (`libavutil license: LGPL version 3 or later`), tanpa `--enable-gpl` |
| Dibuild | 2026-12-07, runner `ubuntu-24.04`, NDK `27.3.13750724` (r27d), API level 24 |
| SHA-256 AAR | cd5cbf6c98c97790a9f2771b049dfd85bbfc0b72c9b323db2bddd1af41308611 |

## 2. Status verifikasi

| Bukti | Status |
|---|---|
| Lisensi LGPL, tanpa GPL, tanpa library eksternal selain zlib sistem | ✅ (log `01-license.txt`) |
| Muxer `mp4`, `matroska`, `mpegts`; demuxer `mpegts`, `hls`, `mov`, `matroska`, `srt`, `webvtt`, `ass`; encoder `mov_text`; protokol `file`, `ffkitsaf` | ✅ level compile/string (`02-capabilities.txt`) |
| Semua 9 `.so` selaras 16 KB (LOAD Align `0x4000`) | ✅ (`03-16kb.txt`) |
| Ukuran AAR dan `.so` terbesar | ✅ (`04-size-and-contents.txt`) |
| Tidak butuh `libc++_shared.so` (hanya library sistem Android) | ✅ (`readelf -d`) |
| Library termuat dan ffmpeg jalan di HP (APK uji) | ✅ |
| `-buildconf` asli dari HP (tombol "Info build") | ✅\* |
| Tombol "Cek komponen" di runtime | ✅\* |
| 16 KB di level APK (`zipalign -c -P 16`) | ⬜ lihat langkah 6 log workflow APK uji |
| Build release + R8 di app utama | ⬜ |

## 3. Kasus pakai (semua `-c copy`, tanpa re-encode)

| # | Kasus | Perintah arah | Status |
|---|---|---|---|
| 1 | Video + audio terpisah ke mp4 | `-i v -i a -map 0:v -map 1:a:0 -c copy -movflags +faststart out.mp4` | ✅\* |
| 2 | Video + audio + banyak subtitle ke mkv | `-map 0:v -map 1:a:0 -map 2:0 -map 3:0 -c copy out.mkv` | ✅\* |
| 3 | Remux TS hasil gabungan segmen HLS ke mp4 | gabung byte segmen dulu, lalu `-map 0:v -map 0:a? -c copy [-bsf:a aac_adtstoasc] -movflags +faststart` | banyak segmen ✅\*; perlu tidaknya `aac_adtstoasc` ⬜ belum dicatat |
| 4 | SRT/VTT ke dalam mp4 | `-c copy -c:s mov_text` (ASS ke mp4 kehilangan gaya, pakai mkv) | ✅\* |
| 5 | Progres | `Statistics.time` dibagi durasi dari ffprobe | ✅\* |
| 6 | Pembatalan | `FFmpegKit.cancel()`, lalu hapus file keluaran | ✅\* |
| 7 | Info media | `FFprobeKit.getMediaInformation(path)` | ✅\* |
| 8 | Tulis ke folder pilihan pengguna (SAF) | tidak dibuktikan; pakai jalur cache lalu salin (bagian 6) | tidak diuji, tidak diperlukan |
| 9 | Ekstrak audio / subtitle | `-map 0:<idx> -vn -c:a copy -f mp4 out.m4a` / `-map 0:<idx> -c:s subrip out.srt` | ✅\* |

## 4. Info build

Perintah (diambil dari `android.sh` asli, bukan dari wiki):

```
./android.sh \
  --disable-arch-arm-v7a --disable-arch-arm-v7a-neon \
  --disable-arch-x86 --disable-arch-x86-64 \
  --enable-lib-android-zlib
```

Konfigurasi FFmpeg hasilnya (potongan penting): `--enable-version3 --disable-autodetect --enable-small --enable-lto --disable-programs --enable-zlib --disable-openssl --disable-mediacodec`.
Artinya: tidak ada binary `ffmpeg`, tidak ada TLS (**ffmpeg tidak bisa membuka `https://`**, hanya file lokal), tidak ada MediaCodec, dan tidak ada encoder GPL.

Isi AAR (`jni/arm64-v8a/`):

| File | Byte |
|---|---|
| libavcodec.so | 8.863.840 |
| libavfilter.so | 2.913.472 |
| libavformat.so | 2.267.600 |
| libswscale.so | 648.976 |
| libffmpegkit.so | 567.768 |
| libavutil.so | 566.784 |
| libswresample.so | 72.248 |
| libavdevice.so | 55.888 |
| libffmpegkit_abidetect.so | 37.880 |

Total `.so` sekitar 15,6 MB. Di APK dengan `useLegacyPackaging = false`, ukuran APK bertambah sebesar itu.

Dependensi runtime dari POM (**wajib ditambahkan manual**, karena `files(...)` tidak membaca POM):
- `com.arthenica:smart-exception-java:0.2.1`
- `org.jetbrains.kotlin:kotlin-stdlib:2.0.21` (app sudah punya stdlib sendiri, Gradle memilih yang tertinggi)

## 5. Isi repo dan cara menjalankan

| Path | Fungsi |
|---|---|
| `.github/workflows/recon-ffmpegkit.yml` | mengintip repo ffmpeg-kit-next dan runner (`--help` asli, flag, profil) |
| `.github/workflows/build-ffmpegkit.yml` | build AAR + bukti lisensi, kemampuan, 16 KB, ukuran |
| `.github/workflows/build-testapk.yml` | build APK uji dari AAR di GitHub Release |
| `testapp/` | app uji kecil (mux, gabung segmen TS, ekstrak audio/sub) |

Semua workflow hanya `workflow_dispatch`.

```bash
# build AAR, versi lain cukup ganti ref; release=true untuk mengunggah ke GitHub Release
gh workflow run build-ffmpegkit.yml -f ref=v9.0.2 -f release=false

# build APK uji (butuh release berisi AAR)
gh workflow run build-testapk.yml -f release_tag=ffmpegkit-next-9.0.2-arm64-v8a
```

Saat naik versi: jalankan `recon-ffmpegkit.yml` dulu dengan `-f ref=<tag baru>` dan cek ulang nama flag di `--help`, karena wiki upstream sering berbeda dari kode.

## 6. Memakai AAR di app utama (id.yomi.app)

Spesifikasi app: Kotlin 2.0.20, AGP 8.5.2, Gradle 8.9, JDK 17, compileSdk 34, minSdk 24, arm64-v8a saja.
Konfigurasi 6.1 dan 6.3 sudah terbukti compile dan jalan di APK uji (debug). Poin R8 (6.2) belum diuji.

### 6.1 Gradle

```kotlin
android {
    defaultConfig {
        ndk { abiFilters += listOf("arm64-v8a") }   // tanpa ini, ABI lain crash saat load
    }
    packaging {
        jniLibs { useLegacyPackaging = false }      // .so tidak dikompres, selaras halaman
    }
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    implementation("com.arthenica:smart-exception-java:0.2.1")
}
```

Taruh AAR di `app/libs/`. Jangan di-commit ke git (masukkan `app/libs/` dan `*.aar` ke `.gitignore`). Unduh saat CI:

```bash
gh release download ffmpegkit-next-9.0.2-arm64-v8a \
  --repo <USER>/yomi-ffmpeg --pattern "*.aar" --dir app/libs
sha256sum app/libs/*.aar   # cocokkan dengan SHA-256 di bagian 1
```

### 6.2 R8/ProGuard (paling mungkin bikin crash di build release) [dugaan, belum diuji]

Library native memanggil balik class Java lewat nama. Kalau R8 mengubah atau menghapus nama itu, app crash saat ffmpeg dijalankan, padahal build debug normal. AAR membawa `proguard.txt` sendiri, tetapi tambahkan aturan eksplisit:

```
-keep class com.arthenica.ffmpegkit.** { *; }
-keep class com.arthenica.smartexception.** { *; }
-dontwarn com.arthenica.**
```

Wajib tes **build release** (minify aktif) di HP sebelum rilis, bukan hanya debug.

### 6.3 Cara memanggil API [terverifikasi dari compile APK uji]

Di AAR ini, properti gaya Kotlin **tidak** bisa dipakai untuk kebanyakan class. Panggil getter-nya secara eksplisit:

```kotlin
// Hanya Log.message dan Statistics.time yang boleh sebagai properti.
FFmpegKit.executeWithArgumentsAsync(
    args.toTypedArray(),
    { session ->
        val rc = session.getReturnCode()            // bukan session.returnCode
        val ok = rc != null && ReturnCode.isSuccess(rc)
        val batal = rc != null && ReturnCode.isCancel(rc)
        val teks = session.getOutput()              // bukan session.output
    },
    { log -> log.message },
    { st -> st.time }                               // Double, milidetik [dugaan satuannya]
)

val info = FFprobeKit.getMediaInformation(path).getMediaInformation() // bisa null
val durasi = info?.getDuration()                    // String, detik
info?.getStreams()?.forEach { s ->
    s.getIndex(); s.getType(); s.getCodec(); s.getTags()   // tags berisi language
}

FFmpegKit.cancel()                                  // batalkan semua sesi
```

### 6.4 Aturan agar tidak error

1. **Jangan di main thread.** `FFprobeKit.getMediaInformation` dan `executeWithArguments` (sync) memblokir. Pakai `Dispatchers.IO` atau varian async.
2. **Pakai path File biasa di folder app** (`cacheDir` atau `filesDir`), tanpa izin khusus. Alur aman: unduh ke folder app, mux di `cacheDir`, lalu salin hasilnya ke tujuan pilihan pengguna lewat `ContentResolver`. Jangan bergantung pada izin "Akses semua file" (APK uji memakainya hanya demi kemudahan tes, dan bermasalah untuk Google Play [dugaan]).
3. **Hanya file lokal.** Jangan beri URL `https://` ke ffmpeg (tidak ada TLS di build ini).
4. **Cek ruang kosong** sebelum mux (kira-kira 2x ukuran sumber) dan sebelum menggabung segmen.
5. **Bersihkan file keluaran** saat gagal atau dibatalkan. Jangan dibiarkan setengah jadi.
6. **Gabung segmen HLS TS** lewat penggabungan byte ke satu file `.ts`, lalu remux. ffmpeg tidak menggabung segmen sendiri bila diberi satu file (lihat bagian 11 untuk menggabung sambil mengunduh).
7. **Subtitle di mp4** harus `mov_text` (cocok SRT/VTT). ASS ke mp4 kehilangan gaya; pakai mkv untuk ASS.
8. **Tidak bisa re-encode ke H.264/H.265** (tidak ada x264/x265). Lihat bagian 10.
9. Pegang `applicationContext`, jangan `Activity`, di callback ffmpeg.
10. Bila app punya library lain yang membawa `libavcodec.so` dan sejenisnya (misalnya ekstensi FFmpeg Media3), akan bentrok saat packaging. Cek dulu [dugaan, belum diketahui apakah Yomi punya].
11. **Durasi hasil mux mengikuti stream terpanjang.** Subtitle yang lebih panjang dari video (contoh: video 10 menit + sub film 59 menit) membuat file keluaran berdurasi 59 menit. Pengaman: tambahkan `-t <durasi video>` pada output [dugaan, belum dites].

## 7. Lisensi (wajib ditampilkan di app)

Ini catatan teknis, bukan nasihat hukum. Verifikasi sendiri sebelum rilis publik atau Google Play.

Teks yang disarankan untuk layar "Lisensi pihak ketiga":

> Aplikasi ini memakai FFmpeg (https://ffmpeg.org), dilisensikan di bawah GNU Lesser General Public License v3.0. FFmpeg dimuat lewat FFmpegKitNext (https://github.com/arthenica/ffmpeg-kit-next) versi 9.0.2 sebagai library bersama (.so) yang terpisah, dibuild tanpa mengubah kode sumber, hanya dengan opsi konfigurasi yang dicatat di https://github.com/<USER>/yomi-ffmpeg. Teks lisensi: https://www.gnu.org/licenses/lgpl-3.0.html

Pastikan juga:
- teks lengkap LGPL v3 tersedia di dalam app atau dengan tautan jelas,
- tautan ke kode sumber versi yang dipakai (tag `v9.0.2` upstream dan repo ini) tersedia,
- jangan menambah `--enable-gpl` atau library GPL (x264, x265, xvidcore, libvidstab, rubberband); itu mengubah seluruh lisensi,
- `smart-exception-java` dan `kotlin-stdlib` punya lisensi sendiri (diduga Apache 2.0) [dugaan]; cantumkan juga.

## 8. Jebakan yang pernah terjadi (supaya tidak diulang)

| Gejala | Penyebab | Solusi |
|---|---|---|
| Langkah workflow hijau padahal build gagal | shell default `bash -e` tanpa `pipefail`, jadi `perintah \| tee` selalu sukses | tambah `shell: bash` pada langkah yang memakai pipe |
| `Unable to create debug keystore ... not writable` | folder `~/.config/.android` terbuat oleh `sudo sdkmanager` (milik root) | `chown` folder itu sebelum Gradle |
| `Cannot access ... it is private/protected` | properti gaya Kotlin tidak tersedia di AAR ini | panggil getter eksplisit (6.3) |
| `scripts/start-android.sh` tidak ada, flag `--disable-arm-v7a` dianggap deprecated | wiki upstream usang | pakai `./android.sh` dan flag `--disable-arch-*` dari `--help` asli |
| Update APK uji ditolak ("konflik") | kunci debug berbeda tiap build | keystore di-cache di workflow (`debug-keystore-v1`) |
| `Permission denied` saat edit file workflow di Termux | file milik root | salin ulang ke file milik user (jangan lewat `/tmp`, tidak ada di Termux) |
| Mux 1 segmen `.ts` saja | ffmpeg tidak menggabung segmen sendiri | gabung byte semua segmen dulu (bagian 11) |
| Durasi hasil mux jadi 59 menit padahal video 10 menit | subtitle lebih panjang dari video | `-t <durasi video>` (6.4 poin 11) |

## 9. Yang belum terbukti

- Seluruh baris ⬜ di bagian 2 dan 3.
- Semua ✅\*: potongan log belum dilampirkan.
- Perilaku di build release dengan R8 (bagian 6.2).
- SAF/`ffkitsaf`: sengaja dilewati, rekomendasinya jalur cache lalu salin.

## 10. Kemampuan dan perintah ffmpeg di build ini

Perintah dijalankan lewat `FFmpegKit.executeWithArgumentsAsync(arrayOf(...))`. Array argumen dipakai (bukan satu string) supaya spasi di path aman. Isi array sama seperti perintah `ffmpeg` biasa, tanpa kata `ffmpeg` di depan.

### 10.1 Yang bisa dilakukan

| Kemampuan | Keterangan | Status |
|---|---|---|
| Remux (ganti container) | mkv, mp4, ts satu sama lain, `-c copy`, cepat dan tanpa kehilangan kualitas | ✅\* |
| Mux dari beberapa file | video + audio + subtitle dari file terpisah jadi satu, dengan `-map` | ✅\* |
| Ekstrak stream | ambil audio saja atau subtitle saja dari video | ✅\* |
| Konversi subtitle teks | srt, vtt, ass, dan `mov_text` (untuk mp4) lewat encoder subtitle | ✅\* |
| Info media | track, durasi, codec, bahasa (`FFprobeKit`) | ✅\* |
| Memecah jadi segmen | `-f segment` (dipakai membuat segmen contoh) | ✅\* |
| Membuat video/audio uji | sumber `lavfi` (`testsrc`, `sine`) | ✅\* |
| Re-encode dengan encoder bawaan FFmpeg | `mpeg4` (video) dan `aac` (audio) terbukti dipakai membuat file contoh. Encoder lain yang mungkin ada: `mjpeg`, `png`, `flac`, `ac3`. Cek daftar lengkap di `out/komponen.txt` (bagian `-encoders`) | mpeg4 dan aac ✅\*; sisanya [dugaan] |
| Potong tanpa re-encode | `-ss` dan `-to` dengan `-c copy`, hanya akurat di keyframe | [dugaan, belum dites] |
| Ubah metadata dan bahasa | `-metadata`, `-disposition` | [dugaan, belum dites] |
| Geser sinkron subtitle atau audio | `-itsoffset` | [dugaan, belum dites] |
| Ambil gambar dari video | `-ss 10 -i in.mp4 -frames:v 1 thumb.jpg` (butuh decoder video dan encoder `mjpeg`, keduanya bawaan) | [dugaan, belum dites] |
| Gabung file tanpa menyentuh isi | protokol `concat:a.ts\|b.ts` (protokol `concat` aktif) | protokol ✅; jalan [dugaan] |

### 10.2 Yang tidak bisa (di build ini)

| Hal | Sebabnya |
|---|---|
| Encode H.264 atau H.265 | x264 dan x265 berlisensi GPL, tidak ikut. Kalau perlu: encoder MediaCodec (`--enable-lib-android-media-codec`), build ulang |
| Encode MP3, Opus, Vorbis lewat library | lame, libopus, libvorbis tidak ikut. Encoder bawaan FFmpeg mungkin ada tapi mutunya terbatas |
| Membakar subtitle ke video (`subtitles`, `ass` filter) | butuh libass, tidak ikut (dan butuh re-encode) |
| Teks di video (`drawtext`) | butuh freetype dan fontconfig, tidak ikut |
| Membuka `https://` | tidak ada TLS (`--disable-openssl`) |
| Akselerasi hardware | `--disable-mediacodec` |
| Membuka folder SAF langsung | protokol `ffkitsaf` ada tapi belum diuji; pakai jalur cache lalu salin |

### 10.3 Opsi ffmpeg yang paling berguna

| Opsi | Fungsi | Contoh |
|---|---|---|
| `-i <file>` | input; boleh berkali-kali, urutan jadi nomor input 0, 1, 2 | `-i v.mp4 -i a.m4a` |
| `-y` / `-n` | timpa file keluaran / jangan timpa | `-y` |
| `-hide_banner` | sembunyikan banner | |
| `-loglevel <level>` | tingkat log: `quiet`, `error`, `warning`, `info`, `debug` | `-loglevel error` |
| `-map <input>:<spec>` | pilih stream. `0:v` semua video, `0:a:1` audio kedua, `0:s?` (tanda `?` = abaikan bila tidak ada), `1:0` stream pertama input 1, `-map 0` semua | `-map 0:v -map 1:a:0` |
| `-c copy` | salin stream apa adanya, tanpa re-encode (cepat) | `-c copy` |
| `-c:v` `-c:a` `-c:s` | codec per jenis stream | `-c:s mov_text` |
| `-vn` `-an` `-sn` `-dn` | buang video, audio, subtitle, data | `-vn` |
| `-f <format>` | paksa jenis container: `mp4`, `matroska`, `mpegts`, `segment` | `-f mp4` |
| `-t <durasi>` | batasi durasi keluaran | `-t 600` |
| `-ss <waktu>` | mulai dari waktu itu; diletakkan sebelum `-i` = cepat (ke keyframe) | `-ss 00:01:00` |
| `-to <waktu>` | berhenti di waktu itu | `-to 00:02:00` |
| `-shortest` | selesai saat stream terpendek habis | |
| `-movflags +faststart` | pindahkan indeks mp4 ke depan (cocok untuk diputar langsung); butuh satu pass tambahan dan file harus bisa di-seek | `-movflags +faststart` |
| `-bsf:a aac_adtstoasc` | ubah AAR bingkai ADTS ke ASC supaya masuk mp4 (bila ffmpeg tidak otomatis) | |
| `-bsf:v h264_mp4toannexb` | kebalikannya, mp4 ke TS | |
| `-metadata k=v` | isi metadata file; `-metadata:s:a:0 language=ind` untuk track | `-metadata title="Judul"` |
| `-disposition:s:0 default` | tandai subtitle bawaan | |
| `-itsoffset <detik>` | geser timestamp input berikutnya (sebelum `-i`) | `-itsoffset 2.5 -i sub.srt` |
| `-fflags +genpts` | buat PTS yang hilang | |
| `-avoid_negative_ts make_zero` | geser timestamp negatif ke nol | |
| `-analyzeduration` `-probesize` | perbesar pemeriksaan awal untuk file sulit | `-probesize 50M` |
| `-frames:v 1` | ambil 1 frame (thumbnail) | |

Perintah informasi (tidak butuh file): `-version`, `-buildconf`, `-muxers`, `-demuxers`, `-encoders`, `-decoders`, `-bsfs`, `-protocols`, `-filters`, `-formats`, `-codecs`.

ffprobe (`FFprobeKit`): `-show_format`, `-show_streams`, `-of json|csv`, `-select_streams a:0`, `-show_entries stream=index,codec_name:stream_tags=language`, `-v error`.

### 10.4 Resep siap pakai

| Tujuan | Argumen | Status |
|---|---|---|
| Video + audio terpisah ke mp4 | `-y -i v.mp4 -i a.m4a -map 0:v -map 1:a:0 -c copy -movflags +faststart out.mp4` | ✅\* |
| Video + banyak subtitle ke mkv | `-y -i v.mp4 -i s1.srt -i s2.ass -map 0:v -map 0:a? -map 1:0 -map 2:0 -c copy out.mkv` | ✅\* |
| Video + subtitle ke mp4 | `... -c copy -c:s mov_text -movflags +faststart out.mp4` | ✅\* |
| Remux TS ke mp4 | `-y -i all.ts -map 0:v -map 0:a? -c copy -movflags +faststart out.mp4` (tambahkan `-bsf:a aac_adtstoasc` bila gagal) | ✅\* |
| Ekstrak audio | `-y -i in.mkv -map 0:a:0 -vn -sn -c:a copy -f mp4 out.m4a` | ✅\* |
| Ekstrak subtitle jadi srt | `-y -i in.mkv -map 0:s:0 -vn -an -c:s subrip out.srt` | ✅\* |
| Potong 1 menit | `-y -ss 00:01:00 -to 00:02:00 -i in.mp4 -c copy out.mp4` | [dugaan] |
| Isi bahasa audio | `-y -i in.mp4 -map 0 -c copy -metadata:s:a:0 language=ind out.mp4` | [dugaan] |
| Geser sub 2,5 detik | `-y -i v.mp4 -itsoffset 2.5 -i s.srt -map 0 -map 1:0 -c copy -c:s mov_text out.mp4` | [dugaan] |
| Thumbnail | `-y -ss 10 -i in.mp4 -frames:v 1 thumb.jpg` | [dugaan] |

Catatan perilaku container:
- **mp4** tidak menerima subtitle ASS atau SRT mentah (pakai `mov_text`) dan tidak semua codec audio.
- **mkv** menerima hampir semua codec dan subtitle (pilihan paling longgar).
- Potong dengan `-c copy` selalu jatuh di keyframe terdekat, jadi hasilnya bisa meleset sedikit dari waktu yang diminta.

## 11. Menggabung segmen HLS sambil mengunduh

Tujuan: tidak menunggu semua segmen (misalnya 534) selesai dulu baru digabung.

**Cara A (disarankan, belum dibangun di app utama):**
1. Satu penulis (thread atau channel) menambahkan byte tiap segmen ke satu file `all.ts`, **hanya bila nomor segmen sudah berurutan** dari yang terakhir ditambahkan. Segmen yang selesai tidak berurutan ditahan dulu.
2. Sebelum menambahkan, cek segmen utuh: ukurannya > 0 dan kelipatan 188 byte [dugaan, umum untuk TS].
3. Simpan `nomor segmen terakhir` dan `ukuran all.ts` di file kecil. Saat dilanjutkan, potong `all.ts` ke ukuran itu lalu teruskan.
4. Setelah segmen terakhir masuk, jalankan satu kali remux `-c copy` ke mp4 atau mkv.
5. Hapus `all.ts` setelah sukses, gagal, atau dibatalkan.

Hasil: waktu tunggu setelah unduhan selesai tinggal waktu remux (menyalin saja), dan bisa dilanjutkan bila app tertutup. Berapa detiknya di HP belum diukur.

**Cara B (ffmpeg berjalan bersamaan lewat named pipe):** ffmpeg membaca pipe sementara segmen ditulis ke pipe, lalu pipe ditutup di akhir. Belum diverifikasi: ketersediaan fungsi pipe di FFmpegKitNext (di FFmpegKit lama ada `registerNewFFmpegPipe`, cek `javap FFmpegKitConfig`). Kekurangannya: input tidak bisa di-seek sehingga persen harus dihitung dari jumlah segmen, tidak bisa dilanjutkan, dan `+faststart` menambah satu pass di akhir. Jangan dipakai sebelum diuji.

Menunggu selesai mengunduh tidak sama dengan memutar sambil mengunduh. Yang kedua adalah tugas player (misalnya playlist HLS di ExoPlayer), bukan ffmpeg.