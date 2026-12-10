import React, { useEffect, useMemo, useState } from 'react';
import axios from 'axios';
import { Award, Search, Download, UserCheck, CheckCircle2, Clock } from 'lucide-react';

const RekapNilaiSiswa = () => {
    const [events, setEvents] = useState([]);
    const [kelasList, setKelasList] = useState([]);
    const [selectedEventId, setSelectedEventId] = useState('');
    const [selectedKelasId, setSelectedKelasId] = useState('');
    const [searchQuery, setSearchQuery] = useState('');
    const [onlyFinished, setOnlyFinished] = useState(true);

    const [students, setStudents] = useState([]);
    const [loadingStudents, setLoadingStudents] = useState(false);

    const [selectedStudent, setSelectedStudent] = useState(null);
    const [recapData, setRecapData] = useState(null);
    const [loadingRecap, setLoadingRecap] = useState(false);
    const [exporting, setExporting] = useState(false);

    const token = localStorage.getItem('token');
    const headers = { Authorization: `Bearer ${token}` };

    useEffect(() => {
        const init = async () => {
            try {
                const [evRes, klRes] = await Promise.all([
                    axios.get('/api/exam/event', { headers }),
                    axios.get('/api/rekap-nilai-siswa/kelas', { headers })
                ]);
                const evs = evRes.data || [];
                setEvents(evs);
                const active = evs.find(e => e.statusAktif) || evs[0];
                if (active) setSelectedEventId(String(active.id));
                setKelasList(klRes.data || []);
            } catch (err) {
                console.error('Failed loading initial data', err);
            }
        };
        init();
    }, []);

    useEffect(() => {
        const timer = setTimeout(async () => {
            setLoadingStudents(true);
            try {
                const params = new URLSearchParams();
                if (selectedKelasId) params.set('kelasId', selectedKelasId);
                if (searchQuery.trim()) params.set('q', searchQuery.trim());
                const res = await axios.get(`/api/rekap-nilai-siswa/students?${params.toString()}`, { headers });
                setStudents(res.data || []);
            } catch (err) {
                console.error('Failed searching students', err);
            } finally {
                setLoadingStudents(false);
            }
        }, 250);
        return () => clearTimeout(timer);
    }, [selectedKelasId, searchQuery]);

    const loadStudentRecap = async (student, eventIdOverride = selectedEventId, finishedOverride = onlyFinished) => {
        if (!student || !eventIdOverride) return;
        setSelectedStudent(student);
        setLoadingRecap(true);
        try {
            const res = await axios.get(
                `/api/rekap-nilai-siswa/detail?eventId=${eventIdOverride}&siswaId=${student.siswaId}&onlyFinished=${finishedOverride}`,
                { headers }
            );
            setRecapData(res.data);
        } catch (err) {
            console.error('Failed loading student recap', err);
        } finally {
            setLoadingRecap(false);
        }
    };

    useEffect(() => {
        if (selectedStudent && selectedEventId) {
            loadStudentRecap(selectedStudent, selectedEventId, onlyFinished);
        }
    }, [selectedEventId, onlyFinished]);

    const handleExportExcel = async () => {
        if (!selectedStudent || !selectedEventId) return;
        setExporting(true);
        try {
            const res = await axios.get(
                `/api/rekap-nilai-siswa/export-excel?eventId=${selectedEventId}&siswaId=${selectedStudent.siswaId}&onlyFinished=${onlyFinished}`,
                { headers, responseType: 'blob' }
            );
            const url = window.URL.createObjectURL(new Blob([res.data]));
            const link = document.createElement('a');
            link.href = url;
            const safeName = (selectedStudent.nama || 'Siswa').replace(/[^a-zA-Z0-9_-]/g, '_');
            link.setAttribute('download', `Rekap_Nilai_${safeName}.xlsx`);
            document.body.appendChild(link);
            link.click();
            link.remove();
            window.URL.revokeObjectURL(url);
        } catch (err) {
            alert('Gagal mengunduh Excel: ' + (err.response?.data?.message || err.message));
        } finally {
            setExporting(false);
        }
    };

    const items = recapData?.items || [];
    const averageScore = useMemo(() => {
        const nums = items.filter(i => i.nilai !== null && i.nilai !== undefined).map(i => Number(i.nilai));
        if (nums.length === 0) return '-';
        return (nums.reduce((a, b) => a + b, 0) / nums.length).toFixed(1);
    }, [items]);

    return (
        <div style={{ padding: '24px', maxWidth: '1320px', margin: '0 auto' }}>
            <div style={{ marginBottom: '20px' }}>
                <h1 style={{ margin: 0, fontSize: '1.6rem', fontWeight: 800, color: '#0f172a', display: 'flex', alignItems: 'center', gap: '10px' }}>
                    <Award size={26} color="#2563eb" />
                    Rekap Nilai Siswa (Per Peserta)
                </h1>
                <p style={{ margin: '4px 0 0', color: '#64748b', fontSize: '0.92rem' }}>
                    Pilih event, kelas, dan cari nama/NIS siswa untuk melihat rekap seluruh mata pelajaran dan unduh dalam format Excel.
                </p>
            </div>

            {/* Filter Card */}
            <div style={{ background: '#ffffff', padding: '18px', borderRadius: '14px', border: '1px solid #e2e8f0', marginBottom: '20px', display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '14px', alignItems: 'end' }}>
                <div>
                    <label style={{ display: 'block', fontSize: '0.82rem', fontWeight: 700, color: '#334155', marginBottom: '6px' }}>Event Ujian</label>
                    <select
                        value={selectedEventId}
                        onChange={(e) => setSelectedEventId(e.target.value)}
                        style={{ width: '100%', padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1', background: '#fff' }}
                    >
                        {events.map(ev => (
                            <option key={ev.id} value={ev.id}>
                                {ev.namaEvent} {ev.statusAktif ? '(Aktif)' : ''}
                            </option>
                        ))}
                    </select>
                </div>

                <div>
                    <label style={{ display: 'block', fontSize: '0.82rem', fontWeight: 700, color: '#334155', marginBottom: '6px' }}>Filter Kelas (Opsional)</label>
                    <select
                        value={selectedKelasId}
                        onChange={(e) => setSelectedKelasId(e.target.value)}
                        style={{ width: '100%', padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1', background: '#fff' }}
                    >
                        <option value="">Semua Kelas</option>
                        {kelasList.map(k => (
                            <option key={k.id} value={k.id}>{k.namaKelas}</option>
                        ))}
                    </select>
                </div>

                <div>
                    <label style={{ display: 'block', fontSize: '0.82rem', fontWeight: 700, color: '#334155', marginBottom: '6px' }}>Cari Nama / NIS Siswa</label>
                    <div style={{ position: 'relative' }}>
                        <Search size={16} color="#64748b" style={{ position: 'absolute', left: '10px', top: '50%', transform: 'translateY(-50%)' }} />
                        <input
                            type="text"
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                            placeholder="Ketik nama atau NIS..."
                            style={{ width: '100%', padding: '9px 12px 9px 34px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                        />
                    </div>
                </div>

                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', paddingBottom: '8px' }}>
                    <input
                        id="onlyFinishedChk"
                        type="checkbox"
                        checked={onlyFinished}
                        onChange={(e) => setOnlyFinished(e.target.checked)}
                        style={{ width: '18px', height: '18px', cursor: 'pointer' }}
                    />
                    <label htmlFor="onlyFinishedChk" style={{ fontSize: '0.86rem', fontWeight: 600, color: '#334155', cursor: 'pointer' }}>
                        Hanya mapel yang SUDAH dikerjakan
                    </label>
                </div>
            </div>

            {/* Main Grid: Student Picker + Score Recap */}
            <div style={{ display: 'grid', gridTemplateColumns: 'minmax(280px, 360px) 1fr', gap: '20px', alignItems: 'start' }}>
                {/* Student List */}
                <div style={{ background: '#ffffff', borderRadius: '14px', border: '1px solid #e2e8f0', overflow: 'hidden' }}>
                    <div style={{ padding: '12px 16px', background: '#f8fafc', borderBottom: '1px solid #e2e8f0', fontWeight: 700, fontSize: '0.9rem', color: '#0f172a', display: 'flex', justifyContent: 'space-between' }}>
                        <span>Pilih Siswa ({students.length})</span>
                        {loadingStudents && <span style={{ fontSize: '0.78rem', color: '#2563eb' }}>Memuat...</span>}
                    </div>
                    <div style={{ maxHeight: '520px', overflowY: 'auto' }}>
                        {students.length === 0 ? (
                            <div style={{ padding: '24px', textAlign: 'center', color: '#64748b', fontSize: '0.88rem' }}>
                                Tidak ada siswa cocok.
                            </div>
                        ) : students.map(s => {
                            const active = selectedStudent?.siswaId === s.siswaId;
                            return (
                                <button
                                    key={s.siswaId}
                                    type="button"
                                    onClick={() => loadStudentRecap(s)}
                                    style={{
                                        width: '100%', textAlign: 'left', padding: '11px 16px',
                                        border: 'none', borderBottom: '1px solid #f1f5f9', cursor: 'pointer',
                                        background: active ? '#eff6ff' : '#ffffff',
                                        borderLeft: active ? '4px solid #2563eb' : '4px solid transparent'
                                    }}
                                >
                                    <div style={{ fontWeight: 700, fontSize: '0.88rem', color: active ? '#1d4ed8' : '#0f172a' }}>{s.nama}</div>
                                    <div style={{ fontSize: '0.77rem', color: '#64748b', marginTop: '2px' }}>
                                        {s.nisn} · {s.namaKelas}
                                    </div>
                                </button>
                            );
                        })}
                    </div>
                </div>

                {/* Score Detail Panel */}
                <div style={{ background: '#ffffff', borderRadius: '14px', border: '1px solid #e2e8f0', padding: '20px' }}>
                    {!selectedStudent ? (
                        <div style={{ padding: '60px 20px', textAlign: 'center', color: '#64748b' }}>
                            <UserCheck size={42} color="#94a3b8" style={{ marginBottom: '10px' }} />
                            <div style={{ fontWeight: 700, color: '#334155', marginBottom: '4px' }}>Belum ada siswa dipilih</div>
                            <div style={{ fontSize: '0.88rem' }}>Cari atau pilih nama siswa di sebelah kiri untuk menampilkan rekap nilainya.</div>
                        </div>
                    ) : (
                        <>
                            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: '12px', marginBottom: '16px', paddingBottom: '14px', borderBottom: '1px solid #e2e8f0' }}>
                                <div>
                                    <h2 style={{ margin: 0, fontSize: '1.25rem', fontWeight: 800, color: '#0f172a' }}>{recapData?.nama || selectedStudent.nama}</h2>
                                    <div style={{ color: '#475569', fontSize: '0.88rem', marginTop: '4px' }}>
                                        NIS: <strong>{recapData?.nisn || selectedStudent.nisn}</strong> · Kelas: <strong>{recapData?.namaKelas || selectedStudent.namaKelas}</strong> · Rata-rata: <strong style={{ color: '#2563eb' }}>{averageScore}</strong>
                                    </div>
                                </div>
                                <button
                                    type="button"
                                    onClick={handleExportExcel}
                                    disabled={exporting || loadingRecap || items.length === 0}
                                    style={{
                                        display: 'inline-flex', alignItems: 'center', gap: '8px',
                                        padding: '10px 16px', borderRadius: '10px', border: 'none',
                                        background: '#16a34a', color: '#ffffff', fontWeight: 700, cursor: 'pointer',
                                        opacity: (exporting || loadingRecap || items.length === 0) ? 0.6 : 1
                                    }}
                                >
                                    <Download size={16} />
                                    {exporting ? 'Mengunduh...' : 'Export Excel (.xlsx)'}
                                </button>
                            </div>

                            {loadingRecap ? (
                                <div style={{ padding: '40px', textAlign: 'center', color: '#64748b' }}>Memuat rekap nilai...</div>
                            ) : (
                                <div style={{ overflowX: 'auto' }}>
                                    <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '0.9rem' }}>
                                        <thead>
                                            <tr style={{ background: '#f8fafc', borderBottom: '1px solid #e2e8f0', textAlign: 'left' }}>
                                                <th style={{ padding: '10px 12px' }}>NIS</th>
                                                <th style={{ padding: '10px 12px' }}>Nama</th>
                                                <th style={{ padding: '10px 12px' }}>Kelas</th>
                                                <th style={{ padding: '10px 12px' }}>Mata Pelajaran</th>
                                                {!onlyFinished && <th style={{ padding: '10px 12px' }}>Status</th>}
                                                <th style={{ padding: '10px 12px', textAlign: 'right' }}>Nilai</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {items.length === 0 ? (
                                                <tr>
                                                    <td colSpan={onlyFinished ? 5 : 6} style={{ padding: '24px', textAlign: 'center', color: '#64748b' }}>
                                                        Tidak ada data ujian pada event ini.
                                                    </td>
                                                </tr>
                                            ) : items.map((item, idx) => (
                                                <tr key={`${item.ujianId}-${idx}`} style={{ borderBottom: '1px solid #f1f5f9' }}>
                                                    <td style={{ padding: '10px 12px', color: '#475569' }}>{recapData?.nisn}</td>
                                                    <td style={{ padding: '10px 12px', fontWeight: 600 }}>{recapData?.nama}</td>
                                                    <td style={{ padding: '10px 12px' }}>{recapData?.namaKelas}</td>
                                                    <td style={{ padding: '10px 12px', fontWeight: 600, color: '#0f172a' }}>{item.namaMapel}</td>
                                                    {!onlyFinished && (
                                                        <td style={{ padding: '10px 12px' }}>
                                                            <span style={{
                                                                display: 'inline-flex', alignItems: 'center', gap: '4px',
                                                                padding: '3px 9px', borderRadius: '999px', fontSize: '0.75rem', fontWeight: 700,
                                                                background: item.status === 'SUDAH' ? '#dcfce7' : '#fef3c7',
                                                                color: item.status === 'SUDAH' ? '#166534' : '#92400e'
                                                            }}>
                                                                {item.status === 'SUDAH' ? <CheckCircle2 size={12} /> : <Clock size={12} />}
                                                                {item.status}
                                                            </span>
                                                        </td>
                                                    )}
                                                    <td style={{ padding: '10px 12px', textAlign: 'right', fontWeight: 800, color: '#1d4ed8' }}>
                                                        {item.nilai !== null && item.nilai !== undefined ? item.nilai : '-'}
                                                    </td>
                                                </tr>
                                            ))}
                                        </tbody>
                                    </table>
                                </div>
                            )}
                        </>
                    )}
                </div>
            </div>
        </div>
    );
};

export default RekapNilaiSiswa;
