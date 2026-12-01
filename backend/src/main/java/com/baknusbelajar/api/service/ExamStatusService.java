package com.baknusbelajar.api.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class ExamStatusService {

    private final StringRedisTemplate redisTemplate;
    private static final String EXAM_PRESENCE_USER_PREFIX = "exam:presence:user:"; // exam:presence:user:{ujianId}:{nisn}
    private static final String EXAM_ROOM_PRESENCE_USER_PREFIX = "exam:room:presence:user:"; // exam:room:presence:user:{ujianId}:{ruangId}:{nisn}
    private static final String EXAM_DEVICE_META_PREFIX = "exam:device:meta:"; // exam:device:meta:{ujianId}:{nisn}
    private static final long PRESENCE_TTL_SECONDS = 90;

    /**
     * Mark a student as active in an exam with a per-student TTL (90s)
     * so closing the browser individually marks only that student offline.
     */
    public void markAsActive(Long ujianId, String nisn, String namaSiswa, Long ruangId) {
        if (nisn == null || nisn.isBlank()) {
            return;
        }
        String key = EXAM_PRESENCE_USER_PREFIX + ujianId + ":" + nisn;
        String value = nisn + ":" + (namaSiswa != null ? namaSiswa : "");
        redisTemplate.opsForValue().set(key, value, PRESENCE_TTL_SECONDS, TimeUnit.SECONDS);

        if (ruangId != null) {
            String roomKey = EXAM_ROOM_PRESENCE_USER_PREFIX + ujianId + ":" + ruangId + ":" + nisn;
            redisTemplate.opsForValue().set(roomKey, value, PRESENCE_TTL_SECONDS, TimeUnit.SECONDS);
        }
    }

    public void checkAndLockDevice(Long ujianId, String nisn, String deviceId) {
        if (deviceId == null || deviceId.isEmpty())
            return;
        String deviceKey = "exam:device:" + ujianId + ":" + nisn;
        String currentDevice = redisTemplate.opsForValue().get(deviceKey);

        if (currentDevice != null && !currentDevice.equals(deviceId)) {
            throw new RuntimeException(
                    "Akun Anda sedang terhubung di perangkat / browser lain. Silakan minta Pengawas / Admin untuk Reset Login Peserta agar bisa melanjutkan di komputer ini.");
        }

        // Lock this device for 5 hours (safely covers exam length + some margin)
        redisTemplate.opsForValue().set(deviceKey, deviceId, 5, TimeUnit.HOURS);
    }

    public void resetPeserta(Long ujianId, String nisn) {
        String deviceKey = "exam:device:" + ujianId + ":" + nisn;
        redisTemplate.delete(deviceKey);
        removeStudent(ujianId, nisn, "");
    }

    /**
     * Get list of active students for a specific exam.
     */
    public Set<String> getActiveStudents(Long ujianId, Long ruangId) {
        String pattern = (ruangId != null)
                ? EXAM_ROOM_PRESENCE_USER_PREFIX + ujianId + ":" + ruangId + ":*"
                : EXAM_PRESENCE_USER_PREFIX + ujianId + ":*";
        Set<String> keys = redisTemplate.keys(pattern);
        if (keys == null || keys.isEmpty()) {
            return Collections.emptySet();
        }
        List<String> values = redisTemplate.opsForValue().multiGet(keys);
        if (values == null || values.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> active = new HashSet<>();
        for (String v : values) {
            if (v != null && !v.isEmpty()) {
                active.add(v);
            }
        }
        return active;
    }

    public void removeStudent(Long ujianId, String nisn, String namaSiswa) {
        if (nisn == null || nisn.isBlank()) {
            return;
        }
        redisTemplate.delete(EXAM_PRESENCE_USER_PREFIX + ujianId + ":" + nisn);
        Set<String> roomKeys = redisTemplate.keys(EXAM_ROOM_PRESENCE_USER_PREFIX + ujianId + ":*:" + nisn);
        if (roomKeys != null && !roomKeys.isEmpty()) {
            redisTemplate.delete(roomKeys);
        }
    }

    public void saveDeviceMetadata(Long ujianId, String nisn, HttpServletRequest request) {
        if (ujianId == null || nisn == null || nisn.isBlank() || request == null) {
            return;
        }
        String ip = extractClientIp(request);
        String ua = request.getHeader("User-Agent");
        String os = parseOs(ua);
        String browser = parseBrowser(ua);
        String payload = ip + "||" + os + "||" + browser;
        redisTemplate.opsForValue().set(EXAM_DEVICE_META_PREFIX + ujianId + ":" + nisn, payload, 5, TimeUnit.HOURS);
    }

    public Map<String, String> getDeviceMetadata(Long ujianId, String nisn) {
        if (ujianId == null || nisn == null || nisn.isBlank()) {
            return Collections.emptyMap();
        }
        String raw = redisTemplate.opsForValue().get(EXAM_DEVICE_META_PREFIX + ujianId + ":" + nisn);
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        String[] parts = raw.split("\\|\\|", -1);
        Map<String, String> meta = new HashMap<>();
        meta.put("ipAddress", parts.length > 0 ? parts[0] : "-");
        meta.put("osName", parts.length > 1 ? parts[1] : "-");
        meta.put("browserName", parts.length > 2 ? parts[2] : "-");
        return meta;
    }

    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank() && !"unknown".equalsIgnoreCase(xff)) {
            return xff.split(",")[0].trim();
        }
        String xri = request.getHeader("X-Real-IP");
        if (xri != null && !xri.isBlank() && !"unknown".equalsIgnoreCase(xri)) {
            return xri.trim();
        }
        String remote = request.getRemoteAddr();
        return remote != null ? remote : "-";
    }

    private String parseOs(String ua) {
        if (ua == null || ua.isBlank()) return "Tidak Diketahui";
        String lower = ua.toLowerCase();
        if (lower.contains("android")) return "Android";
        if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("ipod")) return "iOS / iPadOS";
        if (lower.contains("windows nt 10.0")) return "Windows 10/11";
        if (lower.contains("windows nt 6.3")) return "Windows 8.1";
        if (lower.contains("windows nt 6.1")) return "Windows 7";
        if (lower.contains("windows")) return "Windows";
        if (lower.contains("mac os x")) return "macOS";
        if (lower.contains("cros")) return "ChromeOS";
        if (lower.contains("linux")) return "Linux";
        return "Lainnya";
    }

    private String parseBrowser(String ua) {
        if (ua == null || ua.isBlank()) return "Tidak Diketahui";
        String lower = ua.toLowerCase();
        if (lower.contains("edg/")) return "Microsoft Edge";
        if (lower.contains("opr/") || lower.contains("opera")) return "Opera";
        if (lower.contains("samsungbrowser")) return "Samsung Internet";
        if (lower.contains("ucbrowser")) return "UC Browser";
        if (lower.contains("crios")) return "Google Chrome (iOS)";
        if (lower.contains("fxios")) return "Mozilla Firefox (iOS)";
        if (lower.contains("firefox/")) return "Mozilla Firefox";
        if (lower.contains("chrome/") && !lower.contains("edg/")) return "Google Chrome";
        if (lower.contains("safari/") && !lower.contains("chrome/")) return "Apple Safari";
        return "Browser Lainnya";
    }
}
