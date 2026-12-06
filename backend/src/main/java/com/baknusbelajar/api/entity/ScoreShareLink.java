package com.baknusbelajar.api.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "tb_score_share_links")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScoreShareLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 80)
    private String token;

    @Column(name = "ujian_mapel_id", nullable = false)
    private Long ujianMapelId;

    @Column(name = "event_id")
    private Long eventId;

    @Column(name = "guru_id")
    private Long guruId;

    @Column(name = "nama_guru")
    private String namaGuru;

    @Column(name = "nama_mapel")
    private String namaMapel;

    @Column(name = "nama_event")
    private String namaEvent;

    @Column(name = "kelas_list_text", length = 500)
    private String kelasListText;

    @Column(name = "phone_target", length = 50)
    private String phoneTarget;

    @Column(name = "send_status", length = 20, nullable = false)
    private String sendStatus; // SENT, FAILED, LINK_ONLY

    @Column(name = "is_auto")
    @Builder.Default
    private Boolean isAuto = false;

    @Column(name = "provider_response", length = 1000)
    private String providerResponse;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;
}
