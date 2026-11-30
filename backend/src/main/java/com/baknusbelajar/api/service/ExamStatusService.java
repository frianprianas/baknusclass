package com.baknusbelajar.api.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class ExamStatusService {

    private final StringRedisTemplate redisTemplate;
    private static final String EXAM_PRESENCE_USER_PREFIX = "exam:presence:user:"; // exam:presence:user:{ujianId}:{nisn}
    private static final String EXAM_ROOM_PRESENCE_USER_PREFIX = "exam:room:presence:user:"; // exam:room:presence:user:{ujianId}:{ruangId}:{nisn}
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
}
