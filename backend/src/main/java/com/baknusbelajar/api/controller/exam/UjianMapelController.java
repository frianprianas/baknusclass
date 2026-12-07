package com.baknusbelajar.api.controller.exam;

import com.baknusbelajar.api.dto.exam.ExamPesertaDTO;

import com.baknusbelajar.api.dto.exam.UjianMapelDTO;
import com.baknusbelajar.api.service.UjianMapelService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.baknusbelajar.api.security.CustomUserDetails;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/exam/ujian-mapel")
@RequiredArgsConstructor
public class UjianMapelController {

    private final UjianMapelService ujianMapelService;
    private final com.baknusbelajar.api.service.AiQuestionImportService aiQuestionImportService;
    private final com.baknusbelajar.api.service.ExamStatusService examStatusService;
    private final com.baknusbelajar.api.service.QuestionExcelService questionExcelService;
    private final com.baknusbelajar.api.service.QuestionDocxService questionDocxService;

    @GetMapping("/event/{eventId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'SISWA')")
    public ResponseEntity<List<UjianMapelDTO>> getByEvent(@PathVariable Long eventId) {
        return ResponseEntity.ok(ujianMapelService.getUjianByEvent(eventId));
    }

    @GetMapping("/siswa")
    @PreAuthorize("hasAnyRole('SISWA', 'ADMIN', 'TU', 'GURU')")
    public ResponseEntity<List<UjianMapelDTO>> getForStudent(@RequestParam Long eventId,
            Authentication authentication) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        return ResponseEntity.ok(ujianMapelService.getUjianForStudent(eventId, userDetails.getId()));
    }

    @GetMapping("/guru/{guruId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<List<UjianMapelDTO>> getByGuruId(@PathVariable Long guruId) {
        return ResponseEntity.ok(ujianMapelService.getUjianByGuruId(guruId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> create(@RequestBody UjianMapelDTO dto) {
        log.info("[UjianMapel] Create attempt by user: {} with authorities: {}",
                SecurityContextHolder.getContext().getAuthentication().getName(),
                SecurityContextHolder.getContext().getAuthentication().getAuthorities());
        try {
            return ResponseEntity.ok(ujianMapelService.createUjianMapel(dto));
        } catch (Exception e) {
            log.error("[UjianMapel] CREATE ERROR: ", e);
            java.util.Map<String, String> errMap = new java.util.HashMap<>();
            errMap.put("message", e.getMessage() != null ? e.getMessage() : "Unknown internal error");
            errMap.put("error", e.getClass().getName());
            return ResponseEntity.status(500).body(errMap);
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody UjianMapelDTO dto) {
        log.info("[UjianMapel] Update attempt for id={} by user: {}", id,
                SecurityContextHolder.getContext().getAuthentication().getName());
        try {
            return ResponseEntity.ok(ujianMapelService.updateUjianMapel(id, dto));
        } catch (Exception e) {
            log.error("[UjianMapel] UPDATE ERROR for id={}: ", id, e);
            java.util.Map<String, String> errMap = new java.util.HashMap<>();
            errMap.put("message", e.getMessage() != null ? e.getMessage() : "Unknown internal error");
            errMap.put("error", e.getClass().getName());
            return ResponseEntity.status(500).body(errMap);
        }
    }

    @PutMapping("/{id}/toggle-nilai")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<UjianMapelDTO> toggleNilai(@PathVariable Long id) {
        log.info("[UjianMapel] Toggle Nilai attempt for id={} by user: {}", id,
                SecurityContextHolder.getContext().getAuthentication().getName());
        return ResponseEntity.ok(ujianMapelService.toggleTampilkanNilai(id));
    }

    @PutMapping("/{id}/toggle-status")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<UjianMapelDTO> toggleStatus(@PathVariable Long id) {
        log.info("[UjianMapel] Toggle Status attempt for id={} by user: {}", id,
                SecurityContextHolder.getContext().getAuthentication().getName());
        return ResponseEntity.ok(ujianMapelService.toggleStatusAktif(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        log.info("[UjianMapel] Delete attempt for id={} by user: {}", id,
                SecurityContextHolder.getContext().getAuthentication().getName());
        ujianMapelService.deleteUjian(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/validate-token")
    @PreAuthorize("hasAnyRole('SISWA', 'ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> validateToken(@PathVariable Long id, @RequestParam String ujianToken,
            @RequestParam(required = false) String deviceId,
            Authentication authentication,
            HttpServletRequest request) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        try {
            var siswa = ujianMapelService.getOrCreateSiswaForUser(userDetails.getId());
            String studentKey = (siswa.getNisn() != null && !siswa.getNisn().isEmpty())
                    ? siswa.getNisn()
                    : userDetails.getUsername();
            if (deviceId != null && !deviceId.isEmpty()) {
                examStatusService.checkAndLockDevice(id, studentKey, deviceId);
            }
            boolean valid = ujianMapelService.validateToken(id, ujianToken, userDetails.getId());
            if (valid) {
                examStatusService.markStudentActive(id, siswa.getId(), studentKey, siswa.getNamaLengkap(), request);
            }
            return ResponseEntity.ok(valid);
        } catch (RuntimeException e) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN).body(e.getMessage());
        }
    }

    @PostMapping("/{id}/refresh-token")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<UjianMapelDTO> refreshToken(@PathVariable Long id) {
        return ResponseEntity.ok(ujianMapelService.refreshToken(id));
    }

    @PutMapping("/{id}/token")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<?> updateTokenManual(@PathVariable Long id, @RequestBody java.util.Map<String, String> body) {
        try {
            String customToken = body != null ? body.get("token") : null;
            return ResponseEntity.ok(ujianMapelService.updateTokenManual(id, customToken));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/event/{eventId}/refresh-all-tokens")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<?> refreshAllTokensByEvent(@PathVariable Long eventId) {
        int count = ujianMapelService.refreshAllTokensByEvent(eventId);
        return ResponseEntity.ok(java.util.Map.of(
                "success", true,
                "count", count,
                "message", "Berhasil mengacak ulang " + count + " token ujian!"
        ));
    }

    @PostMapping("/{id}/keep-alive")
    @PreAuthorize("hasAnyRole('SISWA', 'ADMIN', 'TU', 'GURU')")
    public ResponseEntity<Void> keepAlive(@PathVariable Long id,
            @RequestParam(required = false) String nisn,
            @RequestParam(required = false) String nama,
            @RequestParam(required = false) Long ruangId,
            Authentication authentication,
            HttpServletRequest request) {
        String resolvedNisn = nisn != null ? nisn : "";
        String resolvedNama = nama != null ? nama : "";
        Long resolvedSiswaId = null;
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails userDetails) {
            try {
                var siswa = ujianMapelService.getOrCreateSiswaForUser(userDetails.getId());
                resolvedSiswaId = siswa.getId();
                if (siswa.getNisn() != null && !siswa.getNisn().isEmpty()) {
                    resolvedNisn = siswa.getNisn();
                } else if (resolvedNisn.isEmpty()) {
                    resolvedNisn = userDetails.getUsername();
                }
                if (siswa.getNamaLengkap() != null && !siswa.getNamaLengkap().isEmpty()) {
                    resolvedNama = siswa.getNamaLengkap();
                }
            } catch (Exception ignored) {
            }
        }
        if (resolvedSiswaId != null || !resolvedNisn.isEmpty()) {
            examStatusService.markStudentActive(id, resolvedSiswaId, resolvedNisn, resolvedNama, request);
            if (ruangId != null && !resolvedNisn.isEmpty()) {
                examStatusService.markAsActive(id, resolvedNisn, resolvedNama, ruangId);
            }
        }
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{id}/online-students")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<java.util.Set<String>> getOnlineStudents(@PathVariable Long id,
            @RequestParam(required = false) Long ruangId) {
        return ResponseEntity.ok(examStatusService.getActiveStudents(id, ruangId));
    }

    @PostMapping("/{id}/finish")
    @PreAuthorize("hasAnyRole('SISWA', 'ADMIN', 'TU', 'GURU')")
    public ResponseEntity<Void> finishUjian(@PathVariable Long id, Authentication authentication) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        ujianMapelService.markUjianAsFinished(id, userDetails.getId());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{id}/monitoring")
    @PreAuthorize("hasAnyRole('TU', 'GURU', 'ADMIN')")
    public ResponseEntity<List<com.baknusbelajar.api.dto.exam.ExamMonitoringDTO>> getExamMonitoring(
            @PathVariable Long id) {
        java.util.Set<String> onlineStudents = examStatusService.getActiveStudents(id, null);
        return ResponseEntity.ok(ujianMapelService.getExamMonitoring(id, onlineStudents));
    }

    @GetMapping("/event/{eventId}/monitoring")
    @PreAuthorize("hasAnyRole('TU', 'GURU', 'ADMIN')")
    public ResponseEntity<List<com.baknusbelajar.api.dto.exam.ExamMonitoringDTO>> getEventMonitoring(
            @PathVariable Long eventId) {
        List<UjianMapelDTO> exams = ujianMapelService.getUjianByEvent(eventId);
        List<com.baknusbelajar.api.dto.exam.ExamMonitoringDTO> all = new java.util.ArrayList<>();
        for (UjianMapelDTO ex : exams) {
            java.util.Set<String> onlineStudents = examStatusService.getActiveStudents(ex.getId(), null);
            all.addAll(ujianMapelService.getExamMonitoring(ex.getId(), onlineStudents));
        }
        return ResponseEntity.ok(all);
    }

    @PostMapping("/{id}/reset-peserta")
    @PreAuthorize("hasAnyRole('TU', 'GURU', 'ADMIN')")
    public ResponseEntity<Void> resetPeserta(@PathVariable Long id, @RequestParam String nisn) {
        examStatusService.resetPeserta(id, nisn);
        // Also remove from presence list just to be safe so they appear offline
        examStatusService.removeStudent(id, nisn, "");
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/reset-siswa/{siswaId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<String> resetUjianSiswa(@PathVariable Long id, @PathVariable Long siswaId) {
        ujianMapelService.resetUjianForStudent(id, siswaId);
        return ResponseEntity.ok("Ujian berhasil direset untuk siswa tersebut. Siswa sekarang dapat mengulang ujian.");
    }

    @PostMapping("/{id}/reset-all")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<String> resetUjianAll(@PathVariable Long id) {
        ujianMapelService.resetUjianForAllStudents(id);
        return ResponseEntity.ok("Ujian berhasil direset untuk seluruh siswa.");
    }

    @GetMapping("/{id}/summary")
    @PreAuthorize("hasAnyRole('TU', 'GURU', 'ADMIN')")
    public ResponseEntity<com.baknusbelajar.api.dto.exam.ExamClassSummaryDTO> getExamClassSummary(
            @PathVariable Long id) {
        return ResponseEntity.ok(ujianMapelService.getExamClassSummary(id));
    }


    @PostMapping("/{targetId}/copy-from/{sourceId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> copyQuestions(
            @PathVariable Long targetId,
            @PathVariable Long sourceId) {
        log.info("[UjianMapel] Copy questions request from sourceId={} to targetId={}", sourceId, targetId);
        try {
            return ResponseEntity.ok(ujianMapelService.copyQuestions(targetId, sourceId));
        } catch (Exception e) {
            log.error("[UjianMapel] Error copying questions: ", e);
            java.util.Map<String, String> err = new java.util.HashMap<>();
            err.put("message", e.getMessage() != null ? e.getMessage() : "Gagal menyalin soal");
            return ResponseEntity.badRequest().body(err);
        }
    }

    @GetMapping("/{ujianId}/peserta")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<List<ExamPesertaDTO>> getPesertaUjian(
            @PathVariable Long ujianId,
            @RequestParam(required = false) Long kelasId,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ujianMapelService.getPesertaUjian(ujianId, kelasId, status));
    }

    @PostMapping("/{id}/force-finish/{siswaId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<?> forceFinishStudent(
            @PathVariable Long id,
            @PathVariable Long siswaId) {
        try {
            ujianMapelService.forceFinishUjianForStudent(id, siswaId);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "message", "Ujian siswa berhasil diselesaikan dan dinilai."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage() != null ? e.getMessage() : "Gagal menyelesaikan ujian siswa"));
        }
    }

    @PostMapping("/{id}/force-finish-all")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<?> forceFinishAllSedang(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(ujianMapelService.forceFinishAllSedangUjian(id));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage() != null ? e.getMessage() : "Gagal menyelesaikan seluruh ujian yang sedang berlangsung"));
        }
    }

    @GetMapping("/{id}/average-score")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getAverageScore(@PathVariable Long id) {
        try {
            Double avg = ujianMapelService.calculateExamAverageScore(id);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "averageScore", avg
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage() != null ? e.getMessage() : "Gagal menghitung nilai rata-rata"));
        }
    }

    @PostMapping("/{id}/fill-average-score/{siswaId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> fillAverageScoreForStudent(
            @PathVariable Long id,
            @PathVariable Long siswaId) {
        try {
            ujianMapelService.fillAverageScoreForStudent(id, siswaId);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "message", "Berhasil mengisi ujian siswa dengan nilai rata-rata kelas."
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage() != null ? e.getMessage() : "Gagal mengisi nilai rata-rata"));
        }
    }

    @PostMapping("/{id}/fill-average-scores-all")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> fillAverageScoresAll(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(ujianMapelService.fillAverageScoreForAllBelum(id));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("message", e.getMessage() != null ? e.getMessage() : "Gagal mengisi nilai rata-rata massal"));
        }
    }

    @PostMapping(value = "/ai-extract-word", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> extractQuestionsFromWord(
            @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file,
            @RequestParam(value = "rawText", required = false) String rawText) {
        log.info("[AI Import] Extract request received. File: {}, RawText length: {}",
                file != null ? file.getOriginalFilename() : "none",
                rawText != null ? rawText.length() : 0);
        try {
            var drafts = aiQuestionImportService.extractQuestions(file, rawText);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "drafts", drafts,
                    "total", drafts != null ? drafts.size() : 0
            ));
        } catch (Exception e) {
            log.error("[AI Import] Extraction failed: ", e);
            return ResponseEntity.status(500).body(java.util.Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/{id}/save-batch-questions")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> saveBatchQuestions(
            @PathVariable Long id,
            @RequestBody java.util.List<com.baknusbelajar.api.dto.exam.DraftSoalDTO> draftList) {
        log.info("[AI Import] Batch save request for ujian id={}, count={}", id, draftList != null ? draftList.size() : 0);
        try {
            int savedCount = aiQuestionImportService.saveBatchQuestions(id, draftList);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "count", savedCount,
                    "savedCount", savedCount,
                    "message", "Berhasil menyimpan " + savedCount + " butir soal ke ujian!"
            ));
        } catch (Exception e) {
            log.error("[AI Import] Batch save failed: ", e);
            return ResponseEntity.status(500).body(java.util.Map.of("message", e.getMessage()));
        }
    }


    @GetMapping("/{id}/export-dates")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> getExportAvailableDates(
            @PathVariable Long id,
            Authentication authentication) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        return ResponseEntity.ok(ujianMapelService.getAvailableExportDates(id, userDetails.getId(), userDetails.getAuthorities()));
    }

    @GetMapping("/{id}/export-peserta-excel")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<byte[]> exportPesertaExcel(
            @PathVariable Long id,
            @RequestParam(value = "tanggal", required = false) String tanggal,
            Authentication authentication) {
        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        byte[] excelBytes = ujianMapelService.exportPesertaExcel(id, userDetails.getId(), userDetails.getAuthorities(), tanggal);

        UjianMapelDTO ujian = ujianMapelService.getUjianById(id);
        String cleanMapel = (ujian != null && ujian.getNamaMapel() != null)
                ? ujian.getNamaMapel().replaceAll("[^a-zA-Z0-9_-]", "_")
                : "Mapel";
        String dateSuffix = (tanggal != null && !tanggal.isBlank() && !"ALL".equalsIgnoreCase(tanggal.trim()))
                ? tanggal.trim()
                : java.time.LocalDate.now().toString();
        String fileName = "Rekap_Ujian_" + cleanMapel + "_" + dateSuffix + ".xlsx";

        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .header(org.springframework.http.HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(excelBytes);
    }


    @DeleteMapping("/{id}/clear-soal")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<?> clearAllSoal(@PathVariable Long id) {
        ujianMapelService.clearAllSoal(id);
        return ResponseEntity.ok(java.util.Map.of(
                "success", true,
                "message", "Semua soal berhasil dibersihkan"
        ));
    }

    @PostMapping("/download-template-excel")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<byte[]> downloadTemplateExcel(@RequestBody(required = false) com.baknusbelajar.api.dto.exam.QuestionTemplateRequestDTO req) {
        if (req == null) {
            req = new com.baknusbelajar.api.dto.exam.QuestionTemplateRequestDTO();
        }
        byte[] bytes = questionExcelService.generateTemplate(req);
        String name = (req.getNamaMapel() != null && !req.getNamaMapel().trim().isEmpty())
                ? req.getNamaMapel().replaceAll("[^a-zA-Z0-9_-]", "_")
                : "Soal_Ujian";
        String fileName = "Template_" + name + ".xlsx";

        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .header(org.springframework.http.HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @PostMapping("/parse-excel")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> parseExcel(@RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        try {
            var drafts = questionExcelService.parseExcel(file);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "drafts", drafts,
                    "total", drafts.size()
            ));
        } catch (Exception e) {
            log.error("Failed to parse questions Excel: ", e);
            return ResponseEntity.status(500).body(java.util.Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/{id}/import-excel")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> importExcel(
            @PathVariable Long id,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        try {
            int savedCount = questionExcelService.importAndSave(id, file);
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "savedCount", savedCount,
                    "message", "Berhasil mengimpor " + savedCount + " butir soal dari Excel ke dalam ujian!"
            ));
        } catch (Exception e) {
            log.error("Failed to import questions Excel for ujian id={}: ", id, e);
            return ResponseEntity.status(500).body(java.util.Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/download-template-docx")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<byte[]> downloadTemplateDocx(@RequestBody(required = false) com.baknusbelajar.api.dto.exam.QuestionTemplateRequestDTO req) {
        if (req == null) {
            req = new com.baknusbelajar.api.dto.exam.QuestionTemplateRequestDTO();
        }
        byte[] bytes = questionDocxService.generateTemplate(req);
        String name = (req.getNamaMapel() != null && !req.getNamaMapel().trim().isEmpty())
                ? req.getNamaMapel().replaceAll("[^a-zA-Z0-9_-]", "_")
                : "Soal_Ujian";
        String fileName = "Template_" + name + ".docx";

        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .header(org.springframework.http.HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Content-Disposition")
                .contentType(org.springframework.http.MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .body(bytes);
    }

    @PostMapping("/parse-template")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> parseTemplate(@RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        try {
            String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase() : "";
            java.util.List<com.baknusbelajar.api.dto.exam.DraftSoalDTO> drafts;
            if (filename.endsWith(".docx")) {
                drafts = questionDocxService.parseDocx(file);
            } else {
                drafts = questionExcelService.parseExcel(file);
            }
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "drafts", drafts,
                    "total", drafts.size()
            ));
        } catch (Exception e) {
            log.error("Failed to parse questions template: ", e);
            return ResponseEntity.status(500).body(java.util.Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/{id}/import-template")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<?> importTemplate(
            @PathVariable Long id,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        try {
            String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase() : "";
            int savedCount;
            if (filename.endsWith(".docx")) {
                savedCount = questionDocxService.importAndSave(id, file);
            } else {
                savedCount = questionExcelService.importAndSave(id, file);
            }
            return ResponseEntity.ok(java.util.Map.of(
                    "success", true,
                    "savedCount", savedCount,
                    "message", "Berhasil mengimpor " + savedCount + " butir soal ke dalam ujian!"
            ));
        } catch (Exception e) {
            log.error("Failed to import template for ujian id={}: ", id, e);
            return ResponseEntity.status(500).body(java.util.Map.of("message", e.getMessage()));
        }
    }
}
