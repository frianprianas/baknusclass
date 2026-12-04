package com.baknusbelajar.api.service;

import com.baknusbelajar.api.dto.exam.SoalPGDTO;
import com.baknusbelajar.api.entity.SoalPG;
import com.baknusbelajar.api.entity.UjianMapel;
import com.baknusbelajar.api.repository.SoalPGRepository;
import com.baknusbelajar.api.repository.JawabanPGRepository;
import com.baknusbelajar.api.repository.UjianMapelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SoalPGService {

    private final SoalPGRepository soalPGRepository;
    private final JawabanPGRepository jawabanPGRepository;
    private final UjianMapelRepository ujianMapelRepository;
    private final KartuSoalService kartuSoalService;
    private final JawabanPGService jawabanPGService;

    @Cacheable(value = "soalPGCache", key = "#ujianId + '-' + #includeKunci")
    @Transactional
    public List<SoalPGDTO> getSoalByUjian(Long ujianId, boolean includeKunci) {
        List<SoalPG> soalList = soalPGRepository.findByUjianMapelId(ujianId);
        return soalList.stream().map(s -> {
            // Resolusi & sinkronisasi tipeSoal otomatis agar akurat
            String kj = s.getKunciJawaban() != null ? s.getKunciJawaban().trim() : "";
            boolean isBSKey = isBSMajemukKey(kj);
            boolean isMultiKey = kj.contains(",") || kj.contains(";") || kj.matches("(?i).*[A-E].*[A-E].*");

            if (s.getTipeSoal() == null || s.getTipeSoal().trim().isEmpty()) {
                if (isBSKey) {
                    s.setTipeSoal("BS_MAJEMUK");
                } else if (("Benar".equalsIgnoreCase(s.getPilihanA()) || "True".equalsIgnoreCase(s.getPilihanA())) &&
                           ("Salah".equalsIgnoreCase(s.getPilihanB()) || "False".equalsIgnoreCase(s.getPilihanB()))) {
                    s.setTipeSoal("BENAR_SALAH");
                } else if (isMultiKey) {
                    s.setTipeSoal("PG_KOMPLEKS");
                } else {
                    s.setTipeSoal("PG_BIASA");
                }
                soalPGRepository.save(s);
            } else if (!isBSKey && isMultiKey && !"PG_KOMPLEKS".equalsIgnoreCase(s.getTipeSoal())) {
                // Self-healing: jika soal memiliki multi-kunci (seperti A,B atau A,B,C) tapi tipe belum PG_KOMPLEKS, koreksi otomatis
                s.setTipeSoal("PG_KOMPLEKS");
                soalPGRepository.save(s);
            }

            SoalPGDTO dto = mapToDTO(s);
            if (!includeKunci) {
                dto.setKunciJawaban(null);
            }
            return dto;
        }).collect(Collectors.toList());
    }

    public static boolean isBSMajemukKey(String kj) {
        if (kj == null) return false;
        String s = kj.trim().toUpperCase();
        if (s.contains(":B") || s.contains(":S") || s.contains("=B") || s.contains("=S")) {
            return true;
        }
        String[] parts = s.split("[,;\\s]+");
        if (parts.length >= 2) {
            for (String p : parts) {
                String clean = p.replaceAll("<[^>]*>", "").trim();
                if (clean.contains(":") || clean.contains("=") || clean.contains(".")) {
                    String[] sub = clean.split("[:=.]");
                    if (sub.length > 1) clean = sub[sub.length - 1].trim();
                }
                boolean isBS = clean.equals("B") || clean.equals("S") ||
                               clean.startsWith("BENAR") || clean.startsWith("SALAH") ||
                               clean.equals("TRUE") || clean.equals("FALSE") ||
                               clean.equals("T") || clean.equals("F");
                if (!isBS) return false;
            }
            return true;
        }
        return false;
    }

    public static void validateKunciPGKompleks(String tipe, String kunciJawaban) {
        if (kunciJawaban == null) return;
        boolean isKompleks = "PG_KOMPLEKS".equalsIgnoreCase(tipe) ||
                (tipe != null && tipe.toUpperCase().contains("KOMPLEKS")) ||
                kunciJawaban.contains(",") || kunciJawaban.contains(";");
        if (isKompleks && !"BS_MAJEMUK".equalsIgnoreCase(tipe) && !isBSMajemukKey(kunciJawaban)) {
            String[] parts = kunciJawaban.split("[,;\\s]+");
            java.util.Set<String> validKeys = new java.util.LinkedHashSet<>();
            for (String p : parts) {
                String clean = p.replaceAll("[^A-Ea-e]", "").toUpperCase();
                if (!clean.isEmpty()) {
                    validKeys.add(clean);
                }
            }
            if (validKeys.size() > 3) {
                throw new IllegalArgumentException("Soal PG Majemuk / Kompleks maksimal hanya boleh memiliki 3 jawaban benar (dari 5 pilihan). Ditemukan " + validKeys.size() + " kunci (" + String.join(",", validKeys) + ")!");
            }
        }
    }

    @CacheEvict(value = "soalPGCache", allEntries = true)
    public SoalPGDTO createSoal(SoalPGDTO dto) {
        Long uId = dto.getUjianId() != null ? dto.getUjianId() : dto.getUjianMapelId();
        if (uId == null) {
            throw new IllegalArgumentException("ID Ujian tidak boleh kosong (ujianId / ujianMapelId wajib ada)");
        }
        UjianMapel ujian = ujianMapelRepository.findById(uId)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan dengan ID: " + uId));

        SoalPG entity = new SoalPG();
        entity.setUjianMapel(ujian);
        entity.setPertanyaan(dto.getPertanyaan());
        entity.setPilihanA(dto.getPilihanA() != null && !dto.getPilihanA().trim().isEmpty() ? dto.getPilihanA() : "Benar");
        entity.setPilihanB(dto.getPilihanB() != null && !dto.getPilihanB().trim().isEmpty() ? dto.getPilihanB() : "Salah");
        entity.setPilihanC(dto.getPilihanC() != null && !dto.getPilihanC().trim().isEmpty() ? dto.getPilihanC() : "-");
        entity.setPilihanD(dto.getPilihanD() != null && !dto.getPilihanD().trim().isEmpty() ? dto.getPilihanD() : "-");
        entity.setPilihanE(dto.getPilihanE() != null && !dto.getPilihanE().trim().isEmpty() ? dto.getPilihanE() : "-");
        entity.setKunciJawaban(dto.getKunciJawaban());
        entity.setBobotNilai(dto.getBobotNilai());
        if (dto.getUrutan() != null && dto.getUrutan() > 0) {
            entity.setUrutan(dto.getUrutan());
        } else {
            int nextUrutan = soalPGRepository.findByUjianMapelId(uId).stream()
                    .mapToInt(s -> s.getUrutan() != null ? s.getUrutan() : 0)
                    .max().orElse(0) + 1;
            entity.setUrutan(nextUrutan);
        }
        String tipe = dto.getTipeSoal();
        String kj = dto.getKunciJawaban() != null ? dto.getKunciJawaban().trim() : "";
        if (tipe == null || tipe.isEmpty() || "PG_BIASA".equalsIgnoreCase(tipe)) {
            if (isBSMajemukKey(kj)) {
                tipe = "BS_MAJEMUK";
            } else if ("Benar".equalsIgnoreCase(dto.getPilihanA()) && "Salah".equalsIgnoreCase(dto.getPilihanB())) {
                tipe = "BENAR_SALAH";
            } else if (kj.contains(",") || kj.contains(";") || kj.length() > 1) {
                tipe = "PG_KOMPLEKS";
            }
        }
        entity.setTipeSoal(tipe != null ? tipe : "PG_BIASA");
        validateKunciPGKompleks(entity.getTipeSoal(), entity.getKunciJawaban());

        SoalPG saved = soalPGRepository.save(entity);
        String fullPertanyaan;
        if ("BENAR_SALAH".equalsIgnoreCase(entity.getTipeSoal())) {
            fullPertanyaan = String.format("%s<br>A. %s<br>B. %s (Format Pernyataan Benar/Salah)",
                    dto.getPertanyaan(), entity.getPilihanA(), entity.getPilihanB());
        } else if ("BS_MAJEMUK".equalsIgnoreCase(entity.getTipeSoal())) {
            fullPertanyaan = String.format("%s<br>Tabel Benar/Salah:<br>1. %s<br>2. %s<br>3. %s<br>4. %s",
                    dto.getPertanyaan(), entity.getPilihanA(), entity.getPilihanB(),
                    entity.getPilihanC() != null ? entity.getPilihanC() : "-",
                    entity.getPilihanD() != null ? entity.getPilihanD() : "-");
        } else {
            fullPertanyaan = String.format("%s<br>A. %s<br>B. %s<br>C. %s<br>D. %s<br>E. %s",
                    dto.getPertanyaan(), entity.getPilihanA(), entity.getPilihanB(), entity.getPilihanC(), entity.getPilihanD(),
                    entity.getPilihanE() != null ? entity.getPilihanE() : "-");
        }
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                kartuSoalService.generateAndUploadAutoKartuSoal(ujian, fullPertanyaan, dto.getKunciJawaban(),
                        dto.getBobotNilai(), "PG");
            } catch (Exception e) {
                log.warn("[SoalPGService] Async auto Kartu Soal gagal: {}", e.getMessage());
            }
        });

        return mapToDTO(saved);
    }

    @CacheEvict(value = "soalPGCache", allEntries = true)
    @Transactional
    public void deleteSoal(Long id) {
        log.info("[SoalPGService] Deleting SoalPG with ID: {}", id);
        jawabanPGRepository.deleteBySoalPGId(id);
        soalPGRepository.deleteSoalById(id);
        if (soalPGRepository.existsById(id)) {
            soalPGRepository.deleteById(id);
        }
        log.info("[SoalPGService] Deleted SoalPG with ID: {}", id);
    }

    @CacheEvict(value = "soalPGCache", allEntries = true)
    @Transactional
    public SoalPGDTO updateKunciJawaban(Long id, String newKunci) {
        SoalPG entity = soalPGRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Soal not found with ID: " + id));

        String kj = newKunci != null ? newKunci.trim() : "";
        entity.setKunciJawaban(kj);

        if ("BS_MAJEMUK".equalsIgnoreCase(entity.getTipeSoal()) || isBSMajemukKey(kj)) {
            entity.setTipeSoal("BS_MAJEMUK");
        } else {
            boolean isMultiKey = kj.contains(",") || kj.contains(";") || kj.matches("(?i).*[A-E].*[A-E].*");
            if (isMultiKey) {
                entity.setTipeSoal("PG_KOMPLEKS");
            } else if ("Benar".equalsIgnoreCase(entity.getPilihanA()) && "Salah".equalsIgnoreCase(entity.getPilihanB())) {
                entity.setTipeSoal("BENAR_SALAH");
            } else {
                entity.setTipeSoal("PG_BIASA");
            }
        }
        validateKunciPGKompleks(entity.getTipeSoal(), entity.getKunciJawaban());

        SoalPG saved = soalPGRepository.save(entity);
        try {
            jawabanPGService.reevaluateAllJawabanForSoal(saved);
        } catch (Exception ex) {
            log.warn("[SoalPGService] Reevaluate jawaban PG gagal setelah update soal ID {}: {}", saved.getId(), ex.getMessage());
        }
        return mapToDTO(saved);
    }

    @CacheEvict(value = "soalPGCache", allEntries = true)
    @Transactional
    public SoalPGDTO updateSoal(Long id, SoalPGDTO dto) {
        SoalPG entity = soalPGRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Soal not found"));

        entity.setPertanyaan(dto.getPertanyaan());
        entity.setPilihanA(dto.getPilihanA() != null && !dto.getPilihanA().trim().isEmpty() ? dto.getPilihanA() : "Benar");
        entity.setPilihanB(dto.getPilihanB() != null && !dto.getPilihanB().trim().isEmpty() ? dto.getPilihanB() : "Salah");
        entity.setPilihanC(dto.getPilihanC() != null && !dto.getPilihanC().trim().isEmpty() ? dto.getPilihanC() : "-");
        entity.setPilihanD(dto.getPilihanD() != null && !dto.getPilihanD().trim().isEmpty() ? dto.getPilihanD() : "-");
        entity.setPilihanE(dto.getPilihanE() != null && !dto.getPilihanE().trim().isEmpty() ? dto.getPilihanE() : "-");
        entity.setKunciJawaban(dto.getKunciJawaban());
        entity.setBobotNilai(dto.getBobotNilai());
        if (dto.getUrutan() != null) {
            entity.setUrutan(dto.getUrutan());
        }
        String upTipe = dto.getTipeSoal();
        String upKj = dto.getKunciJawaban() != null ? dto.getKunciJawaban().trim() : "";
        if (upTipe == null || upTipe.isEmpty() || "PG_BIASA".equalsIgnoreCase(upTipe)) {
            if (isBSMajemukKey(upKj)) {
                upTipe = "BS_MAJEMUK";
            } else if ("Benar".equalsIgnoreCase(entity.getPilihanA()) && "Salah".equalsIgnoreCase(entity.getPilihanB())) {
                upTipe = "BENAR_SALAH";
            } else if (upKj.contains(",") || upKj.contains(";") || upKj.length() > 1) {
                upTipe = "PG_KOMPLEKS";
            }
        }
        if (upTipe != null) entity.setTipeSoal(upTipe);
        validateKunciPGKompleks(entity.getTipeSoal(), entity.getKunciJawaban());

        SoalPG saved = soalPGRepository.save(entity);
        String fullPertanyaan;
        if ("BENAR_SALAH".equalsIgnoreCase(entity.getTipeSoal())) {
            fullPertanyaan = String.format("%s<br>A. %s<br>B. %s (Format Pernyataan Benar/Salah)",
                    dto.getPertanyaan(), entity.getPilihanA(), entity.getPilihanB());
        } else if ("BS_MAJEMUK".equalsIgnoreCase(entity.getTipeSoal())) {
            fullPertanyaan = String.format("%s<br>Tabel Benar/Salah:<br>1. %s<br>2. %s<br>3. %s<br>4. %s",
                    dto.getPertanyaan(), entity.getPilihanA(), entity.getPilihanB(),
                    entity.getPilihanC() != null ? entity.getPilihanC() : "-",
                    entity.getPilihanD() != null ? entity.getPilihanD() : "-");
        } else {
            fullPertanyaan = String.format("%s<br>A. %s<br>B. %s<br>C. %s<br>D. %s<br>E. %s",
                    dto.getPertanyaan(), entity.getPilihanA(), entity.getPilihanB(), entity.getPilihanC(), entity.getPilihanD(),
                    entity.getPilihanE() != null ? entity.getPilihanE() : "-");
        }
        final UjianMapel targetUjian = entity.getUjianMapel();
        final String finalFullPertanyaan = fullPertanyaan;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                kartuSoalService.generateAndUploadAutoKartuSoal(targetUjian, finalFullPertanyaan, dto.getKunciJawaban(),
                        dto.getBobotNilai(), "PG_Update");
            } catch (Exception e) {
                log.warn("[SoalPGService] Async auto Kartu Soal update gagal: {}", e.getMessage());
            }
        });

        try {
            jawabanPGService.reevaluateAllJawabanForSoal(saved);
        } catch (Exception ex) {
            log.warn("[SoalPGService] Reevaluate jawaban PG gagal setelah update soal ID {}: {}", saved.getId(), ex.getMessage());
        }

        return mapToDTO(saved);
    }

    private SoalPGDTO mapToDTO(SoalPG s) {
        SoalPGDTO dto = new SoalPGDTO();
        dto.setId(s.getId());
        dto.setUjianId(s.getUjianMapel() != null ? s.getUjianMapel().getId() : null);
        dto.setPertanyaan(s.getPertanyaan());
        dto.setPilihanA(s.getPilihanA());
        dto.setPilihanB(s.getPilihanB());
        dto.setPilihanC(s.getPilihanC());
        dto.setPilihanD(s.getPilihanD());
        dto.setPilihanE(s.getPilihanE());
        dto.setKunciJawaban(s.getKunciJawaban());
        dto.setBobotNilai(s.getBobotNilai());
        dto.setUrutan(s.getUrutan());

        // Preserve explicitly saved tipeSoal without aggressive keyword override
        String tipe = s.getTipeSoal();
        String kj = s.getKunciJawaban() != null ? s.getKunciJawaban().trim() : "";
        boolean isMultiKey = kj.contains(",") || kj.contains(";") || kj.matches("(?i).*[A-E].*[A-E].*");

        if (tipe == null || tipe.trim().isEmpty()) {
            if (isBSMajemukKey(kj)) {
                tipe = "BS_MAJEMUK";
            } else if (("Benar".equalsIgnoreCase(s.getPilihanA()) || "True".equalsIgnoreCase(s.getPilihanA())) &&
                ("Salah".equalsIgnoreCase(s.getPilihanB()) || "False".equalsIgnoreCase(s.getPilihanB())) &&
                (s.getPilihanC() == null || "-".equals(s.getPilihanC().trim()) || s.getPilihanC().trim().isEmpty())) {
                tipe = "BENAR_SALAH";
            } else if (isMultiKey) {
                tipe = "PG_KOMPLEKS";
            } else {
                tipe = "PG_BIASA";
            }
        }
        dto.setTipeSoal(tipe);

        if ("BENAR_SALAH".equalsIgnoreCase(tipe) || "BS_MAJEMUK".equalsIgnoreCase(tipe)) {
            if ("-".equals(dto.getPilihanC())) dto.setPilihanC("");
            if ("-".equals(dto.getPilihanD())) dto.setPilihanD("");
            if ("-".equals(dto.getPilihanE())) dto.setPilihanE("");
        }

        return dto;
    }

    private void tryAutoCopyQuestions(Long targetId) {
        try {
            UjianMapel target = ujianMapelRepository.findById(targetId).orElse(null);
            if (target == null || target.getMapel() == null) return;
            String targetMapelName = target.getMapel().getNamaMapel() != null ? target.getMapel().getNamaMapel().toLowerCase() : "";

            List<UjianMapel> all = ujianMapelRepository.findAll();
            for (UjianMapel other : all) {
                if (other.getId().equals(targetId)) continue;
                String otherMapel = (other.getMapel() != null && other.getMapel().getNamaMapel() != null)
                        ? other.getMapel().getNamaMapel().toLowerCase() : "";
                if (otherMapel.equals(targetMapelName) || (targetMapelName.contains("ujicoba") && otherMapel.contains("ujicoba"))) {
                    List<SoalPG> otherPG = soalPGRepository.findByUjianMapelId(other.getId());
                    if (!otherPG.isEmpty()) {
                        log.info("[SoalPG] On-demand auto-copying {} PG questions from exam {} to exam {}", otherPG.size(), other.getId(), targetId);
                        for (SoalPG spg : otherPG) {
                            SoalPG newPG = SoalPG.builder()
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
                        }
                        break;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[SoalPG] tryAutoCopyQuestions error: {}", e.getMessage());
        }
    }

    @CacheEvict(value = "soalPGCache", allEntries = true)
    @Transactional
    public void reorderSoal(Long ujianId, List<Long> orderedIds) {
        if (orderedIds == null || orderedIds.isEmpty()) return;
        int order = 1;
        for (Long id : orderedIds) {
            if (id == null) continue;
            var opt = soalPGRepository.findById(id);
            if (opt.isPresent()) {
                SoalPG s = opt.get();
                if (s.getUjianMapel() != null && s.getUjianMapel().getId().equals(ujianId)) {
                    s.setUrutan(order++);
                    soalPGRepository.save(s);
                }
            }
        }
        log.info("[SoalPGService] Successfully reordered {} PG questions for ujianId: {}", orderedIds.size(), ujianId);
    }
}
