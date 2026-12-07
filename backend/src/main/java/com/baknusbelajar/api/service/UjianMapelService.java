package com.baknusbelajar.api.service;

import com.baknusbelajar.api.dto.exam.ExamPesertaDTO;

import com.baknusbelajar.api.dto.exam.UjianMapelDTO;
import com.baknusbelajar.api.entity.EventUjian;
import com.baknusbelajar.api.entity.Guru;
import com.baknusbelajar.api.entity.GuruMapel;
import com.baknusbelajar.api.entity.UjianMapel;
import com.baknusbelajar.api.repository.EventUjianRepository;
import com.baknusbelajar.api.repository.GuruMapelRepository;
import com.baknusbelajar.api.repository.SiswaRepository;
import com.baknusbelajar.api.repository.UjianMapelRepository;
import com.baknusbelajar.api.repository.MapelRepository;
import com.baknusbelajar.api.repository.GuruRepository;
import com.baknusbelajar.api.repository.SiswaMapelRepository;
import com.baknusbelajar.api.repository.KelasRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.util.WorkbookUtil;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;

@Slf4j
@Service
@RequiredArgsConstructor
public class UjianMapelService {

    private final UjianMapelRepository ujianMapelRepository;
    private final EventUjianRepository eventUjianRepository;
    private final GuruMapelRepository guruMapelRepository;
    private final SiswaRepository siswaRepository;
    private final com.baknusbelajar.api.repository.SiswaUjianStatusRepository siswaUjianStatusRepository;
    private final MapelRepository mapelRepository;
    private final GuruRepository guruRepository;
    private final SiswaMapelRepository siswaMapelRepository;
    private final KelasRepository kelasRepository;
    private final BaknusDriveService baknusDriveService;
    private final JawabanSiswaService jawabanSiswaService;
    private final com.baknusbelajar.api.repository.SoalEssayRepository soalEssayRepository;
    private final com.baknusbelajar.api.repository.JawabanSiswaRepository jawabanSiswaRepository;
    private final JawabanPGService jawabanPGService;
    private final com.baknusbelajar.api.repository.SoalPGRepository soalPGRepository;
    private final com.baknusbelajar.api.repository.JawabanPGRepository jawabanPGRepository;
    private final ExamStatusService examStatusService;
    private final com.baknusbelajar.api.repository.UserRepository userRepository;

    public List<com.baknusbelajar.api.dto.exam.ExamMonitoringDTO> getExamMonitoring(Long ujianId,
            java.util.Set<String> onlineStudents) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian not found"));

        if (ujian.getMapel() == null) {
            return java.util.Collections.emptyList();
        }

        List<com.baknusbelajar.api.entity.Siswa> siswaList = new java.util.ArrayList<>();
        if (ujian.getKelasList() != null && !ujian.getKelasList().isEmpty()) {
            for (com.baknusbelajar.api.entity.Kelas k : ujian.getKelasList()) {
                siswaList.addAll(siswaRepository.findByKelasId(k.getId()));
            }
        } else if (ujian.getGuru() != null) {
            List<com.baknusbelajar.api.entity.GuruMapel> guruMapels = guruMapelRepository.findByGuruId(ujian.getGuru().getId())
                    .stream()
                    .filter(gm -> gm.getMapel().getId().equals(ujian.getMapel().getId()))
                    .collect(Collectors.toList());

            for (com.baknusbelajar.api.entity.GuruMapel gm : guruMapels) {
                siswaList.addAll(siswaRepository.findByKelasId(gm.getKelas().getId()));
            }
        }

        Map<Long, com.baknusbelajar.api.entity.Siswa> uniqueSiswa = siswaList.stream()
                .collect(Collectors.toMap(com.baknusbelajar.api.entity.Siswa::getId, s -> s, (s1, s2) -> s1));

        // Preload status ujian per siswa dalam 1 query batch (menghindari N+1 query ke Oracle)
        Map<Long, com.baknusbelajar.api.entity.SiswaUjianStatus> statusBySiswaId = new java.util.HashMap<>();
        for (com.baknusbelajar.api.entity.SiswaUjianStatus st : siswaUjianStatusRepository.findByUjianMapelId(ujianId)) {
            if (st.getSiswa() != null) {
                statusBySiswaId.put(st.getSiswa().getId(), st);
            }
        }

        // Preload metadata perangkat untuk siswa online dalam 1 Redis multiGet
        java.util.Set<String> onlineNisns = new java.util.HashSet<>();
        java.util.Set<Long> onlineSiswaIds = new java.util.HashSet<>();
        java.util.List<String> metaKeys = new java.util.ArrayList<>();
        if (onlineStudents != null) {
            for (String os : onlineStudents) {
                if (os == null) continue;
                if (os.startsWith("ID:")) {
                    try {
                        onlineSiswaIds.add(Long.parseLong(os.substring(3)));
                        metaKeys.add(os);
                    } catch (NumberFormatException ignored) {}
                } else {
                    int idx = os.indexOf(':');
                    if (idx > 0) {
                        String nis = os.substring(0, idx);
                        onlineNisns.add(nis);
                        metaKeys.add(nis);
                    }
                }
            }
        }
        Map<String, Map<String, String>> deviceMetaMap = (examStatusService != null && !metaKeys.isEmpty())
                ? examStatusService.getDeviceMetadataMap(ujianId, metaKeys)
                : java.util.Collections.emptyMap();

