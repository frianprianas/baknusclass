export const APP_VERSION = '1.18';
export const APP_RELEASE_DATE = '10 Desember 2026';

export const VERSION_HISTORY = [
  {
    version: '1.18',
    type: 'Minor',
    date: '10 Desember 2026',
    title: 'Sembunyikan Detail Versi Aplikasi untuk Role Siswa',
    changes: [
      'Menampilkan label Versi Aplikasi di sidebar siswa sebagai teks statis (tidak dapat diklik) dan membatasi akses route /app-version agar hanya dapat dibuka oleh ADMIN, TU, GURU, dan Co-Admin.'
    ]
  },
  {
    version: '1.17',
    type: 'Minor',
    date: '10 Desember 2026',
    title: 'Menu Baru Rekap Nilai Siswa (Cari per Event/Kelas/Nama & Export Excel)',
    changes: [
      'Menambahkan menu Rekap Nilai Siswa di bawah Koreksi & Nilai untuk mencari siswa berdasarkan Event, Kelas, dan Nama/NIS.',
      'Menampilkan rekap seluruh mata pelajaran beserta nilai (default hanya yang SUDAH dikerjakan) dan tombol Export Excel (.xlsx) dengan kolom NIS, Nama, Kelas, Mata Pelajaran, dan Nilai.'
    ]
  },
  {
    version: '1.16',
    type: 'Minor',
    date: '8 Desember 2026',
    title: 'Proteksi Kirim Nilai WA Jika Peserta Kosong atau Semua Belum Ujian',
    changes: [
      'Menambahkan validasi pada layanan Kirim Nilai (otomatis maupun manual) agar tidak mengirim pesan WhatsApp jika ujian tidak memiliki peserta atau seluruh peserta masih berstatus BELUM ujian.'
    ]
  },
  {
    version: '1.15',
    type: 'Minor',
    date: '8 Desember 2026',
    title: 'Perbaikan Parsing Zona Waktu WIB (+07:00) pada Pengumuman Suara Proktor',
    changes: [
      'Memastikan pengecekan jadwal ujian aktif pada pengumuman suara selalu menggunakan zona waktu WIB (+07:00) agar akurat di Raspberry Pi OS maupun perangkat dengan zona waktu berbeda.'
    ]
  },
  {
    version: '1.14',
    type: 'Minor',
    date: '8 Desember 2026',
    title: 'Filter Pengumuman Suara Khusus Ujian yang Masih Berlangsung',
    changes: [
      'Menyaring pengumuman suara proktor agar hanya membacakan mata pelajaran dan data siswa dari ujian yang masih aktif/berlangsung saat ini (ujian sesi sebelumnya yang sudah selesai tidak ikut dibacakan).'
    ]
  },
  {
    version: '1.13',
    type: 'Minor',
    date: '8 Desember 2026',
    title: 'Perbaikan AudioContext & Multi-Provider TTS untuk Raspberry Pi (Chromium & Firefox)',
    changes: [
      'Memperbaiki blokir autoplay di Firefox & Chromium Raspberry Pi dengan memakai AudioContext persisten yang di-unlock saat klik tombol.',
      'Menambah multi-provider Google TTS + fallback lokal espeak-ng/espeak di backend /api/tts/speak.'
    ]
  },
  {
    version: '1.12',
    type: 'Minor',
    date: '7 Desember 2026',
    title: 'Chime Bandara & Format Baru Pengumuman Suara Proktor',
    changes: [
      'Menambahkan nada pembuka chime ala bandara (Web Audio API) sebelum pengumuman suara proktor diputar.',
      'Memfokuskan pengumuman suara pada nama Mata Pelajaran, jumlah siswa yang sedang mengerjakan, jumlah siswa offline untuk dipantau panitia, serta penutup BaknusClass / baknus.id.',
      'Tetap otomatis berhenti dengan pengumuman penutup saat waktu ujian berakhir.'
    ]
  },
  {
    version: '1.11',
    type: 'Minor',
    date: '7 Desember 2026',
    title: 'Setting Kirim Nilai (Fonnte), Token Manual Co-Admin & Pengumuman Suara Proktor Adaptif',
    changes: [
      'Menambahkan menu Setting Kirim Nilai untuk mengirim link rekap nilai sementara (maks. 7 hari) ke WhatsApp guru via Fonnte secara otomatis 1 jam setelah ujian selesai dengan jeda anti-spam & fitur uji coba dummy.',
      'Membuka akses Coba Ujian (simulasi CBT) untuk role GURU dan TU serta fitur ubah token manual oleh Co-Admin di halaman Pengawasan Ujian.',
      'Menambahkan pengumuman suara proktor otomatis dengan fallback TTS untuk Chromium Raspberry Pi dan mode adaptif (tiap 5 menit normal, otomatis dipercepat menjadi tiap 1 menit pada 10 menit terakhir ujian).'
    ]
  },
  {
    version: '1.10',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Label Status Event Nonaktif vs Selesai di Manajemen Ujian',
    changes: [
      'Membedakan label badge status event yang belum diaktifkan atau belum berakhir tanggalnya menjadi "Nonaktif" (tidak lagi selalu tertulis "Selesai").'
    ]
  },
  {
    version: '1.9',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Perbaikan Keamanan Kritis: Proteksi delete-all, Anti-Spoofing Essay & Anti-IDOR Jawaban',
    changes: [
      'Mengubah /api/exam/event/delete-all menjadi DELETE khusus ADMIN dengan audit log (tidak lagi GET terbuka).',
      'Mengunci identitas submit jawaban Essay dari token JWT (Authentication) agar tidak bisa memalsukan siswaId.',
      'Menambahkan validasi kepemilikan siswa pada GET jawaban PG dan Essay agar siswa tidak dapat mengakses jawaban siswa lain.'
    ]
  },
  {
    version: '1.8',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Perbaikan Startup Crash Backend (Duplicate NISN Batch Sync)',
    changes: [
      'Menangani bentrok unique constraint NISN di SiswaBatchPasswordSyncRunner dan membungkus runner agar tidak menghentikan startup backend.'
    ]
  },
  {
    version: '1.7',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Penguatan Keamanan Route Admin, RBAC Controller & Cek Status Aktif JWT',
    changes: [
      'Menambahkan RoleRoute guard berbasis claim role JWT pada App.jsx serta pembacaan role JWT di Sidebar.jsx agar manipulasi localStorage atau akses langsung URL admin oleh siswa/non-admin ditolak.',
      'Menambahkan @PreAuthorize pada endpoint yang sebelumnya terbuka (AppSettingController, BabController, TugasGuruController, BabAttendanceController).',
      'Memastikan akun yang dinonaktifkan (isActive = false) langsung ditolak oleh CustomUserDetailsService meskipun masih memegang token JWT lama.'
    ]
  },
  {
    version: '1.6',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Animasi Loading & Auto-Retry 20 Detik di Dashboard',
    changes: [
      'Menyamakan mekanisme pemuatan Dashboard dengan animasi loading dan auto-retry hingga 20 detik sebelum menampilkan tombol Coba Lagi.'
    ]
  },
  {
    version: '1.5',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Animasi Loading & Auto-Retry 20 Detik di Manajemen Ujian',
    changes: [
      'Menampilkan animasi loading sambil mencoba ulang koneksi secara otomatis hingga 20 detik di Manajemen Ujian dan saat menyimpan soal sebelum menampilkan tombol Coba Lagi.'
    ]
  },
  {
    version: '1.4',
    type: 'Minor',
    date: '4 Desember 2026',
    title: 'Perbaikan Muat Data Manajemen Ujian & Edit Soal PG',
    changes: [
      'Menambahkan @CacheEvict dan @Transactional pada updateSoal PG agar perubahan edit soal langsung tampil (tidak tertutup cache lama).',
      'Menambahkan auto-retry dan banner Coba Lagi pada halaman Manajemen Ujian serta saat memuat/menyimpan soal.'
    ]
  },
  {
    version: '1.3',
    type: 'Minor',
    date: '3 Desember 2026',
    title: 'Perpanjangan Retry Login 15 Detik dengan Animasi Loading',
    changes: [
      'Menahan animasi loading dan mencoba ulang koneksi login secara otomatis hingga 15 detik saat server sedang sibuk atau jaringan lambat sebelum menampilkan pesan error.'
    ]
  },
  {
    version: '1.2',
    type: 'Minor',
    date: '3 Desember 2026',
    title: 'Perbaikan Keandalan Login (Anti Gagal Klik Berulang)',
    changes: [
      'Pencocokan email login dibuat tidak sensitif huruf besar/kecil serta otomatis menghapus spasi berlebih.',
      'Menambahkan fallback & retry saat mengambil detail akun dari Mailcow API setelah verifikasi IMAP berhasil agar tidak salah menampilkan pesan password salah.',
      'Menambahkan auto-retry 1x pada halaman login saat terjadi gangguan koneksi sementara dan membedakan pesan error server sibuk dari error password salah.'
    ]
  },
  {
    version: '1.1',
    type: 'Minor',
    date: '3 Desember 2026',
    title: 'Modal Pilihan Tanggal Saat Download Hasil Ujian',
    changes: [
      'Menambahkan modal pilihan tanggal sebelum mengunduh rekap Excel hasil ujian di Manajemen Ujian maupun Koreksi & Nilai.',
      'Guru/Admin dapat memilih hasil ujian pada tanggal sekarang, tanggal lain yang memiliki riwayat siswa ujian, atau semua tanggal.'
    ]
  },
  {
    version: '1.0',
    type: 'Major',
    date: '3 Desember 2026',
    title: 'Rilis Stabilisasi, Keamanan & Performa CBT',
    changes: [
      'Keamanan: Proteksi endpoint hard-sync & debug (khusus Admin / non-produksi), penghapusan API key ter-hardcode, dan kontrol akses materi.',
      'Performa: Optimasi query Dashboard dengan cache 30 detik, batch scoring PG, pembersihan sesi Redis lengkap saat paksa selesaikan ujian, dan optimasi hapus kelas.',
      'Keandalan & UX: Modal konfirmasi identitas siswa setelah login (NIS, Nama, Email, Kelas), auto-retry login IMAP & dashboard, serta validasi wajib jurusan pada data kelas.',
      'Sistem Versioning: Penambahan halaman Versi Aplikasi & catatan rilis untuk seluruh pengguna.'
    ]
  }
];
