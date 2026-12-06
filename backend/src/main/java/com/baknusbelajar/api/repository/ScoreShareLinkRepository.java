package com.baknusbelajar.api.repository;

import com.baknusbelajar.api.entity.ScoreShareLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ScoreShareLinkRepository extends JpaRepository<ScoreShareLink, Long> {
    Optional<ScoreShareLink> findByToken(String token);

    boolean existsByUjianMapelIdAndSendStatus(Long ujianMapelId, String sendStatus);

    Optional<ScoreShareLink> findTopByUjianMapelIdOrderByCreatedAtDesc(Long ujianMapelId);

    Optional<ScoreShareLink> findTopByIsAutoTrueAndSendStatusOrderBySentAtDesc(String sendStatus);

    List<ScoreShareLink> findTop100ByOrderByCreatedAtDesc();
}
