import React, { useEffect, useMemo, useState } from 'react';
import { useParams } from 'react-router-dom';
import axios from 'axios';
import { Download, Printer, Clock, AlertTriangle, CheckCircle2, Search } from 'lucide-react';

const PublicNilaiView = () => {
    const { token } = useParams();
    const [loading, setLoading] = useState(true);
    const [errorState, setErrorState] = useState(null);
    const [data, setData] = useState(null);
    const [search, setSearch] = useState('');
    const [kelasFilter, setKelasFilter] = useState('ALL');

    useEffect(() => {
        const fetchScores = async () => {
            setLoading(true);
            try {
                const res = await axios.get(`/api/public/nilai-link/${token}`);
                setData(res.data);
            } catch (err) {
                if (err.response?.status === 410) {
                    setErrorState({
                        title: 'Link Nilai Sudah Kedaluwarsa',
                        desc: 'Masa berlaku link sementara ini (maksimal 7 hari) telah berakhir. Silakan hubungi admin/operator sekolah untuk meminta link baru.',
                        meta: err.response.data
                    });
                } else {
                    setErrorState({
                        title: 'Link Tidak Ditemukan',
                        desc: err.response?.data?.message || 'Link rekap nilai tidak valid atau sudah dihapus.'
                    });
                }
            } finally {
                setLoading(false);
            }
        };
        fetchScores();
    }, [token]);

    const peserta = data?.peserta || [];

    const kelasList = useMemo(() => {
        const set = new Set(peserta.map((p) => p.namaKelas).filter(Boolean));
        return Array.from(set).sort();
    }, [peserta]);

    const filtered = useMemo(() => {
        const q = search.trim().toLowerCase();
        return peserta.filter((p) => {
            if (kelasFilter !== 'ALL' && p.namaKelas !== kelasFilter) return false;
            if (!q) return true;
            return (p.nama || '').toLowerCase().includes(q)
                || (p.nisn || '').toLowerCase().includes(q)
                || (p.namaKelas || '').toLowerCase().includes(q);
        });
    }, [peserta, search, kelasFilter]);

    const stats = useMemo(() => {
        const total = filtered.length;
        const sudah = filtered.filter((p) => p.status === 'SUDAH').length;
        const nilaiList = filtered.filter((p) => p.nilai !== null && p.nilai !== undefined).map((p) => Number(p.nilai));
        const avg = nilaiList.length > 0 ? (nilaiList.reduce((a, b) => a + b, 0) / nilaiList.length).toFixed(1) : '-';
        return { total, sudah, belum: total - sudah, avg };
    }, [filtered]);

    const handleDownloadCsv = () => {
        const rows = [['No', 'Nama Siswa', 'NISN', 'Kelas', 'Status', 'Nilai']];
        filtered.forEach((p, idx) => {
            rows.push([
                idx + 1,
                `"${String(p.nama || '').replace(/"/g, '""')}"`,
                `"${String(p.nisn || '').replace(/"/g, '""')}"`,
                `"${String(p.namaKelas || '').replace(/"/g, '""')}"`,
                p.status || '-',
                p.nilai !== null && p.nilai !== undefined ? p.nilai : '-'
            ]);
        });
        const csv = '\uFEFF' + rows.map((r) => r.join(',')).join('\n');
        const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `Rekap_Nilai_${(data?.namaMapel || 'Ujian').replace(/[^a-zA-Z0-9_-]/g, '_')}.csv`;
        a.click();
        URL.revokeObjectURL(url);
    };

    if (loading) {
        return <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#f8fafc', color: '#475569' }}>Memuat rekap nilai...</div>;
    }

    if (errorState) {
        return (
            <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', background: '#f8fafc', padding: '20px' }}>
                <div style={{ maxWidth: '480px', width: '100%', background: '#ffffff', borderRadius: '16px', padding: '32px', textAlign: 'center', border: '1px solid #fecaca', boxShadow: '0 10px 25px rgba(0,0,0,0.05)' }}>
                    <AlertTriangle size={48} color="#dc2626" style={{ marginBottom: '12px' }} />
                    <h2 style={{ margin: '0 0 8px', color: '#0f172a' }}>{errorState.title}</h2>
                    <p style={{ margin: 0, color: '#64748b', lineHeight: 1.6 }}>{errorState.desc}</p>
                </div>
            </div>
        );
    }

    return (
        <div style={{ minHeight: '100vh', background: '#f8fafc', padding: '24px 16px' }}>
            <div style={{ maxWidth: '1040px', margin: '0 auto' }}>
                <div style={{ background: '#ffffff', borderRadius: '16px', padding: '24px', border: '1px solid #e2e8f0', marginBottom: '18px' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: '12px' }}>
                        <div>
                            <div style={{ fontSize: '0.8rem', fontWeight: 700, color: '#2563eb', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                                Rekap Nilai BaknusClass · {data?.namaEvent}
                            </div>
                            <h1 style={{ margin: '4px 0 6px', fontSize: '1.5rem', fontWeight: 800, color: '#0f172a' }}>
                                {data?.namaMapel}
                            </h1>
                            <div style={{ color: '#475569', fontSize: '0.9rem' }}>
                                Guru: <strong>{data?.namaGuru}</strong> · Kelas: <strong>{data?.kelas}</strong>
                            </div>
                        </div>
                        <div style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', padding: '6px 12px', borderRadius: '999px', background: '#eff6ff', color: '#1d4ed8', fontSize: '0.8rem', fontWeight: 700 }}>
                            <Clock size={14} />
                            Berlaku s/d {data?.expiresAt ? new Date(data.expiresAt).toLocaleString('id-ID') : '-'}
                        </div>
                    </div>

                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: '12px', marginTop: '18px' }}>
                        <div style={{ padding: '12px', borderRadius: '10px', background: '#f8fafc', border: '1px solid #e2e8f0' }}>
                            <div style={{ fontSize: '0.78rem', color: '#64748b' }}>Total Peserta</div>
                            <div style={{ fontSize: '1.3rem', fontWeight: 800, color: '#0f172a' }}>{stats.total}</div>
                        </div>
                        <div style={{ padding: '12px', borderRadius: '10px', background: '#ecfdf5', border: '1px solid #a7f3d0' }}>
                            <div style={{ fontSize: '0.78rem', color: '#065f46' }}>Sudah Selesai</div>
                            <div style={{ fontSize: '1.3rem', fontWeight: 800, color: '#065f46' }}>{stats.sudah}</div>
                        </div>
                        <div style={{ padding: '12px', borderRadius: '10px', background: '#fef2f2', border: '1px solid #fecaca' }}>
                            <div style={{ fontSize: '0.78rem', color: '#991b1b' }}>Belum / Proses</div>
                            <div style={{ fontSize: '1.3rem', fontWeight: 800, color: '#991b1b' }}>{stats.belum}</div>
                        </div>
                        <div style={{ padding: '12px', borderRadius: '10px', background: '#eff6ff', border: '1px solid #bfdbfe' }}>
                            <div style={{ fontSize: '0.78rem', color: '#1d4ed8' }}>Rata-rata Nilai</div>
                            <div style={{ fontSize: '1.3rem', fontWeight: 800, color: '#1d4ed8' }}>{stats.avg}</div>
                        </div>
                    </div>
                </div>

                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '10px', marginBottom: '14px' }}>
                    <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', flex: 1 }}>
                        <div style={{ position: 'relative', minWidth: '220px', flex: '1 1 220px', maxWidth: '340px' }}>
                            <Search size={16} color="#64748b" style={{ position: 'absolute', left: '10px', top: '50%', transform: 'translateY(-50%)' }} />
                            <input
                                type="text"
                                value={search}
                                onChange={(e) => setSearch(e.target.value)}
                                placeholder="Cari nama atau NISN..."
                                style={{ width: '100%', padding: '9px 12px 9px 34px', borderRadius: '9px', border: '1px solid #cbd5e1', background: '#fff' }}
                            />
                        </div>
                        <select
                            value={kelasFilter}
                            onChange={(e) => setKelasFilter(e.target.value)}
                            style={{ padding: '9px 12px', borderRadius: '9px', border: '1px solid #cbd5e1', background: '#fff' }}
                        >
                            <option value="ALL">Semua Kelas</option>
                            {kelasList.map((k) => <option key={k} value={k}>{k}</option>)}
                        </select>
                    </div>
                    <div style={{ display: 'flex', gap: '8px' }}>
                        <button
                            onClick={handleDownloadCsv}
                            style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', padding: '9px 14px', borderRadius: '9px', border: 'none', background: '#16a34a', color: '#fff', fontWeight: 700, cursor: 'pointer' }}
                        >
                            <Download size={16} />
                            Download Excel (CSV)
                        </button>
                        <button
                            onClick={() => window.print()}
                            style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', padding: '9px 14px', borderRadius: '9px', border: '1px solid #cbd5e1', background: '#fff', color: '#334155', fontWeight: 700, cursor: 'pointer' }}
                        >
                            <Printer size={16} />
                            Cetak
                        </button>
                    </div>
                </div>

                <div style={{ background: '#ffffff', borderRadius: '14px', border: '1px solid #e2e8f0', overflowX: 'auto' }}>
                    <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '0.9rem' }}>
                        <thead>
                            <tr style={{ background: '#f8fafc', borderBottom: '1px solid #e2e8f0', textAlign: 'left' }}>
                                <th style={{ padding: '12px' }}>No</th>
                                <th style={{ padding: '12px' }}>Nama Siswa</th>
                                <th style={{ padding: '12px' }}>NISN</th>
                                <th style={{ padding: '12px' }}>Kelas</th>
                                <th style={{ padding: '12px' }}>Status</th>
                                <th style={{ padding: '12px', textAlign: 'right' }}>Nilai</th>
                            </tr>
                        </thead>
                        <tbody>
                            {filtered.length === 0 ? (
                                <tr><td colSpan={6} style={{ padding: '24px', textAlign: 'center', color: '#64748b' }}>Tidak ada data siswa.</td></tr>
                            ) : filtered.map((p, idx) => (
                                <tr key={`${p.siswaId}-${idx}`} style={{ borderBottom: '1px solid #f1f5f9' }}>
                                    <td style={{ padding: '10px 12px', color: '#64748b' }}>{idx + 1}</td>
                                    <td style={{ padding: '10px 12px', fontWeight: 600, color: '#0f172a' }}>{p.nama}</td>
                                    <td style={{ padding: '10px 12px', color: '#475569' }}>{p.nisn || '-'}</td>
                                    <td style={{ padding: '10px 12px' }}>{p.namaKelas || '-'}</td>
                                    <td style={{ padding: '10px 12px' }}>
                                        <span style={{
                                            display: 'inline-flex', alignItems: 'center', gap: '4px',
                                            padding: '3px 9px', borderRadius: '999px', fontSize: '0.76rem', fontWeight: 700,
                                            background: p.status === 'SUDAH' ? '#dcfce7' : p.status === 'SEDANG' ? '#fef3c7' : '#fee2e2',
                                            color: p.status === 'SUDAH' ? '#166534' : p.status === 'SEDANG' ? '#92400e' : '#991b1b'
                                        }}>
                                            {p.status === 'SUDAH' && <CheckCircle2 size={12} />}
                                            {p.status}
                                        </span>
                                    </td>
                                    <td style={{ padding: '10px 12px', textAlign: 'right', fontWeight: 800, color: '#0f172a' }}>
                                        {p.nilai !== null && p.nilai !== undefined ? p.nilai : '-'}
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            </div>
        </div>
    );
};

export default PublicNilaiView;
