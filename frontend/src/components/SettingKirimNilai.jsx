import React, { useEffect, useState } from 'react';
import axios from 'axios';
import {
    Send,
    Settings,
    Clock,
    Link as LinkIcon,
    CheckCircle2,
    AlertCircle,
    Copy,
    RefreshCw,
    Eye,
    EyeOff,
    History,
    MessageSquare,
    Save,
    ExternalLink
} from 'lucide-react';

const PLACEHOLDERS = [
    '{nama_guru}',
    '{nama_mapel}',
    '{kelas}',
    '{nama_event}',
    '{waktu_selesai}',
    '{total_selesai}',
    '{total_peserta}',
    '{link_nilai}',
    '{expired_at}',
    '{masa_berlaku}'
];

const SettingKirimNilai = () => {
    const [activeTab, setActiveTab] = useState('settings');
    const [loading, setLoading] = useState(true);
    const [saving, setSaving] = useState(false);
    const [showToken, setShowToken] = useState(false);

    const [settings, setSettings] = useState({
        enabled: true,
        fonnteToken: 'qqPvSZwfEaApnVPykaGX',
        delayMinutes: 60,
        linkDays: 7,
        antiSpamSeconds: 60,
        baseUrl: window.location.origin,
        template: ''
    });

    const [exams, setExams] = useState([]);
    const [logs, setLogs] = useState([]);
    const [phoneOverrides, setPhoneOverrides] = useState({});
    const [sendingId, setSendingId] = useState(null);

    const [testPhone, setTestPhone] = useState('');
    const [testSending, setTestSending] = useState(false);
    const [dummyPhone, setDummyPhone] = useState('');
    const [dummySending, setDummySending] = useState(false);
    const [dummyResult, setDummyResult] = useState(null);
    const [notice, setNotice] = useState(null);

    const token = localStorage.getItem('token');
    const headers = { Authorization: `Bearer ${token}` };

    const showNotice = (type, text) => {
        setNotice({ type, text });
        setTimeout(() => setNotice(null), 5000);
    };

    const loadAll = async () => {
        setLoading(true);
        try {
            const [setRes, exRes, logRes] = await Promise.all([
                axios.get('/api/kirim-nilai/settings', { headers }),
                axios.get('/api/kirim-nilai/active-exams', { headers }),
                axios.get('/api/kirim-nilai/logs', { headers })
            ]);
            if (setRes.data) setSettings(setRes.data);
            setExams(exRes.data || []);
            setLogs(logRes.data || []);
        } catch (err) {
            showNotice('error', 'Gagal memuat data Setting Kirim Nilai: ' + (err.response?.data?.message || err.message));
        } finally {
            setLoading(false);
        }
    };

    useEffect(() => {
        loadAll();
    }, []);

    const handleSaveSettings = async (e) => {
        e.preventDefault();
        setSaving(true);
        try {
            const payload = {
                ...settings,
                delayMinutes: Math.max(0, Number(settings.delayMinutes) || 0),
                linkDays: Math.min(7, Math.max(1, Number(settings.linkDays) || 7)),
                antiSpamSeconds: Math.min(600, Math.max(15, Number(settings.antiSpamSeconds) || 60))
            };
            const res = await axios.put('/api/kirim-nilai/settings', payload, { headers });
            setSettings(res.data);
            showNotice('success', 'Pengaturan Kirim Nilai berhasil disimpan.');
            loadAll();
        } catch (err) {
            showNotice('error', 'Gagal menyimpan pengaturan: ' + (err.response?.data?.message || err.message));
        } finally {
            setSaving(false);
        }
    };

    const handleTestSend = async () => {
        if (!testPhone.trim()) {
            showNotice('error', 'Masukkan nomor WhatsApp tujuan tes.');
            return;
        }
        setTestSending(true);
        try {
            const res = await axios.post('/api/kirim-nilai/test-send', { phone: testPhone.trim() }, { headers });
            if (res.data?.ok) {
                showNotice('success', `Tes WA berhasil dikirim ke ${res.data.phoneTarget}`);
            } else {
                showNotice('error', `Fonnte gagal mengirim: ${res.data?.providerResponse || 'Unknown error'}`);
            }
        } catch (err) {
            showNotice('error', 'Gagal tes kirim WA: ' + (err.response?.data?.message || err.message));
        } finally {
            setTestSending(false);
        }
    };

    const handleDummyTest = async () => {
        if (!dummyPhone.trim()) {
            showNotice('error', 'Masukkan nomor WhatsApp tujuan untuk uji coba dummy.');
            return;
        }
        setDummySending(true);
        setDummyResult(null);
        try {
            const res = await axios.post('/api/kirim-nilai/test-dummy', { phone: dummyPhone.trim() }, { headers });
            setDummyResult(res.data);
            if (res.data?.ok) {
                showNotice('success', `Uji coba dummy (pesan + link nilai) terkirim ke ${res.data.phoneTarget}`);
            } else {
                showNotice('error', `Link dummy dibuat, tetapi Fonnte gagal mengirim: ${res.data?.providerResponse || 'Unknown error'}`);
            }
            loadAll();
        } catch (err) {
            showNotice('error', 'Gagal uji coba dummy: ' + (err.response?.data?.message || err.message));
        } finally {
            setDummySending(false);
        }
    };

    const handleSendNow = async (exam) => {
        setSendingId(exam.ujianId);
        try {
            const overridePhone = phoneOverrides[exam.ujianId] ?? exam.phoneGuru ?? '';
            const res = await axios.post(`/api/kirim-nilai/send/${exam.ujianId}`, { phone: overridePhone }, { headers });
            if (res.data?.status === 'SENT') {
                showNotice('success', `Link nilai "${exam.namaMapel}" berhasil dikirim ke ${res.data.phoneTarget}`);
            } else {
                showNotice('error', `Link dibuat, tetapi kirim WA gagal: ${res.data?.providerResponse}`);
            }
            loadAll();
        } catch (err) {
            showNotice('error', 'Gagal mengirim nilai: ' + (err.response?.data?.message || err.message));
        } finally {
            setSendingId(null);
        }
    };

    const handleGenerateLinkOnly = async (exam) => {
        setSendingId(exam.ujianId);
        try {
            const res = await axios.post(`/api/kirim-nilai/generate-link/${exam.ujianId}`, {}, { headers });
            if (res.data?.linkUrl) {
                await navigator.clipboard?.writeText(res.data.linkUrl).catch(() => {});
                showNotice('success', `Link sementara (max ${settings.linkDays} hari) dibuat & disalin: ${res.data.linkUrl}`);
            }
            loadAll();
        } catch (err) {
            showNotice('error', 'Gagal membuat link: ' + (err.response?.data?.message || err.message));
        } finally {
            setSendingId(null);
        }
    };

    const copyText = async (text) => {
        try {
            await navigator.clipboard.writeText(text);
            showNotice('success', 'Link berhasil disalin ke clipboard.');
        } catch {
            showNotice('error', 'Gagal menyalin link.');
        }
    };

    const insertPlaceholder = (ph) => {
        setSettings((prev) => ({
            ...prev,
            template: (prev.template || '') + ph
        }));
    };

    const previewText = (settings.template || '')
        .replaceAll('{nama_guru}', 'Budi Santoso, S.Pd')
        .replaceAll('{nama_mapel}', 'Pendidikan Pancasila XII')
        .replaceAll('{kelas}', 'XII PPLG 1, XII PPLG 2')
        .replaceAll('{nama_event}', 'PSAS Ganjil')
        .replaceAll('{waktu_selesai}', '07 Des 2026 09:00')
        .replaceAll('{total_selesai}', '34')
        .replaceAll('{total_peserta}', '35')
        .replaceAll('{link_nilai}', `${settings.baseUrl || window.location.origin}/nilai-share/abc123token`)
        .replaceAll('{expired_at}', '14 Des 2026 10:00')
        .replaceAll('{masa_berlaku}', String(settings.linkDays || 7));

    const formatDateTime = (val) => {
        if (!val) return '-';
        try {
            const d = new Date(val);
            return d.toLocaleString('id-ID', {
                day: '2-digit',
                month: 'short',
                year: 'numeric',
                hour: '2-digit',
                minute: '2-digit'
            });
        } catch {
            return String(val);
        }
    };

    return (
        <div style={{ padding: '24px', maxWidth: '1280px', margin: '0 auto' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '12px', marginBottom: '20px' }}>
                <div>
                    <h1 style={{ fontSize: '1.6rem', fontWeight: 800, color: '#0f172a', margin: 0, display: 'flex', alignItems: 'center', gap: '10px' }}>
                        <Send size={24} color="#2563eb" />
                        Setting Kirim Nilai (WhatsApp Fonnte)
                    </h1>
                    <p style={{ color: '#64748b', margin: '4px 0 0', fontSize: '0.92rem' }}>
                        Kirim link rekap nilai siswa (maks. 7 hari) ke guru pengampu untuk event ujian aktif.
                    </p>
                </div>
                <button
                    onClick={loadAll}
                    style={{
                        display: 'inline-flex', alignItems: 'center', gap: '6px',
                        padding: '9px 16px', borderRadius: '10px', border: '1px solid #cbd5e1',
                        background: '#ffffff', color: '#334155', fontWeight: 600, cursor: 'pointer'
                    }}
                >
                    <RefreshCw size={16} />
                    Refresh
                </button>
            </div>

            {notice && (
                <div style={{
                    padding: '12px 16px',
                    borderRadius: '10px',
                    marginBottom: '16px',
                    display: 'flex',
                    alignItems: 'center',
                    gap: '10px',
                    background: notice.type === 'success' ? '#ecfdf5' : '#fef2f2',
                    color: notice.type === 'success' ? '#065f46' : '#991b1b',
                    border: `1px solid ${notice.type === 'success' ? '#a7f3d0' : '#fecaca'}`,
                    fontWeight: 600
                }}>
                    {notice.type === 'success' ? <CheckCircle2 size={18} /> : <AlertCircle size={18} />}
                    <span>{notice.text}</span>
                </div>
            )}

            {/* Tabs */}
            <div style={{ display: 'flex', gap: '8px', marginBottom: '20px', flexWrap: 'wrap' }}>
                {[
                    { id: 'settings', label: 'Pengaturan & Format', icon: Settings },
                    { id: 'exams', label: `Event Aktif (${exams.length})`, icon: Clock },
                    { id: 'logs', label: `Riwayat Kirim (${logs.length})`, icon: History }
                ].map((t) => {
                    const Icon = t.icon;
                    const active = activeTab === t.id;
                    return (
                        <button
                            key={t.id}
                            onClick={() => setActiveTab(t.id)}
                            style={{
                                display: 'inline-flex', alignItems: 'center', gap: '8px',
                                padding: '10px 18px', borderRadius: '10px', border: 'none',
                                cursor: 'pointer', fontWeight: 700, fontSize: '0.9rem',
                                background: active ? '#2563eb' : '#e2e8f0',
                                color: active ? '#ffffff' : '#334155'
                            }}
                        >
                            <Icon size={16} />
                            {t.label}
                        </button>
                    );
                })}
            </div>

            {loading ? (
                <div style={{ padding: '40px', textAlign: 'center', color: '#64748b' }}>Memuat data...</div>
            ) : (
                <>
                    {activeTab === 'settings' && (
                        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: '20px' }}>
                            <form onSubmit={handleSaveSettings} style={{ background: '#ffffff', padding: '22px', borderRadius: '14px', border: '1px solid #e2e8f0' }}>
                                <h2 style={{ margin: '0 0 16px', fontSize: '1.1rem', fontWeight: 700, color: '#0f172a' }}>
                                    Konfigurasi Otomatis & API Fonnte
                                </h2>

                                <div style={{ marginBottom: '16px', padding: '12px', background: '#f8fafc', borderRadius: '10px', border: '1px solid #e2e8f0', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                                    <div>
                                        <div style={{ fontWeight: 700, color: '#0f172a' }}>Aktifkan Kirim Nilai Otomatis</div>
                                        <div style={{ fontSize: '0.8rem', color: '#64748b' }}>
                                            Otomatis kirim link nilai ke WA guru setelah ujian selesai.
                                        </div>
                                    </div>
                                    <input
                                        type="checkbox"
                                        checked={!!settings.enabled}
                                        onChange={(e) => setSettings({ ...settings, enabled: e.target.checked })}
                                        style={{ width: '20px', height: '20px', cursor: 'pointer' }}
                                    />
                                </div>

                                <div style={{ marginBottom: '14px' }}>
                                    <label style={{ display: 'block', fontWeight: 600, fontSize: '0.88rem', marginBottom: '6px' }}>
                                        API Token Fonnte
                                    </label>
                                    <div style={{ display: 'flex', gap: '8px' }}>
                                        <input
                                            type={showToken ? 'text' : 'password'}
                                            value={settings.fonnteToken || ''}
                                            onChange={(e) => setSettings({ ...settings, fonnteToken: e.target.value })}
                                            placeholder="Token API Fonnte"
                                            style={{ flex: 1, padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                        />
                                        <button
                                            type="button"
                                            onClick={() => setShowToken(!showToken)}
                                            style={{ padding: '0 12px', borderRadius: '8px', border: '1px solid #cbd5e1', background: '#f8fafc', cursor: 'pointer' }}
                                        >
                                            {showToken ? <EyeOff size={16} /> : <Eye size={16} />}
                                        </button>
                                    </div>
                                </div>

                                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px', marginBottom: '14px' }}>
                                    <div>
                                        <label style={{ display: 'block', fontWeight: 600, fontSize: '0.88rem', marginBottom: '6px' }}>
                                            Delay Kirim (Menit setelah selesai)
                                        </label>
                                        <input
                                            type="number"
                                            min="0"
                                            max="10080"
                                            value={settings.delayMinutes ?? 60}
                                            onChange={(e) => setSettings({ ...settings, delayMinutes: e.target.value })}
                                            style={{ width: '100%', padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                        />
                                        <small style={{ color: '#64748b' }}>Default: 60 menit (1 jam)</small>
                                    </div>
                                    <div>
                                        <label style={{ display: 'block', fontWeight: 600, fontSize: '0.88rem', marginBottom: '6px' }}>
                                            Masa Berlaku Link (Maks 7 Hari)
                                        </label>
                                        <input
                                            type="number"
                                            min="1"
                                            max="7"
                                            value={settings.linkDays ?? 7}
                                            onChange={(e) => setSettings({ ...settings, linkDays: e.target.value })}
                                            style={{ width: '100%', padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                        />
                                        <small style={{ color: '#64748b' }}>1 s/d 7 hari</small>
                                    </div>
                                </div>

                                <div style={{ marginBottom: '14px' }}>
                                    <label style={{ display: 'block', fontWeight: 600, fontSize: '0.88rem', marginBottom: '6px' }}>
                                        Jeda Anti-Spam Antar Pesan Otomatis (Detik)
                                    </label>
                                    <input
                                        type="number"
                                        min="15"
                                        max="600"
                                        value={settings.antiSpamSeconds ?? 60}
                                        onChange={(e) => setSettings({ ...settings, antiSpamSeconds: e.target.value })}
                                        style={{ width: '100%', padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                    />
                                    <small style={{ color: '#64748b' }}>
                                        Jika beberapa mapel berakhir bersamaan, pengiriman otomatis dijeda 1 mapel per siklus (min. {settings.antiSpamSeconds ?? 60} detik) agar tidak ditandai spam oleh WhatsApp.
                                    </small>
                                </div>

                                <div style={{ marginBottom: '14px' }}>
                                    <label style={{ display: 'block', fontWeight: 600, fontSize: '0.88rem', marginBottom: '6px' }}>
                                        Base URL Link Nilai
                                    </label>
                                    <input
                                        type="text"
                                        value={settings.baseUrl || ''}
                                        onChange={(e) => setSettings({ ...settings, baseUrl: e.target.value })}
                                        placeholder="https://baknusclass.smkbn666.sch.id"
                                        style={{ width: '100%', padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                    />
                                </div>

                                <div style={{ marginBottom: '12px' }}>
                                    <label style={{ display: 'block', fontWeight: 600, fontSize: '0.88rem', marginBottom: '6px' }}>
                                        Format Pesan WhatsApp
                                    </label>
                                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px', marginBottom: '8px' }}>
                                        {PLACEHOLDERS.map((ph) => (
                                            <button
                                                key={ph}
                                                type="button"
                                                onClick={() => insertPlaceholder(ph)}
                                                style={{
                                                    fontSize: '0.75rem', padding: '3px 8px', borderRadius: '6px',
                                                    border: '1px solid #bfdbfe', background: '#eff6ff', color: '#1d4ed8', cursor: 'pointer'
                                                }}
                                            >
                                                {ph}
                                            </button>
                                        ))}
                                    </div>
                                    <textarea
                                        rows={9}
                                        maxLength={980}
                                        value={settings.template || ''}
                                        onChange={(e) => setSettings({ ...settings, template: e.target.value })}
                                        style={{ width: '100%', padding: '10px 12px', borderRadius: '8px', border: '1px solid #cbd5e1', fontFamily: 'inherit', fontSize: '0.88rem' }}
                                    />
                                    <small style={{ color: '#64748b' }}>{(settings.template || '').length}/980 karakter</small>
                                </div>

                                <button
                                    type="submit"
                                    disabled={saving}
                                    style={{
                                        width: '100%', padding: '11px', borderRadius: '10px', border: 'none',
                                        background: '#2563eb', color: '#ffffff', fontWeight: 700, cursor: 'pointer',
                                        display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: '8px'
                                    }}
                                >
                                    <Save size={18} />
                                    {saving ? 'Menyimpan...' : 'Simpan Pengaturan'}
                                </button>
                            </form>

                            {/* Preview + Test Send */}
                            <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
                                <div style={{ background: '#ffffff', padding: '22px', borderRadius: '14px', border: '1px solid #e2e8f0' }}>
                                    <h3 style={{ margin: '0 0 12px', fontSize: '1.05rem', fontWeight: 700, display: 'flex', alignItems: 'center', gap: '8px' }}>
                                        <MessageSquare size={18} color="#16a34a" />
                                        Preview Format Pesan WhatsApp
                                    </h3>
                                    <pre style={{
                                        whiteSpace: 'pre-wrap', wordBreak: 'break-word', fontFamily: 'inherit',
                                        background: '#dcfce7', color: '#14532d', padding: '14px', borderRadius: '12px',
                                        fontSize: '0.88rem', lineHeight: 1.5, margin: 0
                                    }}>
                                        {previewText}
                                    </pre>
                                </div>

                                <div style={{ background: '#ffffff', padding: '22px', borderRadius: '14px', border: '1px solid #e2e8f0' }}>
                                    <h3 style={{ margin: '0 0 10px', fontSize: '1.05rem', fontWeight: 700 }}>
                                        Tes Kirim WhatsApp (Fonnte)
                                    </h3>
                                    <p style={{ margin: '0 0 12px', fontSize: '0.84rem', color: '#64748b' }}>
                                        Pastikan token Fonnte aktif dan perangkat WhatsApp terhubung sebelum pengiriman otomatis.
                                    </p>
                                    <div style={{ display: 'flex', gap: '8px' }}>
                                        <input
                                            type="text"
                                            value={testPhone}
                                            onChange={(e) => setTestPhone(e.target.value)}
                                            placeholder="Contoh: 081234567890"
                                            style={{ flex: 1, padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                        />
                                        <button
                                            type="button"
                                            onClick={handleTestSend}
                                            disabled={testSending}
                                            style={{
                                                padding: '9px 16px', borderRadius: '8px', border: 'none',
                                                background: '#16a34a', color: '#ffffff', fontWeight: 700, cursor: 'pointer',
                                                display: 'inline-flex', alignItems: 'center', gap: '6px'
                                            }}
                                        >
                                            <Send size={15} />
                                            {testSending ? 'Mengirim...' : 'Tes Kirim'}
                                        </button>
                                    </div>
                                </div>

                                <div style={{ background: '#ffffff', padding: '22px', borderRadius: '14px', border: '1px solid #bfdbfe' }}>
                                    <h3 style={{ margin: '0 0 8px', fontSize: '1.05rem', fontWeight: 700, color: '#1e3a8a' }}>
                                        Uji Coba Kirim Nilai Dummy (End-to-End)
                                    </h3>
                                    <p style={{ margin: '0 0 12px', fontSize: '0.84rem', color: '#475569' }}>
                                        Simulasikan pengiriman lengkap menggunakan <strong>mapel dummy &amp; 8 nilai siswa dummy</strong> sesuai format pesan di atas ke nomor WA yang diinput manual.
                                    </p>
                                    <div style={{ display: 'flex', gap: '8px' }}>
                                        <input
                                            type="text"
                                            value={dummyPhone}
                                            onChange={(e) => setDummyPhone(e.target.value)}
                                            placeholder="No. WA uji coba (misal: 081234567890)"
                                            style={{ flex: 1, padding: '9px 12px', borderRadius: '8px', border: '1px solid #cbd5e1' }}
                                        />
                                        <button
                                            type="button"
                                            onClick={handleDummyTest}
                                            disabled={dummySending}
                                            style={{
                                                padding: '9px 16px', borderRadius: '8px', border: 'none',
                                                background: '#2563eb', color: '#ffffff', fontWeight: 700, cursor: 'pointer',
                                                display: 'inline-flex', alignItems: 'center', gap: '6px'
                                            }}
                                        >
                                            <Send size={15} />
                                            {dummySending ? 'Mengirim...' : 'Kirim Uji Coba Dummy'}
                                        </button>
                                    </div>
                                    {dummyResult?.linkUrl && (
                                        <div style={{ marginTop: '12px', padding: '10px 12px', borderRadius: '8px', background: '#eff6ff', fontSize: '0.82rem', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px', flexWrap: 'wrap' }}>
                                            <span style={{ color: '#1e40af', fontWeight: 600, wordBreak: 'break-all' }}>{dummyResult.linkUrl}</span>
                                            <div style={{ display: 'flex', gap: '6px' }}>
                                                <button
                                                    type="button"
                                                    onClick={() => copyText(dummyResult.linkUrl)}
                                                    style={{ padding: '4px 8px', borderRadius: '6px', border: '1px solid #93c5fd', background: '#fff', cursor: 'pointer', fontSize: '0.76rem' }}
                                                >
                                                    Salin
                                                </button>
                                                <a
                                                    href={dummyResult.linkUrl}
                                                    target="_blank"
                                                    rel="noreferrer"
                                                    style={{ padding: '4px 8px', borderRadius: '6px', background: '#2563eb', color: '#fff', textDecoration: 'none', fontSize: '0.76rem' }}
                                                >
                                                    Buka Link Dummy
                                                </a>
                                            </div>
                                        </div>
                                    )}
                                </div>
                            </div>
                        </div>
                    )}

                    {activeTab === 'exams' && (
                        <div style={{ background: '#ffffff', borderRadius: '14px', border: '1px solid #e2e8f0', overflowX: 'auto' }}>
                            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '0.88rem' }}>
                                <thead>
                                    <tr style={{ background: '#f8fafc', borderBottom: '1px solid #e2e8f0', textAlign: 'left' }}>
                                        <th style={{ padding: '12px' }}>Event & Mapel</th>
                                        <th style={{ padding: '12px' }}>Guru Pengampu</th>
                                        <th style={{ padding: '12px' }}>No. WA Guru</th>
                                        <th style={{ padding: '12px' }}>Jadwal Kirim Otomatis</th>
                                        <th style={{ padding: '12px' }}>Status</th>
                                        <th style={{ padding: '12px' }}>Aksi</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {exams.length === 0 ? (
                                        <tr><td colSpan={6} style={{ padding: '24px', textAlign: 'center', color: '#64748b' }}>Tidak ada ujian pada event aktif.</td></tr>
                                    ) : exams.map((ex) => (
                                        <tr key={ex.ujianId} style={{ borderBottom: '1px solid #f1f5f9' }}>
                                            <td style={{ padding: '12px' }}>
                                                <div style={{ fontWeight: 700, color: '#0f172a' }}>{ex.namaMapel}</div>
                                                <div style={{ fontSize: '0.78rem', color: '#64748b' }}>{ex.namaEvent} · {ex.kelas}</div>
                                            </td>
                                            <td style={{ padding: '12px' }}>{ex.namaGuru}</td>
                                            <td style={{ padding: '12px' }}>
                                                <input
                                                    type="text"
                                                    value={phoneOverrides[ex.ujianId] ?? ex.phoneGuru ?? ''}
                                                    onChange={(e) => setPhoneOverrides({ ...phoneOverrides, [ex.ujianId]: e.target.value })}
                                                    placeholder="08xxxxxxxxxx"
                                                    style={{ width: '140px', padding: '6px 8px', borderRadius: '6px', border: '1px solid #cbd5e1', fontSize: '0.83rem' }}
                                                />
                                            </td>
                                            <td style={{ padding: '12px', fontSize: '0.82rem' }}>
                                                <div>Selesai: {formatDateTime(ex.waktuSelesai)}</div>
                                                <div style={{ color: '#2563eb', fontWeight: 600 }}>Kirim: {formatDateTime(ex.scheduledSendAt)}</div>
                                            </td>
                                            <td style={{ padding: '12px' }}>
                                                <span style={{
                                                    padding: '4px 10px', borderRadius: '999px', fontSize: '0.75rem', fontWeight: 700,
                                                    background: ex.lastSendStatus === 'SENT' ? '#dcfce7' : ex.lastSendStatus === 'FAILED' ? '#fee2e2' : '#f1f5f9',
                                                    color: ex.lastSendStatus === 'SENT' ? '#166534' : ex.lastSendStatus === 'FAILED' ? '#991b1b' : '#475569'
                                                }}>
                                                    {ex.lastSendStatus}
                                                </span>
                                            </td>
                                            <td style={{ padding: '12px' }}>
                                                <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                                                    <button
                                                        onClick={() => handleSendNow(ex)}
                                                        disabled={sendingId === ex.ujianId}
                                                        style={{
                                                            padding: '6px 10px', borderRadius: '7px', border: 'none',
                                                            background: '#16a34a', color: '#fff', fontWeight: 600, fontSize: '0.78rem', cursor: 'pointer',
                                                            display: 'inline-flex', alignItems: 'center', gap: '4px'
                                                        }}
                                                    >
                                                        <Send size={13} />
                                                        Kirim WA
                                                    </button>
                                                    <button
                                                        onClick={() => handleGenerateLinkOnly(ex)}
                                                        disabled={sendingId === ex.ujianId}
                                                        style={{
                                                            padding: '6px 10px', borderRadius: '7px', border: '1px solid #cbd5e1',
                                                            background: '#fff', color: '#334155', fontWeight: 600, fontSize: '0.78rem', cursor: 'pointer',
                                                            display: 'inline-flex', alignItems: 'center', gap: '4px'
                                                        }}
                                                    >
                                                        <LinkIcon size={13} />
                                                        Buat Link
                                                    </button>
                                                    {ex.lastLinkUrl && (
                                                        <a
                                                            href={ex.lastLinkUrl}
                                                            target="_blank"
                                                            rel="noreferrer"
                                                            style={{
                                                                padding: '6px 8px', borderRadius: '7px', border: '1px solid #bfdbfe',
                                                                background: '#eff6ff', color: '#1d4ed8', fontSize: '0.78rem', display: 'inline-flex', alignItems: 'center'
                                                            }}
                                                            title="Buka Link Nilai"
                                                        >
                                                            <ExternalLink size={13} />
                                                        </a>
                                                    )}
                                                </div>
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                    )}

                    {activeTab === 'logs' && (
                        <div style={{ background: '#ffffff', borderRadius: '14px', border: '1px solid #e2e8f0', overflowX: 'auto' }}>
                            <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '0.86rem' }}>
                                <thead>
                                    <tr style={{ background: '#f8fafc', borderBottom: '1px solid #e2e8f0', textAlign: 'left' }}>
                                        <th style={{ padding: '12px' }}>Waktu</th>
                                        <th style={{ padding: '12px' }}>Mapel & Guru</th>
                                        <th style={{ padding: '12px' }}>Tujuan WA</th>
                                        <th style={{ padding: '12px' }}>Status</th>
                                        <th style={{ padding: '12px' }}>Berlaku s/d</th>
                                        <th style={{ padding: '12px' }}>Link</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {logs.length === 0 ? (
                                        <tr><td colSpan={6} style={{ padding: '24px', textAlign: 'center', color: '#64748b' }}>Belum ada riwayat pengiriman link nilai.</td></tr>
                                    ) : logs.map((l) => (
                                        <tr key={l.id} style={{ borderBottom: '1px solid #f1f5f9' }}>
                                            <td style={{ padding: '12px', fontSize: '0.8rem' }}>
                                                {formatDateTime(l.createdAt)}
                                                <div style={{ color: '#64748b' }}>{l.isAuto ? 'Otomatis' : 'Manual'}</div>
                                            </td>
                                            <td style={{ padding: '12px' }}>
                                                <div style={{ fontWeight: 700 }}>{l.namaMapel}</div>
                                                <div style={{ fontSize: '0.78rem', color: '#64748b' }}>{l.namaGuru} · {l.namaEvent}</div>
                                            </td>
                                            <td style={{ padding: '12px' }}>{l.phoneTarget || '-'}</td>
                                            <td style={{ padding: '12px' }}>
                                                <span style={{
                                                    padding: '3px 9px', borderRadius: '999px', fontSize: '0.74rem', fontWeight: 700,
                                                    background: l.sendStatus === 'SENT' ? '#dcfce7' : l.sendStatus === 'FAILED' ? '#fee2e2' : '#eff6ff',
                                                    color: l.sendStatus === 'SENT' ? '#166534' : l.sendStatus === 'FAILED' ? '#991b1b' : '#1d4ed8'
                                                }}>
                                                    {l.sendStatus}
                                                </span>
                                            </td>
                                            <td style={{ padding: '12px', fontSize: '0.8rem' }}>
                                                {formatDateTime(l.expiresAt)}
                                                {l.expired && <div style={{ color: '#dc2626', fontWeight: 700 }}>Kedaluwarsa</div>}
                                            </td>
                                            <td style={{ padding: '12px' }}>
                                                <div style={{ display: 'flex', gap: '6px' }}>
                                                    <button
                                                        onClick={() => copyText(l.linkUrl)}
                                                        style={{ padding: '5px 9px', borderRadius: '6px', border: '1px solid #cbd5e1', background: '#fff', cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: '4px', fontSize: '0.78rem' }}
                                                    >
                                                        <Copy size={13} />
                                                        Salin
                                                    </button>
                                                    <a
                                                        href={l.linkUrl}
                                                        target="_blank"
                                                        rel="noreferrer"
                                                        style={{ padding: '5px 8px', borderRadius: '6px', border: '1px solid #bfdbfe', background: '#eff6ff', color: '#1d4ed8', display: 'inline-flex', alignItems: 'center' }}
                                                    >
                                                        <ExternalLink size={13} />
                                                    </a>
                                                </div>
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
    );
};

export default SettingKirimNilai;
