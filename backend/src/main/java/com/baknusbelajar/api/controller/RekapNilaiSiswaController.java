package com.baknusbelajar.api.controller;

import com.baknusbelajar.api.dto.exam.ExamPesertaDTO;
import com.baknusbelajar.api.entity.Kelas;
import com.baknusbelajar.api.entity.Siswa;
import com.baknusbelajar.api.entity.UjianMapel;
import com.baknusbelajar.api.repository.KelasRepository;
import com.baknusbelajar.api.repository.SiswaRepository;
import com.baknusbelajar.api.repository.UjianMapelRepository;
import com.baknusbelajar.api.service.UjianMapelService;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/rekap-nilai-siswa")
@PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
@RequiredArgsConstructor
public class RekapNilaiSiswaController {

    private final SiswaRepository siswaRepository;
    private final KelasRepository kelasRepository;
    private final UjianMapelRepository ujianMapelRepository;
    private final UjianMapelService ujianMapelService;

    @GetMapping("/kelas")
    public ResponseEntity<List<Map<String, Object>>> getKelasList() {
        List<Kelas> list = kelasRepository.findAll();
        List<Map<String, Object>> out = list.stream()
                .sorted(Comparator.comparing(k -> k.getNamaKelas() != null ? k.getNamaKelas() : ""))
                .map(k -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", k.getId());
                    m.put("namaKelas", k.getNamaKelas());
                    return m;
                })
                .collect(Collectors.toList());
        return ResponseEntity.ok(out);
    }

    @GetMapping("/students")
    @Transactional(readOnly = true)
    public ResponseEntity<List<Map<String, Object>>> searchStudents(
            @RequestParam(required = false) Long kelasId,
            @RequestParam(required = false, defaultValue = "") String q) {

        String query = q != null ? q.trim().toLowerCase() : "";
        List<Siswa> all = siswaRepository.findAllWithUserAndKelas();

        List<Map<String, Object>> result = all.stream()
                .filter(s -> s.getUser() == null || "SISWA".equalsIgnoreCase(s.getUser().getRole()))
                .filter(s -> kelasId == null || (s.getKelas() != null && kelasId.equals(s.getKelas().getId())))
                .filter(s -> {
                    if (query.isEmpty()) return true;
                    String nama = s.getNamaLengkap() != null ? s.getNamaLengkap().toLowerCase() : "";
                    String nisn = s.getNisn() != null ? s.getNisn().toLowerCase() : "";
                    String uname = (s.getUser() != null && s.getUser().getUsername() != null)
                            ? s.getUser().getUsername().toLowerCase() : "";
                    return nama.contains(query) || nisn.contains(query) || uname.contains(query);
                })
                .sorted(Comparator
                        .comparing((Siswa s) -> s.getKelas() != null && s.getKelas().getNamaKelas() != null ? s.getKelas().getNamaKelas() : "ZZZ")
                        .thenComparing(s -> s.getNamaLengkap() != null ? s.getNamaLengkap() : ""))
                .limit(150)
                .map(s -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("siswaId", s.getId());
                    m.put("nisn", resolveNis(s));
                    m.put("nama", s.getNamaLengkap());
                    m.put("kelasId", s.getKelas() != null ? s.getKelas().getId() : null);
                    m.put("namaKelas", s.getKelas() != null ? s.getKelas().getNamaKelas() : "-");
                    return m;
                })
                .collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }

    @GetMapping("/detail")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getStudentScoreRecap(
            @RequestParam Long eventId,
            @RequestParam Long siswaId,
            @RequestParam(defaultValue = "true") boolean onlyFinished) {

        Siswa siswa = siswaRepository.findById(siswaId)
                .orElseThrow(() -> new RuntimeException("Siswa tidak ditemukan"));

        List<Map<String, Object>> items = buildStudentRecapRows(eventId, siswa, onlyFinished);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("siswaId", siswa.getId());
        out.put("nisn", resolveNis(siswa));
        out.put("nama", siswa.getNamaLengkap());
        out.put("namaKelas", siswa.getKelas() != null ? siswa.getKelas().getNamaKelas() : "-");
        out.put("items", items);
        return ResponseEntity.ok(out);
    }

    @GetMapping("/export-excel")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exportStudentExcel(
            @RequestParam Long eventId,
            @RequestParam Long siswaId,
            @RequestParam(defaultValue = "true") boolean onlyFinished) throws Exception {

        Siswa siswa = siswaRepository.findById(siswaId)
                .orElseThrow(() -> new RuntimeException("Siswa tidak ditemukan"));

        List<Map<String, Object>> items = buildStudentRecapRows(eventId, siswa, onlyFinished);
        String nis = resolveNis(siswa);
        String nama = siswa.getNamaLengkap() != null ? siswa.getNamaLengkap() : "-";
        String kelas = siswa.getKelas() != null && siswa.getKelas().getNamaKelas() != null
                ? siswa.getKelas().getNamaKelas() : "-";

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Rekap Nilai");

            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());

            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            CellStyle cellStyle = wb.createCellStyle();
            cellStyle.setBorderTop(BorderStyle.THIN);
            cellStyle.setBorderBottom(BorderStyle.THIN);
            cellStyle.setBorderLeft(BorderStyle.THIN);
            cellStyle.setBorderRight(BorderStyle.THIN);

            CellStyle numStyle = wb.createCellStyle();
            numStyle.cloneStyleFrom(cellStyle);
            numStyle.setDataFormat(wb.createDataFormat().getFormat("0.0"));

            String[] cols = onlyFinished
                    ? new String[]{"NIS", "Nama", "Kelas", "Mata Pelajaran", "Nilai"}
                    : new String[]{"NIS", "Nama", "Kelas", "Mata Pelajaran", "Status", "Nilai"};

            Row hRow = sheet.createRow(0);
            for (int i = 0; i < cols.length; i++) {
                Cell c = hRow.createCell(i);
                c.setCellValue(cols[i]);
                c.setCellStyle(headerStyle);
            }

            int rIdx = 1;
            for (Map<String, Object> item : items) {
                Row row = sheet.createRow(rIdx++);
                Cell c0 = row.createCell(0); c0.setCellValue(nis); c0.setCellStyle(cellStyle);
                Cell c1 = row.createCell(1); c1.setCellValue(nama); c1.setCellStyle(cellStyle);
                Cell c2 = row.createCell(2); c2.setCellValue(kelas); c2.setCellStyle(cellStyle);
                Cell c3 = row.createCell(3); c3.setCellValue(String.valueOf(item.getOrDefault("namaMapel", "-"))); c3.setCellStyle(cellStyle);

                int nilaiCol = 4;
                if (!onlyFinished) {
                    Cell cStatus = row.createCell(4);
                    cStatus.setCellValue(String.valueOf(item.getOrDefault("status", "-")));
                    cStatus.setCellStyle(cellStyle);
                    nilaiCol = 5;
                }

                Cell cNilai = row.createCell(nilaiCol);
                Object nilaiObj = item.get("nilai");
                if (nilaiObj instanceof Number) {
                    cNilai.setCellValue(((Number) nilaiObj).doubleValue());
                    cNilai.setCellStyle(numStyle);
                } else {
                    cNilai.setCellValue("-");
                    cNilai.setCellStyle(cellStyle);
                }
            }

            for (int i = 0; i < cols.length; i++) {
                sheet.autoSizeColumn(i);
                sheet.setColumnWidth(i, Math.min(sheet.getColumnWidth(i) + 1024, 15000));
            }

            wb.write(baos);
            String safeName = nama.replaceAll("[^a-zA-Z0-9_-]", "_");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=Rekap_Nilai_" + safeName + ".xlsx")
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .body(baos.toByteArray());
        }
    }

    private List<Map<String, Object>> buildStudentRecapRows(Long eventId, Siswa siswa, boolean onlyFinished) {
        Long kelasId = siswa.getKelas() != null ? siswa.getKelas().getId() : null;
        List<UjianMapel> exams = ujianMapelRepository.findByEventUjianId(eventId).stream()
                .filter(ex -> ex.getKelasList() == null || ex.getKelasList().isEmpty()
                        || (kelasId != null && ex.getKelasList().stream().anyMatch(k -> kelasId.equals(k.getId()))))
                .sorted(Comparator.comparing(ex -> ex.getWaktuMulai() != null ? ex.getWaktuMulai().toString() : ""))
                .collect(Collectors.toList());

        List<Map<String, Object>> rows = new ArrayList<>();
        for (UjianMapel ex : exams) {
            List<ExamPesertaDTO> peserta = ujianMapelService.getPesertaUjian(ex.getId(), kelasId, null);
            ExamPesertaDTO match = peserta.stream()
                    .filter(p -> siswa.getId().equals(p.getSiswaId()))
                    .findFirst()
                    .orElse(null);

            if (match == null) continue;
            if (onlyFinished && !"SUDAH".equalsIgnoreCase(match.getStatus())) continue;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ujianId", ex.getId());
            row.put("namaMapel", ex.getMapel() != null ? ex.getMapel().getNamaMapel() : "-");
            row.put("jadwal", ex.getWaktuMulai());
            row.put("status", match.getStatus());
            row.put("nilai", match.getNilai());
            rows.add(row);
        }
        return rows;
    }

    private String resolveNis(Siswa s) {
        if (s.getNisn() != null && !s.getNisn().isBlank()) return s.getNisn();
        if (s.getUser() != null && s.getUser().getUsername() != null) return s.getUser().getUsername();
        return "-";
    }
}