        return uniqueSiswa.values().stream().map(siswa -> {
            com.baknusbelajar.api.dto.exam.ExamMonitoringDTO dto = new com.baknusbelajar.api.dto.exam.ExamMonitoringDTO();
            dto.setSiswaId(siswa.getId());
            dto.setNisn(siswa.getNisn());
            dto.setNamaSiswa(siswa.getNamaLengkap());
            dto.setUjianId(ujianId);
            dto.setNamaMapel(ujian.getMapel().getNamaMapel());
            if (siswa.getKelas() != null) {
                dto.setKelasId(siswa.getKelas().getId());
                dto.setNamaKelas(siswa.getKelas().getNamaKelas());
            } else {
                dto.setNamaKelas("Tanpa Kelas");
            }

            // Periksa online status (via siswaId atau NISN)
            boolean isOnline = onlineSiswaIds.contains(siswa.getId())
                    || (siswa.getNisn() != null && onlineNisns.contains(siswa.getNisn()));
            dto.setIsOnline(isOnline);
            if (isOnline) {
                var meta = deviceMetaMap.getOrDefault("ID:" + siswa.getId(),
                        siswa.getNisn() != null ? deviceMetaMap.getOrDefault(siswa.getNisn(), java.util.Collections.emptyMap()) : java.util.Collections.emptyMap());
                dto.setIpAddress(meta.getOrDefault("ipAddress", "-"));
                dto.setOsName(meta.getOrDefault("osName", "Tidak Diketahui"));
                dto.setBrowserName(meta.getOrDefault("browserName", "Tidak Diketahui"));
            }

            // Periksa status pengerjaan & waktu (dari map batch)
            var status = statusBySiswaId.get(siswa.getId());
            boolean isFinished = status != null && Boolean.TRUE.equals(status.getStatusSelesai());
            dto.setIsFinished(isFinished);

            if (status != null) {
                dto.setWaktuMulai(status.getWaktuMulaiSiswa());
                dto.setWaktuSelesai(status.getWaktuSelesai());
                if (status.getWaktuMulaiSiswa() != null && !isFinished && ujian.getDurasi() != null) {
                    long elapsed = java.time.Duration.between(status.getWaktuMulaiSiswa(), java.time.LocalDateTime.now()).getSeconds();
                    long remaining = (ujian.getDurasi() * 60) - elapsed;
                    dto.setSisaWaktuDetik(Math.max(0, remaining));
                }
            }

            if (isFinished) {
                dto.setStatusText("SELESAI");
            } else if (dto.getWaktuMulai() != null || isOnline) {
                dto.setStatusText("SEDANG_MENGERJAKAN");
            } else {
                dto.setStatusText("BELUM_MULAI");
            }

            return dto;
        }).sorted(java.util.Comparator.comparing(
                com.baknusbelajar.api.dto.exam.ExamMonitoringDTO::getNamaSiswa,
                java.util.Comparator.nullsLast(String::compareToIgnoreCase)))
          .collect(Collectors.toList());
    }
    public List<UjianMapelDTO> getUjianByEvent(Long eventId) {
        return ujianMapelRepository.findByEventUjianId(eventId).stream()
                .map(e -> mapToDTO(e, true))
                .collect(Collectors.toList());
    }

    public com.baknusbelajar.api.entity.Siswa getOrCreateSiswaForUser(Long userId) {
        return siswaRepository.findByUserId(userId).orElseGet(() -> {
            var user = userRepository.findById(userId)
                    .orElseThrow(() -> new RuntimeException("User not found with id: " + userId));
            com.baknusbelajar.api.entity.Siswa newSiswa = new com.baknusbelajar.api.entity.Siswa();
            newSiswa.setUser(user);
            newSiswa.setNisn("ADMIN-" + user.getId());
            String name = user.getNamaLengkap() != null && !user.getNamaLengkap().trim().isEmpty()
                    ? user.getNamaLengkap().trim()
                    : user.getUsername();
            if (!name.toLowerCase().contains("admin")) {
                name += " (Admin)";
            }
            newSiswa.setNamaLengkap(name);
            return siswaRepository.save(newSiswa);
        });
    }

    public List<UjianMapelDTO> getUjianForStudent(Long eventId, Long userId) {
        var user = userRepository.findById(userId).orElse(null);
        boolean isAdminOrStaff = user != null && user.getRole() != null &&
                (user.getRole().equalsIgnoreCase("ADMIN") || user.getRole().equalsIgnoreCase("TU") || user.getRole().equalsIgnoreCase("GURU"));

        var siswa = getOrCreateSiswaForUser(userId);

        List<com.baknusbelajar.api.entity.UjianMapel> rawExams = isAdminOrStaff
                ? ujianMapelRepository.findByEventUjianId(eventId)
                : ujianMapelRepository.findByEventAndStudent(eventId, siswa.getId());

        java.util.Map<String, com.baknusbelajar.api.entity.UjianMapel> distinctMap = new java.util.LinkedHashMap<>();
        java.util.Set<Long> seenIds = new java.util.HashSet<>();
        for (com.baknusbelajar.api.entity.UjianMapel e : rawExams) {
            if (e == null || e.getId() == null || seenIds.contains(e.getId())) continue;
            if (Boolean.FALSE.equals(e.getStatusAktif()) && !isAdminOrStaff) continue;
            String sig = (e.getMapel() != null ? e.getMapel().getId() : "m") + "_" +
                         (e.getGuru() != null ? e.getGuru().getId() : "g") + "_" +
                         (e.getWaktuMulai() != null ? e.getWaktuMulai().toString() : e.getId().toString());
            if (!distinctMap.containsKey(sig)) {
                seenIds.add(e.getId());
                distinctMap.put(sig, e);
            }
        }

        // Preload status pengerjaan siswa dalam 1 query batch (menghindari 2xN query per mapel)
        Map<Long, com.baknusbelajar.api.entity.SiswaUjianStatus> statusByUjianId = new java.util.HashMap<>();
        if (!isAdminOrStaff) {
            for (com.baknusbelajar.api.entity.SiswaUjianStatus st : siswaUjianStatusRepository.findBySiswaId(siswa.getId())) {
                if (st.getUjianMapel() != null) {
                    statusByUjianId.put(st.getUjianMapel().getId(), st);
                }
            }
        }

        return distinctMap.values().stream()
                .map(e -> {
                    UjianMapelDTO dto = mapToDTO(e, false);
                    var status = statusByUjianId.get(e.getId());
                    boolean isFinished = status != null && Boolean.TRUE.equals(status.getStatusSelesai());
                    dto.setIsFinished(isFinished);

                    if (status != null && status.getWaktuMulaiSiswa() != null && !isFinished) {
                        if (e.getWaktuMulai() != null && status.getWaktuMulaiSiswa().isBefore(e.getWaktuMulai())) {
                            dto.setSisaWaktuDetik((long) (e.getDurasi() * 60));
                        } else {
                            long secondsElapsed = java.time.Duration
                                    .between(status.getWaktuMulaiSiswa(), java.time.LocalDateTime.now())
                                    .getSeconds();
                            long remainingDetik = (e.getDurasi() * 60) - secondsElapsed;
                            if (remainingDetik < 0)
                                remainingDetik = 0;
                            dto.setSisaWaktuDetik(remainingDetik);
                        }
                    }

                    if (isFinished && dto.getTampilkanNilai()) {
                        try {
                            var essayQuestions = soalEssayRepository.findByUjianMapelId(e.getId());
                            var pgQuestions = soalPGRepository.findByUjianMapelId(e.getId());

                            double totalMaxBobot = 0.0;
                            for (var spg : pgQuestions) {
                                totalMaxBobot += (spg.getBobotNilai() != null && spg.getBobotNilai() > 0 ? spg.getBobotNilai() : 2.0);
                            }
                            for (var se : essayQuestions) {
                                totalMaxBobot += (se.getBobotNilai() != null && se.getBobotNilai() > 0 ? se.getBobotNilai() : 10.0);
                            }

                            if (totalMaxBobot > 0.0) {
                                var userEssayAnswers = jawabanSiswaRepository
                                        .findBySiswaIdAndSoalEssay_UjianMapel_Id(siswa.getId(), e.getId());
                                var userPgAnswers = jawabanPGRepository
                                        .findBySiswaIdAndSoalPG_UjianMapel_Id(siswa.getId(), e.getId());

                                double totalEarned = 0.0;
                                for (var a : userPgAnswers) {
                                    totalEarned += (a.getSkor() != null ? a.getSkor() : 0.0);
                                }
                                for (var a : userEssayAnswers) {
                                    totalEarned += (a.getSkorFinalGuru() != null ? a.getSkorFinalGuru() : (a.getSkorAi() != null ? a.getSkorAi() : 0.0));
                                }

                                double scaled = (totalEarned / totalMaxBobot) * 100.0;
                                if (scaled > 100.0) scaled = 100.0;
                                if (scaled < 0.0) scaled = 0.0;
                                dto.setNilaiAkhir(Math.round(scaled * 10.0) / 10.0);
                            }
                        } catch (Exception ex) {
                            log.error("Error calculating nilaiAkhir for student: {}", ex.getMessage());
                        }
                    }

                    return dto;
                })
                .collect(Collectors.toList());
    }

    public void markUjianAsFinished(Long ujianId, Long userId) {
        var siswa = getOrCreateSiswaForUser(userId);

        com.baknusbelajar.api.entity.UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("UjianMapel not found"));

        com.baknusbelajar.api.entity.SiswaUjianStatus status = siswaUjianStatusRepository
                .findBySiswaIdAndUjianMapelId(siswa.getId(), ujianId)
                .orElseGet(() -> {
                    com.baknusbelajar.api.entity.SiswaUjianStatus newStatus = new com.baknusbelajar.api.entity.SiswaUjianStatus();
                    newStatus.setSiswa(siswa);
                    newStatus.setUjianMapel(ujian);
                    return newStatus;
                });

        status.setStatusSelesai(true);
        status.setWaktuSelesai(java.time.LocalDateTime.now());
        siswaUjianStatusRepository.save(status);

        if (examStatusService != null) {
            try {
                examStatusService.removeStudentById(ujianId, siswa.getId());
                if (siswa.getNisn() != null) {
                    examStatusService.removeStudent(ujianId, siswa.getNisn(), siswa.getNamaLengkap());
                }
            } catch (Exception e) {
                log.warn("Redis removeStudent error on finish: {}", e.getMessage());
            }
        }

        // Auto-scoring PG:
        try {
            jawabanPGService.evaluateAndEnsureScoresForUjianAndSiswa(ujianId, siswa.getId());
        } catch (Exception ex) {
            log.error("Error auto-scoring PG for ujian: {}, siswa: {}", ujianId, siswa.getId(), ex);
        }

        // Trigger automatic AI scoring if enabled
        jawabanSiswaService.processAiScoringForUjianAndSiswa(ujianId, siswa.getId());
    }

    public List<UjianMapelDTO> getUjianByGuruId(Long guruId) {
        return ujianMapelRepository.findByGuruId(guruId).stream()
                .filter(e -> e.getEventUjian() == null || Boolean.TRUE.equals(e.getEventUjian().getStatusAktif()))
                .map(e -> mapToDTO(e, true))
                .collect(Collectors.toList());
    }

    public UjianMapelDTO createUjianMapel(UjianMapelDTO dto) {
        EventUjian event = null;
        if (dto.getEventId() != null) {
            event = eventUjianRepository.findById(dto.getEventId())
                    .orElseThrow(() -> new RuntimeException("Event Ujian not found"));
        }

        com.baknusbelajar.api.entity.Mapel mapel = mapelRepository.findById(dto.getMapelId())
                .orElseThrow(() -> new RuntimeException("Mapel not found"));
        com.baknusbelajar.api.entity.Guru guru = guruRepository.findById(dto.getGuruId())
                .orElseThrow(() -> new RuntimeException("Guru not found"));

        UjianMapel entity = new UjianMapel();
        entity.setKelasList(new java.util.HashSet<>());
        entity.setEventUjian(event);
        
        if (dto.getJenisUjian() != null) {
            try {
                entity.setJenisUjian(com.baknusbelajar.api.entity.JenisUjian.valueOf(dto.getJenisUjian()));
            } catch (Exception e) {
                entity.setJenisUjian(com.baknusbelajar.api.entity.JenisUjian.UJIAN_UTAMA);
            }
        }
        
        if (dto.getPembuatGuruId() != null) {
            com.baknusbelajar.api.entity.Guru pembuat = guruRepository.findById(dto.getPembuatGuruId()).orElse(null);
            entity.setPembuatGuru(pembuat);
        }

        entity.setMapel(mapel);
        entity.setGuru(guru);
        entity.setWaktuMulai(dto.getWaktuMulai());
        entity.setWaktuSelesai(dto.getWaktuSelesai());
        entity.setDurasi(dto.getDurasi());
        if (dto.getToken() != null && !dto.getToken().isEmpty()) {
            entity.setToken(dto.getToken());
        } else {
            entity.setToken(generateRandomToken());
        }
        if (dto.getTampilkanNilai() != null)
            entity.setTampilkanNilai(dto.getTampilkanNilai());
        entity.setStatusAktif(dto.getStatusAktif() != null ? dto.getStatusAktif() : true);

        if (dto.getKelasIds() != null && !dto.getKelasIds().isEmpty()) {
            java.util.List<com.baknusbelajar.api.entity.Kelas> kelasList = kelasRepository.findAllById(dto.getKelasIds());
            entity.getKelasList().addAll(kelasList);
        }

        UjianMapel saved = ujianMapelRepository.save(entity);

        // Notify BaknusDrive to create subject folder
        try {
            if (event != null && event.getNamaEvent() != null && mapel != null) {
                baknusDriveService.createSubjectFolder(event.getNamaEvent(), mapel.getNamaMapel());
            } else if (mapel != null && entity.getJenisUjian() == com.baknusbelajar.api.entity.JenisUjian.ULANGAN_HARIAN) {
                baknusDriveService.createSubjectFolder("Ulangan Harian", mapel.getNamaMapel());
            }
        } catch (Exception e) {
            log.error("Failed to trigger subject folder creation in BaknusDrive: {}", e.getMessage());
        }

        return mapToDTO(saved, true);
    }

    private String generateRandomToken() {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        StringBuilder sb = new StringBuilder();
        Random random = new Random();
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }

    public boolean validateToken(Long ujianId, String token, Long userId) {
        UjianMapel entity = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian not found"));

        if (Boolean.FALSE.equals(entity.getStatusAktif())) {
            throw new RuntimeException("Ujian ini sedang ditutup oleh guru/admin.");
        }
        String actualToken = entity.getToken() != null ? entity.getToken().trim() : "";
        if (actualToken.isEmpty()) {
            actualToken = generateRandomToken();
            entity.setToken(actualToken);
            ujianMapelRepository.save(entity);
        }

        var user = userRepository.findById(userId).orElse(null);
        boolean isAdminOrStaff = user != null && user.getRole() != null &&
                (user.getRole().equalsIgnoreCase("ADMIN") || user.getRole().equalsIgnoreCase("TU") || user.getRole().equalsIgnoreCase("GURU"));

        String submittedToken = token != null ? token.trim() : "";
        boolean isValid = isAdminOrStaff || (!submittedToken.isEmpty() && actualToken.equalsIgnoreCase(submittedToken));

        // Time window & 30-minute late tolerance check for students
        if (!isAdminOrStaff) {
            boolean isPractice = (entity.getDurasi() != null && entity.getDurasi() == 0) ||
                    (entity.getEventUjian() != null && entity.getEventUjian().getNamaEvent() != null &&
                     (entity.getEventUjian().getNamaEvent().toLowerCase().contains("latihan") ||
                      entity.getEventUjian().getNamaEvent().toLowerCase().contains("simulasi")));

            if (!isPractice && entity.getWaktuMulai() != null) {
                java.time.LocalDateTime now = java.time.LocalDateTime.now();
                DateTimeFormatter dtf = DateTimeFormatter.ofPattern("HH:mm");

                // 1. Sebelum waktu mulai
                if (now.isBefore(entity.getWaktuMulai())) {
                    throw new RuntimeException("Ujian belum dimulai. Ujian baru dapat diakses pada jam " +
                            entity.getWaktuMulai().format(dtf) + " WIB.");
                }

                // Cek apakah siswa sudah pernah mulai pengerjaan sebelumnya
                var siswa = getOrCreateSiswaForUser(userId);
                var existingStatus = siswaUjianStatusRepository
                        .findBySiswaIdAndUjianMapelId(siswa.getId(), ujianId)
                        .orElse(null);
                boolean hasStarted = existingStatus != null && existingStatus.getWaktuMulaiSiswa() != null;

                // 2. Jika belum pernah mulai, periksa toleransi 60 menit dari waktuMulai
                if (!hasStarted) {
                    java.time.LocalDateTime batasToleransi = entity.getWaktuMulai().plusMinutes(60);
                    if (now.isAfter(batasToleransi)) {
                        throw new RuntimeException("Batas toleransi masuk ujian telah berakhir (Maksimal 60 menit setelah ujian dimulai pukul " +
                                entity.getWaktuMulai().format(dtf) + " WIB). Silakan hubungi proktor/pengawas.");
                    }
                }

                // 3. Periksa apakah waktu selesai ujian telah terlewati
                if (entity.getWaktuSelesai() != null && now.isAfter(entity.getWaktuSelesai())) {
                    throw new RuntimeException("Waktu pelaksanaan ujian ini telah berakhir (Selesai pada jam " +
                            entity.getWaktuSelesai().format(dtf) + " WIB).");
                }
            }
        }

        if (isValid && userId != null) {
            var siswa = getOrCreateSiswaForUser(userId);

            com.baknusbelajar.api.entity.SiswaUjianStatus status = siswaUjianStatusRepository
                    .findBySiswaIdAndUjianMapelId(siswa.getId(), ujianId)
                    .orElseGet(() -> {
                        com.baknusbelajar.api.entity.SiswaUjianStatus newStatus = new com.baknusbelajar.api.entity.SiswaUjianStatus();
                        newStatus.setSiswa(siswa);
                        newStatus.setUjianMapel(entity);
                        return newStatus;
                    });

            if (status.getWaktuMulaiSiswa() == null || (entity.getWaktuMulai() != null && status.getWaktuMulaiSiswa().isBefore(entity.getWaktuMulai()))) {
                status.setWaktuMulaiSiswa(java.time.LocalDateTime.now());
                status.setStatusSelesai(false);
                status.setWaktuSelesai(null);
            }

            siswaUjianStatusRepository.save(status);
        }

        return isValid;
    }

    public UjianMapelDTO refreshToken(Long id) {
        UjianMapel entity = ujianMapelRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Ujian not found"));
        entity.setToken(generateRandomToken());
        return mapToDTO(ujianMapelRepository.save(entity), true);
    }

    public UjianMapelDTO updateTokenManual(Long id, String customToken) {
        String clean = customToken != null ? customToken.trim().toUpperCase() : "";
        if (clean.isEmpty()) {
            throw new RuntimeException("Token tidak boleh kosong");
        }
        if (clean.length() > 20) {
            throw new RuntimeException("Token maksimal 20 karakter");
        }
        UjianMapel entity = ujianMapelRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Ujian not found"));
        entity.setToken(clean);
        return mapToDTO(ujianMapelRepository.save(entity), true);
    }

    @org.springframework.transaction.annotation.Transactional
    public int refreshAllTokensByEvent(Long eventId) {
        List<UjianMapel> exams = ujianMapelRepository.findByEventUjianId(eventId);
        for (UjianMapel exam : exams) {
            exam.setToken(generateRandomToken());
        }
        ujianMapelRepository.saveAll(exams);
        return exams.size();
    }

    public UjianMapelDTO updateUjianMapel(Long id, UjianMapelDTO dto) {
        UjianMapel entity = ujianMapelRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("UjianMapel not found"));

        entity.setWaktuMulai(dto.getWaktuMulai());
        entity.setWaktuSelesai(dto.getWaktuSelesai());
        entity.setDurasi(dto.getDurasi());
        if (dto.getTampilkanNilai() != null)
            entity.setTampilkanNilai(dto.getTampilkanNilai());
        if (dto.getStatusAktif() != null)
            entity.setStatusAktif(dto.getStatusAktif());
            
        if (dto.getToken() != null && !dto.getToken().isEmpty()) {
            entity.setToken(dto.getToken());
        }

        if (dto.getKelasIds() != null) {
            if (entity.getKelasList() == null) {
                entity.setKelasList(new java.util.HashSet<>());
            }
            entity.getKelasList().clear();
            if (!dto.getKelasIds().isEmpty()) {
                java.util.List<com.baknusbelajar.api.entity.Kelas> kelasList = kelasRepository.findAllById(dto.getKelasIds());
                entity.getKelasList().addAll(kelasList);
            }
        }

        return mapToDTO(ujianMapelRepository.save(entity), true);
    }

    public UjianMapelDTO toggleTampilkanNilai(Long id) {
        UjianMapel entity = ujianMapelRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan"));
        entity.setTampilkanNilai(entity.getTampilkanNilai() == null ? true : !entity.getTampilkanNilai());
        return mapToDTO(ujianMapelRepository.save(entity), true);
    }

    public UjianMapelDTO toggleStatusAktif(Long id) {
        UjianMapel entity = ujianMapelRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan"));
        boolean current = entity.getStatusAktif() != null ? entity.getStatusAktif() : true;
        entity.setStatusAktif(!current);
        UjianMapel saved = ujianMapelRepository.save(entity);
        log.info("Toggled statusAktif for ujian {}: {} -> {}", id, current, saved.getStatusAktif());
        return mapToDTO(saved, true);
    }

    @Transactional
    public void deleteUjian(Long id) {
        log.info("[UjianMapelService] Deleting UjianMapel ID: {}", id);
        clearAllSoal(id);
        ujianMapelRepository.deleteById(id);
    }

    private UjianMapelDTO mapToDTO(UjianMapel entity, boolean includeToken) {
        UjianMapelDTO dto = new UjianMapelDTO();
        dto.setId(entity.getId());
        dto.setWaktuMulai(entity.getWaktuMulai());
        dto.setWaktuSelesai(entity.getWaktuSelesai());
        dto.setDurasi(entity.getDurasi());
        dto.setTampilkanNilai(entity.getTampilkanNilai() != null ? entity.getTampilkanNilai() : false);
        dto.setStatusAktif(entity.getStatusAktif() != null ? entity.getStatusAktif() : true);
        if (includeToken) {
            dto.setToken(entity.getToken());
        }

        if (entity.getEventUjian() != null) {
            dto.setEventId(entity.getEventUjian().getId());
            dto.setNamaEvent(entity.getEventUjian().getNamaEvent());
            dto.setStatusAktifEvent(entity.getEventUjian().getStatusAktif());
        }

        if (entity.getMapel() != null) {
            dto.setMapelId(entity.getMapel().getId());
            dto.setNamaMapel(entity.getMapel().getNamaMapel());
        }
        if (entity.getGuru() != null) {
            dto.setGuruId(entity.getGuru().getId());
            dto.setNamaGuru(entity.getGuru().getNamaLengkap());
        }
        
        if (entity.getJenisUjian() != null) {
            dto.setJenisUjian(entity.getJenisUjian().name());
        }
        if (entity.getPembuatGuru() != null) {
            dto.setPembuatGuruId(entity.getPembuatGuru().getId());
        }

        
        if (entity.getKelasList() != null && !entity.getKelasList().isEmpty()) {
            dto.setKelasIds(entity.getKelasList().stream().map(com.baknusbelajar.api.entity.Kelas::getId).collect(Collectors.toList()));
            dto.setNamaKelas(entity.getKelasList().stream().map(com.baknusbelajar.api.entity.Kelas::getNamaKelas).collect(Collectors.joining(", ")));
        } else {
            dto.setKelasIds(new java.util.ArrayList<>());
            dto.setNamaKelas("-");
        }
        
        return dto;
    }

    @org.springframework.transaction.annotation.Transactional
    public void resetUjianForStudent(Long ujianId, Long siswaId) {
        log.info("Resetting exam ID {} for student ID {}", ujianId, siswaId);

        // 1. Hapus record status pengerjaan siswa pada ujian ini
        siswaUjianStatusRepository.findBySiswaIdAndUjianMapelId(siswaId, ujianId).ifPresent(status -> {
            siswaUjianStatusRepository.delete(status);
        });

        // 2. Hapus seluruh jawaban PG siswa pada ujian ini
        var pgAnswers = jawabanPGRepository.findBySiswaIdAndSoalPG_UjianMapel_Id(siswaId, ujianId);
        if (pgAnswers != null && !pgAnswers.isEmpty()) {
            jawabanPGRepository.deleteAll(pgAnswers);
        }

        // 3. Hapus seluruh jawaban Essay siswa pada ujian ini
        var essayAnswers = jawabanSiswaRepository.findBySiswaIdAndSoalEssay_UjianMapel_Id(siswaId, ujianId);
        if (essayAnswers != null && !essayAnswers.isEmpty()) {
            jawabanSiswaRepository.deleteAll(essayAnswers);
        }

        // 4. Reset device lock dan sesi aktif di redis jika ada
        siswaRepository.findById(siswaId).ifPresent(siswa -> {
            if (siswa.getNisn() != null && examStatusService != null) {
                try {
                    examStatusService.resetPeserta(ujianId, siswa.getNisn());
                    examStatusService.removeStudent(ujianId, siswa.getNisn(), siswa.getNamaLengkap());
                } catch (Exception e) {
                    log.warn("Redis resetPeserta ignored: {}", e.getMessage());
                }
            }
        });

        log.info("Exam ID {} reset successfully for student ID {}", ujianId, siswaId);
    }

    @org.springframework.transaction.annotation.Transactional
    public void resetUjianForAllStudents(Long ujianId) {
        log.info("Resetting exam ID {} for all students", ujianId);

        var statuses = siswaUjianStatusRepository.findByUjianMapelId(ujianId);
        if (statuses != null && !statuses.isEmpty()) {
            siswaUjianStatusRepository.deleteAll(statuses);
        }

        var pgAnswers = jawabanPGRepository.findBySoalPG_UjianMapel_Id(ujianId);
        if (pgAnswers != null && !pgAnswers.isEmpty()) {
            jawabanPGRepository.deleteAll(pgAnswers);
        }

        var essayAnswers = jawabanSiswaRepository.findBySoalEssay_UjianMapel_Id(ujianId);
        if (essayAnswers != null && !essayAnswers.isEmpty()) {
            jawabanSiswaRepository.deleteAll(essayAnswers);
        }

        log.info("Exam ID {} reset successfully for all students", ujianId);
    }

    public void forceFinishUjianForStudent(Long ujianId, Long siswaId) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan (ID: " + ujianId + ")"));
        com.baknusbelajar.api.entity.Siswa siswa = siswaRepository.findById(siswaId)
                .orElseThrow(() -> new RuntimeException("Siswa tidak ditemukan (ID: " + siswaId + ")"));

        com.baknusbelajar.api.entity.SiswaUjianStatus status = siswaUjianStatusRepository
                .findBySiswaIdAndUjianMapelId(siswa.getId(), ujianId)
                .orElseGet(() -> {
                    com.baknusbelajar.api.entity.SiswaUjianStatus newStatus = new com.baknusbelajar.api.entity.SiswaUjianStatus();
                    newStatus.setSiswa(siswa);
                    newStatus.setUjianMapel(ujian);
                    return newStatus;
                });

        int durasi = ujian.getDurasi() != null ? ujian.getDurasi() : 60;
        if (status.getWaktuMulaiSiswa() == null) {
            status.setWaktuMulaiSiswa(java.time.LocalDateTime.now().minusMinutes(durasi));
        }
        status.setStatusSelesai(true);
        status.setWaktuSelesai(java.time.LocalDateTime.now());
        siswaUjianStatusRepository.saveAndFlush(status);

        // Auto-scoring PG (runs in REQUIRES_NEW so any scoring issue never rolls back statusSelesai)
        try {
            jawabanPGService.evaluateAndEnsureScoresForUjianAndSiswa(ujianId, siswa.getId());
        } catch (Exception ex) {
            log.error("Error auto-scoring PG for ujian: {}, siswa: {}", ujianId, siswa.getId(), ex);
        }

        // Trigger automatic AI scoring if enabled
        try {
            jawabanSiswaService.processAiScoringForUjianAndSiswa(ujianId, siswa.getId());
        } catch (Exception ex) {
            log.error("Error AI scoring for ujian: {}, siswa: {}", ujianId, siswa.getId(), ex);
        }

        // Clear active Redis presence, ZSET, and device lock so student session is completely closed
        if (examStatusService != null) {
            try {
                if (siswa.getNisn() != null && !siswa.getNisn().isBlank()) {
                    examStatusService.resetPeserta(ujianId, siswa.getNisn());
                }
                examStatusService.removeStudentById(ujianId, siswa.getId());
            } catch (Exception e) {
                log.warn("Redis cleanup error on forceFinish: {}", e.getMessage());
            }
        }
    }

    public Map<String, Object> forceFinishAllSedangUjian(Long ujianId) {
        List<ExamPesertaDTO> sedangList = getPesertaUjian(ujianId, null, "SEDANG");
        int count = 0;
        for (ExamPesertaDTO p : sedangList) {
            try {
                forceFinishUjianForStudent(ujianId, p.getSiswaId());
                count++;
            } catch (Exception e) {
                log.error("Error force finishing ujian for student {}: {}", p.getSiswaId(), e.getMessage());
            }
        }
        return Map.of("success", true, "finishedCount", count);
    }

    @Transactional
    public Double calculateExamAverageScore(Long ujianId) {
        List<ExamPesertaDTO> pesertaList = getPesertaUjian(ujianId, null, "SUDAH");
        List<Double> validScores = pesertaList.stream()
                .map(ExamPesertaDTO::getNilai)
                .filter(n -> n != null && n > 0.0)
                .collect(Collectors.toList());

        if (validScores.isEmpty()) {
            validScores = pesertaList.stream()
                    .map(ExamPesertaDTO::getNilai)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
        }

        if (validScores.isEmpty()) {
            throw new RuntimeException("Belum ada siswa yang menyelesaikan ujian ini untuk menghitung nilai rata-rata.");
        }

        double avg = validScores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        return Math.round(avg * 10.0) / 10.0;
    }

    @Transactional
    public void fillAverageScoreForStudent(Long ujianId, Long siswaId) {
        Double avg = calculateExamAverageScore(ujianId);
        applyScoreToStudent(ujianId, siswaId, avg);
    }

    @Transactional
    public Map<String, Object> fillAverageScoreForAllBelum(Long ujianId) {
        Double avg = calculateExamAverageScore(ujianId);
        List<ExamPesertaDTO> belumList = getPesertaUjian(ujianId, null, "BELUM");
        int count = 0;
        for (ExamPesertaDTO p : belumList) {
            try {
                applyScoreToStudent(ujianId, p.getSiswaId(), avg);
                count++;
            } catch (Exception e) {
                log.error("Error applying average score for student {}: {}", p.getSiswaId(), e.getMessage());
            }
        }
        return Map.of("success", true, "filledCount", count, "averageScore", avg);
    }

    @Transactional
    public void applyScoreToStudent(Long ujianId, Long siswaId, Double targetScore) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan (ID: " + ujianId + ")"));
        com.baknusbelajar.api.entity.Siswa siswa = siswaRepository.findById(siswaId)
                .orElseThrow(() -> new RuntimeException("Siswa tidak ditemukan (ID: " + siswaId + ")"));

        // 1. Update status
        com.baknusbelajar.api.entity.SiswaUjianStatus status = siswaUjianStatusRepository
                .findBySiswaIdAndUjianMapelId(siswa.getId(), ujianId)
                .orElseGet(() -> {
                    com.baknusbelajar.api.entity.SiswaUjianStatus newStatus = new com.baknusbelajar.api.entity.SiswaUjianStatus();
                    newStatus.setSiswa(siswa);
                    newStatus.setUjianMapel(ujian);
                    return newStatus;
                });

        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        int durasi = ujian.getDurasi() != null ? ujian.getDurasi() : 60;
        if (status.getWaktuMulaiSiswa() == null) {
            status.setWaktuMulaiSiswa(now.minusMinutes(durasi));
        }
        status.setStatusSelesai(true);
        status.setWaktuSelesai(now);
        siswaUjianStatusRepository.save(status);

        // 2. Clear old answers if any
        var existingPg = jawabanPGRepository.findBySiswaIdAndSoalPG_UjianMapel_Id(siswaId, ujianId);
        if (existingPg != null && !existingPg.isEmpty()) {
            jawabanPGRepository.deleteAll(existingPg);
        }
        var existingEssay = jawabanSiswaRepository.findBySiswaIdAndSoalEssay_UjianMapel_Id(siswaId, ujianId);
        if (existingEssay != null && !existingEssay.isEmpty()) {
            jawabanSiswaRepository.deleteAll(existingEssay);
        }

        // 3. Hitung bobot maksimal ujian agar targetScore skala 0-100 terdistribusi akurat
        List<com.baknusbelajar.api.entity.SoalEssay> essayList = soalEssayRepository.findByUjianMapelId(ujianId);
        List<com.baknusbelajar.api.entity.SoalPG> pgList = soalPGRepository.findByUjianMapelId(ujianId);

        double totalMaxBobot = 0.0;
        for (com.baknusbelajar.api.entity.SoalPG spg : pgList) {
            totalMaxBobot += (spg.getBobotNilai() != null && spg.getBobotNilai() > 0 ? spg.getBobotNilai() : 2.0);
        }
        for (com.baknusbelajar.api.entity.SoalEssay se : essayList) {
            totalMaxBobot += (se.getBobotNilai() != null && se.getBobotNilai() > 0 ? se.getBobotNilai() : 10.0);
        }

        double rawTarget = targetScore != null ? targetScore : 0.0;
        if (totalMaxBobot > 0.0) {
            rawTarget = (targetScore * totalMaxBobot) / 100.0;
        }

        if (!essayList.isEmpty()) {
            com.baknusbelajar.api.entity.SoalEssay firstEssay = essayList.get(0);
            com.baknusbelajar.api.entity.JawabanSiswa js = com.baknusbelajar.api.entity.JawabanSiswa.builder()
                    .soalEssay(firstEssay)
                    .siswa(siswa)
                    .teksJawaban("[Nilai Ujian Sementara - Diisi Otomatis Mengikuti Rata-rata Kelas oleh Admin]")
                    .skorFinalGuru(rawTarget)
                    .skorAi(rawTarget)
                    .raguRagu(false)
                    .build();
            jawabanSiswaRepository.save(js);

            for (int i = 1; i < essayList.size(); i++) {
                com.baknusbelajar.api.entity.JawabanSiswa emptyJs = com.baknusbelajar.api.entity.JawabanSiswa.builder()
                        .soalEssay(essayList.get(i))
                        .siswa(siswa)
                        .teksJawaban("-")
                        .skorFinalGuru(0.0)
                        .skorAi(0.0)
                        .raguRagu(false)
                        .build();
                jawabanSiswaRepository.save(emptyJs);
            }

            for (com.baknusbelajar.api.entity.SoalPG pg : pgList) {
                com.baknusbelajar.api.entity.JawabanPG jpg = com.baknusbelajar.api.entity.JawabanPG.builder()
                        .soalPG(pg)
                        .siswa(siswa)
                        .jawaban(pg.getKunciJawaban() != null ? pg.getKunciJawaban() : "")
                        .skor(0.0)
                        .isCorrect(false)
                        .raguRagu(false)
                        .build();
                jawabanPGRepository.save(jpg);
            }
        } else if (!pgList.isEmpty()) {
            int totalPg = pgList.size();
            double remaining = rawTarget;
            for (int i = 0; i < totalPg; i++) {
                com.baknusbelajar.api.entity.SoalPG pg = pgList.get(i);
                double allocated;
                if (i == totalPg - 1) {
                    allocated = Math.round(remaining * 10.0) / 10.0;
                } else {
                    allocated = Math.round((rawTarget / totalPg) * 10.0) / 10.0;
                    remaining -= allocated;
                }
                com.baknusbelajar.api.entity.JawabanPG jpg = com.baknusbelajar.api.entity.JawabanPG.builder()
                        .soalPG(pg)
                        .siswa(siswa)
                        .jawaban(pg.getKunciJawaban() != null ? pg.getKunciJawaban() : "A")
                        .skor(allocated)
                        .isCorrect(allocated > 0)
                        .raguRagu(false)
                        .build();
                jawabanPGRepository.save(jpg);
            }
        }
    }

        public com.baknusbelajar.api.dto.exam.ExamClassSummaryDTO getExamClassSummary(Long ujianId) {
        var monitoringList = getExamMonitoring(ujianId, null);
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian not found"));

        com.baknusbelajar.api.dto.exam.ExamClassSummaryDTO result = new com.baknusbelajar.api.dto.exam.ExamClassSummaryDTO();
        result.setUjianId(ujianId);
        result.setNamaMapel(ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "-");
        result.setNamaGuru(ujian.getGuru() != null ? ujian.getGuru().getNamaLengkap() : "-");

        java.util.Map<String, java.util.List<com.baknusbelajar.api.dto.exam.ExamMonitoringDTO>> perClass = monitoringList.stream()
                .collect(Collectors.groupingBy(m -> m.getNamaKelas() != null ? m.getNamaKelas() : "Tanpa Kelas", java.util.LinkedHashMap::new, Collectors.toList()));

        java.util.List<com.baknusbelajar.api.dto.exam.ExamClassSummaryDTO.ClassSummaryItem> items = new java.util.ArrayList<>();
        int totalSiswa = monitoringList.size();
        int totalSelesai = 0;

        for (java.util.Map.Entry<String, java.util.List<com.baknusbelajar.api.dto.exam.ExamMonitoringDTO>> entry : perClass.entrySet()) {
            String namaKelas = entry.getKey();
            var students = entry.getValue();
            Long kelasId = students.isEmpty() ? null : students.get(0).getKelasId();
            int jmlSiswa = students.size();
            int jmlSelesai = (int) students.stream().filter(s -> Boolean.TRUE.equals(s.getIsFinished())).count();
            int jmlBelum = jmlSiswa - jmlSelesai;
            totalSelesai += jmlSelesai;

            items.add(new com.baknusbelajar.api.dto.exam.ExamClassSummaryDTO.ClassSummaryItem(kelasId, namaKelas, jmlSiswa, jmlSelesai, jmlBelum));
        }

        result.setTotalSiswa(totalSiswa);
        result.setTotalSelesai(totalSelesai);
        result.setTotalBelum(totalSiswa - totalSelesai);
        result.setKelasList(items);

        return result;
    }


    @org.springframework.transaction.annotation.Transactional
    public java.util.Map<String, Object> copyQuestions(Long targetUjianId, Long sourceUjianId) {
        log.info("Copying questions from source exam ID {} to target exam ID {}", sourceUjianId, targetUjianId);
        UjianMapel target = ujianMapelRepository.findById(targetUjianId)
                .orElseThrow(() -> new RuntimeException("Ujian target tidak ditemukan (ID: " + targetUjianId + ")"));
        UjianMapel source = ujianMapelRepository.findById(sourceUjianId)
                .orElseThrow(() -> new RuntimeException("Ujian sumber tidak ditemukan (ID: " + sourceUjianId + ")"));

        java.util.List<com.baknusbelajar.api.entity.SoalPG> sourcePG = soalPGRepository.findByUjianMapelId(sourceUjianId);
        java.util.List<com.baknusbelajar.api.entity.SoalEssay> sourceEssay = soalEssayRepository.findByUjianMapelId(sourceUjianId);

        if (sourcePG.isEmpty() && sourceEssay.isEmpty()) {
            throw new RuntimeException("Ujian sumber tidak memiliki soal untuk disalin.");
        }

        int copiedPG = 0;
        for (var spg : sourcePG) {
            var newPG = com.baknusbelajar.api.entity.SoalPG.builder()
                    .ujianMapel(target)
                    .pertanyaan(spg.getPertanyaan())
                    .pilihanA(spg.getPilihanA())
                    .pilihanB(spg.getPilihanB())
                    .pilihanC(spg.getPilihanC())
                    .pilihanD(spg.getPilihanD())
                    .pilihanE(spg.getPilihanE())
                    .kunciJawaban(spg.getKunciJawaban())
                    .bobotNilai(spg.getBobotNilai())
                    .tipeSoal(spg.getTipeSoal() != null ? spg.getTipeSoal() : "PG_BIASA")
                    .urutan(spg.getUrutan())
                    .build();
            soalPGRepository.save(newPG);
            copiedPG++;
        }

        int copiedEssay = 0;
        for (var se : sourceEssay) {
            var newEssay = com.baknusbelajar.api.entity.SoalEssay.builder()
                    .ujianMapel(target)
                    .pertanyaan(se.getPertanyaan())
                    .kunciJawaban(se.getKunciJawaban())
                    .bobotNilai(se.getBobotNilai())
                    .urutan(se.getUrutan())
                    .build();
            soalEssayRepository.save(newEssay);
            copiedEssay++;
        }

        log.info("Successfully copied {} PG and {} Essay questions from exam {} to exam {}",
                copiedPG, copiedEssay, sourceUjianId, targetUjianId);

        java.util.Map<String, Object> resp = new java.util.HashMap<>();
        resp.put("success", true);
        resp.put("copiedPG", copiedPG);
        resp.put("copiedEssay", copiedEssay);
        resp.put("totalCopied", copiedPG + copiedEssay);
        resp.put("message", "Berhasil menyalin " + (copiedPG + copiedEssay) + " soal (" + copiedPG + " PG, " + copiedEssay + " Essay)");
        return resp;
    }

    public List<ExamPesertaDTO> getPesertaUjian(Long ujianId, Long kelasId, String statusFilter) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan (ID: " + ujianId + ")"));

        List<com.baknusbelajar.api.entity.Siswa> siswaList = new java.util.ArrayList<>();
        if (kelasId != null) {
            siswaList.addAll(siswaRepository.findByKelasId(kelasId));
        } else if (ujian.getKelasList() != null && !ujian.getKelasList().isEmpty()) {
            for (com.baknusbelajar.api.entity.Kelas k : ujian.getKelasList()) {
                siswaList.addAll(siswaRepository.findByKelasId(k.getId()));
            }
        } else if (ujian.getGuru() != null && ujian.getMapel() != null) {
            List<com.baknusbelajar.api.entity.GuruMapel> guruMapels = guruMapelRepository.findByGuruId(ujian.getGuru().getId())
                    .stream()
                    .filter(gm -> gm.getMapel() != null && gm.getMapel().getId().equals(ujian.getMapel().getId()))
                    .collect(Collectors.toList());
            for (com.baknusbelajar.api.entity.GuruMapel gm : guruMapels) {
                if (gm.getKelas() != null) {
                    siswaList.addAll(siswaRepository.findByKelasId(gm.getKelas().getId()));
                }
            }
        }

        // Deduplicate siswa
        Map<Long, com.baknusbelajar.api.entity.Siswa> distinctSiswa = siswaList.stream()
                .collect(Collectors.toMap(com.baknusbelajar.api.entity.Siswa::getId, s -> s, (s1, s2) -> s1, java.util.LinkedHashMap::new));

        // Batch load status & answers
        Map<Long, com.baknusbelajar.api.entity.SiswaUjianStatus> statusMap = siswaUjianStatusRepository.findByUjianMapelId(ujianId).stream()
                .filter(st -> st.getSiswa() != null)
                .collect(Collectors.toMap(st -> st.getSiswa().getId(), st -> st, (st1, st2) -> st1));

        // Pastikan siswa yang memiliki status ujian juga masuk jika belum ada di daftar
        for (com.baknusbelajar.api.entity.SiswaUjianStatus stRecord : statusMap.values()) {
            if (stRecord.getSiswa() != null && !distinctSiswa.containsKey(stRecord.getSiswa().getId())) {
                distinctSiswa.put(stRecord.getSiswa().getId(), stRecord.getSiswa());
            }
        }

        Map<Long, List<com.baknusbelajar.api.entity.JawabanPG>> pgMap = jawabanPGRepository.findBySoalPG_UjianMapel_Id(ujianId).stream()
                .filter(j -> j.getSiswa() != null)
                .collect(Collectors.groupingBy(j -> j.getSiswa().getId()));

        Map<Long, List<com.baknusbelajar.api.entity.JawabanSiswa>> essayMap = jawabanSiswaRepository.findBySoalEssay_UjianMapel_Id(ujianId).stream()
                .filter(j -> j.getSiswa() != null)
                .collect(Collectors.groupingBy(j -> j.getSiswa().getId()));

        Set<String> activeNisns = (examStatusService != null) ? examStatusService.getActiveStudents(ujianId, null) : Collections.emptySet();

        String normalizedStatusFilter = (statusFilter != null && !statusFilter.trim().isEmpty())
                ? statusFilter.trim().toUpperCase() : null;

        // Hitung total bobot maksimal ujian (PG + Essay) agar skala nilai konsisten 0 - 100 dengan ExamScoring (Penilaian Ujian)
        List<com.baknusbelajar.api.entity.SoalPG> allSoalPG = soalPGRepository.findByUjianMapelId(ujianId);
        List<com.baknusbelajar.api.entity.SoalEssay> allSoalEssay = soalEssayRepository.findByUjianMapelId(ujianId);

        double totalMaxBobot = 0.0;
        for (com.baknusbelajar.api.entity.SoalPG spg : allSoalPG) {
            totalMaxBobot += (spg.getBobotNilai() != null && spg.getBobotNilai() > 0 ? spg.getBobotNilai() : 2.0);
        }
        for (com.baknusbelajar.api.entity.SoalEssay se : allSoalEssay) {
            totalMaxBobot += (se.getBobotNilai() != null && se.getBobotNilai() > 0 ? se.getBobotNilai() : 10.0);
        }

        List<ExamPesertaDTO> result = new java.util.ArrayList<>();

        for (com.baknusbelajar.api.entity.Siswa siswa : distinctSiswa.values()) {
            com.baknusbelajar.api.entity.SiswaUjianStatus st = statusMap.get(siswa.getId());
            boolean isFinished = (st != null && Boolean.TRUE.equals(st.getStatusSelesai()));
            boolean isOnline = (siswa.getNisn() != null && activeNisns != null &&
                    activeNisns.stream().anyMatch(os -> os.startsWith(siswa.getNisn() + ":")));
            boolean hasStarted = (st != null && st.getWaktuMulaiSiswa() != null);

            String statusStr;
            Double nilai = null;
            java.time.LocalDateTime waktuMulai = null;
            java.time.LocalDateTime waktuSelesai = null;

            if (isFinished) {
                statusStr = "SUDAH";
                waktuMulai = st.getWaktuMulaiSiswa();
                waktuSelesai = st.getWaktuSelesai();

                double totalPg = pgMap.getOrDefault(siswa.getId(), Collections.emptyList()).stream()
                        .mapToDouble(p -> p.getSkor() != null ? p.getSkor() : 0.0).sum();
                double totalEssay = essayMap.getOrDefault(siswa.getId(), Collections.emptyList()).stream()
                        .mapToDouble(e -> e.getSkorFinalGuru() != null ? e.getSkorFinalGuru() : (e.getSkorAi() != null ? e.getSkorAi() : 0.0)).sum();

                double rawScore = totalPg + totalEssay;
                if (totalMaxBobot > 0.0) {
                    double scaled = (rawScore / totalMaxBobot) * 100.0;
                    if (scaled > 100.0) scaled = 100.0;
                    if (scaled < 0.0) scaled = 0.0;
                    nilai = Math.round(scaled * 10.0) / 10.0;
                } else {
                    nilai = Math.round(rawScore * 10.0) / 10.0;
                }
            } else if (hasStarted || isOnline) {
                statusStr = "SEDANG";
                waktuMulai = (st != null) ? st.getWaktuMulaiSiswa() : null;
            } else {
                statusStr = "BELUM";
            }

            // Filter check
            if (normalizedStatusFilter != null) {
                boolean match = false;
                if ((normalizedStatusFilter.equals("SUDAH") || normalizedStatusFilter.equals("SELESAI")) && statusStr.equals("SUDAH")) {
                    match = true;
                } else if ((normalizedStatusFilter.equals("SEDANG") || normalizedStatusFilter.equals("SEDANG_MENGERJAKAN")) && statusStr.equals("SEDANG")) {
                    match = true;
                } else if (normalizedStatusFilter.equals("BELUM") && statusStr.equals("BELUM")) {
                    match = true;
                }
                if (!match) {
                    continue;
                }
            }

            ExamPesertaDTO dto = ExamPesertaDTO.builder()
                    .siswaId(siswa.getId())
                    .nama(siswa.getNamaLengkap())
                    .nisn(siswa.getNisn())
                    .kelasId(siswa.getKelas() != null ? siswa.getKelas().getId() : null)
                    .namaKelas(siswa.getKelas() != null ? siswa.getKelas().getNamaKelas() : "-")
                    .status(statusStr)
                    .nilai(nilai)
                    .waktuMulai(waktuMulai)
                    .waktuSelesai(waktuSelesai)
                    .build();

            result.add(dto);
        }

        result.sort(Comparator.comparing(ExamPesertaDTO::getNama, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    
    public UjianMapelDTO getUjianById(Long id) {
        UjianMapel entity = ujianMapelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ujian tidak ditemukan (ID: " + id + ")"));
        return mapToDTO(entity, true);
    }

    private List<ExamPesertaDTO> getAuthorizedStudentPeserta(Long ujianId, Long currentUserId, Collection<? extends GrantedAuthority> authorities) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ujian tidak ditemukan (ID: " + ujianId + ")"));

        boolean isAdminOrTu = authorities != null && authorities.stream().anyMatch(a ->
                "ROLE_ADMIN".equals(a.getAuthority()) ||
                "ROLE_TU".equals(a.getAuthority()) ||
                "ROLE_CO_ADMIN".equals(a.getAuthority()));

        if (!isAdminOrTu) {
            Guru guru = guruRepository.findByUserId(currentUserId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Data profil guru tidak ditemukan"));

            boolean isCoAdmin = Boolean.TRUE.equals(guru.getIsCoAdmin());
            if (!isCoAdmin) {
                if (ujian.getGuru() == null || !ujian.getGuru().getId().equals(guru.getId())) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                            "Akses ditolak: Anda hanya berhak mengunduh data rekap ujian untuk mata pelajaran yang Anda ampu.");
                }
            }
        }

        List<ExamPesertaDTO> rawPesertaList = getPesertaUjian(ujianId, null, null);
        java.util.Set<Long> nonStudentIds = new java.util.HashSet<>();
        List<Long> allSiswaIds = rawPesertaList.stream()
                .map(ExamPesertaDTO::getSiswaId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (!allSiswaIds.isEmpty()) {
            for (com.baknusbelajar.api.entity.Siswa sw : siswaRepository.findAllById(allSiswaIds)) {
                if (sw.getUser() != null && sw.getUser().getRole() != null) {
                    String r = sw.getUser().getRole().trim().toUpperCase();
                    if ("ADMIN".equals(r) || "GURU".equals(r) || "TU".equals(r) || "CO_ADMIN".equals(r)) {
                        nonStudentIds.add(sw.getId());
                    }
                }
            }
        }
        return rawPesertaList.stream()
                .filter(p -> p.getSiswaId() == null || !nonStudentIds.contains(p.getSiswaId()))
                .collect(Collectors.toList());
    }

    public Map<String, Object> getAvailableExportDates(Long ujianId, Long currentUserId, Collection<? extends GrantedAuthority> authorities) {
        List<ExamPesertaDTO> pesertaList = getAuthorizedStudentPeserta(ujianId, currentUserId, authorities);
        Map<java.time.LocalDate, Long> countsByDate = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());

        for (ExamPesertaDTO p : pesertaList) {
            java.time.LocalDateTime refTime = p.getWaktuSelesai() != null ? p.getWaktuSelesai() : p.getWaktuMulai();
            if (refTime != null) {
                countsByDate.merge(refTime.toLocalDate(), 1L, Long::sum);
            }
        }

        List<Map<String, Object>> dates = countsByDate.entrySet().stream()
                .map(e -> {
                    Map<String, Object> item = new java.util.HashMap<>();
                    item.put("date", e.getKey().toString());
                    item.put("count", e.getValue());
                    return item;
                })
                .collect(Collectors.toList());

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("today", java.time.LocalDate.now().toString());
        result.put("dates", dates);
        return result;
    }

    public byte[] exportPesertaExcel(Long ujianId, Long currentUserId, Collection<? extends GrantedAuthority> authorities) {
        return exportPesertaExcel(ujianId, currentUserId, authorities, null);
    }

    public byte[] exportPesertaExcel(Long ujianId, Long currentUserId, Collection<? extends GrantedAuthority> authorities, String tanggal) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ujian tidak ditemukan (ID: " + ujianId + ")"));

        // 1 & 2. Otorisasi dan ambil seluruh data peserta (kecualikan akun GURU/ADMIN/TU)
        List<ExamPesertaDTO> pesertaList = getAuthorizedStudentPeserta(ujianId, currentUserId, authorities);

        if (tanggal != null && !tanggal.isBlank() && !"ALL".equalsIgnoreCase(tanggal.trim())) {
            java.time.LocalDate filterDate;
            try {
                filterDate = java.time.LocalDate.parse(tanggal.trim());
            } catch (Exception e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Format tanggal tidak valid (gunakan YYYY-MM-DD)");
            }
            pesertaList = pesertaList.stream()
                    .filter(p -> {
                        java.time.LocalDateTime refTime = p.getWaktuSelesai() != null ? p.getWaktuSelesai() : p.getWaktuMulai();
                        return refTime != null && refTime.toLocalDate().equals(filterDate);
                    })
                    .collect(Collectors.toList());
        }

        // Urutkan berdasarkan: Kelas ASC, Nama Siswa ASC
        pesertaList.sort((a, b) -> {
            String k1 = a.getNamaKelas() != null ? a.getNamaKelas() : "";
            String k2 = b.getNamaKelas() != null ? b.getNamaKelas() : "";
            int compKelas = k1.compareToIgnoreCase(k2);
            if (compKelas != 0) return compKelas;
            String n1 = a.getNama() != null ? a.getNama() : "";
            String n2 = b.getNama() != null ? b.getNama() : "";
            return n1.compareToIgnoreCase(n2);
        });

        // 3. Hitung statistik
        int totalPeserta = pesertaList.size();
        long sudahSelesai = pesertaList.stream().filter(p -> "SUDAH".equalsIgnoreCase(p.getStatus())).count();
        long sedangMengerjakan = pesertaList.stream().filter(p -> "SEDANG".equalsIgnoreCase(p.getStatus())).count();
        long belumMengerjakan = pesertaList.stream().filter(p -> "BELUM".equalsIgnoreCase(p.getStatus())).count();
        double persenSelesai = totalPeserta > 0 ? (sudahSelesai * 100.0 / totalPeserta) : 0.0;

        // 3b. Ambil daftar soal PG & Essay (terurut sesuai urutan) dan seluruh jawaban siswa
        List<com.baknusbelajar.api.entity.SoalPG> pgSoalList = new java.util.ArrayList<>(soalPGRepository.findByUjianMapelId(ujianId));
        pgSoalList.sort((a, b) -> {
            int u1 = a.getUrutan() != null ? a.getUrutan() : Integer.MAX_VALUE;
            int u2 = b.getUrutan() != null ? b.getUrutan() : Integer.MAX_VALUE;
            int cmp = Integer.compare(u1, u2);
            return cmp != 0 ? cmp : Long.compare(a.getId(), b.getId());
        });

        List<com.baknusbelajar.api.entity.SoalEssay> essaySoalList = new java.util.ArrayList<>(soalEssayRepository.findByUjianMapelId(ujianId));
        essaySoalList.sort((a, b) -> {
            int u1 = a.getUrutan() != null ? a.getUrutan() : Integer.MAX_VALUE;
            int u2 = b.getUrutan() != null ? b.getUrutan() : Integer.MAX_VALUE;
            int cmp = Integer.compare(u1, u2);
            return cmp != 0 ? cmp : Long.compare(a.getId(), b.getId());
        });

        Map<Long, Map<Long, com.baknusbelajar.api.entity.JawabanPG>> pgAnsMap = new java.util.HashMap<>();
        for (com.baknusbelajar.api.entity.JawabanPG jpg : jawabanPGRepository.findBySoalPG_UjianMapel_Id(ujianId)) {
            if (jpg.getSiswa() != null && jpg.getSoalPG() != null) {
                pgAnsMap.computeIfAbsent(jpg.getSiswa().getId(), k -> new java.util.HashMap<>())
                        .put(jpg.getSoalPG().getId(), jpg);
            }
        }

        Map<Long, Map<Long, com.baknusbelajar.api.entity.JawabanSiswa>> essayAnsMap = new java.util.HashMap<>();
        for (com.baknusbelajar.api.entity.JawabanSiswa je : jawabanSiswaRepository.findBySoalEssay_UjianMapel_Id(ujianId)) {
            if (je.getSiswa() != null && je.getSoalEssay() != null) {
                essayAnsMap.computeIfAbsent(je.getSiswa().getId(), k -> new java.util.HashMap<>())
                        .put(je.getSoalEssay().getId(), je);
            }
        }

        // 4. Generate Workbook dengan Apache POI
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            String rawSheetName = ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "Rekap_Ujian";
            String safeSheetName = WorkbookUtil.createSafeSheetName(rawSheetName);
            Sheet sheet = workbook.createSheet(safeSheetName);
            sheet.setDisplayGridlines(true);

            // Styling - Font
            Font fontTitle = workbook.createFont();
            fontTitle.setFontName("Arial");
            fontTitle.setFontHeightInPoints((short) 13);
            fontTitle.setBold(true);
            fontTitle.setColor(IndexedColors.DARK_BLUE.getIndex());

            Font fontSubtitle = workbook.createFont();
            fontSubtitle.setFontName("Arial");
            fontSubtitle.setFontHeightInPoints((short) 10);
            fontSubtitle.setBold(true);
            fontSubtitle.setColor(IndexedColors.GREY_50_PERCENT.getIndex());

            Font fontBold = workbook.createFont();
            fontBold.setFontName("Arial");
            fontBold.setFontHeightInPoints((short) 10);
            fontBold.setBold(true);

            Font fontRegular = workbook.createFont();
            fontRegular.setFontName("Arial");
            fontRegular.setFontHeightInPoints((short) 10);

            Font fontHeader = workbook.createFont();
            fontHeader.setFontName("Arial");
            fontHeader.setFontHeightInPoints((short) 10);
            fontHeader.setBold(true);
            fontHeader.setColor(IndexedColors.WHITE.getIndex());

            // Header Style
            CellStyle styleHeader = workbook.createCellStyle();
            styleHeader.setFont(fontHeader);
            styleHeader.setFillForegroundColor(IndexedColors.ROYAL_BLUE.getIndex());
            styleHeader.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            styleHeader.setAlignment(HorizontalAlignment.CENTER);
            styleHeader.setVerticalAlignment(VerticalAlignment.CENTER);
            styleHeader.setBorderTop(BorderStyle.THIN);
            styleHeader.setBorderBottom(BorderStyle.THIN);
            styleHeader.setBorderLeft(BorderStyle.THIN);
            styleHeader.setBorderRight(BorderStyle.THIN);

            // Cell Styles
            CellStyle styleCenter = workbook.createCellStyle();
            styleCenter.setFont(fontRegular);
            styleCenter.setAlignment(HorizontalAlignment.CENTER);
            styleCenter.setVerticalAlignment(VerticalAlignment.CENTER);
            styleCenter.setBorderTop(BorderStyle.THIN);
            styleCenter.setBorderBottom(BorderStyle.THIN);
            styleCenter.setBorderLeft(BorderStyle.THIN);
            styleCenter.setBorderRight(BorderStyle.THIN);

            CellStyle styleLeft = workbook.createCellStyle();
            styleLeft.setFont(fontRegular);
            styleLeft.setAlignment(HorizontalAlignment.LEFT);
            styleLeft.setVerticalAlignment(VerticalAlignment.CENTER);
            styleLeft.setBorderTop(BorderStyle.THIN);
            styleLeft.setBorderBottom(BorderStyle.THIN);
            styleLeft.setBorderLeft(BorderStyle.THIN);
            styleLeft.setBorderRight(BorderStyle.THIN);

            CellStyle styleScore = workbook.createCellStyle();
            styleScore.setFont(fontBold);
            styleScore.setAlignment(HorizontalAlignment.CENTER);
            styleScore.setVerticalAlignment(VerticalAlignment.CENTER);
            styleScore.setBorderTop(BorderStyle.THIN);
            styleScore.setBorderBottom(BorderStyle.THIN);
            styleScore.setBorderLeft(BorderStyle.THIN);
            styleScore.setBorderRight(BorderStyle.THIN);

            // Status: SUDAH (Green)
            CellStyle styleSudah = workbook.createCellStyle();
            styleSudah.cloneStyleFrom(styleCenter);
            Font fontSudah = workbook.createFont();
            fontSudah.setFontName("Arial");
            fontSudah.setFontHeightInPoints((short) 10);
            fontSudah.setBold(true);
            fontSudah.setColor(IndexedColors.DARK_GREEN.getIndex());
            styleSudah.setFont(fontSudah);
            styleSudah.setFillForegroundColor(IndexedColors.LIGHT_GREEN.getIndex());
            styleSudah.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Status: SEDANG (Yellow/Orange)
            CellStyle styleSedang = workbook.createCellStyle();
            styleSedang.cloneStyleFrom(styleCenter);
            Font fontSedang = workbook.createFont();
            fontSedang.setFontName("Arial");
            fontSedang.setFontHeightInPoints((short) 10);
            fontSedang.setBold(true);
            fontSedang.setColor(IndexedColors.DARK_YELLOW.getIndex());
            styleSedang.setFont(fontSedang);
            styleSedang.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
            styleSedang.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Status: BELUM (Rose/Red)
            CellStyle styleBelum = workbook.createCellStyle();
            styleBelum.cloneStyleFrom(styleCenter);
            Font fontBelum = workbook.createFont();
            fontBelum.setFontName("Arial");
            fontBelum.setFontHeightInPoints((short) 10);
            fontBelum.setBold(true);
            fontBelum.setColor(IndexedColors.RED.getIndex());
            styleBelum.setFont(fontBelum);
            styleBelum.setFillForegroundColor(IndexedColors.ROSE.getIndex());
            styleBelum.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Meta styles
            CellStyle styleTitle = workbook.createCellStyle();
            styleTitle.setFont(fontTitle);

            CellStyle styleSubtitle = workbook.createCellStyle();
            styleSubtitle.setFont(fontSubtitle);

            CellStyle styleMetaLabel = workbook.createCellStyle();
            styleMetaLabel.setFont(fontBold);

            CellStyle styleMetaVal = workbook.createCellStyle();
            styleMetaVal.setFont(fontRegular);

            // Row 0: Title
            Row r0 = sheet.createRow(0);
            Cell c0 = r0.createCell(0);
            c0.setCellValue("REKAPITULASI STATUS PENGERJAAN & NILAI UJIAN CBT");
            c0.setCellStyle(styleTitle);

            // Row 1: Subtitle
            Row r1 = sheet.createRow(1);
            Cell c1 = r1.createCell(0);
            c1.setCellValue("SMK BAKTI NUSANTARA 666");
            c1.setCellStyle(styleSubtitle);

            // Metadata info
            String eventName = ujian.getEventUjian() != null ? ujian.getEventUjian().getNamaEvent() : "-";
            String mapelName = ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "-";
            String guruName = ujian.getGuru() != null ? ujian.getGuru().getNamaLengkap() : "-";
            String durasiStr = (ujian.getDurasi() != null && ujian.getDurasi() > 0) ? ujian.getDurasi() + " Menit" : "Tanpa Batas Waktu";
            String waktuMulaiStr = ujian.getWaktuMulai() != null ? ujian.getWaktuMulai().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "-";
            String waktuSelesaiStr = ujian.getWaktuSelesai() != null ? ujian.getWaktuSelesai().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) : "-";
            String exportTimeStr = java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")) + " WIB";

            String[][] meta = {
                    {"Mata Pelajaran", ": " + mapelName},
                    {"Event Ujian", ": " + eventName},
                    {"Guru Pengampu", ": " + guruName},
                    {"Waktu Pelaksanaan", ": " + waktuMulaiStr + " s/d " + waktuSelesaiStr + " (" + durasiStr + ")"},
                    {"Waktu Unduh Data", ": " + exportTimeStr}
            };

            for (int i = 0; i < meta.length; i++) {
                Row r = sheet.createRow(3 + i);
                Cell cL = r.createCell(0);
                cL.setCellValue(meta[i][0]);
                cL.setCellStyle(styleMetaLabel);

                Cell cV = r.createCell(1);
                cV.setCellValue(meta[i][1]);
                cV.setCellStyle(styleMetaVal);
            }

            // Summary Card Row (Row 9)
            Row rSummary = sheet.createRow(9);
            CellStyle styleSummaryBox = workbook.createCellStyle();
            styleSummaryBox.setFont(fontBold);
            styleSummaryBox.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            styleSummaryBox.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            styleSummaryBox.setBorderTop(BorderStyle.THIN);
            styleSummaryBox.setBorderBottom(BorderStyle.THIN);
            styleSummaryBox.setBorderLeft(BorderStyle.THIN);
            styleSummaryBox.setBorderRight(BorderStyle.THIN);

            Cell cSum = rSummary.createCell(0);
            cSum.setCellValue(String.format("RINGKASAN: Total Siswa: %d | Sudah Selesai: %d (%.1f%%) | Sedang Mengerjakan: %d | Belum Mengerjakan: %d",
                    totalPeserta, sudahSelesai, persenSelesai, sedangMengerjakan, belumMengerjakan));
            cSum.setCellStyle(styleSummaryBox);

            // Sub-Header Info Kunci & Bobot (Row 10)
            CellStyle styleSubHeader = workbook.createCellStyle();
            styleSubHeader.setFont(fontBold);
            styleSubHeader.setFillForegroundColor(IndexedColors.PALE_BLUE.getIndex());
            styleSubHeader.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            styleSubHeader.setAlignment(HorizontalAlignment.CENTER);
            styleSubHeader.setVerticalAlignment(VerticalAlignment.CENTER);
            styleSubHeader.setBorderTop(BorderStyle.THIN);
            styleSubHeader.setBorderBottom(BorderStyle.THIN);
            styleSubHeader.setBorderLeft(BorderStyle.THIN);
            styleSubHeader.setBorderRight(BorderStyle.THIN);

            Row subHeaderRow = sheet.createRow(10);
            subHeaderRow.setHeightInPoints(20);
            for (int c = 0; c < 9; c++) {
                Cell sc = subHeaderRow.createCell(c);
                sc.setCellValue(c == 8 ? "Kunci / Max:" : "");
                sc.setCellStyle(styleSubHeader);
            }

            // Table Header (Row 11)
            Row headerRow = sheet.createRow(11);
            headerRow.setHeightInPoints(24);
            List<String> headerList = new java.util.ArrayList<>(java.util.Arrays.asList(
                    "No", "NISN", "Nama Lengkap Siswa", "Kelas", "Status Ujian",
                    "Nilai Akhir", "Waktu Mulai", "Waktu Selesai", "Durasi Pengerjaan"
            ));

            int colCursor = 9;
            for (int qIdx = 0; qIdx < pgSoalList.size(); qIdx++) {
                com.baknusbelajar.api.entity.SoalPG spg = pgSoalList.get(qIdx);
                int noSoal = qIdx + 1;
                headerList.add("PG " + noSoal + " (Jwb)");
                headerList.add("PG " + noSoal + " (Skor)");

                Cell scJwb = subHeaderRow.createCell(colCursor++);
                scJwb.setCellValue("Kunci: " + (spg.getKunciJawaban() != null ? spg.getKunciJawaban() : "-"));
                scJwb.setCellStyle(styleSubHeader);

                Cell scSkor = subHeaderRow.createCell(colCursor++);
                scSkor.setCellValue("Max: " + (spg.getBobotNilai() != null ? spg.getBobotNilai() : 0));
                scSkor.setCellStyle(styleSubHeader);
            }
            for (int qIdx = 0; qIdx < essaySoalList.size(); qIdx++) {
                com.baknusbelajar.api.entity.SoalEssay se = essaySoalList.get(qIdx);
                int noSoal = qIdx + 1;
                headerList.add("Essay " + noSoal + " (Jwb)");
                headerList.add("Essay " + noSoal + " (Skor)");

                Cell scJwb = subHeaderRow.createCell(colCursor++);
                scJwb.setCellValue("Essay " + noSoal);
                scJwb.setCellStyle(styleSubHeader);

                Cell scSkor = subHeaderRow.createCell(colCursor++);
                scSkor.setCellValue("Max: " + (se.getBobotNilai() != null ? se.getBobotNilai() : 0));
                scSkor.setCellStyle(styleSubHeader);
            }

            for (int i = 0; i < headerList.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headerList.get(i));
                cell.setCellStyle(styleHeader);
            }

            // Data Rows (Row 12+)
            int rowIdx = 12;
            for (int i = 0; i < pesertaList.size(); i++) {
                ExamPesertaDTO p = pesertaList.get(i);
                Row row = sheet.createRow(rowIdx++);
                row.setHeightInPoints(19);

                // 0: No
                Cell cNo = row.createCell(0);
                cNo.setCellValue(i + 1);
                cNo.setCellStyle(styleCenter);

                // 1: NISN
                Cell cNisn = row.createCell(1);
                cNisn.setCellValue(p.getNisn() != null ? p.getNisn() : "-");
                cNisn.setCellStyle(styleCenter);

                // 2: Nama Lengkap
                Cell cNama = row.createCell(2);
                cNama.setCellValue(p.getNama() != null ? p.getNama() : "-");
                cNama.setCellStyle(styleLeft);

                // 3: Kelas
                Cell cKelas = row.createCell(3);
                cKelas.setCellValue(p.getNamaKelas() != null ? p.getNamaKelas() : "-");
                cKelas.setCellStyle(styleCenter);

                // 4: Status Ujian
                Cell cStatus = row.createCell(4);
                String st = p.getStatus() != null ? p.getStatus().toUpperCase() : "BELUM";
                if ("SUDAH".equals(st)) {
                    cStatus.setCellValue("SUDAH SELESAI");
                    cStatus.setCellStyle(styleSudah);
                } else if ("SEDANG".equals(st)) {
                    cStatus.setCellValue("SEDANG MENGERJAKAN");
                    cStatus.setCellStyle(styleSedang);
                } else {
                    cStatus.setCellValue("BELUM MENGERJAKAN");
                    cStatus.setCellStyle(styleBelum);
                }

                // 5: Nilai Akhir
                Cell cNilai = row.createCell(5);
                if ("SUDAH".equals(st) && p.getNilai() != null) {
                    cNilai.setCellValue(p.getNilai());
                } else {
                    cNilai.setCellValue("-");
                }
                cNilai.setCellStyle(styleScore);

                // 6: Waktu Mulai
                Cell cMul = row.createCell(6);
                if (p.getWaktuMulai() != null) {
                    cMul.setCellValue(p.getWaktuMulai().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")));
                } else {
                    cMul.setCellValue("-");
                }
                cMul.setCellStyle(styleCenter);

                // 7: Waktu Selesai
                Cell cSel = row.createCell(7);
                if (p.getWaktuSelesai() != null) {
                    cSel.setCellValue(p.getWaktuSelesai().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")));
                } else {
                    cSel.setCellValue("-");
                }
                cSel.setCellStyle(styleCenter);

                // 8: Durasi Pengerjaan
                Cell cDur = row.createCell(8);
                if (p.getWaktuMulai() != null && p.getWaktuSelesai() != null) {
                    long diffSeconds = java.time.Duration.between(p.getWaktuMulai(), p.getWaktuSelesai()).getSeconds();
                    if (diffSeconds >= 0) {
                        long m = diffSeconds / 60;
                        long s = diffSeconds % 60;
                        cDur.setCellValue(m + "m " + s + "s");
                    } else {
                        cDur.setCellValue("Selesai");
                    }
                } else if ("SUDAH".equals(st)) {
                    cDur.setCellValue("Selesai");
                } else if ("SEDANG".equals(st)) {
                    cDur.setCellValue("Pengerjaan");
                } else {
                    cDur.setCellValue("-");
                }
                cDur.setCellStyle(styleCenter);

                // 9+: Jawaban & Nilai Per Soal (PG & Essay)
                Map<Long, com.baknusbelajar.api.entity.JawabanPG> sPgMap = p.getSiswaId() != null ? pgAnsMap.get(p.getSiswaId()) : null;
                Map<Long, com.baknusbelajar.api.entity.JawabanSiswa> sEssayMap = p.getSiswaId() != null ? essayAnsMap.get(p.getSiswaId()) : null;
                int dCol = 9;

                for (com.baknusbelajar.api.entity.SoalPG spg : pgSoalList) {
                    com.baknusbelajar.api.entity.JawabanPG ans = sPgMap != null ? sPgMap.get(spg.getId()) : null;
                    Cell cJwb = row.createCell(dCol++);
                    Cell cSkor = row.createCell(dCol++);

                    if (ans != null) {
                        cJwb.setCellValue(ans.getJawaban() != null ? ans.getJawaban() : "-");
                        if (Boolean.TRUE.equals(ans.getIsCorrect())) {
                            cJwb.setCellStyle(styleSudah);
                        } else if (ans.getSkor() != null && ans.getSkor() > 0) {
                            cJwb.setCellStyle(styleSedang);
                        } else {
                            cJwb.setCellStyle(styleBelum);
                        }

                        if (ans.getSkor() != null) {
                            cSkor.setCellValue(ans.getSkor());
                        } else {
                            cSkor.setCellValue(0);
                        }
                        cSkor.setCellStyle(styleCenter);
                    } else {
                        cJwb.setCellValue("-");
                        cJwb.setCellStyle(styleCenter);
                        cSkor.setCellValue("-");
                        cSkor.setCellStyle(styleCenter);
                    }
                }

                for (com.baknusbelajar.api.entity.SoalEssay se : essaySoalList) {
                    com.baknusbelajar.api.entity.JawabanSiswa ans = sEssayMap != null ? sEssayMap.get(se.getId()) : null;
                    Cell cJwb = row.createCell(dCol++);
                    Cell cSkor = row.createCell(dCol++);

                    if (ans != null) {
                        String cleanAns = cleanHtmlForExcel(ans.getTeksJawaban());
                        cJwb.setCellValue(cleanAns);
                        cJwb.setCellStyle(styleLeft);

                        Double finalScore = ans.getSkorFinalGuru() != null ? ans.getSkorFinalGuru() : ans.getSkorAi();
                        if (finalScore != null) {
                            cSkor.setCellValue(finalScore);
                        } else {
                            cSkor.setCellValue("-");
                        }
                        cSkor.setCellStyle(styleCenter);
                    } else {
                        cJwb.setCellValue("-");
                        cJwb.setCellStyle(styleCenter);
                        cSkor.setCellValue("-");
                        cSkor.setCellStyle(styleCenter);
                    }
                }
            }

            // Auto-size columns with padding and sensible max width
            for (int i = 0; i < headerList.size(); i++) {
                sheet.autoSizeColumn(i);
                int currentWidth = sheet.getColumnWidth(i);
                sheet.setColumnWidth(i, Math.min(Math.max(currentWidth + 1000, 2800), 12000));
            }

            // Sheet 2: Daftar Soal & Kunci Referensi
            Sheet soalSheet = workbook.createSheet("Daftar Soal & Kunci");
            soalSheet.setDisplayGridlines(true);
            CellStyle styleSoalWrap = workbook.createCellStyle();
            styleSoalWrap.cloneStyleFrom(styleLeft);
            styleSoalWrap.setWrapText(true);
            styleSoalWrap.setVerticalAlignment(VerticalAlignment.TOP);

            Row sHeader = soalSheet.createRow(0);
            sHeader.setHeightInPoints(24);
            String[] sHeaders = {"No", "Kode Kolom", "Tipe Soal", "Pertanyaan", "Kunci Jawaban", "Bobot Maksimal"};
            for (int i = 0; i < sHeaders.length; i++) {
                Cell cell = sHeader.createCell(i);
                cell.setCellValue(sHeaders[i]);
                cell.setCellStyle(styleHeader);
            }

            int sRowIdx = 1;
            int nomorRef = 1;
            for (int qIdx = 0; qIdx < pgSoalList.size(); qIdx++) {
                com.baknusbelajar.api.entity.SoalPG spg = pgSoalList.get(qIdx);
                String qText = cleanHtmlForExcel(spg.getPertanyaan());
                Row r = soalSheet.createRow(sRowIdx++);
                r.setHeightInPoints(estimateWrappedRowHeight(qText, 85));
                Cell r0c = r.createCell(0); r0c.setCellValue(nomorRef++); r0c.setCellStyle(styleCenter);
                Cell r1c = r.createCell(1); r1c.setCellValue("PG " + (qIdx + 1)); r1c.setCellStyle(styleCenter);
                Cell r2c = r.createCell(2); r2c.setCellValue(spg.getTipeSoal() != null ? spg.getTipeSoal() : "PG_BIASA"); r2c.setCellStyle(styleCenter);
                Cell r3c = r.createCell(3); r3c.setCellValue(qText); r3c.setCellStyle(styleSoalWrap);
                Cell r4c = r.createCell(4); r4c.setCellValue(spg.getKunciJawaban() != null ? spg.getKunciJawaban() : "-"); r4c.setCellStyle(styleCenter);
                Cell r5c = r.createCell(5); r5c.setCellValue(spg.getBobotNilai() != null ? spg.getBobotNilai() : 0); r5c.setCellStyle(styleCenter);
            }
            for (int qIdx = 0; qIdx < essaySoalList.size(); qIdx++) {
                com.baknusbelajar.api.entity.SoalEssay se = essaySoalList.get(qIdx);
                String qText = cleanHtmlForExcel(se.getPertanyaan());
                String kText = cleanHtmlForExcel(se.getKunciJawaban());
                Row r = soalSheet.createRow(sRowIdx++);
                r.setHeightInPoints(estimateWrappedRowHeight(qText, 85));
                Cell r0c = r.createCell(0); r0c.setCellValue(nomorRef++); r0c.setCellStyle(styleCenter);
                Cell r1c = r.createCell(1); r1c.setCellValue("Essay " + (qIdx + 1)); r1c.setCellStyle(styleCenter);
                Cell r2c = r.createCell(2); r2c.setCellValue("ESSAY"); r2c.setCellStyle(styleCenter);
                Cell r3c = r.createCell(3); r3c.setCellValue(qText); r3c.setCellStyle(styleSoalWrap);
                Cell r4c = r.createCell(4); r4c.setCellValue(kText); r4c.setCellStyle(styleSoalWrap);
                Cell r5c = r.createCell(5); r5c.setCellValue(se.getBobotNilai() != null ? se.getBobotNilai() : 0); r5c.setCellStyle(styleCenter);
            }
            int[] colWidths = {1800, 3600, 4400, 24000, 7500, 4400};
            for (int i = 0; i < colWidths.length; i++) {
                soalSheet.setColumnWidth(i, colWidths[i]);
            }

            // Sheet 3: Analisa Per Butir Soal
            Sheet itemAnalysisSheet = workbook.createSheet("Analisa Per Butir Soal");
            itemAnalysisSheet.setDisplayGridlines(true);
            Row iaHeader = itemAnalysisSheet.createRow(0);
            iaHeader.setHeightInPoints(24);
            String[] iaHeaders = {
                "No", "Kode Soal", "Tipe Soal", "Kunci / Max Bobot",
                "Peserta Selesai", "Menjawab", "Benar / Penuh", "Sebagian",
                "Salah / Skor 0", "Tidak Dijawab", "Daya Serap (%)", "Tingkat Kesukaran", "Distribusi Jawaban"
            };
            for (int i = 0; i < iaHeaders.length; i++) {
                Cell cell = iaHeader.createCell(i);
                cell.setCellValue(iaHeaders[i]);
                cell.setCellStyle(styleHeader);
            }

            List<ExamPesertaDTO> finishedList = pesertaList.stream()
                    .filter(p -> "SUDAH".equalsIgnoreCase(p.getStatus()))
                    .collect(Collectors.toList());
            int totalSelesaiCount = finishedList.size();

            int iaRowIdx = 1;
            int iaNo = 1;
            for (int qIdx = 0; qIdx < pgSoalList.size(); qIdx++) {
                com.baknusbelajar.api.entity.SoalPG spg = pgSoalList.get(qIdx);
                double maxBobot = (spg.getBobotNilai() != null && spg.getBobotNilai() > 0) ? spg.getBobotNilai() : 2.0;
                int answered = 0, fullCorrect = 0, partial = 0, wrongZero = 0, unanswered = 0;
                double sumScore = 0.0;
                Map<String, Integer> distMap = new java.util.TreeMap<>();

                for (ExamPesertaDTO p : finishedList) {
                    Map<Long, com.baknusbelajar.api.entity.JawabanPG> sPgMap = p.getSiswaId() != null ? pgAnsMap.get(p.getSiswaId()) : null;
                    com.baknusbelajar.api.entity.JawabanPG ans = sPgMap != null ? sPgMap.get(spg.getId()) : null;
                    if (ans == null || ans.getJawaban() == null || ans.getJawaban().trim().isEmpty()) {
                        unanswered++;
                    } else {
                        answered++;
                        String ansKey = ans.getJawaban().trim().toUpperCase();
                        distMap.merge(ansKey, 1, Integer::sum);
                        double sk = ans.getSkor() != null ? ans.getSkor() : 0.0;
                        sumScore += sk;
                        if (Boolean.TRUE.equals(ans.getIsCorrect()) || sk >= maxBobot - 0.001) {
                            fullCorrect++;
                        } else if (sk > 0.0) {
                            partial++;
                        } else {
                            wrongZero++;
                        }
                    }
                }

                double dayaSerap = (totalSelesaiCount > 0 && maxBobot > 0) ? (sumScore / (totalSelesaiCount * maxBobot)) * 100.0 : 0.0;
                String diffLabel = totalSelesaiCount == 0 ? "-" : (dayaSerap >= 70.0 ? "Mudah" : (dayaSerap >= 30.0 ? "Sedang" : "Sukar"));
                String distStr = distMap.isEmpty() ? "-" : distMap.entrySet().stream()
                        .map(e -> e.getKey() + ": " + e.getValue())
                        .collect(Collectors.joining(" | "));

                Row r = itemAnalysisSheet.createRow(iaRowIdx++);
                r.setHeightInPoints(20);
                r.createCell(0).setCellValue(iaNo++); r.getCell(0).setCellStyle(styleCenter);
                r.createCell(1).setCellValue("PG " + (qIdx + 1)); r.getCell(1).setCellStyle(styleCenter);
                r.createCell(2).setCellValue(spg.getTipeSoal() != null ? spg.getTipeSoal() : "PG_BIASA"); r.getCell(2).setCellStyle(styleCenter);
                r.createCell(3).setCellValue((spg.getKunciJawaban() != null ? spg.getKunciJawaban() : "-") + " (Max: " + maxBobot + ")"); r.getCell(3).setCellStyle(styleCenter);
                r.createCell(4).setCellValue(totalSelesaiCount); r.getCell(4).setCellStyle(styleCenter);
                r.createCell(5).setCellValue(answered); r.getCell(5).setCellStyle(styleCenter);
                r.createCell(6).setCellValue(fullCorrect); r.getCell(6).setCellStyle(styleSudah);
                r.createCell(7).setCellValue(partial); r.getCell(7).setCellStyle(styleSedang);
                r.createCell(8).setCellValue(wrongZero); r.getCell(8).setCellStyle(styleBelum);
                r.createCell(9).setCellValue(unanswered); r.getCell(9).setCellStyle(styleCenter);
                r.createCell(10).setCellValue(Math.round(dayaSerap * 10.0) / 10.0); r.getCell(10).setCellStyle(styleScore);
                Cell cDiff = r.createCell(11);
                cDiff.setCellValue(diffLabel);
                cDiff.setCellStyle("Mudah".equals(diffLabel) ? styleSudah : ("Sedang".equals(diffLabel) ? styleSedang : ("Sukar".equals(diffLabel) ? styleBelum : styleCenter)));
                r.createCell(12).setCellValue(distStr); r.getCell(12).setCellStyle(styleLeft);
            }

            for (int qIdx = 0; qIdx < essaySoalList.size(); qIdx++) {
                com.baknusbelajar.api.entity.SoalEssay se = essaySoalList.get(qIdx);
                double maxBobot = (se.getBobotNilai() != null && se.getBobotNilai() > 0) ? se.getBobotNilai() : 10.0;
                int answered = 0, fullCorrect = 0, partial = 0, wrongZero = 0, unanswered = 0;
                double sumScore = 0.0;

                for (ExamPesertaDTO p : finishedList) {
                    Map<Long, com.baknusbelajar.api.entity.JawabanSiswa> sEssayMap = p.getSiswaId() != null ? essayAnsMap.get(p.getSiswaId()) : null;
                    com.baknusbelajar.api.entity.JawabanSiswa ans = sEssayMap != null ? sEssayMap.get(se.getId()) : null;
                    if (ans == null || ans.getTeksJawaban() == null || ans.getTeksJawaban().trim().isEmpty()) {
                        unanswered++;
                    } else {
                        answered++;
                        double sk = ans.getSkorFinalGuru() != null ? ans.getSkorFinalGuru() : (ans.getSkorAi() != null ? ans.getSkorAi() : 0.0);
                        sumScore += sk;
                        if (sk >= maxBobot * 0.75) {
                            fullCorrect++;
                        } else if (sk > 0.0) {
                            partial++;
                        } else {
                            wrongZero++;
                        }
                    }
                }

                double dayaSerap = (totalSelesaiCount > 0 && maxBobot > 0) ? (sumScore / (totalSelesaiCount * maxBobot)) * 100.0 : 0.0;
                String diffLabel = totalSelesaiCount == 0 ? "-" : (dayaSerap >= 70.0 ? "Mudah" : (dayaSerap >= 30.0 ? "Sedang" : "Sukar"));

                Row r = itemAnalysisSheet.createRow(iaRowIdx++);
                r.setHeightInPoints(20);
                r.createCell(0).setCellValue(iaNo++); r.getCell(0).setCellStyle(styleCenter);
                r.createCell(1).setCellValue("Essay " + (qIdx + 1)); r.getCell(1).setCellStyle(styleCenter);
                r.createCell(2).setCellValue("ESSAY"); r.getCell(2).setCellStyle(styleCenter);
                r.createCell(3).setCellValue("Max: " + maxBobot); r.getCell(3).setCellStyle(styleCenter);
                r.createCell(4).setCellValue(totalSelesaiCount); r.getCell(4).setCellStyle(styleCenter);
                r.createCell(5).setCellValue(answered); r.getCell(5).setCellStyle(styleCenter);
                r.createCell(6).setCellValue(fullCorrect); r.getCell(6).setCellStyle(styleSudah);
                r.createCell(7).setCellValue(partial); r.getCell(7).setCellStyle(styleSedang);
                r.createCell(8).setCellValue(wrongZero); r.getCell(8).setCellStyle(styleBelum);
                r.createCell(9).setCellValue(unanswered); r.getCell(9).setCellStyle(styleCenter);
                r.createCell(10).setCellValue(Math.round(dayaSerap * 10.0) / 10.0); r.getCell(10).setCellStyle(styleScore);
                Cell cDiff = r.createCell(11);
                cDiff.setCellValue(diffLabel);
                cDiff.setCellStyle("Mudah".equals(diffLabel) ? styleSudah : ("Sedang".equals(diffLabel) ? styleSedang : ("Sukar".equals(diffLabel) ? styleBelum : styleCenter)));
                r.createCell(12).setCellValue("-"); r.getCell(12).setCellStyle(styleCenter);
            }
            for (int i = 0; i < iaHeaders.length; i++) {
                itemAnalysisSheet.autoSizeColumn(i);
                int cw = itemAnalysisSheet.getColumnWidth(i);
                itemAnalysisSheet.setColumnWidth(i, Math.min(Math.max(cw + 900, 2800), 14000));
            }

            // Sheet 4: Analisa Per Kelas
            Sheet classAnalysisSheet = workbook.createSheet("Analisa Per Kelas");
            classAnalysisSheet.setDisplayGridlines(true);
            Row caHeader = classAnalysisSheet.createRow(0);
            caHeader.setHeightInPoints(24);
            String[] caHeaders = {
                "No", "Kelas", "Total Siswa", "Sudah Selesai", "Sedang", "Belum",
                "Kehadiran (%)", "Nilai Tertinggi", "Nilai Terendah", "Rata-Rata Nilai",
                "Tuntas (>= 75)", "Belum Tuntas (< 75)", "Ketuntasan Klasikal (%)"
            };
            for (int i = 0; i < caHeaders.length; i++) {
                Cell cell = caHeader.createCell(i);
                cell.setCellValue(caHeaders[i]);
                cell.setCellStyle(styleHeader);
            }

            Map<String, List<ExamPesertaDTO>> byClass = new java.util.TreeMap<>();
            for (ExamPesertaDTO p : pesertaList) {
                String kls = (p.getNamaKelas() != null && !p.getNamaKelas().trim().isEmpty()) ? p.getNamaKelas().trim() : "Tanpa Kelas";
                byClass.computeIfAbsent(kls, k -> new java.util.ArrayList<>()).add(p);
            }

            int caRowIdx = 1;
            int caNo = 1;
            int grandTotal = 0, grandSudah = 0, grandSedang = 0, grandBelum = 0, grandTuntas = 0, grandBelumTuntas = 0;
            double grandSumScore = 0.0;
            int grandScoredCount = 0;
            Double grandMax = null, grandMin = null;

            for (Map.Entry<String, List<ExamPesertaDTO>> entry : byClass.entrySet()) {
                List<ExamPesertaDTO> clsList = entry.getValue();
                int tot = clsList.size();
                int sud = 0, sed = 0, bel = 0, tuntas = 0, belumTuntas = 0;
                double sumSc = 0.0;
                int scCount = 0;
                Double maxSc = null, minSc = null;

                for (ExamPesertaDTO p : clsList) {
                    String st = p.getStatus() != null ? p.getStatus().toUpperCase() : "BELUM";
                    if ("SUDAH".equals(st)) {
                        sud++;
                        if (p.getNilai() != null) {
                            double val = p.getNilai();
                            sumSc += val;
                            scCount++;
                            if (maxSc == null || val > maxSc) maxSc = val;
                            if (minSc == null || val < minSc) minSc = val;
                            if (val >= 75.0) tuntas++; else belumTuntas++;

                            if (grandMax == null || val > grandMax) grandMax = val;
                            if (grandMin == null || val < grandMin) grandMin = val;
                        }
                    } else if ("SEDANG".equals(st)) {
                        sed++;
                    } else {
                        bel++;
                    }
                }

                grandTotal += tot; grandSudah += sud; grandSedang += sed; grandBelum += bel;
                grandTuntas += tuntas; grandBelumTuntas += belumTuntas;
                grandSumScore += sumSc; grandScoredCount += scCount;

                double hadirPct = tot > 0 ? (sud * 100.0 / tot) : 0.0;
                double avgSc = scCount > 0 ? (sumSc / scCount) : 0.0;
                double ketuntasanPct = scCount > 0 ? (tuntas * 100.0 / scCount) : 0.0;

                Row r = classAnalysisSheet.createRow(caRowIdx++);
                r.setHeightInPoints(20);
                r.createCell(0).setCellValue(caNo++); r.getCell(0).setCellStyle(styleCenter);
                r.createCell(1).setCellValue(entry.getKey()); r.getCell(1).setCellStyle(styleLeft);
                r.createCell(2).setCellValue(tot); r.getCell(2).setCellStyle(styleCenter);
                r.createCell(3).setCellValue(sud); r.getCell(3).setCellStyle(styleSudah);
                r.createCell(4).setCellValue(sed); r.getCell(4).setCellStyle(styleSedang);
                r.createCell(5).setCellValue(bel); r.getCell(5).setCellStyle(styleBelum);
                r.createCell(6).setCellValue(Math.round(hadirPct * 10.0) / 10.0); r.getCell(6).setCellStyle(styleCenter);
                r.createCell(7).setCellValue(maxSc != null ? maxSc : 0.0); r.getCell(7).setCellStyle(styleScore);
                r.createCell(8).setCellValue(minSc != null ? minSc : 0.0); r.getCell(8).setCellStyle(styleScore);
                r.createCell(9).setCellValue(Math.round(avgSc * 10.0) / 10.0); r.getCell(9).setCellStyle(styleScore);
                r.createCell(10).setCellValue(tuntas); r.getCell(10).setCellStyle(styleSudah);
                r.createCell(11).setCellValue(belumTuntas); r.getCell(11).setCellStyle(styleBelum);
                r.createCell(12).setCellValue(Math.round(ketuntasanPct * 10.0) / 10.0); r.getCell(12).setCellStyle(styleScore);
            }

            // Summary Row
            Row totalRow = classAnalysisSheet.createRow(caRowIdx);
            totalRow.setHeightInPoints(22);
            double gHadir = grandTotal > 0 ? (grandSudah * 100.0 / grandTotal) : 0.0;
            double gAvg = grandScoredCount > 0 ? (grandSumScore / grandScoredCount) : 0.0;
            double gKetuntasan = grandScoredCount > 0 ? (grandTuntas * 100.0 / grandScoredCount) : 0.0;
            totalRow.createCell(0).setCellValue("-"); totalRow.getCell(0).setCellStyle(styleSubHeader);
            totalRow.createCell(1).setCellValue("TOTAL / KESELURUHAN"); totalRow.getCell(1).setCellStyle(styleSubHeader);
            totalRow.createCell(2).setCellValue(grandTotal); totalRow.getCell(2).setCellStyle(styleSubHeader);
            totalRow.createCell(3).setCellValue(grandSudah); totalRow.getCell(3).setCellStyle(styleSubHeader);
            totalRow.createCell(4).setCellValue(grandSedang); totalRow.getCell(4).setCellStyle(styleSubHeader);
            totalRow.createCell(5).setCellValue(grandBelum); totalRow.getCell(5).setCellStyle(styleSubHeader);
            totalRow.createCell(6).setCellValue(Math.round(gHadir * 10.0) / 10.0); totalRow.getCell(6).setCellStyle(styleSubHeader);
            totalRow.createCell(7).setCellValue(grandMax != null ? grandMax : 0.0); totalRow.getCell(7).setCellStyle(styleSubHeader);
            totalRow.createCell(8).setCellValue(grandMin != null ? grandMin : 0.0); totalRow.getCell(8).setCellStyle(styleSubHeader);
            totalRow.createCell(9).setCellValue(Math.round(gAvg * 10.0) / 10.0); totalRow.getCell(9).setCellStyle(styleSubHeader);
            totalRow.createCell(10).setCellValue(grandTuntas); totalRow.getCell(10).setCellStyle(styleSubHeader);
            totalRow.createCell(11).setCellValue(grandBelumTuntas); totalRow.getCell(11).setCellStyle(styleSubHeader);
            totalRow.createCell(12).setCellValue(Math.round(gKetuntasan * 10.0) / 10.0); totalRow.getCell(12).setCellStyle(styleSubHeader);

            for (int i = 0; i < caHeaders.length; i++) {
                classAnalysisSheet.autoSizeColumn(i);
                int cw = classAnalysisSheet.getColumnWidth(i);
                classAnalysisSheet.setColumnWidth(i, Math.min(Math.max(cw + 900, 2800), 10000));
            }

            workbook.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            log.error("Error generating Excel for UjianMapel id={}: ", ujianId, e);
            throw new RuntimeException("Gagal membuat file Excel: " + e.getMessage());
        }
    }

    private float estimateWrappedRowHeight(String text, int charsPerLine) {
        if (text == null || text.isEmpty()) return 22f;
        int totalLines = 0;
        for (String line : text.split("\n", -1)) {
            int len = Math.max(1, line.trim().length());
            totalLines += (int) Math.ceil((double) len / Math.max(20, charsPerLine));
        }
        return Math.min(Math.max(22f, totalLines * 15f + 6f), 320f);
    }

    private String cleanHtmlForExcel(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "-";
        String text = raw.replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p>", "\n")
                .replaceAll("(?i)<img[^>]*>", " [Gambar] ")
                .replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
        if (text.isEmpty()) return "-";
        if (text.length() > 32000) {
            text = text.substring(0, 32000) + "...";
        }
        return text;
    }


    @CacheEvict(value = {"soalPGCache", "soalEssayCache"}, allEntries = true)
    @Transactional
    public void clearAllSoal(Long ujianId) {
        log.info("[UjianMapelService] Clearing all questions for Ujian ID: {}", ujianId);
        jawabanPGRepository.deleteByUjianMapelId(ujianId);
        soalPGRepository.deleteByUjianMapelId(ujianId);
        jawabanSiswaRepository.deleteByUjianMapelId(ujianId);
        soalEssayRepository.deleteByUjianMapelId(ujianId);
        log.info("[UjianMapelService] Cleared all PG and Essay questions for Ujian ID: {}", ujianId);
    }
}
