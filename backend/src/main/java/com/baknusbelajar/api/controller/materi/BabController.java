package com.baknusbelajar.api.controller.materi;

import com.baknusbelajar.api.dto.materi.BabDTO;
import com.baknusbelajar.api.service.BabService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import org.springframework.security.core.Authentication;
import java.util.List;

@RestController
@RequestMapping("/api/bab")
@RequiredArgsConstructor
public class BabController {

    private final BabService babService;

    @GetMapping("/my")
    @PreAuthorize("hasRole('SISWA')")
    public ResponseEntity<List<BabDTO>> getStudentBab(Authentication auth) {
        return ResponseEntity.ok(babService.getBabForStudent(auth.getName()));
    }

    @GetMapping("/assignment/{assignmentId}")
    @PreAuthorize("hasAnyRole('GURU', 'ADMIN', 'TU')")
    public ResponseEntity<List<BabDTO>> getBab(@PathVariable Long assignmentId) {
        return ResponseEntity.ok(babService.getBabByGuruMapel(assignmentId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('GURU', 'ADMIN')")
    public ResponseEntity<BabDTO> createBab(@RequestBody BabDTO dto) {
        return ResponseEntity.ok(babService.createBab(dto));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('GURU', 'ADMIN')")
    public ResponseEntity<BabDTO> updateBab(@PathVariable Long id, @RequestBody BabDTO dto) {
        return ResponseEntity.ok(babService.updateBab(id, dto));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('GURU', 'ADMIN')")
    public ResponseEntity<Void> deleteBab(@PathVariable Long id) {
        babService.deleteBab(id);
        return ResponseEntity.ok().build();
    }
}
