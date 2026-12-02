package com.baknusbelajar.api.service;

import com.baknusbelajar.api.dto.dashboard.DashboardSummaryDTO;
import com.baknusbelajar.api.entity.SiswaUjianStatus;
import com.baknusbelajar.api.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final long SUMMARY_CACHE_TTL_MS = 30_000L;

    private record CachedSummary(DashboardSummaryDTO data, long expiresAtMillis) {}

    private final Map<String, CachedSummary> summaryCache = new ConcurrentHashMap<>();

    private final SiswaRepository siswaRepository;
    private final GuruRepository guruRepository;
    private final JurusanRepository jurusanRepository;
    private final MapelRepository mapelRepository;
    private final EventUjianRepository eventUjianRepository;
    private final UjianMapelRepository ujianMapelRepository;
    private final JawabanSiswaRepository jawabanSiswaRepository;
    private final SiswaUjianStatusRepository statusRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public DashboardSummaryDTO getAdminSummary() {
        return getCachedSummary("ADMIN", () -> DashboardSummaryDTO.builder()
                .totalSiswa(userRepository.countByRole("SISWA"))
                .totalGuru(userRepository.countByRole("GURU"))
                .totalJurusan(jurusanRepository.count())
                .totalMapel(mapelRepository.count())
                .totalUjianAktif(eventUjianRepository.countByStatusAktifTrue())
                .totalJawabanPerluReview(jawabanSiswaRepository.countBySkorFinalGuruIsNull())
                .sebaranNilaiSiswa(getRealSebaranDataForGuru(null))
                .aktivitasTerakhir(getRecentActivities(null))
                .build());
    }

    @Transactional(readOnly = true)
    public DashboardSummaryDTO getGuruSummaryByUserId(Long userId) {
        Long guruId = guruRepository.findByUserId(userId).map(com.baknusbelajar.api.entity.Guru::getId).orElse(0L);
        return getGuruSummary(guruId);
    }

    @Transactional(readOnly = true)
    public DashboardSummaryDTO getGuruSummary(Long guruId) {
        return getCachedSummary("GURU:" + guruId, () -> DashboardSummaryDTO.builder()
                .totalSiswa(userRepository.countByRole("SISWA"))
                .totalGuru(userRepository.countByRole("GURU"))
                .totalMapel(mapelRepository.count())
                .totalUjianAktif(ujianMapelRepository.countByGuruIdAndEventUjian_StatusAktifTrue(guruId))
                .totalJawabanPerluReview(jawabanSiswaRepository.countBySoalEssay_UjianMapel_Guru_IdAndSkorFinalGuruIsNull(guruId))
                .sebaranNilaiSiswa(getRealSebaranDataForGuru(guruId))
                .aktivitasTerakhir(getRecentActivities(guruId))
                .build());
    }

    private DashboardSummaryDTO getCachedSummary(String key, Supplier<DashboardSummaryDTO> loader) {
        long now = System.currentTimeMillis();
        CachedSummary cached = summaryCache.get(key);
        if (cached != null && now < cached.expiresAtMillis()) {
            return cached.data();
        }
        DashboardSummaryDTO fresh = loader.get();
        summaryCache.put(key, new CachedSummary(fresh, now + SUMMARY_CACHE_TTL_MS));
        return fresh;
    }

    private List<Map<String, Object>> getRealSebaranDataForGuru(Long guruId) {
        List<Object[]> rows = guruId == null
                ? jawabanSiswaRepository.countScoreDistributionAll()
                : jawabanSiswaRepository.countScoreDistributionByGuruId(guruId);

        int excellent = 0;
        int good = 0;
        int poor = 0;
        if (rows != null && !rows.isEmpty() && rows.get(0) != null) {
            Object[] row = rows.get(0);
            excellent = row[0] != null ? ((Number) row[0]).intValue() : 0;
            good = row[1] != null ? ((Number) row[1]).intValue() : 0;
            poor = row[2] != null ? ((Number) row[2]).intValue() : 0;
        }

        return List.of(
                Map.of("range", "80-100", "count", excellent),
                Map.of("range", "60-79", "count", good),
                Map.of("range", "0-59", "count", poor));
    }

    private List<Map<String, Object>> getRecentActivities(Long guruId) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd MMM, HH:mm");
        PageRequest topFive = PageRequest.of(0, 5);
        List<SiswaUjianStatus> recent = guruId == null
                ? statusRepository.findRecentActivitiesAll(topFive)
                : statusRepository.findRecentActivitiesByGuruId(guruId, topFive);

        return recent.stream()
                .map(s -> {
                    Map<String, Object> map = new java.util.HashMap<>();
                    map.put("user", s.getSiswa() != null ? s.getSiswa().getNamaLengkap() : "Siswa");
                    map.put("action",
                            "Menyelesaikan Ujian: " + (s.getUjianMapel() != null && s.getUjianMapel().getMapel() != null
                                    ? s.getUjianMapel().getMapel().getNamaMapel() : "Ujian"));
                    map.put("date", s.getWaktuSelesai() != null ? s.getWaktuSelesai().format(formatter) : "Baru saja");
                    return map;
                })
                .collect(Collectors.toList());
    }
}
