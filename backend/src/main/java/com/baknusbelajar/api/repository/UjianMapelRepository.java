package com.baknusbelajar.api.repository;

import com.baknusbelajar.api.entity.UjianMapel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UjianMapelRepository extends JpaRepository<UjianMapel, Long> {
    List<UjianMapel> findByEventUjianId(Long eventId);

    default List<UjianMapel> findByEventId(Long eventId) { return findByEventUjianId(eventId); }

    List<UjianMapel> findByGuruId(Long guruId);

    long countByGuruIdAndEventUjian_StatusAktifTrue(Long guruId);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT u FROM UjianMapel u JOIN u.kelasList k WHERE k.id = :kelasId")
    List<UjianMapel> findByKelasId(@org.springframework.data.repository.query.Param("kelasId") Long kelasId);

    @org.springframework.data.jpa.repository.Query("SELECT u FROM UjianMapel u WHERE u.eventUjian.id = :eventId AND (" +
           "EXISTS (SELECT 1 FROM u.kelasList k WHERE k.id = (SELECT s.kelas.id FROM com.baknusbelajar.api.entity.Siswa s WHERE s.id = :siswaId)) OR " +
           "(u.kelasList IS EMPTY AND (" +
           "  UPPER(u.eventUjian.namaEvent) LIKE '%LATIHAN%' OR UPPER(u.eventUjian.namaEvent) LIKE '%SIMULASI%' OR u.durasi = 0 OR " +
           "  EXISTS (SELECT 1 FROM com.baknusbelajar.api.entity.GuruMapel gm WHERE gm.mapel.id = u.mapel.id AND gm.guru.id = u.guru.id " +
           "  AND gm.kelas.id = (SELECT s.kelas.id FROM com.baknusbelajar.api.entity.Siswa s WHERE s.id = :siswaId))" +
           ")))")
    List<UjianMapel> findByEventAndStudent(Long eventId, Long siswaId);
}
