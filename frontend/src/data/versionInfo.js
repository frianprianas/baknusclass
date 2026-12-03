export const APP_VERSION = '1.0';
export const APP_RELEASE_DATE = '3 Desember 2026';

export const VERSION_HISTORY = [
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
