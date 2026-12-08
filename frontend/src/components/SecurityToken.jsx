import React, { useState, useEffect, useRef, useMemo } from 'react';
import axios from 'axios';
import {
    ShieldCheck, RefreshCw, Clock, Key, Calendar, Activity, X, Search,
    Filter, Users, CheckCircle2, AlertCircle, Copy, Check, UserCheck, BookOpen, LayoutGrid, List, Edit3, Volume2, VolumeX
} from 'lucide-react';

const SecurityToken = () => {
    const [events, setEvents] = useState([]);
    const [selectedEventId, setSelectedEventId] = useState('');
    const [exams, setExams] = useState([]);
    const [loading, setLoading] = useState(false);
    const [userRole, setUserRole] = useState('');
    const [myAssignments, setMyAssignments] = useState([]);

    // Monitoring state (Table based)
    const [monitoringData, setMonitoringData] = useState([]);
    const [loadingMonitoring, setLoadingMonitoring] = useState(false);
    const [autoRefresh, setAutoRefresh] = useState(true);
    const [lastUpdated, setLastUpdated] = useState(new Date());
    const [monitoringFetchedAt, setMonitoringFetchedAt] = useState(Date.now());
    const [nowTick, setNowTick] = useState(Date.now());
    const isRefreshingRef = useRef(false);

    // Voice announcement state (Proktor / Raspberry Pi compatible)
    const [voiceEnabled, setVoiceEnabled] = useState(false);
    const [voiceIntervalMinutes, setVoiceIntervalMinutes] = useState(5);
    const kpiStatsRef = useRef({ total: 0, belumMulai: 0, sedang: 0, selesai: 0, online: 0 });
    const filteredExamsRef = useRef([]);
    const dateFilteredMonitoringDataRef = useRef([]);
    const currentActiveExamRef = useRef(null);
    const selectedMapelFilterRef = useRef('ALL');
    const wakeLockRef = useRef(null);
    const lastSpokenAtRef = useRef(0);
    const audioCtxRef = useRef(null);

    // Filters
    const getTodayLocalDateStr = () => {
        const now = new Date();
        const y = now.getFullYear();
        const m = String(now.getMonth() + 1).padStart(2, '0');
        const d = String(now.getDate()).padStart(2, '0');
        return `${y}-${m}-${d}`;
    };
    const [selectedDateFilter, setSelectedDateFilter] = useState('TODAY'); // 'TODAY', 'ALL', or 'YYYY-MM-DD'
    const [selectedMapelFilter, setSelectedMapelFilter] = useState('ALL');
    const [selectedKelasFilter, setSelectedKelasFilter] = useState('ALL');
    const [selectedStatusFilter, setSelectedStatusFilter] = useState('ALL'); // ALL, BELUM_MULAI, SEDANG_MENGERJAKAN, SELESAI
    const [searchQuery, setSearchQuery] = useState('');

    // Active View Mode
    const [activeTab, setActiveTab] = useState('monitoring'); // 'monitoring' or 'token_list'

    // Proktor Assignment Modal (bisa diawal atau saat berjalan)
    const [isProktorModalOpen, setIsProktorModalOpen] = useState(false);
    const [allTeachers, setAllTeachers] = useState([]);
    const [selectedProktorIds, setSelectedProktorIds] = useState([]);
    const [savingProktor, setSavingProktor] = useState(false);
    const [teacherSearch, setTeacherSearch] = useState('');

    // Token copy state
    const [copiedTokenId, setCopiedTokenId] = useState(null);
    const [deviceInfoModal, setDeviceInfoModal] = useState(null);

    const token = localStorage.getItem('token');
    const headers = { Authorization: `Bearer ${token}` };
    const user = JSON.parse(localStorage.getItem('user') || '{}');
    const userProfileId = user.profileId;

    useEffect(() => {
        let role = user.role || 'GURU';
        setUserRole(role);
        fetchEvents();
        if (role === 'GURU') {
            fetchMyAssignments();
        }
        fetchTeachers();
    }, []);

    const fetchTeachers = async () => {
        try {
            const res = await axios.get('/api/users', { headers }).catch(() => null);
            if (res && res.data) {
                const teachers = res.data.filter(u => u.role === 'GURU');
                setAllTeachers(teachers);
            } else {
                const altRes = await axios.get('/api/users/teachers', { headers }).catch(() => null);
                if (altRes && altRes.data) setAllTeachers(altRes.data);
            }
        } catch (err) {
            console.error('Failed to fetch teachers', err);
        }
    };

    const fetchEvents = async () => {
        try {
            const res = await axios.get('/api/exam/event', { headers });
            const activeEvents = res.data.filter(e => e.statusAktif);
            setEvents(activeEvents);
            if (activeEvents.length > 0) {
                const defaultEvent = activeEvents[0];
                setSelectedEventId(defaultEvent.id);
                setSelectedProktorIds(defaultEvent.proktorIds || []);
                fetchExamsAndMonitoring(defaultEvent.id);
            }
        } catch (err) {
            console.error('Fetch events error', err);
        }
    };

    const fetchMyAssignments = async () => {
        try {
            const res = await axios.get('/api/enrollment/guru-mapel/my', { headers });
            setMyAssignments(res.data);
        } catch (err) {
            console.error('Fetch assignments error:', err);
        }
    };

    const fetchExamsAndMonitoring = async (eventId) => {
        if (!eventId) return;
        setLoading(true);
        try {
            const res = await axios.get(`/api/exam/ujian-mapel/event/${eventId}`, { headers });
            setExams(res.data);

            const activeEv = events.find(e => e.id == eventId);
            if (activeEv) {
                setSelectedProktorIds(activeEv.proktorIds || []);
            }

            // Immediately fetch live monitoring table
            await refreshMonitoringData(eventId, selectedMapelFilter, res.data, selectedDateFilter);
        } catch (err) {
            console.error('Fetch exams error:', err);
        } finally {
            setLoading(false);
        }
    };

    const refreshMonitoringData = async (
        eventId = selectedEventId,
        mapelFilter = selectedMapelFilter,
        currentExams = exams,
        dateFilter = selectedDateFilter,
        force = false
    ) => {
        if (!eventId) return;
        if (!force && isRefreshingRef.current) return;
        isRefreshingRef.current = true;
        setLoadingMonitoring(true);
        try {
            let combinedData = [];
            let hadSuccess = false;
            const failedExamIds = new Set();

            const fetchExamListSafely = async (targetExams) => {
                const results = await Promise.all(
                    targetExams.map(ex =>
                        axios.get(`/api/exam/ujian-mapel/${ex.id}/monitoring`, { headers })
                            .then(r => ({ ok: true, ujianId: ex.id, data: r.data || [] }))
                            .catch(() => ({ ok: false, ujianId: ex.id, data: [] }))
                    )
                );
                results.forEach(r => {
                    if (!r.ok) failedExamIds.add(r.ujianId);
                });
                return {
                    anyOk: results.some(r => r.ok),
                    data: results.flatMap(r => r.data)
                };
            };

            if (mapelFilter !== 'ALL') {
                // Fetch for specific ujian mapel
                const res = await axios.get(`/api/exam/ujian-mapel/${mapelFilter}/monitoring`, { headers });
                combinedData = res.data || [];
                hadSuccess = true;
            } else {
                const examsList = currentExams.length > 0 ? currentExams : (exams || []);
                const targetDate = dateFilter === 'TODAY'
                    ? getTodayLocalDateStr()
                    : (dateFilter === 'ALL' ? null : dateFilter);

                if (targetDate && examsList.length > 0) {
                    // Fetch only exams on the selected date (faster & prevents heavy event-wide timeout)
                    const dateExams = examsList.filter(ex => ex.waktuMulai && String(ex.waktuMulai).slice(0, 10) === targetDate);
                    if (dateExams.length === 0) {
                        hadSuccess = true;
                        combinedData = [];
                    } else {
                        const res = await fetchExamListSafely(dateExams);
                        hadSuccess = res.anyOk;
                        combinedData = res.data;
                    }
                } else {
                    // Fetch all exams in event
                    const res = await axios.get(`/api/exam/ujian-mapel/event/${eventId}/monitoring`, { headers }).catch(() => null);
                    if (res && Array.isArray(res.data)) {
                        combinedData = res.data;
                        hadSuccess = true;
                    } else if (examsList.length > 0) {
                        const fallbackRes = await fetchExamListSafely(examsList);
                        hadSuccess = fallbackRes.anyOk;
                        combinedData = fallbackRes.data;
                    }
                }
            }

            if (hadSuccess) {
                setMonitoringData(prev => {
                    if (failedExamIds.size === 0) return combinedData;
                    const preserved = (prev || []).filter(item => failedExamIds.has(item.ujianId));
                    return [...combinedData, ...preserved];
                });
                const nowMs = Date.now();
                setMonitoringFetchedAt(nowMs);
                setLastUpdated(new Date(nowMs));
            }
        } catch (err) {
            console.error('Failed to load monitoring data:', err);
        } finally {
            isRefreshingRef.current = false;
            setLoadingMonitoring(false);
        }
    };

    // Real-time 1-second ticker for exam timers (schedule & student remaining/elapsed time)
    useEffect(() => {
        const ticker = setInterval(() => {
            setNowTick(Date.now());
        }, 1000);
        return () => clearInterval(ticker);
    }, []);

    const formatDurationHMS = (totalSeconds) => {
        const sec = Math.max(0, Math.floor(totalSeconds || 0));
        const h = Math.floor(sec / 3600);
        const m = Math.floor((sec % 3600) / 60);
        const s = sec % 60;
        if (h > 0) return `${h}j ${m}m ${s}s`;
        return `${m}m ${s}s`;
    };

    // Auto Refresh Effect every 15 seconds
    useEffect(() => {
        if (!autoRefresh || !selectedEventId) return;
        const interval = setInterval(() => {
            refreshMonitoringData(selectedEventId, selectedMapelFilter, exams, selectedDateFilter);
        }, 15000);
        return () => clearInterval(interval);
    }, [autoRefresh, selectedEventId, selectedMapelFilter, selectedDateFilter, exams]);

    const handleEventChange = (e) => {
        const id = e.target.value;
        setSelectedEventId(id);
        setSelectedDateFilter('TODAY');
        setSelectedMapelFilter('ALL');
        setSelectedKelasFilter('ALL');
        fetchExamsAndMonitoring(id);
    };

    const handleDateFilterChange = (e) => {
        const val = e.target.value;
        setSelectedDateFilter(val);
        const nextMapel = 'ALL';
        if (selectedMapelFilter !== 'ALL') {
            setSelectedMapelFilter(nextMapel);
        }
        refreshMonitoringData(selectedEventId, nextMapel, exams, val, true);
    };

    const handleMapelFilterChange = (e) => {
        const val = e.target.value;
        setSelectedMapelFilter(val);
        refreshMonitoringData(selectedEventId, val, exams, selectedDateFilter, true);
    };

    const [refreshingAllTokens, setRefreshingAllTokens] = useState(false);
    const [finishingStudentKey, setFinishingStudentKey] = useState(null);
    const [finishingAll, setFinishingAll] = useState(false);

    const handleRefreshToken = async (id) => {
        if (!window.confirm('Generate ulang token ujian ini? Peserta akan memerlukan token baru untuk melanjutkan.')) return;
        try {
            await axios.post(`/api/exam/ujian-mapel/${id}/refresh-token`, {}, { headers });
            alert('Token berhasil diperbarui!');
            fetchExamsAndMonitoring(selectedEventId);
        } catch (err) {
            alert('Gagal refresh token');
        }
    };

    const handleManualToken = async (id, currentToken) => {
        const input = window.prompt('Masukkan token manual baru (maks. 20 karakter):', currentToken || '');
        if (input === null) return;
        const clean = input.trim().toUpperCase();
        if (!clean) {
            alert('Token tidak boleh kosong.');
            return;
        }
        if (clean.length > 20) {
            alert('Token maksimal 20 karakter.');
            return;
        }
        try {
            await axios.put(`/api/exam/ujian-mapel/${id}/token`, { token: clean }, { headers });
            alert(`Token berhasil diubah menjadi: ${clean}`);
            fetchExamsAndMonitoring(selectedEventId);
        } catch (err) {
            alert('Gagal mengubah token manual: ' + (err.response?.data?.message || err.message));
        }
    };

    const handleRefreshAllTokens = async () => {
        if (!selectedEventId || exams.length === 0) return;
        if (!window.confirm(`Acak ulang SEMUA (${exams.length}) token mata pelajaran pada event ini?\n\nSemua peserta yang belum masuk akan memerlukan token baru.`)) return;
        setRefreshingAllTokens(true);
        try {
            const res = await axios.post(`/api/exam/ujian-mapel/event/${selectedEventId}/refresh-all-tokens`, {}, { headers });
            alert(res.data?.message || `Berhasil mengacak ulang ${exams.length} token ujian!`);
            await fetchExamsAndMonitoring(selectedEventId);
        } catch (err) {
            alert('Gagal mengacak semua token: ' + (err.response?.data?.message || err.message));
        } finally {
            setRefreshingAllTokens(false);
        }
    };

    const handleResetPeserta = async (nisn, namaSiswa, ujianId) => {
        if (!window.confirm(`Yakin ingin mereset sesi login untuk ${namaSiswa} (NISN: ${nisn})? Peserta akan bisa login kembali dari perangkat baru.`)) return;
        try {
            const targetUjianId = ujianId || (selectedMapelFilter !== 'ALL' ? selectedMapelFilter : exams[0]?.id);
            if (!targetUjianId) {
                alert('Pilih mata pelajaran terlebih dahulu untuk mereset.');
                return;
            }

            await axios.post(`/api/exam/ujian-mapel/${targetUjianId}/reset-peserta?nisn=${nisn}`, {}, { headers });
            alert(`Sesi login untuk ${namaSiswa} berhasil direset!`);
            await refreshMonitoringData(selectedEventId, selectedMapelFilter, exams, selectedDateFilter, true);
        } catch (err) {
            alert('Gagal mereset sesi peserta');
        }
    };

    const handleForceFinishStudent = async (std) => {
        const targetUjianId = std.ujianId || (selectedMapelFilter !== 'ALL' ? selectedMapelFilter : null);
        if (!targetUjianId || !std.siswaId) {
            alert('Data ujian atau siswa tidak ditemukan.');
            return;
        }
        const key = `${targetUjianId}-${std.siswaId}`;
        if (finishingStudentKey === key) return;
        if (!window.confirm(`Selesaikan ujian untuk ${std.namaSiswa} (${std.namaMapel || 'Mapel'}) sekarang?\n\nJawaban yang sudah tersimpan akan langsung dikunci dan dinilai otomatis.`)) return;
        setFinishingStudentKey(key);
        try {
            const res = await axios.post(`/api/exam/ujian-mapel/${targetUjianId}/force-finish/${std.siswaId}`, {}, { headers });
            alert(res.data?.message || `Ujian ${std.namaSiswa} berhasil diselesaikan!`);
            await refreshMonitoringData(selectedEventId, selectedMapelFilter, exams, selectedDateFilter, true);
        } catch (err) {
            alert(err.response?.data?.message || 'Gagal menyelesaikan ujian siswa.');
        } finally {
            setFinishingStudentKey(null);
        }
    };

    const handleForceFinishAllForExam = async () => {
        if (selectedMapelFilter === 'ALL') {
            alert('Pilih satu mata pelajaran terlebih dahulu untuk menyelesaikan semua peserta yang sedang mengerjakan.');
            return;
        }
        if (finishingAll) return;
        const ongoingCount = filteredMonitoringList.filter(s => !s.isFinished && (s.isOnline || s.waktuMulai)).length;
        if (ongoingCount === 0) return;
        if (!window.confirm(`Selesaikan seluruh ${ongoingCount} peserta yang masih berstatus "Sedang Mengerjakan" pada mapel ini?\n\nSemua jawaban yang sudah masuk akan langsung dikunci dan dinilai.`)) return;
        setFinishingAll(true);
        try {
            const res = await axios.post(`/api/exam/ujian-mapel/${selectedMapelFilter}/force-finish-all`, {}, { headers });
            const finishedCount = res.data?.finishedCount ?? ongoingCount;
            alert(`Berhasil menyelesaikan ${finishedCount} peserta.`);
            await refreshMonitoringData(selectedEventId, selectedMapelFilter, exams, selectedDateFilter, true);
        } catch (err) {
            alert(err.response?.data?.message || 'Gagal menyelesaikan ujian secara massal.');
        } finally {
            setFinishingAll(false);
        }
    };

    const handleCopyToken = (tokenText, examId) => {
        if (!tokenText || tokenText === '---') return;
        navigator.clipboard.writeText(tokenText);
        setCopiedTokenId(examId);
        setTimeout(() => setCopiedTokenId(null), 2000);
    };

    // Save Proktor Assignments (Baik di awal maupun saat berjalan)
    const handleSaveProktors = async () => {
        if (!selectedEventId) return;
        setSavingProktor(true);
        try {
            // First try dedicated endpoint PUT /api/exam/event/{id}/proktors
            let success = false;
            try {
                await axios.put(`/api/exam/event/${selectedEventId}/proktors`, selectedProktorIds, { headers });
                success = true;
            } catch (e) {
                // Fallback to updating entire event
                const activeEv = events.find(ev => ev.id == selectedEventId);
                if (activeEv) {
                    await axios.put(`/api/exam/event/${selectedEventId}`, {
                        ...activeEv,
                        proktorIds: selectedProktorIds
                    }, { headers });
                    success = true;
                }
            }

            if (success) {
                alert('Penugasan Pengawas / Proktor berhasil diperbarui!');
                setIsProktorModalOpen(false);
                // Update local events state
                setEvents(prev => prev.map(ev => ev.id == selectedEventId ? { ...ev, proktorIds: selectedProktorIds } : ev));
            }
        } catch (err) {
            console.error('Failed to save proctors:', err);
            alert('Gagal menyimpan penugasan proktor.');
        } finally {
            setSavingProktor(false);
        }
    };

    const activeEventObj = events.find(e => e.id == selectedEventId);
    const isProktor = activeEventObj?.proktorIds?.includes(userProfileId);

    const availableDates = useMemo(() => {
        const set = new Set();
        exams.forEach(ex => {
            if (ex.waktuMulai) {
                set.add(String(ex.waktuMulai).slice(0, 10));
            }
        });
        return Array.from(set).sort();
    }, [exams]);

    const effectiveDateStr = selectedDateFilter === 'TODAY'
        ? getTodayLocalDateStr()
        : (selectedDateFilter === 'ALL' ? null : selectedDateFilter);

    const filteredExams = useMemo(() => {
        if (!effectiveDateStr) return exams;
        return exams.filter(ex => ex.waktuMulai && String(ex.waktuMulai).slice(0, 10) === effectiveDateStr);
    }, [exams, effectiveDateStr]);

    const dateFilteredMonitoringData = useMemo(() => {
        if (!effectiveDateStr) return monitoringData;
        const allowedExamIds = new Set(filteredExams.map(ex => ex.id));
        return monitoringData.filter(item => allowedExamIds.has(item.ujianId));
    }, [monitoringData, filteredExams, effectiveDateStr]);

    // List of unique classes extracted from monitoring data
    const availableClasses = useMemo(() => {
        const set = new Set();
        dateFilteredMonitoringData.forEach(item => {
            if (item.namaKelas && item.namaKelas !== 'Tanpa Kelas') {
                set.add(item.namaKelas);
            }
        });
        return Array.from(set).sort();
    }, [dateFilteredMonitoringData]);

    // Filtered Monitoring Data for Table
    const filteredMonitoringList = useMemo(() => {
        return dateFilteredMonitoringData.filter(item => {
            // Filter Kelas
            if (selectedKelasFilter !== 'ALL' && item.namaKelas !== selectedKelasFilter) {
                return false;
            }

            // Filter Status Ujian
            if (selectedStatusFilter !== 'ALL') {
                if (selectedStatusFilter === 'BELUM_MULAI') {
                    if (item.isFinished || item.isOnline || item.waktuMulai) return false;
                } else if (selectedStatusFilter === 'SEDANG_MENGERJAKAN') {
                    if (item.isFinished || (!item.isOnline && !item.waktuMulai)) return false;
                } else if (selectedStatusFilter === 'SELESAI') {
                    if (!item.isFinished) return false;
                }
            }

            // Search query (Nama / NISN)
            if (searchQuery.trim()) {
                const q = searchQuery.toLowerCase().trim();
                const matchName = item.namaSiswa?.toLowerCase().includes(q);
                const matchNisn = item.nisn?.toLowerCase().includes(q);
                if (!matchName && !matchNisn) return false;
            }

            return true;
        }).sort((a, b) => {
            const mCmp = (a.namaMapel || '').localeCompare(b.namaMapel || '');
            if (mCmp !== 0) return mCmp;
            const kCmp = (a.namaKelas || '').localeCompare(b.namaKelas || '');
            if (kCmp !== 0) return kCmp;
            return (a.namaSiswa || '').localeCompare(b.namaSiswa || '');
        });
    }, [dateFilteredMonitoringData, selectedKelasFilter, selectedStatusFilter, searchQuery]);

    // KPI Counters
    const kpiStats = useMemo(() => {
        let total = dateFilteredMonitoringData.length;
        let belumMulai = 0;
        let sedang = 0;
        let selesai = 0;
        let online = 0;

        dateFilteredMonitoringData.forEach(item => {
            if (item.isOnline) online++;
            if (item.isFinished) {
                selesai++;
            } else if (item.isOnline || item.waktuMulai) {
                sedang++;
            } else {
                belumMulai++;
            }
        });

        return { total, belumMulai, sedang, selesai, online };
    }, [dateFilteredMonitoringData]);

    // Filtered teachers for Proktor modal
    const filteredTeachers = useMemo(() => {
        if (!teacherSearch.trim()) return allTeachers;
        const q = teacherSearch.toLowerCase().trim();
        return allTeachers.filter(t =>
            t.namaLengkap?.toLowerCase().includes(q) ||
            t.email?.toLowerCase().includes(q) ||
            t.username?.toLowerCase().includes(q)
        );
    }, [allTeachers, teacherSearch]);

    // Names of assigned proctors for display in header
    const assignedProctorNames = useMemo(() => {
        if (!activeEventObj?.proktorIds || activeEventObj.proktorIds.length === 0) return 'Belum ada pengawas ditugaskan';
        const names = allTeachers
            .filter(t => activeEventObj.proktorIds.includes(t.profileId))
            .map(t => t.namaLengkap);
        return names.length > 0 ? names.join(', ') : `${activeEventObj.proktorIds.length} Pengawas Terdaftar`;
    }, [activeEventObj, allTeachers]);

    // Active token for selected mapel or first exam in current date filter
    const currentActiveExam = selectedMapelFilter !== 'ALL'
        ? exams.find(e => e.id == selectedMapelFilter)
        : (filteredExams[0] || exams[0]);

    useEffect(() => {
        kpiStatsRef.current = kpiStats;
        filteredExamsRef.current = filteredExams;
        dateFilteredMonitoringDataRef.current = dateFilteredMonitoringData;
        currentActiveExamRef.current = currentActiveExam;
        selectedMapelFilterRef.current = selectedMapelFilter;
    }, [kpiStats, filteredExams, dateFilteredMonitoringData, currentActiveExam, selectedMapelFilter]);

    const ensureAudioContext = () => {
        try {
            const AudioCtx = window.AudioContext || window.webkitAudioContext;
            if (!AudioCtx) return null;
            if (!audioCtxRef.current || audioCtxRef.current.state === 'closed') {
                audioCtxRef.current = new AudioCtx();
            }
            if (audioCtxRef.current.state === 'suspended') {
                audioCtxRef.current.resume().catch(() => {});
            }
            return audioCtxRef.current;
        } catch (e) {
            return null;
        }
    };

    const playAirportChime = () => {
        return new Promise((resolve) => {
            try {
                const ctx = ensureAudioContext();
                if (!ctx) {
                    resolve();
                    return;
                }
                const notes = [523.25, 659.25, 783.99, 1046.50]; // C5 - E5 - G5 - C6
                const step = 0.34;
                notes.forEach((freq, idx) => {
                    const start = ctx.currentTime + idx * step;
                    const osc = ctx.createOscillator();
                    const oscHarm = ctx.createOscillator();
                    const gain = ctx.createGain();

                    osc.type = 'sine';
                    osc.frequency.setValueAtTime(freq, start);
                    oscHarm.type = 'triangle';
                    oscHarm.frequency.setValueAtTime(freq * 2, start);

                    gain.gain.setValueAtTime(0.0001, start);
                    gain.gain.exponentialRampToValueAtTime(0.22, start + 0.03);
                    gain.gain.exponentialRampToValueAtTime(0.0001, start + 1.15);

                    const harmGain = ctx.createGain();
                    harmGain.gain.setValueAtTime(0.03, start);
                    harmGain.gain.exponentialRampToValueAtTime(0.0001, start + 0.5);

                    osc.connect(gain);
                    oscHarm.connect(harmGain);
                    harmGain.connect(gain);
                    gain.connect(ctx.destination);

                    osc.start(start);
                    oscHarm.start(start);
                    osc.stop(start + 1.2);
                    oscHarm.stop(start + 0.55);
                });
                setTimeout(() => {
                    resolve();
                }, 2000);
            } catch (e) {
                resolve();
            }
        });
    };

    const playBufferOnAudioCtx = async (arrayBuffer) => {
        const ctx = ensureAudioContext();
        if (!ctx) throw new Error('No AudioContext');
        if (ctx.state === 'suspended') {
            await ctx.resume();
        }
        const decoded = await ctx.decodeAudioData(arrayBuffer.slice(0));
        await new Promise((resolve) => {
            const source = ctx.createBufferSource();
            source.buffer = decoded;
            source.connect(ctx.destination);
            source.onended = resolve;
            source.start(0);
        });
    };

    const speakAnnouncement = async (text) => {
        await playAirportChime();

        try {
            if ('speechSynthesis' in window) {
                const voices = window.speechSynthesis.getVoices() || [];
                const idVoice = voices.find(v => (v.lang || '').toLowerCase().startsWith('id'));
                if (idVoice) {
                    window.speechSynthesis.cancel();
                    const utter = new SpeechSynthesisUtterance(text);
                    utter.voice = idVoice;
                    utter.lang = 'id-ID';
                    utter.rate = 0.95;
                    window.speechSynthesis.speak(utter);
                    return;
                }
            }
        } catch (e) {
            console.warn('speechSynthesis error, falling back to server TTS', e);
        }

        // Fallback TTS dari server lewat AudioContext (lolos autoplay block di Firefox & Chromium Raspberry Pi)
        try {
            const chunks = text.split(/(?<=[.])\s+/).map(s => s.trim()).filter(Boolean);
            for (const chunk of chunks) {
                const resp = await axios.get(`/api/tts/speak?text=${encodeURIComponent(chunk)}`, {
                    headers,
                    responseType: 'arraybuffer'
                });
                try {
                    await playBufferOnAudioCtx(resp.data);
                } catch (ctxErr) {
                    const blobUrl = URL.createObjectURL(new Blob([resp.data], { type: 'audio/mpeg' }));
                    await new Promise((resolve) => {
                        const audio = new Audio(blobUrl);
                        audio.onended = () => { URL.revokeObjectURL(blobUrl); resolve(); };
                        audio.onerror = () => { URL.revokeObjectURL(blobUrl); resolve(); };
                        audio.play().catch(() => { URL.revokeObjectURL(blobUrl); resolve(); });
                    });
                }
            }
        } catch (e) {
            if ('speechSynthesis' in window) {
                window.speechSynthesis.cancel();
                const utter = new SpeechSynthesisUtterance(text);
                utter.lang = 'id-ID';
                window.speechSynthesis.speak(utter);
            }
        }
    };

    const parseWibMs = (val) => {
        if (!val) return NaN;
        const s = String(val).trim();
        if (/([Zz]|[+-]\d{2}:\d{2})$/.test(s)) return new Date(s).getTime();
        return new Date(s + '+07:00').getTime();
    };

    const getActiveExamsSnapshot = (nowMs = Date.now()) => {
        const mapelFilter = selectedMapelFilterRef.current;
        const candidates = (mapelFilter !== 'ALL' && currentActiveExamRef.current)
            ? [currentActiveExamRef.current]
            : (filteredExamsRef.current || []);

        const active = candidates.filter(ex => {
            if (!ex || ex.statusAktif === false) return false;
            const startMs = parseWibMs(ex.waktuMulai);
            const endMs = parseWibMs(ex.waktuSelesai);
            if (isNaN(startMs) || isNaN(endMs)) return false;
            return nowMs >= startMs && nowMs <= endMs;
        });

        const hasUpcoming = candidates.some(ex => {
            if (!ex || ex.statusAktif === false) return false;
            const startMs = parseWibMs(ex.waktuMulai);
            return !isNaN(startMs) && startMs > nowMs;
        });

        return { active, hasUpcoming };
    };

    const buildAnnouncementText = (isManualTest = false) => {
        const nowMs = Date.now();
        const { active } = getActiveExamsSnapshot(nowMs);

        if (active.length === 0) {
            if (isManualTest) {
                return 'Saat ini tidak ada mata pelajaran ujian yang sedang berlangsung. Sistem Ujian Baknus klas, adalah bagian dari Sistem Terintegrasi baknus aidi.';
            }
            return null;
        }

        const activeIds = new Set(active.map(e => e.id));
        const rows = (dateFilteredMonitoringDataRef.current || []).filter(item => activeIds.has(item.ujianId));

        let sedangCount = 0;
        let onlineCount = 0;
        rows.forEach(item => {
            if (!item.isFinished && (item.isOnline || item.waktuMulai)) {
                sedangCount++;
                if (item.isOnline) {
                    onlineCount++;
                }
            }
        });
        const offlineCount = Math.max(0, sedangCount - onlineCount);

        const endTimes = active.map(e => parseWibMs(e.waktuSelesai)).filter(t => !isNaN(t));
        const minRemainingMs = endTimes.length > 0 ? Math.min(...endTimes.map(t => t - nowMs)) : null;
        const remainingMinutes = minRemainingMs !== null ? Math.ceil(minRemainingMs / 60000) : null;

        const mapelLabel = active.map(e => e.namaMapel).filter(Boolean).join(', ') || 'Ujian';
        const timePrefix = (remainingMinutes !== null && remainingMinutes > 0 && remainingMinutes <= 10)
            ? `Sisa waktu ujian ${remainingMinutes} menit. `
            : '';
        const offlinePart = offlineCount > 0
            ? ` Terdapat ${offlineCount} orang siswa yang offline, mohon panitia untuk memantaunya.`
            : '';

        return `${timePrefix}Mata Pelajaran ${mapelLabel}, Siswa yang sedang mengerjakan berjumlah ${sedangCount} orang.${offlinePart} Sistem Ujian Baknus klas, adalah bagian dari Sistem Terintegrasi baknus aidi.`;
    };

    useEffect(() => {
        if (!voiceEnabled) {
            if ('speechSynthesis' in window) {
                window.speechSynthesis.cancel();
            }
            if (wakeLockRef.current) {
                wakeLockRef.current.release().catch(() => {});
                wakeLockRef.current = null;
            }
            lastSpokenAtRef.current = 0;
            return;
        }

        // Cegah layar sleep selama pengumuman suara aktif (jika browser mendukung Wake Lock)
        if ('wakeLock' in navigator) {
            navigator.wakeLock.request('screen').then(wl => { wakeLockRef.current = wl; }).catch(() => {});
        }

        // Putar langsung saat diaktifkan jika ada ujian aktif
        const initialText = buildAnnouncementText(true);
        if (initialText) {
            speakAnnouncement(initialText);
            lastSpokenAtRef.current = Date.now();
        }

        // Loop cek tiap 15 detik: hanya bacakan ujian yang masih aktif; 10 menit terakhir otomatis jadi tiap 1 menit
        const timer = setInterval(() => {
            const nowMs = Date.now();
            const { active, hasUpcoming } = getActiveExamsSnapshot(nowMs);

            if (active.length === 0) {
                if (!hasUpcoming) {
                    speakAnnouncement('Perhatian, waktu ujian telah berakhir. Pengumuman suara otomatis dimatikan. Sistem Ujian Baknus klas, adalah bagian dari Sistem Terintegrasi baknus aidi.');
                    setVoiceEnabled(false);
                }
                return;
            }

            const endTimes = active.map(e => parseWibMs(e.waktuSelesai)).filter(t => !isNaN(t));
            const minRemainingMs = endTimes.length > 0 ? Math.min(...endTimes.map(t => t - nowMs)) : null;
            const isFinalTenMins = minRemainingMs !== null && minRemainingMs <= 10 * 60 * 1000;
            const targetIntervalMs = isFinalTenMins
                ? 60 * 1000
                : Math.max(1, Number(voiceIntervalMinutes) || 5) * 60 * 1000;

            if (nowMs - lastSpokenAtRef.current >= targetIntervalMs) {
                const msg = buildAnnouncementText(false);
                if (msg) {
                    speakAnnouncement(msg);
                    lastSpokenAtRef.current = nowMs;
                }
            }
        }, 15000);

        return () => {
            clearInterval(timer);
            if (wakeLockRef.current) {
                wakeLockRef.current.release().catch(() => {});
                wakeLockRef.current = null;
            }
        };
    }, [voiceEnabled, voiceIntervalMinutes]);

    return (
        <div className="security-token animate-fade-in">
            {/* PAGE HEADER */}
            <div className="page-header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: '16px', marginBottom: '24px' }}>
                <div>
                    <h1 style={{ margin: 0, fontSize: '1.8rem', fontWeight: 800, color: '#0f172a', display: 'flex', alignItems: 'center', gap: '10px' }}>
                        <ShieldCheck size={32} color="#2563eb" /> Dashboard Pengawasan Ujian & Proktor
                    </h1>
                    <p style={{ margin: '6px 0 0 0', color: '#64748b', fontSize: '0.95rem' }}>
                        Pemantauan langsung peserta ujian real-time, filter mata pelajaran & kelas, serta manajemen token & pengawas.
                    </p>
                    <div style={{ marginTop: '8px', fontSize: '0.85rem', color: '#475569', display: 'flex', alignItems: 'center', gap: '6px' }}>
                        <Users size={15} color="#2563eb" />
                        <span><strong>Pengawas / Proktor:</strong> {assignedProctorNames}</span>
                    </div>
                </div>

                <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                    {(userRole === 'ADMIN' || userRole === 'TU' || isProktor || user.isCoAdmin) && (
                        <button
                            className="btn-action-proktor"
                            onClick={() => {
                                setSelectedProktorIds(activeEventObj?.proktorIds || []);
                                setIsProktorModalOpen(true);
                            }}
                            title="Tugaskan Pengawas / Proktor kapan saja (di awal atau saat ujian berjalan)"
                        >
                            <Users size={16} /> Kelola Pengawas / Proktor
                        </button>
                    )}

                    <button
                        className={`btn-autorefresh ${autoRefresh ? 'active' : ''}`}
                        onClick={() => setAutoRefresh(!autoRefresh)}
                        title={autoRefresh ? 'Auto refresh aktif (tiap 15 dtk)' : 'Auto refresh nonaktif'}
                    >
                        <Activity size={16} className={autoRefresh ? 'pulse-icon' : ''} />
                        <span>{autoRefresh ? 'Live 15s' : 'Auto Off'}</span>
                    </button>

                    <div style={{ display: 'inline-flex', alignItems: 'center', gap: '4px', background: voiceEnabled ? '#dcfce7' : '#f1f5f9', padding: '4px 6px', borderRadius: '10px', border: `1px solid ${voiceEnabled ? '#86efac' : '#cbd5e1'}` }}>
                        <button
                            type="button"
                            onClick={() => {
                                ensureAudioContext();
                                setVoiceEnabled(!voiceEnabled);
                            }}
                            style={{
                                display: 'inline-flex', alignItems: 'center', gap: '6px',
                                padding: '6px 10px', borderRadius: '8px', border: 'none', cursor: 'pointer',
                                fontWeight: 700, fontSize: '0.82rem',
                                background: voiceEnabled ? '#16a34a' : '#64748b', color: '#fff'
                            }}
                            title="Aktifkan pengumuman suara otomatis (normal sesuai interval, otomatis tiap 1 menit di 10 menit terakhir)"
                        >
                            {voiceEnabled ? <Volume2 size={15} /> : <VolumeX size={15} />}
                            <span>{voiceEnabled ? `Suara ${voiceIntervalMinutes}m→1m: ON` : 'Suara: OFF'}</span>
                        </button>
                        <select
                            value={voiceIntervalMinutes}
                            onChange={(e) => setVoiceIntervalMinutes(Number(e.target.value))}
                            style={{ padding: '5px 4px', borderRadius: '6px', border: '1px solid #cbd5e1', fontSize: '0.78rem', fontWeight: 600, background: '#fff' }}
                            title="Interval pengumuman suara"
                        >
                            <option value={1}>1 mnt</option>
                            <option value={3}>3 mnt</option>
                            <option value={5}>5 mnt</option>
                            <option value={10}>10 mnt</option>
                        </select>
                        <button
                            type="button"
                            onClick={() => {
                                ensureAudioContext();
                                speakAnnouncement(buildAnnouncementText(true));
                            }}
                            style={{
                                padding: '6px 8px', borderRadius: '6px', border: '1px solid #cbd5e1',
                                background: '#fff', color: '#334155', fontSize: '0.76rem', fontWeight: 700, cursor: 'pointer'
                            }}
                            title="Tes putar suara sekarang"
                        >
                            Tes
                        </button>
                    </div>

                    <button
                        className="btn-refresh-manual"
                        onClick={() => refreshMonitoringData()}
                        disabled={loadingMonitoring}
                        title="Perbarui data sekarang"
                    >
                        <RefreshCw size={16} className={loadingMonitoring ? 'spin-icon' : ''} />
                        <span>Refresh</span>
                    </button>
                </div>
            </div>

            {/* KPI STAT CARDS */}
            <div className="kpi-grid">
                <div className="kpi-card">
                    <div className="kpi-icon" style={{ background: '#eff6ff', color: '#2563eb' }}>
                        <Users size={22} />
                    </div>
                    <div className="kpi-data">
                        <div className="kpi-val">{kpiStats.total}</div>
                        <div className="kpi-label">Total Siswa Terdaftar</div>
                    </div>
                </div>

                <div className="kpi-card">
                    <div className="kpi-icon" style={{ background: '#fffbeb', color: '#d97706' }}>
                        <Clock size={22} />
                    </div>
                    <div className="kpi-data">
                        <div className="kpi-val" style={{ color: '#d97706' }}>{kpiStats.belumMulai}</div>
                        <div className="kpi-label">Belum Ujian / Masuk</div>
                    </div>
                </div>

                <div className="kpi-card">
                    <div className="kpi-icon" style={{ background: '#f0fdf4', color: '#16a34a' }}>
                        <Activity size={22} className="pulse-icon" />
                    </div>
                    <div className="kpi-data">
                        <div className="kpi-val" style={{ color: '#16a34a' }}>{kpiStats.sedang}</div>
                        <div className="kpi-label">Sedang Mengerjakan ({kpiStats.online} Online)</div>
                    </div>
                </div>

                <div className="kpi-card">
                    <div className="kpi-icon" style={{ background: '#f1f5f9', color: '#3b82f6' }}>
                        <CheckCircle2 size={22} />
                    </div>
                    <div className="kpi-data">
                        <div className="kpi-val" style={{ color: '#2563eb' }}>{kpiStats.selesai}</div>
                        <div className="kpi-label">Sudah Selesai Ujian</div>
                    </div>
                </div>

                {currentActiveExam && (
                    <div className="kpi-card token-card" style={{ background: 'linear-gradient(135deg, #1e293b, #0f172a)', color: 'white' }}>
                        <div style={{ flex: 1 }}>
                            <div style={{ fontSize: '0.75rem', color: '#94a3b8', textTransform: 'uppercase', letterSpacing: '0.5px' }}>
                                Token: {currentActiveExam.namaMapel}
                            </div>
                            <div style={{ fontSize: '1.4rem', fontWeight: 900, fontFamily: 'monospace', letterSpacing: '2px', color: '#fbbf24', marginTop: '2px' }}>
                                {currentActiveExam.token || '---'}
                            </div>
                        </div>
                        <div style={{ display: 'flex', gap: '6px' }}>
                            <button
                                onClick={() => handleCopyToken(currentActiveExam.token, currentActiveExam.id)}
                                style={{ background: '#334155', border: 'none', color: 'white', padding: '8px', borderRadius: '8px', cursor: 'pointer' }}
                                title="Salin Token"
                            >
                                {copiedTokenId === currentActiveExam.id ? <Check size={16} color="#22c55e" /> : <Copy size={16} />}
                            </button>
                            <button
                                onClick={() => handleManualToken(currentActiveExam.id, currentActiveExam.token)}
                                style={{ background: '#f59e0b', border: 'none', color: 'white', padding: '8px', borderRadius: '8px', cursor: 'pointer' }}
                                title="Ubah Token Manual"
                            >
                                <Edit3 size={16} />
                            </button>
                            <button
                                onClick={() => handleRefreshToken(currentActiveExam.id)}
                                style={{ background: '#3b82f6', border: 'none', color: 'white', padding: '8px', borderRadius: '8px', cursor: 'pointer' }}
                                title="Acak Token Baru"
                            >
                                <RefreshCw size={16} />
                            </button>
                        </div>
                    </div>
                )}
            </div>

            {/* MAIN FILTER BAR (FILTER UTAMA: MAPEL, KELAS, STATUS, SEARCH) */}
            <div className="card filter-card" style={{ marginBottom: '20px', padding: '18px 24px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '14px', color: '#0f172a', fontWeight: 700, fontSize: '0.95rem' }}>
                    <Filter size={18} color="#2563eb" /> Filter Pengawasan & Pencarian
                </div>

                <div className="filters-row" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: '12px', alignItems: 'center' }}>
                    {/* 1. Filter Event */}
                    <div>
                        <label style={{ display: 'block', fontSize: '0.75rem', fontWeight: 700, color: '#64748b', marginBottom: '4px', textTransform: 'uppercase' }}>Event Ujian</label>
                        <select className="styled-select" value={selectedEventId} onChange={handleEventChange}>
                            {events.map(ev => (
                                <option key={ev.id} value={ev.id}>
                                    {ev.namaEvent} ({ev.semester} - {ev.tahunAjaran})
                                </option>
                            ))}
                        </select>
                    </div>

                    {/* 1b. Filter Tanggal Ujian */}
                    <div>
                        <label style={{ display: 'block', fontSize: '0.75rem', fontWeight: 700, color: '#64748b', marginBottom: '4px', textTransform: 'uppercase' }}>Tanggal Ujian</label>
                        <select className="styled-select" value={selectedDateFilter} onChange={handleDateFilterChange}>
                            <option value="TODAY">Hari Ini ({new Date().toLocaleDateString('id-ID', { day: '2-digit', month: 'short', year: 'numeric' })})</option>
                            <option value="ALL">-- Semua Tanggal --</option>
                            {availableDates.map(dt => (
                                <option key={dt} value={dt}>
                                    {new Date(`${dt}T00:00:00`).toLocaleDateString('id-ID', { weekday: 'short', day: '2-digit', month: 'short', year: 'numeric' })}
                                </option>
                            ))}
                        </select>
                    </div>

                    {/* 2. Filter Mata Pelajaran (Filter Utama) */}
                    <div>
                        <label style={{ display: 'block', fontSize: '0.75rem', fontWeight: 700, color: '#64748b', marginBottom: '4px', textTransform: 'uppercase' }}>Mata Pelajaran (Filter Utama)</label>
                        <select className="styled-select" value={selectedMapelFilter} onChange={handleMapelFilterChange}>
                            <option value="ALL">-- Semua Mata Pelajaran --</option>
                            {filteredExams.map(ex => (
                                <option key={ex.id} value={ex.id}>
                                    {ex.namaMapel} ({ex.namaGuru})
                                </option>
                            ))}
                        </select>
                    </div>

                    {/* 3. Filter Kelas */}
                    <div>
                        <label style={{ display: 'block', fontSize: '0.75rem', fontWeight: 700, color: '#64748b', marginBottom: '4px', textTransform: 'uppercase' }}>Filter Kelas</label>
                        <select className="styled-select" value={selectedKelasFilter} onChange={(e) => setSelectedKelasFilter(e.target.value)}>
                            <option value="ALL">-- Semua Kelas --</option>
                            {availableClasses.map(cls => (
                                <option key={cls} value={cls}>{cls}</option>
                            ))}
                        </select>
                    </div>

                    {/* 4. Filter Status Ujian */}
                    <div>
                        <label style={{ display: 'block', fontSize: '0.75rem', fontWeight: 700, color: '#64748b', marginBottom: '4px', textTransform: 'uppercase' }}>Status Pengerjaan</label>
                        <select className="styled-select" value={selectedStatusFilter} onChange={(e) => setSelectedStatusFilter(e.target.value)}>
                            <option value="ALL">-- Semua Status --</option>
                            <option value="BELUM_MULAI">Belum Ujian / Masuk</option>
                            <option value="SEDANG_MENGERJAKAN">Sedang Mengerjakan</option>
                            <option value="SELESAI">Sudah Selesai</option>
                        </select>
                    </div>

                    {/* 5. Search Bar */}
                    <div>
                        <label style={{ display: 'block', fontSize: '0.75rem', fontWeight: 700, color: '#64748b', marginBottom: '4px', textTransform: 'uppercase' }}>Cari Nama / NISN</label>
                        <div style={{ position: 'relative' }}>
                            <Search size={16} color="#94a3b8" style={{ position: 'absolute', left: '12px', top: '50%', transform: 'translateY(-50%)' }} />
                            <input
                                type="text"
                                className="styled-input"
                                placeholder="Ketik nama atau NIS..."
                                value={searchQuery}
                                onChange={(e) => setSearchQuery(e.target.value)}
                                style={{ paddingLeft: '36px' }}
                            />
                        </div>
                    </div>
                </div>
            </div>

            {/* LIVE SCHEDULE / EXAM TIME BAR */}
            {filteredExams.length > 0 && (
                <div className="card" style={{ marginBottom: '16px', padding: '14px 20px' }}>
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '8px', marginBottom: '10px' }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '8px', fontWeight: 700, fontSize: '0.9rem', color: '#0f172a' }}>
                            <Clock size={16} color="#2563eb" /> Waktu Ujian Berlangsung (Real-Time)
                        </div>
                        <div style={{ fontSize: '0.8rem', fontWeight: 600, color: '#64748b' }}>
                            Jam Server/Lokal: {new Date(nowTick).toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit', second: '2-digit' })} WIB
                        </div>
                    </div>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(260px, 1fr))', gap: '10px' }}>
                        {filteredExams.map(ex => {
                            const startMs = ex.waktuMulai ? new Date(ex.waktuMulai).getTime() : null;
                            const endMs = ex.waktuSelesai ? new Date(ex.waktuSelesai).getTime() : null;
                            let stateLabel = 'Jadwal Belum Diatur';
                            let stateColor = '#64748b';
                            let stateBg = '#f8fafc';
                            let stateBorder = '#e2e8f0';

                            if (startMs && endMs) {
                                if (nowTick < startMs) {
                                    const diff = Math.floor((startMs - nowTick) / 1000);
                                    stateLabel = `Mulai dalam ${formatDurationHMS(diff)}`;
                                    stateColor = '#d97706';
                                    stateBg = '#fffbeb';
                                    stateBorder = '#fde68a';
                                } else if (nowTick >= startMs && nowTick <= endMs) {
                                    const rem = Math.floor((endMs - nowTick) / 1000);
                                    const elap = Math.floor((nowTick - startMs) / 1000);
                                    stateLabel = `Berlangsung • Berjalan ${formatDurationHMS(elap)} • Sisa ${formatDurationHMS(rem)}`;
                                    stateColor = '#15803d';
                                    stateBg = '#f0fdf4';
                                    stateBorder = '#bbf7d0';
                                } else {
                                    const sStr = new Date(startMs).toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit' });
                                    const eStr = new Date(endMs).toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit' });
                                    stateLabel = `Selesai (${sStr} - ${eStr} WIB)`;
                                    stateColor = '#2563eb';
                                    stateBg = '#eff6ff';
                                    stateBorder = '#bfdbfe';
                                }
                            }

                            return (
                                <div key={ex.id} style={{ padding: '10px 14px', borderRadius: '10px', background: stateBg, border: `1px solid ${stateBorder}` }}>
                                    <div style={{ fontWeight: 700, fontSize: '0.85rem', color: '#0f172a', marginBottom: '4px' }}>{ex.namaMapel}</div>
                                    <div style={{ fontSize: '0.78rem', fontWeight: 700, color: stateColor }}>{stateLabel}</div>
                                </div>
                            );
                        })}
                    </div>
                </div>
            )}

            {/* TAB SWITCHER */}
            <div style={{ display: 'flex', gap: '8px', marginBottom: '16px' }}>
                <button
                    onClick={() => setActiveTab('monitoring')}
                    className={`tab-btn ${activeTab === 'monitoring' ? 'active' : ''}`}
                >
                    <List size={18} /> Tabel Pengawasan Siswa ({filteredMonitoringList.length})
                </button>
                <button
                    onClick={() => setActiveTab('token_list')}
                    className={`tab-btn ${activeTab === 'token_list' ? 'active' : ''}`}
                >
                    <Key size={18} /> Daftar Jadwal & Token Mapel ({filteredExams.length})
                </button>
            </div>

            {/* TAB 1: TABEL PENGAWASAN PESERTA REAL-TIME */}
            {activeTab === 'monitoring' && (
                <div className="card table-card" style={{ padding: 0 }}>
                    <div style={{ padding: '16px 24px', borderBottom: '1px solid #f1f5f9', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '10px' }}>
                        <div style={{ fontWeight: 700, color: '#0f172a', fontSize: '1rem', display: 'flex', alignItems: 'center', gap: '8px' }}>
                            <Activity size={18} color="#16a34a" /> Data Pemantauan Peserta
                            <span style={{ fontSize: '0.8rem', color: '#64748b', fontWeight: 500 }}>
                                (Terakhir diperbarui: {lastUpdated.toLocaleTimeString('id-ID')})
                            </span>
                        </div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
                            {selectedMapelFilter !== 'ALL' && filteredMonitoringList.some(s => !s.isFinished && (s.isOnline || s.waktuMulai)) && (
                                <button
                                    type="button"
                                    onClick={handleForceFinishAllForExam}
                                    disabled={finishingAll}
                                    style={{
                                        background: '#ecfdf5',
                                        color: '#047857',
                                        border: '1px solid #a7f3d0',
                                        padding: '6px 12px',
                                        borderRadius: '8px',
                                        fontSize: '0.8rem',
                                        fontWeight: 700,
                                        cursor: finishingAll ? 'wait' : 'pointer',
                                        opacity: finishingAll ? 0.65 : 1,
                                        display: 'inline-flex',
                                        alignItems: 'center',
                                        gap: '6px'
                                    }}
                                    title="Paksa selesaikan semua siswa yang belum klik Finish pada mapel ini"
                                >
                                    <CheckCircle2 size={14} /> {finishingAll ? 'Menyelesaikan...' : 'Selesaikan Semua (Sedang)'}
                                </button>
                            )}
                            <div style={{ fontSize: '0.85rem', color: '#475569' }}>
                                Menampilkan <strong>{filteredMonitoringList.length}</strong> dari <strong>{dateFilteredMonitoringData.length}</strong> peserta
                            </div>
                        </div>
                    </div>

                    <div className="table-responsive">
                        <table className="monitor-table">
                            <thead>
                                <tr>
                                    <th style={{ width: '50px', textAlign: 'center' }}>No</th>
                                    <th>NISN</th>
                                    <th>Nama Siswa</th>
                                    <th>Kelas</th>
                                    <th>Mata Pelajaran</th>
                                    <th>Status Ujian</th>
                                    <th>Waktu Masuk & Selesai</th>
                                    <th>Waktu Ujian (Real-Time / Durasi)</th>
                                    <th>Sesi Perangkat</th>
                                    <th style={{ textAlign: 'center' }}>Aksi Pengawas</th>
                                </tr>
                            </thead>
                            <tbody>
                                {loadingMonitoring && monitoringData.length === 0 ? (
                                    <tr>
                                        <td colSpan="10" style={{ padding: '40px', textAlign: 'center', color: '#64748b' }}>
                                            <RefreshCw size={24} className="spin-icon" style={{ margin: '0 auto 8px auto', display: 'block' }} />
                                            Memuat data pemantauan peserta...
                                        </td>
                                    </tr>
                                ) : filteredMonitoringList.length === 0 ? (
                                    <tr>
                                        <td colSpan="10" style={{ padding: '40px', textAlign: 'center', color: '#94a3b8' }}>
                                            Tidak ada peserta yang cocok dengan filter yang dipilih.
                                        </td>
                                    </tr>
                                ) : (
                                    filteredMonitoringList.map((std, idx) => {
                                        const isFinished = std.isFinished;
                                        const isOngoing = !isFinished && (std.isOnline || std.waktuMulai);
                                        const isBelum = !isFinished && !isOngoing;

                                        let statusBadgeClass = 'badge-belum';
                                        let statusBadgeText = 'Belum Ujian';
                                        if (isFinished) {
                                            statusBadgeClass = 'badge-selesai';
                                            statusBadgeText = 'Selesai';
                                        } else if (isOngoing) {
                                            statusBadgeClass = 'badge-ongoing';
                                            statusBadgeText = 'Sedang Mengerjakan';
                                        }

                                        let timeString = '-';
                                        if (std.waktuMulai) {
                                            const start = new Date(std.waktuMulai).toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
                                            const end = std.waktuSelesai
                                                ? new Date(std.waktuSelesai).toLocaleTimeString('id-ID', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
                                                : '...';
                                            timeString = `${start} - ${end}`;
                                        }

                                        let sisaWaktuStr = '-';
                                        let durasiBerjalanStr = null;
                                        let sisaColor = '#64748b';
                                        const elapsedSinceFetch = Math.max(0, Math.floor((nowTick - monitoringFetchedAt) / 1000));

                                        if (isFinished) {
                                            if (std.waktuMulai && std.waktuSelesai) {
                                                const diffSec = Math.max(0, Math.floor((new Date(std.waktuSelesai).getTime() - new Date(std.waktuMulai).getTime()) / 1000));
                                                sisaWaktuStr = `Durasi: ${formatDurationHMS(diffSec)}`;
                                            } else {
                                                sisaWaktuStr = 'Tuntas';
                                            }
                                            sisaColor = '#2563eb';
                                        } else if (isOngoing) {
                                            if (std.sisaWaktuDetik !== null && std.sisaWaktuDetik !== undefined) {
                                                const liveRemaining = Math.max(0, std.sisaWaktuDetik - elapsedSinceFetch);
                                                sisaWaktuStr = liveRemaining === 0 ? 'Waktu Habis (0m 0s)' : `Sisa: ${formatDurationHMS(liveRemaining)}`;
                                                sisaColor = liveRemaining <= 300 ? '#dc2626' : '#16a34a';
                                            } else {
                                                sisaWaktuStr = 'Berlangsung';
                                                sisaColor = '#16a34a';
                                            }
                                            if (std.waktuMulai) {
                                                const liveElapsed = Math.max(0, Math.floor((nowTick - new Date(std.waktuMulai).getTime()) / 1000));
                                                durasiBerjalanStr = `Berjalan: ${formatDurationHMS(liveElapsed)}`;
                                            }
                                        }

                                        return (
                                            <tr key={`${std.siswaId}-${std.ujianId || idx}`} className={isOngoing ? 'row-ongoing' : ''}>
                                                <td style={{ textAlign: 'center', color: '#64748b' }}>{idx + 1}</td>
                                                <td><span style={{ fontFamily: 'monospace', fontWeight: 600 }}>{std.nisn || '-'}</span></td>
                                                <td>
                                                    <div style={{ fontWeight: 700, color: '#0f172a' }}>{std.namaSiswa}</div>
                                                </td>
                                                <td>
                                                    <span className="badge-kelas">{std.namaKelas || 'Tanpa Kelas'}</span>
                                                </td>
                                                <td>
                                                    <span style={{ fontWeight: 600, color: '#334155' }}>{std.namaMapel || '-'}</span>
                                                </td>
                                                <td>
                                                    <span className={`status-pill ${statusBadgeClass}`}>
                                                        {isFinished && <CheckCircle2 size={12} />}
                                                        {isOngoing && <Activity size={12} className="pulse-icon" />}
                                                        {isBelum && <Clock size={12} />}
                                                        {statusBadgeText}
                                                    </span>
                                                </td>
                                                <td style={{ fontSize: '0.85rem', color: '#475569' }}>
                                                    {timeString}
                                                </td>
                                                <td style={{ fontSize: '0.85rem', fontWeight: 700, color: sisaColor }}>
                                                    <div>{sisaWaktuStr}</div>
                                                    {durasiBerjalanStr && (
                                                        <div style={{ fontSize: '0.75rem', fontWeight: 600, color: '#64748b', marginTop: '2px' }}>
                                                            {durasiBerjalanStr}
                                                        </div>
                                                    )}
                                                    {isFinished && std.waktuMulai && std.waktuSelesai && (
                                                        <div style={{ fontSize: '0.72rem', fontWeight: 600, color: '#16a34a', marginTop: '2px' }}>
                                                            Tuntas
                                                        </div>
                                                    )}
                                                </td>
                                                <td>
                                                    {std.isOnline ? (
                                                        <button
                                                            type="button"
                                                            onClick={() => setDeviceInfoModal(std)}
                                                            style={{
                                                                display: 'inline-flex',
                                                                alignItems: 'center',
                                                                gap: '6px',
                                                                fontSize: '0.8rem',
                                                                fontWeight: 700,
                                                                color: '#15803d',
                                                                background: '#dcfce7',
                                                                border: '1px solid #86efac',
                                                                padding: '4px 10px',
                                                                borderRadius: '999px',
                                                                cursor: 'pointer'
                                                            }}
                                                            title="Klik untuk melihat IP Address, OS, dan Browser siswa"
                                                        >
                                                            <span style={{ width: '8px', height: '8px', borderRadius: '50%', background: '#22c55e' }}></span>
                                                            Online
                                                        </button>
                                                    ) : (
                                                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', fontSize: '0.8rem', fontWeight: 600, color: '#94a3b8' }}>
                                                            <span style={{ width: '8px', height: '8px', borderRadius: '50%', background: '#cbd5e1' }}></span>
                                                            Offline
                                                        </span>
                                                    )}
                                                </td>
                                                <td style={{ textAlign: 'center' }}>
                                                    <div style={{ display: 'flex', gap: '6px', justifyContent: 'center', flexWrap: 'wrap' }}>
                                                        <button
                                                            onClick={() => handleResetPeserta(std.nisn, std.namaSiswa, std.ujianId)}
                                                            disabled={isFinished}
                                                            className="btn-reset-session"
                                                            style={isFinished ? {
                                                                opacity: 0.45,
                                                                cursor: 'not-allowed',
                                                                background: '#f1f5f9',
                                                                color: '#94a3b8',
                                                                borderColor: '#cbd5e1'
                                                            } : undefined}
                                                            title={isFinished ? 'Siswa sudah tuntas/selesai ujian' : 'Gunakan jika siswa terkendala perangkat atau browser tertutup'}
                                                        >
                                                            Reset Login
                                                        </button>
                                                        {!isFinished && isOngoing && (() => {
                                                            const targetUjianId = std.ujianId || (selectedMapelFilter !== 'ALL' ? selectedMapelFilter : null);
                                                            const isFinishingThis = finishingStudentKey === `${targetUjianId}-${std.siswaId}`;
                                                            return (
                                                                <button
                                                                    type="button"
                                                                    onClick={() => handleForceFinishStudent(std)}
                                                                    disabled={isFinishingThis}
                                                                    style={{
                                                                        background: '#ecfdf5',
                                                                        color: '#047857',
                                                                        border: '1px solid #a7f3d0',
                                                                        padding: '5px 10px',
                                                                        borderRadius: '6px',
                                                                        fontSize: '0.75rem',
                                                                        fontWeight: 700,
                                                                        cursor: isFinishingThis ? 'wait' : 'pointer',
                                                                        opacity: isFinishingThis ? 0.65 : 1,
                                                                        display: 'inline-flex',
                                                                        alignItems: 'center',
                                                                        gap: '4px'
                                                                    }}
                                                                    title="Selesaikan ujian siswa ini dan nilai jawabannya sekarang"
                                                                >
                                                                    <CheckCircle2 size={12} /> {isFinishingThis ? 'Menyelesaikan...' : 'Selesaikan'}
                                                                </button>
                                                            );
                                                        })()}
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })
                                )}
                            </tbody>
                        </table>
                    </div>
                </div>
            )}

            {/* TAB 2: DAFTAR JADWAL & TOKEN MAPEL */}
            {activeTab === 'token_list' && (
                <div className="card table-card" style={{ padding: 0 }}>
                    <div style={{ padding: '16px 24px', borderBottom: '1px solid #f1f5f9', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '12px' }}>
                        <h3 style={{ margin: 0, fontSize: '1.05rem', color: '#0f172a' }}>Daftar Token & Jadwal Ujian Mata Pelajaran</h3>
                        <button
                            type="button"
                            onClick={handleRefreshAllTokens}
                            disabled={refreshingAllTokens || exams.length === 0}
                            style={{
                                display: 'inline-flex',
                                alignItems: 'center',
                                gap: '8px',
                                padding: '8px 16px',
                                borderRadius: '8px',
                                border: 'none',
                                background: refreshingAllTokens || exams.length === 0 ? '#94a3b8' : 'linear-gradient(135deg, #2563eb, #1d4ed8)',
                                color: '#ffffff',
                                fontWeight: 700,
                                fontSize: '0.85rem',
                                cursor: refreshingAllTokens || exams.length === 0 ? 'not-allowed' : 'pointer',
                                boxShadow: '0 2px 6px rgba(37, 99, 235, 0.25)'
                            }}
                            title="Acak ulang seluruh token mata pelajaran dalam 1 kali klik"
                        >
                            <RefreshCw size={15} className={refreshingAllTokens ? 'spin' : ''} />
                            <span>{refreshingAllTokens ? 'Mengacak Semua Token...' : `Acak Semua Token (${exams.length})`}</span>
                        </button>
                    </div>
                    <div className="table-responsive">
                        <table className="monitor-table">
                            <thead>
                                <tr>
                                    <th>Mata Pelajaran</th>
                                    <th>Guru Pengampu</th>
                                    <th>Waktu Pelaksanaan</th>
                                    <th>Durasi</th>
                                    <th>Token Akses Siswa</th>
                                    <th style={{ textAlign: 'center' }}>Aksi Token</th>
                                </tr>
                            </thead>
                            <tbody>
                                {filteredExams.length === 0 ? (
                                    <tr>
                                        <td colSpan="6" style={{ padding: '30px', textAlign: 'center', color: '#94a3b8' }}>
                                            Tidak ada ujian ditemukan pada tanggal / event yang dipilih.
                                        </td>
                                    </tr>
                                ) : (
                                    filteredExams.map(exam => {
                                        const start = new Date(exam.waktuMulai).toLocaleString('id-ID', { dateStyle: 'short', timeStyle: 'short' });
                                        const end = new Date(exam.waktuSelesai).toLocaleString('id-ID', { timeStyle: 'short' });

                                        return (
                                            <tr key={exam.id}>
                                                <td>
                                                    <div style={{ fontWeight: 700, color: '#0f172a' }}>{exam.namaMapel}</div>
                                                </td>
                                                <td>{exam.namaGuru}</td>
                                                <td style={{ fontSize: '0.85rem', color: '#475569' }}>
                                                    {start} - {end}
                                                </td>
                                                <td>{exam.durasi || 60} Menit</td>
                                                <td>
                                                    <div style={{ display: 'inline-flex', alignItems: 'center', gap: '8px', background: '#fffbeb', border: '1px solid #fde68a', padding: '4px 10px', borderRadius: '6px', fontFamily: 'monospace', fontWeight: 800, fontSize: '1.1rem', color: '#92400e', letterSpacing: '1px' }}>
                                                        <Key size={15} />
                                                        <span>{exam.token || '---'}</span>
                                                    </div>
                                                </td>
                                                <td style={{ textAlign: 'center' }}>
                                                    <div style={{ display: 'inline-flex', gap: '6px' }}>
                                                        <button
                                                            onClick={() => handleCopyToken(exam.token, exam.id)}
                                                            className="btn-table-action"
                                                            title="Salin Token"
                                                        >
                                                            {copiedTokenId === exam.id ? <Check size={14} color="#16a34a" /> : <Copy size={14} />}
                                                        </button>
                                                        <button
                                                            onClick={() => handleManualToken(exam.id, exam.token)}
                                                            className="btn-table-action"
                                                            title="Ubah Token Manual"
                                                        >
                                                            <Edit3 size={14} />
                                                        </button>
                                                        <button
                                                            onClick={() => handleRefreshToken(exam.id)}
                                                            className="btn-table-action"
                                                            title="Acak Token Baru"
                                                        >
                                                            <RefreshCw size={14} />
                                                        </button>
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })
                                )}
                            </tbody>
                        </table>
                    </div>
                </div>
            )}

            {/* MODAL: INFO PERANGKAT SISWA (IP, OS, BROWSER) */}
            {deviceInfoModal && (
                <div className="modal-overlay" onClick={() => setDeviceInfoModal(null)}>
                    <div className="modal-content" style={{ maxWidth: '440px' }} onClick={(e) => e.stopPropagation()}>
                        <div className="modal-header">
                            <div>
                                <h3 style={{ margin: 0, fontSize: '1.1rem', color: '#0f172a', display: 'flex', alignItems: 'center', gap: '8px' }}>
                                    <Activity size={18} color="#16a34a" /> Info Perangkat Siswa
                                </h3>
                                <p style={{ margin: '4px 0 0 0', fontSize: '0.82rem', color: '#64748b' }}>
                                    {deviceInfoModal.namaSiswa} ({deviceInfoModal.nisn || '-'}) • {deviceInfoModal.namaKelas || '-'}
                                </p>
                            </div>
                            <button onClick={() => setDeviceInfoModal(null)} style={{ background: 'transparent', border: 'none', cursor: 'pointer' }}>
                                <X size={20} color="#64748b" />
                            </button>
                        </div>
                        <div style={{ padding: '16px 0', display: 'grid', gap: '10px' }}>
                            <div style={{ display: 'flex', justifyContent: 'space-between', padding: '10px 14px', background: '#f8fafc', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
                                <span style={{ fontSize: '0.85rem', color: '#64748b', fontWeight: 600 }}>Mata Pelajaran</span>
                                <span style={{ fontSize: '0.85rem', color: '#0f172a', fontWeight: 700, textAlign: 'right' }}>{deviceInfoModal.namaMapel || '-'}</span>
                            </div>
                            <div style={{ display: 'flex', justifyContent: 'space-between', padding: '10px 14px', background: '#f8fafc', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
                                <span style={{ fontSize: '0.85rem', color: '#64748b', fontWeight: 600 }}>IP Address</span>
                                <span style={{ fontSize: '0.9rem', color: '#0f172a', fontWeight: 800, fontFamily: 'monospace' }}>{deviceInfoModal.ipAddress || '-'}</span>
                            </div>
                            <div style={{ display: 'flex', justifyContent: 'space-between', padding: '10px 14px', background: '#f8fafc', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
                                <span style={{ fontSize: '0.85rem', color: '#64748b', fontWeight: 600 }}>Sistem Operasi (OS)</span>
                                <span style={{ fontSize: '0.85rem', color: '#0f172a', fontWeight: 700 }}>{deviceInfoModal.osName || 'Tidak Diketahui'}</span>
                            </div>
                            <div style={{ display: 'flex', justifyContent: 'space-between', padding: '10px 14px', background: '#f8fafc', borderRadius: '10px', border: '1px solid #e2e8f0' }}>
                                <span style={{ fontSize: '0.85rem', color: '#64748b', fontWeight: 600 }}>Browser</span>
                                <span style={{ fontSize: '0.85rem', color: '#0f172a', fontWeight: 700 }}>{deviceInfoModal.browserName || 'Tidak Diketahui'}</span>
                            </div>
                        </div>
                        <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                            <button
                                type="button"
                                onClick={() => setDeviceInfoModal(null)}
                                style={{ padding: '8px 18px', borderRadius: '8px', border: 'none', background: '#2563eb', color: '#fff', fontWeight: 700, cursor: 'pointer' }}
                            >
                                Tutup
                            </button>
                        </div>
                    </div>
                </div>
            )}

            {/* MODAL: TUGASKAN PENGAWAS / PROKTOR (BISA DIAWAL ATAU SAAT BERJALAN) */}
            {isProktorModalOpen && (
                <div className="modal-overlay">
                    <div className="modal-content" style={{ maxWidth: '540px' }}>
                        <div className="modal-header">
                            <div>
                                <h3 style={{ margin: 0, fontSize: '1.2rem', color: '#0f172a', display: 'flex', alignItems: 'center', gap: '8px' }}>
                                    <Users size={20} color="#2563eb" /> Kelola Pengawas / Proktor
                                </h3>
                                <p style={{ margin: '4px 0 0 0', fontSize: '0.85rem', color: '#64748b' }}>
                                    Tugaskan pengawas ujian kapan saja (baik di awal atau saat ujian sedang berjalan).
                                </p>
                            </div>
                            <button onClick={() => setIsProktorModalOpen(false)} style={{ background: 'transparent', border: 'none', cursor: 'pointer' }}>
                                <X size={20} color="#64748b" />
                            </button>
                        </div>

                        <div className="modal-body" style={{ padding: '20px' }}>
                            <div style={{ position: 'relative', marginBottom: '14px' }}>
                                <Search size={16} color="#94a3b8" style={{ position: 'absolute', left: '12px', top: '50%', transform: 'translateY(-50%)' }} />
                                <input
                                    type="text"
                                    className="styled-input"
                                    placeholder="Cari nama guru..."
                                    value={teacherSearch}
                                    onChange={(e) => setTeacherSearch(e.target.value)}
                                    style={{ paddingLeft: '36px' }}
                                />
                            </div>

                            <div style={{ maxHeight: '280px', overflowY: 'auto', border: '1px solid #e2e8f0', borderRadius: '12px', padding: '8px', background: '#f8fafc' }}>
                                {filteredTeachers.length === 0 ? (
                                    <div style={{ padding: '24px', textAlign: 'center', color: '#94a3b8', fontSize: '0.9rem' }}>
                                        Tidak ada guru ditemukan.
                                    </div>
                                ) : (
                                    filteredTeachers.map(t => {
                                        const pId = t.profileId;
                                        const isChecked = selectedProktorIds.includes(pId);

                                        return (
                                            <label
                                                key={t.id || t.profileId}
                                                style={{
                                                    display: 'flex',
                                                    alignItems: 'center',
                                                    justifyContent: 'space-between',
                                                    padding: '10px 14px',
                                                    borderRadius: '8px',
                                                    marginBottom: '4px',
                                                    background: isChecked ? '#eff6ff' : 'white',
                                                    border: `1px solid ${isChecked ? '#bfdbfe' : '#e2e8f0'}`,
                                                    cursor: 'pointer',
                                                    transition: 'all 0.15s'
                                                }}
                                            >
                                                <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                                                    <input
                                                        type="checkbox"
                                                        checked={isChecked}
                                                        onChange={(e) => {
                                                            const check = e.target.checked;
                                                            setSelectedProktorIds(prev =>
                                                                check
                                                                    ? (prev.includes(pId) ? prev : [...prev, pId])
                                                                    : prev.filter(id => id !== pId)
                                                            );
                                                        }}
                                                        style={{ width: '16px', height: '16px', accentColor: '#2563eb' }}
                                                    />
                                                    <div>
                                                        <div style={{ fontWeight: 700, fontSize: '0.9rem', color: '#0f172a' }}>{t.namaLengkap}</div>
                                                        <div style={{ fontSize: '0.75rem', color: '#64748b' }}>{t.email || t.username}</div>
                                                    </div>
                                                </div>

                                                {isChecked && (
                                                    <span style={{ fontSize: '0.75rem', fontWeight: 'bold', color: '#2563eb', background: '#dbeafe', padding: '2px 8px', borderRadius: '4px' }}>
                                                        Proktor Aktif
                                                    </span>
                                                )}
                                            </label>
                                        );
                                    })
                                )}
                            </div>
                            <div style={{ fontSize: '0.8rem', color: '#64748b', marginTop: '10px' }}>
                                Total dipilih: <strong>{selectedProktorIds.length}</strong> pengawas
                            </div>
                        </div>

                        <div className="modal-footer" style={{ padding: '16px 20px', borderTop: '1px solid #e2e8f0', display: 'flex', justifyContent: 'flex-end', gap: '10px', background: '#f8fafc' }}>
                            <button
                                onClick={() => setIsProktorModalOpen(false)}
                                style={{ background: 'white', border: '1px solid #cbd5e1', padding: '8px 16px', borderRadius: '8px', fontWeight: 600, color: '#475569', cursor: 'pointer' }}
                            >
                                Batal
                            </button>
                            <button
                                onClick={handleSaveProktors}
                                disabled={savingProktor}
                                style={{ background: '#2563eb', border: 'none', padding: '8px 20px', borderRadius: '8px', fontWeight: 700, color: 'white', cursor: 'pointer', display: 'flex', alignItems: 'center', gap: '6px' }}
                            >
                                {savingProktor ? <RefreshCw size={14} className="spin-icon" /> : <Check size={16} />}
                                {savingProktor ? 'Menyimpan...' : 'Simpan Pengawas'}
                            </button>
                        </div>
                    </div>
                </div>
            )}

            <style>{`
                .security-token { padding: 0; }
                .card { background: white; border-radius: 16px; border: 1px solid #e2e8f0; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.05); }

                /* Action buttons */
                .btn-action-proktor { display: flex; align-items: center; gap: 8px; background: #2563eb; color: white; border: none; padding: 10px 18px; borderRadius: 10px; font-weight: 700; font-size: 0.85rem; cursor: pointer; transition: all 0.2s; box-shadow: 0 2px 4px rgba(37,99,235,0.2); }
                .btn-action-proktor:hover { background: #1d4ed8; transform: translateY(-1px); }

                .btn-autorefresh { display: flex; align-items: center; gap: 6px; background: #f1f5f9; color: #64748b; border: 1px solid #cbd5e1; padding: 10px 14px; border-radius: 10px; font-weight: 700; font-size: 0.85rem; cursor: pointer; transition: all 0.2s; }
                .btn-autorefresh.active { background: #ecfdf5; color: #059669; border-color: #a7f3d0; }

                .btn-refresh-manual { display: flex; align-items: center; gap: 6px; background: #f8fafc; color: #0f172a; border: 1px solid #e2e8f0; padding: 10px 14px; border-radius: 10px; font-weight: 700; font-size: 0.85rem; cursor: pointer; transition: all 0.2s; }
                .btn-refresh-manual:hover { background: #f1f5f9; }

                /* KPI Grid */
                .kpi-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 16px; margin-bottom: 20px; }
                .kpi-card { background: white; border: 1px solid #e2e8f0; border-radius: 14px; padding: 16px; display: flex; align-items: center; gap: 14px; box-shadow: 0 2px 4px rgba(0,0,0,0.02); }
                .kpi-icon { width: 46px; height: 46px; border-radius: 12px; display: flex; align-items: center; justify-content: center; }
                .kpi-val { font-size: 1.5rem; font-weight: 800; color: #0f172a; line-height: 1.2; }
                .kpi-label { font-size: 0.8rem; color: #64748b; margin-top: 2px; }
                .token-card { display: flex; justify-content: space-between; align-items: center; }

                /* Inputs */
                .styled-select, .styled-input { width: 100%; padding: 10px 14px; border: 1.5px solid #e2e8f0; border-radius: 10px; font-size: 0.9rem; color: #1e293b; outline: none; transition: all 0.2s; background: #f8fafc; }
                .styled-select:focus, .styled-input:focus { border-color: #3b82f6; background: white; box-shadow: 0 0 0 3px rgba(59,130,246,0.1); }

                /* Tabs */
                .tab-btn { display: flex; align-items: center; gap: 8px; background: transparent; border: none; padding: 10px 18px; border-radius: 10px; font-weight: 700; font-size: 0.9rem; color: #64748b; cursor: pointer; transition: all 0.2s; }
                .tab-btn.active { background: white; color: #2563eb; box-shadow: 0 2px 6px rgba(0,0,0,0.06); }

                /* Tables */
                .table-responsive { width: 100%; overflow-x: auto; }
                .monitor-table { width: 100%; border-collapse: collapse; font-size: 0.9rem; }
                .monitor-table th { text-align: left; padding: 14px 18px; background: #f8fafc; color: #64748b; font-size: 0.8rem; font-weight: 700; text-transform: uppercase; letter-spacing: 0.5px; border-bottom: 1px solid #e2e8f0; }
                .monitor-table td { padding: 14px 18px; border-bottom: 1px solid #f1f5f9; vertical-align: middle; }
                .monitor-table tr:hover { background: #f8fafc; }
                .monitor-table tr.row-ongoing { background: #f0fdf420; }

                .badge-kelas { background: #f1f5f9; color: #475569; padding: 3px 8px; border-radius: 6px; font-size: 0.75rem; font-weight: 700; }
                
                .status-pill { display: inline-flex; align-items: center; gap: 5px; padding: 4px 10px; border-radius: 6px; font-size: 0.75rem; font-weight: 700; }
                .badge-belum { background: #fffbeb; color: #b45309; }
                .badge-ongoing { background: #dcfce7; color: #15803d; }
                .badge-selesai { background: #eff6ff; color: #1d4ed8; }

                .btn-reset-session { background: #fff1f2; color: #e11d48; border: 1px solid #fecdd3; padding: 5px 10px; border-radius: 6px; font-size: 0.75rem; font-weight: 700; cursor: pointer; transition: all 0.15s; }
                .btn-reset-session:hover { background: #e11d48; color: white; }

                .btn-table-action { background: #f8fafc; border: 1px solid #e2e8f0; padding: 6px 10px; border-radius: 6px; color: #475569; cursor: pointer; }
                .btn-table-action:hover { background: #f1f5f9; }

                /* Modal */
                .modal-overlay { position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: rgba(15,23,42,0.6); display: flex; align-items: center; justify-content: center; z-index: 999; padding: 20px; backdrop-filter: blur(4px); }
                .modal-content { background: white; border-radius: 20px; width: 100%; max-width: 500px; overflow: hidden; box-shadow: 0 20px 25px -5px rgba(0,0,0,0.2); }
                .modal-header { display: flex; justify-content: space-between; align-items: center; padding: 18px 24px; border-bottom: 1px solid #e2e8f0; background: #f8fafc; }

                /* Animations */
                .spin-icon { animation: spin 1s linear infinite; }
                @keyframes spin { from { transform: rotate(0deg); } to { transform: rotate(360deg); } }

                .pulse-icon { animation: pulse 1.5s ease-in-out infinite; }
                @keyframes pulse { 0%, 100% { opacity: 1; transform: scale(1); } 50% { opacity: 0.5; transform: scale(1.15); } }

                .animate-fade-in { animation: fadeIn 0.25s ease-out; }
                @keyframes fadeIn { from { opacity: 0; transform: translateY(6px); } to { opacity: 1; transform: translateY(0); } }

                /* Dark Theme */
                [data-theme="dark"] .page-header h1 { color: #f8fafc; }
                [data-theme="dark"] .card { background: #1e293b; border-color: #334155; }
                [data-theme="dark"] .kpi-card { background: #1e293b; border-color: #334155; }
                [data-theme="dark"] .kpi-val { color: #f8fafc; }
                [data-theme="dark"] .styled-select, [data-theme="dark"] .styled-input { background: #0f172a; border-color: #334155; color: #f8fafc; }
                [data-theme="dark"] .styled-select:focus, [data-theme="dark"] .styled-input:focus { background: #0f172a; border-color: #3b82f6; }
                [data-theme="dark"] .monitor-table th { background: #0f172a; color: #94a3b8; border-color: #334155; }
                [data-theme="dark"] .monitor-table td { border-bottom-color: #334155; color: #cbd5e1; }
                [data-theme="dark"] .monitor-table tr:hover { background: #0f172a50; }
                [data-theme="dark"] .tab-btn { color: #94a3b8; }
                [data-theme="dark"] .tab-btn.active { background: #1e293b; color: #60a5fa; }
                [data-theme="dark"] .modal-content { background: #1e293b; color: #f8fafc; border: 1px solid #334155; }
                [data-theme="dark"] .modal-header, [data-theme="dark"] .modal-footer { background: #0f172a; border-color: #334155; }
            `}</style>
        </div>
    );
};

export default SecurityToken;
