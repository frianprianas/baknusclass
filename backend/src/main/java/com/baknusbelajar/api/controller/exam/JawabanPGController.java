package com.baknusbelajar.api.controller.exam;

import com.baknusbelajar.api.dto.exam.JawabanPGDTO;
import com.baknusbelajar.api.repository.SiswaRepository;
import com.baknusbelajar.api.security.CustomUserDetails;
import com.baknusbelajar.api.service.JawabanPGService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/exam/jawaban-pg")
@RequiredArgsConstructor
public class JawabanPGController {

    private final JawabanPGService jawabanPGService;
    private final SiswaRepository siswaRepository;

    @GetMapping("/siswa/{siswaId}/ujian/{ujianId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'SISWA')")
    public ResponseEntity<List<JawabanPGDTO>> getBySiswaAndUjian(
            @PathVariable Long siswaId,
            @PathVariable Long ujianId,
            Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails userDetails) {
            boolean isSiswaOnly = userDetails.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_SISWA".equals(a.getAuthority()));
            if (isSiswaOnly) {
                Long ownSiswaId = siswaRepository.findByUserId(userDetails.getId())
                        .map(s -> s.getId())
                        .orElse(null);
                if (!siswaId.equals(ownSiswaId) && !siswaId.equals(userDetails.getId())) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                            "Akses ditolak: Anda hanya dapat melihat jawaban milik sendiri.");
                }
            }
        }
        return ResponseEntity.ok(jawabanPGService.getJawabanBySiswaAndUjian(siswaId, ujianId));
    }

    @GetMapping("/ujian/{ujianId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU')")
    public ResponseEntity<List<JawabanPGDTO>> getByUjian(@PathVariable Long ujianId) {
        return ResponseEntity.ok(jawabanPGService.getJawabanByUjian(ujianId));
    }

    @PostMapping("/submit")
    @PreAuthorize("hasAnyRole('SISWA', 'ADMIN', 'GURU', 'TU')")
    public ResponseEntity<JawabanPGDTO> submitJawaban(@RequestBody JawabanPGDTO dto, org.springframework.security.core.Authentication authentication) {
        return ResponseEntity.ok(jawabanPGService.submitJawaban(dto, authentication));
    }

    @PutMapping("/{id}/nilai")
    @PreAuthorize("hasAnyRole('ADMIN', 'GURU')")
    public ResponseEntity<JawabanPGDTO> updateNilai(@PathVariable Long id, @RequestParam Double skor) {
        return ResponseEntity.ok(jawabanPGService.updateSkor(id, skor));
    }

    @PostMapping("/ujian/{ujianId}/recalculate")
    @PreAuthorize("hasAnyRole('ADMIN', 'GURU')")
    public ResponseEntity<String> recalculate(@PathVariable Long ujianId) {
        jawabanPGService.recalculateAllScoresForUjian(ujianId);
        return ResponseEntity.ok("Rekalkulasi nilai PG berhasil.");
    }
}
