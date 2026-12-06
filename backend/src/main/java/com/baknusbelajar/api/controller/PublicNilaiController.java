package com.baknusbelajar.api.controller;

import com.baknusbelajar.api.service.ScoreNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/public/nilai-link")
@RequiredArgsConstructor
public class PublicNilaiController {

    private final ScoreNotificationService scoreNotificationService;

    @GetMapping("/{token}")
    public ResponseEntity<?> getPublicScore(@PathVariable String token) {
        try {
            Map<String, Object> data = scoreNotificationService.getPublicScoreData(token);
            if (Boolean.TRUE.equals(data.get("expired"))) {
                return ResponseEntity.status(HttpStatus.GONE).body(data);
            }
            return ResponseEntity.ok(data);
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Link nilai tidak valid atau tidak ditemukan."));
        }
    }
}
