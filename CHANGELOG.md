# Changelog BaknusClass

Aturan Versioning:
- **Minor (`1.1`, `1.2`, dst.)**: Penambahan fitur kecil, perbaikan bug, optimasi performa, atau peningkatan keamanan yang kompatibel.
- **Major (`2.0`, `3.0`, dst.)**: Perubahan arsitektur besar, perombakan modul utama, atau perubahan besar yang memengaruhi alur kerja.

---

## v1.10 (2026-12-04) — Minor Release
**Label Status Event Nonaktif vs Selesai di Manajemen Ujian**
- Membedakan label status event di `ExamManagement.jsx`: event yang `statusAktif = false` dan tanggal selesainya belum lewat kini tampil sebagai **Nonaktif**, bukan **Selesai**.

---

## v1.9 (2026-12-04) — Minor Release
**Perbaikan Keamanan Kritis: Proteksi delete-all, Anti-Spoofing Essay & Anti-IDOR Jawaban**
- Mengubah `/api/exam/event/delete-all` dari `@GetMapping` tanpa proteksi menjadi `@DeleteMapping` + `@PreAuthorize("hasRole('ADMIN')")` + audit log (`EventUjianController` & `ExamManagement.jsx`).
- Menggunakan `Authentication` JWT di `JawabanSiswaController` & `JawabanSiswaService.submitJawaban()` untuk mencegah pemalsuan `siswaId`.
- Menambahkan validasi kepemilikan `siswaId` untuk role `SISWA` di `GET /api/exam/jawaban/siswa/{siswaId}` dan `GET /api/exam/jawaban-pg/siswa/{siswaId}/ujian/{ujianId}`.

---

## v1.8 (2026-12-04) — Minor Release
**Perbaikan Startup Crash Backend (Duplicate NISN Batch Sync)**
- Menangani bentrok unique constraint `TB_SISWA.NISN` pada `SiswaBatchPasswordSyncRunner` serta memastikan error pada runner startup tidak membuat aplikasi backend mati (`GracefulShutdown`).

---

## v1.7 (2026-12-04) — Minor Release
**Penguatan Keamanan Route Admin, RBAC Controller & Cek Status Aktif JWT**
- Menambahkan `RoleRoute` berbasis claim `role` dari JWT di `App.jsx` dan verifikasi role JWT di `Sidebar.jsx` untuk mencegah akses URL admin langsung maupun manipulasi `localStorage`.
- Menambahkan `@PreAuthorize` pada `AppSettingController`, `BabController`, `TugasGuruController`, dan `BabAttendanceController`.
- Memastikan `CustomUserDetailsService` menolak akun dengan `isActive = false` pada validasi JWT.

---

## v1.6 (2026-12-04) — Minor Release
**Animasi Loading & Auto-Retry 20 Detik di Dashboard**
- Menyamakan `Dashboard.jsx` dengan animasi loading dan percobaan koneksi otomatis hingga 20 detik sebelum menampilkan tombol **Coba Lagi**.

---

## v1.5 (2026-12-04) — Minor Release
**Animasi Loading & Auto-Retry 20 Detik di Manajemen Ujian**
- Mengubah retry `ExamManagement.jsx` menjadi jendela percobaan otomatis selama 20 detik dengan animasi loading, dan baru menampilkan tombol **Coba Lagi** jika masih gagal setelah 20 detik.

---

## v1.4 (2026-12-04) — Minor Release
**Perbaikan Muat Data Manajemen Ujian & Edit Soal PG**
- Menambahkan `@CacheEvict(value = "soalPGCache", allEntries = true)` dan `@Transactional` pada `SoalPGService.updateSoal()` agar hasil edit soal PG langsung tampil setelah disimpan.
- Menambahkan `fetchWithRetry` dan banner error + tombol **Coba Lagi** di `ExamManagement.jsx` untuk pemuatan data awal, daftar soal, dan penyimpanan edit soal.

---

## v1.3 (2026-12-03) — Minor Release
**Perpanjangan Retry Login 15 Detik dengan Animasi Loading**
- Menahan animasi loading dan melakukan retry otomatis hingga 15 detik di `Login.jsx` ketika terjadi error koneksi/5xx sementara, sebelum menampilkan pesan server sibuk.

---

## v1.2 (2026-12-03) — Minor Release
**Perbaikan Keandalan Login (Anti Gagal Klik Berulang)**
- Pencocokan email login dibuat case-insensitive serta otomatis trim spasi di backend & frontend.
- Menambahkan timeout, retry, dan fallback pada pengambilan detail mailbox Mailcow setelah IMAP berhasil agar tidak salah melaporkan "Email atau Password Salah".
- Menambahkan auto-retry 1x pada `Login.jsx` untuk error jaringan/5xx sementara.

---

## v1.1 (2026-12-03) — Minor Release
**Modal Pilihan Tanggal Saat Download Hasil Ujian**
- Menambahkan modal pilihan tanggal sebelum mengunduh rekap Excel hasil ujian di Manajemen Ujian serta Koreksi & Nilai.
- Guru/Admin dapat memilih hasil ujian pada tanggal sekarang, tanggal lain (berdasarkan tanggal siswa mengerjakan ujian), atau semua tanggal.

---

## v1.0 (2026-12-03) — Major Release
**Rilis Stabilisasi, Keamanan & Performa CBT**
- Keamanan: Proteksi endpoint `hard-sync` & `debug` (`ADMIN` only / non-prod), penghapusan API key AI ter-hardcode, dan kontrol akses materi (`isPublic` & autentikasi Collabora).
- Performa: Optimasi query agregasi & cache 30 detik pada Dashboard, batch scoring PG, pembersihan sesi Redis lengkap saat `force-finish`, dan query terarah pada penghapusan kelas.
- Keandalan & UX: Konfirmasi identitas akun siswa (NIS/NISN, Nama, Email, Kelas) saat login, retry otomatis pada login IMAP Mailcow & dashboard frontend, serta validasi wajib jurusan saat tambah/edit kelas.
- Informasi Aplikasi: Penambahan menu **Versi Aplikasi** yang dapat diakses oleh seluruh pengguna (`Admin`, `TU`, `Guru`, `Siswa`).
