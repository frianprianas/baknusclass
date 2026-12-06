package com.baknusbelajar.api.controller;

import com.baknusbelajar.api.service.ScoreNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/kirim-nilai")
@RequiredArgsConstructor
public class KirimNilaiController {

    private final ScoreNotificationService scoreNotificationService;

    @GetMapping("/settings")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<Map<String, Object>> getSettings() {
        return ResponseEntity.ok(scoreNotificationService.getSettings());
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<Map<String, Object>> updateSettings(@RequestBody Map<String, Object> payload) {
        return ResponseEntity.ok(scoreNotificationService.updateSettings(payload));
    }

    @GetMapping("/active-exams")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<List<Map<String, Object>>> getActiveExams() {
        return ResponseEntity.ok(scoreNotificationService.getActiveEventExamsStatus());
    }

    @PostMapping("/send/{ujianId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<?> sendNow(
            @PathVariable Long ujianId,
            @RequestBody(required = false) Map<String, String> body) {
        try {
            String overridePhone = body != null ? body.get("phone") : null;
            return ResponseEntity.ok(scoreNotificationService.sendScoreLinkForExam(ujianId, overridePhone, false));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/generate-link/{ujianId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<?> generateLinkOnly(@PathVariable Long ujianId) {
        try {
            return ResponseEntity.ok(scoreNotificationService.generateLinkOnly(ujianId));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/test-send")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<?> testSend(@RequestBody Map<String, String> body) {
        try {
            String phone = body.get("phone");
            String message = body.get("message");
            return ResponseEntity.ok(scoreNotificationService.testSendMessage(phone, message));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/test-dummy")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<?> testDummy(@RequestBody Map<String, String> body) {
        try {
            String phone = body.get("phone");
            return ResponseEntity.ok(scoreNotificationService.sendDummyTest(phone));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/logs")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'CO_ADMIN')")
    public ResponseEntity<List<Map<String, Object>>> getLogs() {
        return ResponseEntity.ok(scoreNotificationService.getLogs());
    }
}
