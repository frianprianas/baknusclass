package com.baknusbelajar.api.repository;

import com.baknusbelajar.api.entity.SiswaUjianStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SiswaUjianStatusRepository extends JpaRepository<SiswaUjianStatus, Long> {
    java.util.List<SiswaUjianStatus> findByUjianMapelId(Long ujianMapelId);

    java.util.List<SiswaUjianStatus> findBySiswaId(Long siswaId);

    Optional<SiswaUjianStatus> findBySiswaIdAndUjianMapelId(Long siswaId, Long ujianMapelId);

    @Query("SELECT s FROM SiswaUjianStatus s " +
           "JOIN FETCH s.siswa " +
           "JOIN FETCH s.ujianMapel um " +
           "LEFT JOIN FETCH um.mapel " +
           "ORDER BY CASE WHEN s.waktuSelesai IS NULL THEN 1 ELSE 0 END, s.waktuSelesai DESC")
    List<SiswaUjianStatus> findRecentActivitiesAll(Pageable pageable);

    @Query("SELECT s FROM SiswaUjianStatus s " +
           "JOIN FETCH s.siswa " +
           "JOIN FETCH s.ujianMapel um " +
           "LEFT JOIN FETCH um.mapel " +
           "WHERE um.guru.id = :guruId " +
           "ORDER BY CASE WHEN s.waktuSelesai IS NULL THEN 1 ELSE 0 END, s.waktuSelesai DESC")
    List<SiswaUjianStatus> findRecentActivitiesByGuruId(@Param("guruId") Long guruId, Pageable pageable);
}
