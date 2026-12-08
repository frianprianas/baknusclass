package com.baknusbelajar.api.service;

import com.baknusbelajar.api.dto.exam.ExamPesertaDTO;
import com.baknusbelajar.api.entity.EventUjian;
import com.baknusbelajar.api.entity.ScoreShareLink;
import com.baknusbelajar.api.entity.UjianMapel;
import com.baknusbelajar.api.repository.EventUjianRepository;
import com.baknusbelajar.api.repository.ScoreShareLinkRepository;
import com.baknusbelajar.api.repository.UjianMapelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScoreNotificationService {

    public static final String KEY_ENABLED = "kirim_nilai_enabled";
    public static final String KEY_FONNTE_TOKEN = "kirim_nilai_fonnte_token";
    public static final String KEY_DELAY_MINUTES = "kirim_nilai_delay_minutes";
    public static final String KEY_LINK_DAYS = "kirim_nilai_link_days";
    public static final String KEY_BASE_URL = "kirim_nilai_base_url";
    public static final String KEY_TEMPLATE = "kirim_nilai_template";
    public static final String KEY_ANTISPAM_SECONDS = "kirim_nilai_antispam_seconds";

    public static final String DEFAULT_FONNTE_TOKEN = "qqPvSZwfEaApnVPykaGX";
    public static final int DEFAULT_DELAY_MINUTES = 60;
    public static final int DEFAULT_LINK_DAYS = 7;
    public static final int DEFAULT_ANTISPAM_SECONDS = 60;
    public static final String DEFAULT_BASE_URL = "https://baknusclass.smkbn666.sch.id";
    public static final String DEFAULT_TEMPLATE =
            "Assalamu'alaikum Wr. Wb.\n" +
            "Yth. Bapak/Ibu *{nama_guru}*,\n\n" +
            "Berikut rekap nilai siswa untuk ujian:\n" +
            "Mapel: *{nama_mapel}*\n" +
            "Kelas: {kelas}\n" +
            "Event: {nama_event}\n" +
            "Selesai Ujian: {waktu_selesai} WIB\n" +
            "Peserta Selesai: {total_selesai}/{total_peserta} siswa\n\n" +
            "Link Rekap Nilai (berlaku s/d {expired_at}):\n" +
            "{link_nilai}\n\n" +
            "_Link sementara maksimal {masa_berlaku} hari. Terima kasih._";

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");

    private final AppSettingService appSettingService;
    private final EventUjianRepository eventUjianRepository;
    private final UjianMapelRepository ujianMapelRepository;
    private final ScoreShareLinkRepository scoreShareLinkRepository;
    private final UjianMapelService ujianMapelService;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    public Map<String, Object> getSettings() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("enabled", Boolean.parseBoolean(appSettingService.getSettingValue(KEY_ENABLED, "true")));
        map.put("fonnteToken", appSettingService.getSettingValue(KEY_FONNTE_TOKEN, DEFAULT_FONNTE_TOKEN));
        map.put("delayMinutes", parseIntSafe(appSettingService.getSettingValue(KEY_DELAY_MINUTES, String.valueOf(DEFAULT_DELAY_MINUTES)), DEFAULT_DELAY_MINUTES, 0, 10080));
        map.put("linkDays", parseIntSafe(appSettingService.getSettingValue(KEY_LINK_DAYS, String.valueOf(DEFAULT_LINK_DAYS)), DEFAULT_LINK_DAYS, 1, 7));
        map.put("antiSpamSeconds", parseIntSafe(appSettingService.getSettingValue(KEY_ANTISPAM_SECONDS, String.valueOf(DEFAULT_ANTISPAM_SECONDS)), DEFAULT_ANTISPAM_SECONDS, 15, 600));
        map.put("baseUrl", appSettingService.getSettingValue(KEY_BASE_URL, DEFAULT_BASE_URL));
        map.put("template", appSettingService.getSettingValue(KEY_TEMPLATE, DEFAULT_TEMPLATE));
        return map;
    }

    public Map<String, Object> updateSettings(Map<String, Object> payload) {
        Map<String, String> toSave = new LinkedHashMap<>();
        if (payload.containsKey("enabled")) {
            toSave.put(KEY_ENABLED, String.valueOf(Boolean.parseBoolean(String.valueOf(payload.get("enabled")))));
        }
        if (payload.containsKey("fonnteToken")) {
            String token = String.valueOf(payload.get("fonnteToken")).trim();
            toSave.put(KEY_FONNTE_TOKEN, token.isEmpty() ? DEFAULT_FONNTE_TOKEN : token);
        }
        if (payload.containsKey("delayMinutes")) {
            int delay = parseIntSafe(String.valueOf(payload.get("delayMinutes")), DEFAULT_DELAY_MINUTES, 0, 10080);
            toSave.put(KEY_DELAY_MINUTES, String.valueOf(delay));
        }
        if (payload.containsKey("linkDays")) {
            int days = parseIntSafe(String.valueOf(payload.get("linkDays")), DEFAULT_LINK_DAYS, 1, 7);
            toSave.put(KEY_LINK_DAYS, String.valueOf(days));
        }
        if (payload.containsKey("antiSpamSeconds")) {
            int sec = parseIntSafe(String.valueOf(payload.get("antiSpamSeconds")), DEFAULT_ANTISPAM_SECONDS, 15, 600);
            toSave.put(KEY_ANTISPAM_SECONDS, String.valueOf(sec));
        }
        if (payload.containsKey("baseUrl")) {
            String baseUrl = String.valueOf(payload.get("baseUrl")).trim().replaceAll("/+$", "");
            toSave.put(KEY_BASE_URL, baseUrl.isEmpty() ? DEFAULT_BASE_URL : baseUrl);
        }
        if (payload.containsKey("template")) {
            String tpl = String.valueOf(payload.get("template"));
            if (tpl.length() > 980) {
                tpl = tpl.substring(0, 980);
            }
            toSave.put(KEY_TEMPLATE, tpl.isBlank() ? DEFAULT_TEMPLATE : tpl);
        }
        appSettingService.updateSettings(toSave);
        return getSettings();
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 30000)
    @Transactional
    public void processAutoSendScores() {
        boolean enabled = Boolean.parseBoolean(appSettingService.getSettingValue(KEY_ENABLED, "true"));
        if (!enabled) {
            return;
        }

        int delayMinutes = parseIntSafe(
                appSettingService.getSettingValue(KEY_DELAY_MINUTES, String.valueOf(DEFAULT_DELAY_MINUTES)),
                DEFAULT_DELAY_MINUTES, 0, 10080);
        int antiSpamSeconds = parseIntSafe(
                appSettingService.getSettingValue(KEY_ANTISPAM_SECONDS, String.valueOf(DEFAULT_ANTISPAM_SECONDS)),
                DEFAULT_ANTISPAM_SECONDS, 15, 600);

        LocalDateTime now = LocalDateTime.now();
        Optional<ScoreShareLink> lastAutoSent = scoreShareLinkRepository
                .findTopByIsAutoTrueAndSendStatusOrderBySentAtDesc("SENT");
        if (lastAutoSent.isPresent() && lastAutoSent.get().getSentAt() != null
                && lastAutoSent.get().getSentAt().isAfter(now.minusSeconds(antiSpamSeconds))) {
            return;
        }

        List<EventUjian> activeEvents = eventUjianRepository.findAll().stream()
                .filter(e -> Boolean.TRUE.equals(e.getStatusAktif()))
                .collect(Collectors.toList());

        if (activeEvents.isEmpty()) {
            return;
        }

        for (EventUjian event : activeEvents) {
            List<UjianMapel> exams = ujianMapelRepository.findByEventUjianId(event.getId());
            for (UjianMapel ujian : exams) {
                if (!Boolean.TRUE.equals(ujian.getStatusAktif()) || ujian.getWaktuSelesai() == null) {
                    continue;
                }
                LocalDateTime scheduledSendAt = ujian.getWaktuSelesai().plusMinutes(delayMinutes);
                // Kirim hanya jika sudah melewati waktu selesai + delay, dan belum lewat 7 hari sejak selesai
                if (now.isBefore(scheduledSendAt) || now.isAfter(ujian.getWaktuSelesai().plusDays(7))) {
                    continue;
                }
                if (scoreShareLinkRepository.existsByUjianMapelIdAndSendStatus(ujian.getId(), "SENT")) {
                    continue;
                }
                // Hindari retry loop setiap menit jika baru saja gagal; tunggu minimal 30 menit
                Optional<ScoreShareLink> lastAttempt = scoreShareLinkRepository.findTopByUjianMapelIdOrderByCreatedAtDesc(ujian.getId());
                if (lastAttempt.isPresent() && "FAILED".equals(lastAttempt.get().getSendStatus())
                        && lastAttempt.get().getCreatedAt().isAfter(now.minusMinutes(30))) {
                    continue;
                }

                try {
                    Map<String, Object> res = sendScoreLinkForExam(ujian.getId(), null, true);
                    if ("SKIPPED".equals(res.get("status"))) {
                        continue;
                    }
                    // Anti-spam pacing: kirim maksimal 1 ujian per siklus agar tidak dianggap blast oleh WhatsApp
                    return;
                } catch (Exception ex) {
                    log.error("Auto-send score failed for ujianId={}: {}", ujian.getId(), ex.getMessage());
                }
            }
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getActiveEventExamsStatus() {
        int delayMinutes = parseIntSafe(
                appSettingService.getSettingValue(KEY_DELAY_MINUTES, String.valueOf(DEFAULT_DELAY_MINUTES)),
                DEFAULT_DELAY_MINUTES, 0, 10080);
        String baseUrl = appSettingService.getSettingValue(KEY_BASE_URL, DEFAULT_BASE_URL).replaceAll("/+$", "");

        List<EventUjian> activeEvents = eventUjianRepository.findAll().stream()
                .filter(e -> Boolean.TRUE.equals(e.getStatusAktif()))
                .collect(Collectors.toList());

        List<Map<String, Object>> result = new ArrayList<>();
        for (EventUjian event : activeEvents) {
            List<UjianMapel> exams = ujianMapelRepository.findByEventUjianId(event.getId());
            for (UjianMapel ujian : exams) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("ujianId", ujian.getId());
                row.put("eventId", event.getId());
                row.put("namaEvent", event.getNamaEvent());
                row.put("namaMapel", ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "-");
                row.put("namaGuru", resolveGuruName(ujian));
                row.put("phoneGuru", resolveGuruPhone(ujian));
                row.put("kelas", resolveKelasText(ujian));
                row.put("waktuMulai", ujian.getWaktuMulai());
                row.put("waktuSelesai", ujian.getWaktuSelesai());
                row.put("scheduledSendAt", ujian.getWaktuSelesai() != null ? ujian.getWaktuSelesai().plusMinutes(delayMinutes) : null);
                row.put("statusAktif", Boolean.TRUE.equals(ujian.getStatusAktif()));

                Optional<ScoreShareLink> lastLink = scoreShareLinkRepository.findTopByUjianMapelIdOrderByCreatedAtDesc(ujian.getId());
                if (lastLink.isPresent()) {
                    ScoreShareLink link = lastLink.get();
                    row.put("lastSendStatus", link.getSendStatus());
                    row.put("lastSentAt", link.getSentAt());
                    row.put("lastExpiresAt", link.getExpiresAt());
                    row.put("lastPhoneTarget", link.getPhoneTarget());
                    row.put("lastLinkUrl", baseUrl + "/nilai-share/" + link.getToken());
                    row.put("lastResponse", link.getProviderResponse());
                } else {
                    row.put("lastSendStatus", "BELUM_DIKIRIM");
                }
                result.add(row);
            }
        }
        result.sort(Comparator.comparing(m -> String.valueOf(m.getOrDefault("waktuSelesai", ""))));
        return result;
    }

    @Transactional
    public Map<String, Object> sendScoreLinkForExam(Long ujianId, String overridePhone, boolean isAuto) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan"));

        List<ExamPesertaDTO> peserta = ujianMapelService.getPesertaUjian(ujianId, null, null);
        boolean noPeserta = (peserta == null || peserta.isEmpty());
        boolean allBelum = !noPeserta && peserta.stream()
                .allMatch(p -> p.getStatus() == null || "BELUM".equalsIgnoreCase(p.getStatus().trim()));

        if (noPeserta || allBelum) {
            String reason = noPeserta
                    ? "Data peserta ujian kosong"
                    : "Seluruh peserta (" + peserta.size() + " siswa) masih berstatus BELUM ujian";
            if (isAuto) {
                log.info("Auto-send skipped for ujianId={} ({}): {}", ujianId, ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "-", reason);
                Map<String, Object> skipped = new LinkedHashMap<>();
                skipped.put("status", "SKIPPED");
                skipped.put("reason", reason);
                return skipped;
            }
            throw new RuntimeException("Pengiriman WA dibatalkan: " + reason + ".");
        }

        String rawPhone = (overridePhone != null && !overridePhone.trim().isEmpty())
                ? overridePhone.trim()
                : resolveGuruPhone(ujian);

        int linkDays = parseIntSafe(
                appSettingService.getSettingValue(KEY_LINK_DAYS, String.valueOf(DEFAULT_LINK_DAYS)),
                DEFAULT_LINK_DAYS, 1, 7);
        String baseUrl = appSettingService.getSettingValue(KEY_BASE_URL, DEFAULT_BASE_URL).replaceAll("/+$", "");
        String fonnteToken = appSettingService.getSettingValue(KEY_FONNTE_TOKEN, DEFAULT_FONNTE_TOKEN);
        String template = appSettingService.getSettingValue(KEY_TEMPLATE, DEFAULT_TEMPLATE);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(linkDays);
        String shareToken = UUID.randomUUID().toString().replace("-", "");
        String shareUrl = baseUrl + "/nilai-share/" + shareToken;

        String namaGuru = resolveGuruName(ujian);
        String namaMapel = ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "-";
        String namaEvent = ujian.getEventUjian() != null ? ujian.getEventUjian().getNamaEvent() : "-";
        String kelasText = resolveKelasText(ujian);

        long totalSelesai = peserta.stream().filter(p -> "SUDAH".equalsIgnoreCase(p.getStatus())).count();

        String formattedMessage = formatMessage(
                template,
                namaGuru,
                namaMapel,
                kelasText,
                namaEvent,
                ujian.getWaktuSelesai(),
                totalSelesai,
                peserta.size(),
                shareUrl,
                expiresAt,
                linkDays
        );

        String normalizedPhone = normalizePhone(rawPhone);
        String status;
        String providerResponse;

        if (normalizedPhone.isEmpty()) {
            status = "FAILED";
            providerResponse = "Nomor WhatsApp guru tidak tersedia di data user";
        } else {
            Map<String, String> fonnteRes = sendViaFonnte(fonnteToken, normalizedPhone, formattedMessage);
            status = "true".equalsIgnoreCase(fonnteRes.get("ok")) ? "SENT" : "FAILED";
            providerResponse = fonnteRes.get("body");
        }

        ScoreShareLink record = ScoreShareLink.builder()
                .token(shareToken)
                .ujianMapelId(ujian.getId())
                .eventId(ujian.getEventUjian() != null ? ujian.getEventUjian().getId() : null)
                .guruId(ujian.getGuru() != null ? ujian.getGuru().getId() : null)
                .namaGuru(namaGuru)
                .namaMapel(namaMapel)
                .namaEvent(namaEvent)
                .kelasListText(kelasText)
                .phoneTarget(normalizedPhone)
                .sendStatus(status)
                .isAuto(isAuto)
                .providerResponse(truncate(providerResponse, 950))
                .createdAt(now)
                .expiresAt(expiresAt)
                .sentAt("SENT".equals(status) ? now : null)
                .build();

        scoreShareLinkRepository.save(record);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", status);
        out.put("linkUrl", shareUrl);
        out.put("phoneTarget", normalizedPhone);
        out.put("expiresAt", expiresAt);
        out.put("providerResponse", providerResponse);
        out.put("messagePreview", formattedMessage);
        return out;
    }

    @Transactional
    public Map<String, Object> generateLinkOnly(Long ujianId) {
        UjianMapel ujian = ujianMapelRepository.findById(ujianId)
                .orElseThrow(() -> new RuntimeException("Ujian tidak ditemukan"));

        int linkDays = parseIntSafe(
                appSettingService.getSettingValue(KEY_LINK_DAYS, String.valueOf(DEFAULT_LINK_DAYS)),
                DEFAULT_LINK_DAYS, 1, 7);
        String baseUrl = appSettingService.getSettingValue(KEY_BASE_URL, DEFAULT_BASE_URL).replaceAll("/+$", "");

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(linkDays);
        String shareToken = UUID.randomUUID().toString().replace("-", "");
        String shareUrl = baseUrl + "/nilai-share/" + shareToken;

        ScoreShareLink record = ScoreShareLink.builder()
                .token(shareToken)
                .ujianMapelId(ujian.getId())
                .eventId(ujian.getEventUjian() != null ? ujian.getEventUjian().getId() : null)
                .guruId(ujian.getGuru() != null ? ujian.getGuru().getId() : null)
                .namaGuru(resolveGuruName(ujian))
                .namaMapel(ujian.getMapel() != null ? ujian.getMapel().getNamaMapel() : "-")
                .namaEvent(ujian.getEventUjian() != null ? ujian.getEventUjian().getNamaEvent() : "-")
                .kelasListText(resolveKelasText(ujian))
                .phoneTarget(resolveGuruPhone(ujian))
                .sendStatus("LINK_ONLY")
                .isAuto(false)
                .providerResponse("Link dibuat manual tanpa kirim WA")
                .createdAt(now)
                .expiresAt(expiresAt)
                .build();

        scoreShareLinkRepository.save(record);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "LINK_ONLY");
        out.put("linkUrl", shareUrl);
        out.put("expiresAt", expiresAt);
        return out;
    }

    @Transactional
    public Map<String, Object> sendDummyTest(String targetPhone) {
        String normalized = normalizePhone(targetPhone);
        if (normalized.isEmpty()) {
            throw new RuntimeException("Nomor WhatsApp tujuan tidak valid");
        }

        int linkDays = parseIntSafe(
                appSettingService.getSettingValue(KEY_LINK_DAYS, String.valueOf(DEFAULT_LINK_DAYS)),
                DEFAULT_LINK_DAYS, 1, 7);
        String baseUrl = appSettingService.getSettingValue(KEY_BASE_URL, DEFAULT_BASE_URL).replaceAll("/+$", "");
        String fonnteToken = appSettingService.getSettingValue(KEY_FONNTE_TOKEN, DEFAULT_FONNTE_TOKEN);
        String template = appSettingService.getSettingValue(KEY_TEMPLATE, DEFAULT_TEMPLATE);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(linkDays);
        String shareToken = UUID.randomUUID().toString().replace("-", "");
        String shareUrl = baseUrl + "/nilai-share/" + shareToken;

        String namaGuru = "Budi Santoso, S.Pd (Dummy)";
        String namaMapel = "Matematika (Uji Coba Dummy)";
        String namaEvent = "Simulasi Kirim Nilai";
        String kelasText = "XII PPLG 1 (Dummy)";

        String formattedMessage = formatMessage(
                template,
                namaGuru,
                namaMapel,
                kelasText,
                namaEvent,
                now.minusHours(1),
                7,
                8,
                shareUrl,
                expiresAt,
                linkDays
        );

        Map<String, String> res = sendViaFonnte(fonnteToken, normalized, formattedMessage);
        String status = "true".equalsIgnoreCase(res.get("ok")) ? "SENT" : "FAILED";

        ScoreShareLink record = ScoreShareLink.builder()
                .token(shareToken)
                .ujianMapelId(-1L)
                .eventId(-1L)
                .guruId(-1L)
                .namaGuru(namaGuru)
                .namaMapel(namaMapel)
                .namaEvent(namaEvent)
                .kelasListText(kelasText)
                .phoneTarget(normalized)
                .sendStatus(status)
                .isAuto(false)
                .providerResponse(truncate(res.get("body"), 950))
                .createdAt(now)
                .expiresAt(expiresAt)
                .sentAt("SENT".equals(status) ? now : null)
                .build();

        scoreShareLinkRepository.save(record);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", status);
        out.put("ok", "SENT".equals(status));
        out.put("linkUrl", shareUrl);
        out.put("phoneTarget", normalized);
        out.put("expiresAt", expiresAt);
        out.put("providerResponse", res.get("body"));
        out.put("messagePreview", formattedMessage);
        return out;
    }

    public Map<String, Object> testSendMessage(String targetPhone, String customMessage) {
        String fonnteToken = appSettingService.getSettingValue(KEY_FONNTE_TOKEN, DEFAULT_FONNTE_TOKEN);
        String normalized = normalizePhone(targetPhone);
        if (normalized.isEmpty()) {
            throw new RuntimeException("Nomor WhatsApp tujuan tidak valid");
        }
        String msg = (customMessage != null && !customMessage.isBlank())
                ? customMessage
                : "✅ Tes koneksi Fonnte dari *BaknusClass - Setting Kirim Nilai* berhasil.";
        Map<String, String> res = sendViaFonnte(fonnteToken, normalized, msg);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", "true".equalsIgnoreCase(res.get("ok")));
        out.put("phoneTarget", normalized);
        out.put("providerResponse", res.get("body"));
        return out;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getLogs() {
        String baseUrl = appSettingService.getSettingValue(KEY_BASE_URL, DEFAULT_BASE_URL).replaceAll("/+$", "");
        return scoreShareLinkRepository.findTop100ByOrderByCreatedAtDesc().stream().map(link -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", link.getId());
            m.put("ujianMapelId", link.getUjianMapelId());
            m.put("namaMapel", link.getNamaMapel());
            m.put("namaEvent", link.getNamaEvent());
            m.put("namaGuru", link.getNamaGuru());
            m.put("kelas", link.getKelasListText());
            m.put("phoneTarget", link.getPhoneTarget());
            m.put("sendStatus", link.getSendStatus());
            m.put("isAuto", Boolean.TRUE.equals(link.getIsAuto()));
            m.put("providerResponse", link.getProviderResponse());
            m.put("createdAt", link.getCreatedAt());
            m.put("expiresAt", link.getExpiresAt());
            m.put("sentAt", link.getSentAt());
            m.put("expired", LocalDateTime.now().isAfter(link.getExpiresAt()));
            m.put("linkUrl", baseUrl + "/nilai-share/" + link.getToken());
            return m;
        }).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getPublicScoreData(String token) {
        ScoreShareLink link = scoreShareLinkRepository.findByToken(token)
                .orElseThrow(() -> new NoSuchElementException("Link nilai tidak ditemukan"));

        if (LocalDateTime.now().isAfter(link.getExpiresAt())) {
            Map<String, Object> expiredRes = new LinkedHashMap<>();
            expiredRes.put("expired", true);
            expiredRes.put("namaMapel", link.getNamaMapel());
            expiredRes.put("namaEvent", link.getNamaEvent());
            expiredRes.put("namaGuru", link.getNamaGuru());
            expiredRes.put("expiresAt", link.getExpiresAt());
            return expiredRes;
        }

        List<ExamPesertaDTO> peserta = (link.getUjianMapelId() != null && link.getUjianMapelId() <= 0L)
                ? buildDummyPeserta()
                : ujianMapelService.getPesertaUjian(link.getUjianMapelId(), null, null);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("expired", false);
        data.put("ujianMapelId", link.getUjianMapelId());
        data.put("namaMapel", link.getNamaMapel());
        data.put("namaEvent", link.getNamaEvent());
        data.put("namaGuru", link.getNamaGuru());
        data.put("kelas", link.getKelasListText());
        data.put("createdAt", link.getCreatedAt());
        data.put("expiresAt", link.getExpiresAt());
        data.put("peserta", peserta);
        return data;
    }

    private Map<String, String> sendViaFonnte(String token, String target, String message) {
        Map<String, String> res = new HashMap<>();
        try {
            String form = "target=" + URLEncoder.encode(target, StandardCharsets.UTF_8)
                    + "&message=" + URLEncoder.encode(message, StandardCharsets.UTF_8)
                    + "&countryCode=62";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.fonnte.com/send"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", token)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body() != null ? response.body() : "";
            boolean ok = response.statusCode() >= 200 && response.statusCode() < 300
                    && !body.contains("\"status\":false");
            res.put("ok", String.valueOf(ok));
            res.put("body", body);
        } catch (Exception e) {
            res.put("ok", "false");
            res.put("body", "Exception: " + e.getMessage());
        }
        return res;
    }

    private String formatMessage(
            String template,
            String namaGuru,
            String namaMapel,
            String kelas,
            String namaEvent,
            LocalDateTime waktuSelesai,
            long totalSelesai,
            int totalPeserta,
            String linkNilai,
            LocalDateTime expiredAt,
            int masaBerlaku
    ) {
        String tpl = (template == null || template.isBlank()) ? DEFAULT_TEMPLATE : template;
        return tpl
                .replace("{nama_guru}", namaGuru != null ? namaGuru : "-")
                .replace("{nama_mapel}", namaMapel != null ? namaMapel : "-")
                .replace("{kelas}", kelas != null && !kelas.isBlank() ? kelas : "Semua Kelas")
                .replace("{nama_event}", namaEvent != null ? namaEvent : "-")
                .replace("{waktu_selesai}", waktuSelesai != null ? waktuSelesai.format(DTF) : "-")
                .replace("{total_selesai}", String.valueOf(totalSelesai))
                .replace("{total_peserta}", String.valueOf(totalPeserta))
                .replace("{link_nilai}", linkNilai)
                .replace("{expired_at}", expiredAt != null ? expiredAt.format(DTF) : "-")
                .replace("{masa_berlaku}", String.valueOf(masaBerlaku));
    }

    private String resolveGuruName(UjianMapel ujian) {
        if (ujian.getGuru() != null && ujian.getGuru().getNamaLengkap() != null) {
            return ujian.getGuru().getNamaLengkap();
        }
        if (ujian.getPembuatGuru() != null && ujian.getPembuatGuru().getNamaLengkap() != null) {
            return ujian.getPembuatGuru().getNamaLengkap();
        }
        return "Bapak/Ibu Guru";
    }

    private String resolveGuruPhone(UjianMapel ujian) {
        if (ujian.getGuru() != null && ujian.getGuru().getUser() != null && ujian.getGuru().getUser().getPhoneNumber() != null) {
            return ujian.getGuru().getUser().getPhoneNumber();
        }
        if (ujian.getPembuatGuru() != null && ujian.getPembuatGuru().getUser() != null && ujian.getPembuatGuru().getUser().getPhoneNumber() != null) {
            return ujian.getPembuatGuru().getUser().getPhoneNumber();
        }
        return "";
    }

    private String resolveKelasText(UjianMapel ujian) {
        if (ujian.getKelasList() == null || ujian.getKelasList().isEmpty()) {
            return "Semua Kelas";
        }
        return ujian.getKelasList().stream()
                .map(k -> k.getNamaKelas())
                .filter(Objects::nonNull)
                .sorted()
                .collect(Collectors.joining(", "));
    }

    private String normalizePhone(String raw) {
        if (raw == null) return "";
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return "";
        if (digits.startsWith("0")) {
            return "62" + digits.substring(1);
        }
        if (!digits.startsWith("62")) {
            return "62" + digits;
        }
        return digits;
    }

    private int parseIntSafe(String raw, int fallback, int min, int max) {
        try {
            int v = Integer.parseInt(raw.trim());
            return Math.min(Math.max(v, min), max);
        } catch (Exception e) {
            return fallback;
        }
    }

    private List<ExamPesertaDTO> buildDummyPeserta() {
        LocalDateTime now = LocalDateTime.now();
        return List.of(
                ExamPesertaDTO.builder().siswaId(1L).nama("Ahmad Fauzi (Dummy)").nisn("242501001").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(92.5).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(2L).nama("Siti Aminah (Dummy)").nisn("242501002").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(88.0).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(3L).nama("Rizky Pratama (Dummy)").nisn("242501003").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(76.5).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(4L).nama("Dewi Lestari (Dummy)").nisn("242501004").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(95.0).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(5L).nama("Fajar Nugroho (Dummy)").nisn("242501005").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(81.0).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(6L).nama("Nadia Putri (Dummy)").nisn("242501006").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(85.0).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(7L).nama("Bagus Setiawan (Dummy)").nisn("242501007").kelasId(1L).namaKelas("XII PPLG 1").status("SUDAH").nilai(70.0).waktuMulai(now.minusHours(2)).waktuSelesai(now.minusHours(1)).build(),
                ExamPesertaDTO.builder().siswaId(8L).nama("Rina Wulandari (Dummy)").nisn("242501008").kelasId(1L).namaKelas("XII PPLG 1").status("BELUM").nilai(null).build()
        );
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }
}
