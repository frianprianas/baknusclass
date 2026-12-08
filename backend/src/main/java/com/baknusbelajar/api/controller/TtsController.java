package com.baknusbelajar.api.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/tts")
@Slf4j
public class TtsController {

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @GetMapping("/speak")
    @PreAuthorize("hasAnyRole('ADMIN', 'TU', 'GURU', 'CO_ADMIN')")
    public ResponseEntity<byte[]> speak(@RequestParam("text") String text) {
        if (text == null || text.trim().isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        String trimmed = text.trim();
        if (trimmed.length() > 200) {
            trimmed = trimmed.substring(0, 200);
        }

        String encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8);
        List<String> urls = List.of(
                "https://translate.googleapis.com/translate_tts?ie=UTF-8&client=gtx&tl=id&q=" + encoded,
                "https://translate.google.com/translate_tts?ie=UTF-8&tl=id&client=tw-ob&q=" + encoded
        );

        String lastError = "unknown";
        for (String url : urls) {
            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                        .header("Referer", "https://translate.google.com/")
                        .GET()
                        .build();
                HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null && resp.body().length > 100) {
                    return ResponseEntity.ok()
                            .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                            .contentType(MediaType.parseMediaType("audio/mpeg"))
                            .body(resp.body());
                }
                lastError = "HTTP_" + resp.statusCode();
                log.warn("TTS provider {} returned status {}", url, resp.statusCode());
            } catch (Exception e) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
                log.warn("TTS provider {} failed: {}", url, lastError);
            }
        }

        // Fallback to local espeak-ng / espeak if available in container
        for (String bin : List.of("espeak-ng", "espeak")) {
            try {
                Process p = new ProcessBuilder(bin, "-v", "id", "--stdout", trimmed).start();
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (InputStream is = p.getInputStream()) {
                    is.transferTo(baos);
                }
                int exit = p.waitFor();
                byte[] wav = baos.toByteArray();
                if (exit == 0 && wav.length > 100) {
                    return ResponseEntity.ok()
                            .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                            .contentType(MediaType.parseMediaType("audio/wav"))
                            .body(wav);
                }
            } catch (Exception ignored) {
                // Binary not installed
            }
        }

        return ResponseEntity.status(503)
                .header("X-TTS-Error", lastError.replaceAll("[\\r\\n]+", " "))
                .build();
    }
}
