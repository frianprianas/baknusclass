import React, { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import axios from 'axios';
import { Calendar, Download, Loader2, X, Users } from 'lucide-react';

const formatIndoDate = (isoDate) => {
  if (!isoDate) return '-';
  const parts = String(isoDate).split('-');
  if (parts.length !== 3) return isoDate;
  const dateObj = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
  if (Number.isNaN(dateObj.getTime())) return isoDate;
  return dateObj.toLocaleDateString('id-ID', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric'
  });
};

const ExportDateModal = ({ isOpen, exam, onClose, onConfirm, downloading }) => {
  const [loadingDates, setLoadingDates] = useState(false);
  const [today, setToday] = useState('');
  const [availableDates, setAvailableDates] = useState([]);
  const [mode, setMode] = useState('TODAY'); // 'TODAY' | 'OTHER' | 'ALL'
  const [selectedOtherDate, setSelectedOtherDate] = useState('');
  const [fetchError, setFetchError] = useState('');

  useEffect(() => {
    if (!isOpen || !exam?.id) return;
    let active = true;
    const loadDates = async () => {
      setLoadingDates(true);
      setFetchError('');
      try {
        const token = localStorage.getItem('token');
        const res = await axios.get(`/api/exam/ujian-mapel/${exam.id}/export-dates`, {
          headers: { Authorization: `Bearer ${token}` }
        });
        if (!active) return;
        const serverToday = res.data?.today || new Date().toISOString().split('T')[0];
        const dates = Array.isArray(res.data?.dates) ? res.data.dates : [];
        setToday(serverToday);
        setAvailableDates(dates);

        const hasToday = dates.some((d) => d.date === serverToday);
        const otherDates = dates.filter((d) => d.date !== serverToday);
        if (hasToday) {
          setMode('TODAY');
          setSelectedOtherDate(otherDates[0]?.date || '');
        } else if (otherDates.length > 0) {
          setMode('OTHER');
          setSelectedOtherDate(otherDates[0].date);
        } else {
          setMode('TODAY');
          setSelectedOtherDate('');
        }
      } catch (err) {
        if (!active) return;
        const fallbackToday = new Date().toISOString().split('T')[0];
        setToday(fallbackToday);
        setAvailableDates([]);
        setMode('TODAY');
        setFetchError('Gagal memuat daftar tanggal ujian. Anda tetap dapat mengunduh data hari ini atau semua tanggal.');
      } finally {
        if (active) setLoadingDates(false);
      }
    };
    loadDates();
    return () => {
      active = false;
    };
  }, [isOpen, exam?.id]);

  if (!isOpen || !exam) return null;

  const todayEntry = availableDates.find((d) => d.date === today);
  const otherDates = availableDates.filter((d) => d.date !== today);

  const resolvedDate =
    mode === 'TODAY'
      ? today
      : mode === 'OTHER'
      ? selectedOtherDate
      : 'ALL';

  const canDownload =
    !loadingDates &&
    !downloading &&
    (mode === 'ALL' || mode === 'TODAY' || (mode === 'OTHER' && Boolean(selectedOtherDate)));

  return createPortal(
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 9999,
        backgroundColor: 'rgba(15, 23, 42, 0.65)',
        backdropFilter: 'blur(4px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '16px'
      }}
      onClick={() => !downloading && onClose()}
    >
      <div
        style={{
          width: '100%',
          maxWidth: '480px',
          backgroundColor: 'var(--bg-card, #ffffff)',
          color: 'var(--text-primary, #0f172a)',
          borderRadius: '20px',
          padding: '24px',
          boxShadow: '0 25px 50px -12px rgba(0, 0, 0, 0.35)',
          border: '1px solid var(--border-color, #e2e8f0)'
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: '12px', marginBottom: '16px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <div
              style={{
                width: '42px',
                height: '42px',
                borderRadius: '12px',
                backgroundColor: '#ecfdf5',
                color: '#059669',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0
              }}
            >
              <Calendar size={22} />
            </div>
            <div>
              <h3 style={{ margin: 0, fontSize: '1.1rem', fontWeight: 800 }}>
                Pilih Tanggal Hasil Ujian
              </h3>
              <p style={{ margin: '2px 0 0', fontSize: '0.85rem', color: 'var(--text-secondary, #64748b)' }}>
                {exam.namaMapel || 'Mata Pelajaran'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={downloading}
            style={{
              background: 'transparent',
              border: 'none',
              color: 'var(--text-secondary, #64748b)',
              cursor: 'pointer',
              padding: '4px'
            }}
          >
            <X size={20} />
          </button>
        </div>

        {loadingDates ? (
          <div style={{ padding: '28px 0', textAlign: 'center', color: 'var(--text-secondary, #64748b)' }}>
            <Loader2 size={24} className="animate-spin" style={{ margin: '0 auto 8px', display: 'block' }} />
            <span style={{ fontSize: '0.9rem' }}>Memeriksa tanggal pelaksanaan ujian...</span>
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '10px', marginBottom: '18px' }}>
            {fetchError && (
              <div style={{ fontSize: '0.82rem', color: '#b45309', background: '#fffbeb', border: '1px solid #fde68a', borderRadius: '10px', padding: '8px 12px' }}>
                {fetchError}
              </div>
            )}

            {/* Option 1: Tanggal Sekarang */}
            <label
              style={{
                display: 'flex',
                alignItems: 'flex-start',
                gap: '10px',
                padding: '12px 14px',
                borderRadius: '12px',
                border: mode === 'TODAY' ? '2px solid #10b981' : '1px solid var(--border-color, #e2e8f0)',
                backgroundColor: mode === 'TODAY' ? 'rgba(16, 185, 129, 0.08)' : 'transparent',
                cursor: 'pointer'
              }}
            >
              <input
                type="radio"
                name="exportDateMode"
                checked={mode === 'TODAY'}
                onChange={() => setMode('TODAY')}
                style={{ marginTop: '3px' }}
              />
              <div style={{ flex: 1 }}>
                <div style={{ fontWeight: 700, fontSize: '0.92rem' }}>
                  Tanggal Sekarang ({formatIndoDate(today)})
                </div>
                <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary, #64748b)', marginTop: '2px', display: 'flex', alignItems: 'center', gap: '5px' }}>
                  <Users size={13} />
                  {todayEntry
                    ? `${todayEntry.count} siswa tercatat mengerjakan pada tanggal ini`
                    : 'Belum ada siswa yang tercatat mengerjakan hari ini'}
                </div>
              </div>
            </label>

            {/* Option 2: Tanggal Lain */}
            <label
              style={{
                display: 'flex',
                alignItems: 'flex-start',
                gap: '10px',
                padding: '12px 14px',
                borderRadius: '12px',
                border: mode === 'OTHER' ? '2px solid #10b981' : '1px solid var(--border-color, #e2e8f0)',
                backgroundColor: mode === 'OTHER' ? 'rgba(16, 185, 129, 0.08)' : 'transparent',
                cursor: otherDates.length > 0 ? 'pointer' : 'not-allowed',
                opacity: otherDates.length > 0 ? 1 : 0.6
              }}
            >
              <input
                type="radio"
                name="exportDateMode"
                checked={mode === 'OTHER'}
                disabled={otherDates.length === 0}
                onChange={() => setMode('OTHER')}
                style={{ marginTop: '3px' }}
              />
              <div style={{ flex: 1 }}>
                <div style={{ fontWeight: 700, fontSize: '0.92rem' }}>
                  Tanggal Lain (Riwayat Ujian Siswa)
                </div>
                {otherDates.length > 0 ? (
                  <select
                    value={selectedOtherDate}
                    onChange={(e) => {
                      setMode('OTHER');
                      setSelectedOtherDate(e.target.value);
                    }}
                    style={{
                      marginTop: '8px',
                      width: '100%',
                      padding: '8px 10px',
                      borderRadius: '8px',
                      border: '1px solid var(--border-color, #cbd5e1)',
                      backgroundColor: 'var(--bg-card, #ffffff)',
                      color: 'var(--text-primary, #0f172a)',
                      fontSize: '0.88rem'
                    }}
                  >
                    {otherDates.map((d) => (
                      <option key={d.date} value={d.date}>
                        {formatIndoDate(d.date)} ({d.count} siswa)
                      </option>
                    ))}
                  </select>
                ) : (
                  <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary, #64748b)', marginTop: '2px' }}>
                    Tidak ada tanggal ujian lain yang memiliki data siswa
                  </div>
                )}
              </div>
            </label>

            {/* Option 3: Semua Tanggal */}
            <label
              style={{
                display: 'flex',
                alignItems: 'flex-start',
                gap: '10px',
                padding: '12px 14px',
                borderRadius: '12px',
                border: mode === 'ALL' ? '2px solid #10b981' : '1px solid var(--border-color, #e2e8f0)',
                backgroundColor: mode === 'ALL' ? 'rgba(16, 185, 129, 0.08)' : 'transparent',
                cursor: 'pointer'
              }}
            >
              <input
                type="radio"
                name="exportDateMode"
                checked={mode === 'ALL'}
                onChange={() => setMode('ALL')}
                style={{ marginTop: '3px' }}
              />
              <div style={{ flex: 1 }}>
                <div style={{ fontWeight: 700, fontSize: '0.92rem' }}>Semua Tanggal (Gabungan)</div>
                <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary, #64748b)', marginTop: '2px' }}>
                  Unduh seluruh peserta termasuk yang belum mengerjakan
                </div>
              </div>
            </label>
          </div>
        )}

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
          <button
            type="button"
            onClick={onClose}
            disabled={downloading}
            style={{
              padding: '9px 16px',
              borderRadius: '10px',
              border: '1px solid var(--border-color, #cbd5e1)',
              backgroundColor: 'transparent',
              color: 'var(--text-primary, #334155)',
              fontWeight: 600,
              fontSize: '0.88rem',
              cursor: 'pointer'
            }}
          >
            Batal
          </button>
          <button
            type="button"
            disabled={!canDownload}
            onClick={() => onConfirm(exam, resolvedDate)}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: '7px',
              padding: '9px 18px',
              borderRadius: '10px',
              border: 'none',
              background: canDownload ? 'linear-gradient(135deg, #10b981 0%, #059669 100%)' : '#94a3b8',
              color: '#ffffff',
              fontWeight: 700,
              fontSize: '0.88rem',
              cursor: canDownload ? 'pointer' : 'not-allowed'
            }}
          >
            {downloading ? <Loader2 size={16} className="animate-spin" /> : <Download size={16} />}
            <span>{downloading ? 'Mengunduh...' : 'Download Excel'}</span>
          </button>
        </div>
      </div>
    </div>,
    document.body
  );
};

export default ExportDateModal;
