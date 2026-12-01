package com.baknusbelajar.api.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class BaknusAttendService {

    private final StringRedisTemplate redisTemplate;
    private final RestTemplate restTemplate;

    @Value("${baknus-attend.url:https://baknusattend.smkbn666.sch.id/api}")
    private String attendApiUrl;

    @Value("${baknus-attend.api-key:BAKNUS_ATTEND_SECRET}")
    private String attendApiKey;

    public BaknusAttendService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(3000);
        this.restTemplate = new RestTemplate(factory);
    }

    /**
     * Ambil status presensi masuk hari ini dari BaknusAttend secara fail-safe & cached di Redis.
     * Tidak pernah melempar exception agar tidak mengganggu dashboard atau sesi ujian.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getTodayAttendance(String email) {
        Map<String, Object> fallback = new HashMap<>();
        fallback.put("attended", false);
        fallback.put("available", false);

        if (email == null || email.isBlank()) {
            return fallback;
        }

        String normalizedEmail = email.trim().toLowerCase();
        String todayStr = LocalDate.now(ZoneId.of("Asia/Jakarta")).toString();
        String cacheKey = "attend:today:" + todayStr + ":" + normalizedEmail;

        try {
            String cached = redisTemplate.opsForValue().get(cacheKey);
            if (cached != null && !cached.isEmpty()) {
                if ("NONE".equals(cached)) {
                    Map<String, Object> notAttended = new HashMap<>();
                    notAttended.put("attended", false);
                    notAttended.put("available", true);
                    return notAttended;
                }
                String[] parts = cached.split("\\|\\|", -1);
                if (parts.length >= 5) {
                    Map<String, Object> res = new HashMap<>();
                    res.put("attended", true);
                    res.put("available", true);
                    res.put("tanggal", parts[0]);
                    res.put("tanggal_display", parts[1]);
                    res.put("jam_masuk", parts[2]);
                    res.put("status", parts[3]);
                    res.put("sumber", parts[4]);
                    return res;
                }
            }
        } catch (Exception ignored) {
        }

        try {
            String url = UriComponentsBuilder.fromHttpUrl(attendApiUrl + "/presence/today-by-email")
                    .queryParam("email", normalizedEmail)
                    .toUriString();

            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Attend-API-Key", attendApiKey);
            HttpEntity<Void> entity = new HttpEntity<>(headers);

            ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, entity, Map.class);
            Map<String, Object> body = response.getBody();
            if (body == null) {
                return fallback;
            }

            boolean attended = Boolean.TRUE.equals(body.get("attended"));
            if (!attended || !(body.get("data") instanceof Map)) {
                try {
                    redisTemplate.opsForValue().set(cacheKey, "NONE", 60, TimeUnit.SECONDS);
                } catch (Exception ignored) {
                }
                Map<String, Object> res = new HashMap<>();
                res.put("attended", false);
                res.put("available", true);
                return res;
            }

            Map<String, Object> data = (Map<String, Object>) body.get("data");
            String tanggal = String.valueOf(data.getOrDefault("tanggal", todayStr));
            String tanggalDisplay = String.valueOf(data.getOrDefault("tanggal_display", todayStr));
            String jamMasuk = String.valueOf(data.getOrDefault("jam_masuk", "-"));
            String status = String.valueOf(data.getOrDefault("status", "Hadir"));
            String sumber = String.valueOf(data.getOrDefault("sumber", "BaknusAttend"));

            try {
                String payload = tanggal + "||" + tanggalDisplay + "||" + jamMasuk + "||" + status + "||" + sumber;
                redisTemplate.opsForValue().set(cacheKey, payload, 5, TimeUnit.MINUTES);
            } catch (Exception ignored) {
            }

            Map<String, Object> res = new HashMap<>();
            res.put("attended", true);
            res.put("available", true);
            res.put("tanggal", tanggal);
            res.put("tanggal_display", tanggalDisplay);
            res.put("jam_masuk", jamMasuk);
            res.put("status", status);
            res.put("sumber", sumber);
            return res;
        } catch (Exception e) {
            log.debug("BaknusAttend lookup skipped for {}: {}", normalizedEmail, e.getMessage());
            return fallback;
        }
    }
}
