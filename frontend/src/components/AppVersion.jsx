import React from 'react';
import { Info, Tag, Calendar, CheckCircle2, Layers } from 'lucide-react';
import { APP_VERSION, APP_RELEASE_DATE, VERSION_HISTORY } from '../data/versionInfo';

const AppVersion = () => {
  return (
    <div style={{ padding: '24px', maxWidth: '920px', margin: '0 auto' }}>
      <div
        style={{
          background: 'linear-gradient(135deg, #1e3a8a 0%, #2563eb 100%)',
          borderRadius: '20px',
          padding: '28px',
          color: '#ffffff',
          marginBottom: '24px',
          boxShadow: '0 10px 25px -5px rgba(37, 99, 235, 0.25)'
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '16px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '14px' }}>
            <div
              style={{
                width: '52px',
                height: '52px',
                borderRadius: '14px',
                backgroundColor: 'rgba(255, 255, 255, 0.16)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center'
              }}
            >
              <Info size={28} />
            </div>
            <div>
              <h1 style={{ margin: 0, fontSize: '1.5rem', fontWeight: 800 }}>BaknusClass</h1>
              <p style={{ margin: '4px 0 0', opacity: 0.9, fontSize: '0.92rem' }}>
                Informasi Versi &amp; Catatan Pembaruan Aplikasi
              </p>
            </div>
          </div>

          <div
            style={{
              backgroundColor: 'rgba(255, 255, 255, 0.18)',
              border: '1px solid rgba(255, 255, 255, 0.3)',
              borderRadius: '14px',
              padding: '10px 18px',
              textAlign: 'right'
            }}
          >
            <div style={{ fontSize: '0.75rem', opacity: 0.85, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
              Versi Aktif
            </div>
            <div style={{ fontSize: '1.45rem', fontWeight: 800, display: 'flex', alignItems: 'center', gap: '6px' }}>
              <Tag size={18} />
              <span>v{APP_VERSION}</span>
            </div>
          </div>
        </div>

        <div style={{ marginTop: '18px', display: 'flex', alignItems: 'center', gap: '8px', fontSize: '0.88rem', opacity: 0.92 }}>
          <Calendar size={15} />
          <span>Tanggal Rilis: {APP_RELEASE_DATE}</span>
        </div>
      </div>

      <div
        style={{
          backgroundColor: 'var(--bg-card, #ffffff)',
          border: '1px solid var(--border-color, #e2e8f0)',
          borderRadius: '16px',
          padding: '20px 24px',
          marginBottom: '24px'
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '10px', color: 'var(--text-primary, #0f172a)' }}>
          <Layers size={18} color="#2563eb" />
          <h2 style={{ margin: 0, fontSize: '1.05rem', fontWeight: 700 }}>Skema Penomoran Versi</h2>
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: '12px', marginTop: '12px' }}>
          <div style={{ padding: '12px 14px', borderRadius: '12px', backgroundColor: 'var(--bg-secondary, #f8fafc)', border: '1px solid var(--border-color, #e2e8f0)' }}>
            <div style={{ fontWeight: 700, fontSize: '0.9rem', color: '#2563eb', marginBottom: '4px' }}>
              Pembaruan Minor (contoh: 1.1, 1.2)
            </div>
            <div style={{ fontSize: '0.85rem', color: 'var(--text-secondary, #475569)', lineHeight: 1.45 }}>
              Penambahan fitur kecil, perbaikan bug, peningkatan keamanan, atau optimasi performa.
            </div>
          </div>
          <div style={{ padding: '12px 14px', borderRadius: '12px', backgroundColor: 'var(--bg-secondary, #f8fafc)', border: '1px solid var(--border-color, #e2e8f0)' }}>
            <div style={{ fontWeight: 700, fontSize: '0.9rem', color: '#7c3aed', marginBottom: '4px' }}>
              Pembaruan Mayor (contoh: 2.0, 3.0)
            </div>
            <div style={{ fontSize: '0.85rem', color: 'var(--text-secondary, #475569)', lineHeight: 1.45 }}>
              Perubahan besar pada arsitektur, modul utama, atau pembaruan alur sistem secara menyeluruh.
            </div>
          </div>
        </div>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {VERSION_HISTORY.map((rel) => (
          <div
            key={rel.version}
            style={{
              backgroundColor: 'var(--bg-card, #ffffff)',
              border: '1px solid var(--border-color, #e2e8f0)',
              borderRadius: '16px',
              padding: '22px 24px'
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '10px', marginBottom: '12px' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                <span
                  style={{
                    backgroundColor: '#eff6ff',
                    color: '#1d4ed8',
                    fontWeight: 800,
                    fontSize: '0.9rem',
                    padding: '4px 12px',
                    borderRadius: '999px',
                    border: '1px solid #bfdbfe'
                  }}
                >
                  v{rel.version}
                </span>
                <span
                  style={{
                    backgroundColor: rel.type === 'Major' ? '#f5f3ff' : '#ecfdf5',
                    color: rel.type === 'Major' ? '#6d28d9' : '#047857',
                    fontWeight: 700,
                    fontSize: '0.78rem',
                    padding: '3px 10px',
                    borderRadius: '999px'
                  }}
                >
                  {rel.type}
                </span>
                <h3 style={{ margin: 0, fontSize: '1.02rem', fontWeight: 700, color: 'var(--text-primary, #0f172a)' }}>
                  {rel.title}
                </h3>
              </div>
              <span style={{ fontSize: '0.82rem', color: 'var(--text-secondary, #64748b)' }}>{rel.date}</span>
            </div>

            <ul style={{ margin: 0, padding: 0, listStyle: 'none', display: 'flex', flexDirection: 'column', gap: '8px' }}>
              {rel.changes.map((item, idx) => (
                <li
                  key={idx}
                  style={{
                    display: 'flex',
                    alignItems: 'flex-start',
                    gap: '8px',
                    fontSize: '0.9rem',
                    color: 'var(--text-secondary, #334155)',
                    lineHeight: 1.5
                  }}
                >
                  <CheckCircle2 size={16} color="#10b981" style={{ flexShrink: 0, marginTop: '3px' }} />
                  <span>{item}</span>
                </li>
              ))}
            </ul>
          </div>
        ))}
      </div>
    </div>
  );
};

export default AppVersion;
