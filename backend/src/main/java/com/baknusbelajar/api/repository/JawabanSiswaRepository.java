package com.baknusbelajar.api.repository;

import com.baknusbelajar.api.entity.JawabanSiswa;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface JawabanSiswaRepository extends JpaRepository<JawabanSiswa, Long> {
    List<JawabanSiswa> findBySiswaId(Long siswaId);

    List<JawabanSiswa> findBySoalEssayId(Long soalId);

    Optional<JawabanSiswa> findBySiswaIdAndSoalEssayId(Long siswaId, Long soalId);

    List<JawabanSiswa> findBySoalEssay_UjianMapel_Id(Long ujianId);

    List<JawabanSiswa> findBySiswaIdAndSoalEssay_UjianMapel_Id(Long siswaId, Long ujianId);

    long countBySkorFinalGuruIsNull();
    long countBySoalEssay_UjianMapel_Guru_IdAndSkorFinalGuruIsNull(Long guruId);
    List<JawabanSiswa> findBySoalEssay_UjianMapel_Guru_Id(Long guruId);

    @Query("SELECT " +
           "COALESCE(SUM(CASE WHEN COALESCE(j.skorFinalGuru, j.skorAi, 0.0) >= 80 THEN 1 ELSE 0 END), 0), " +
           "COALESCE(SUM(CASE WHEN COALESCE(j.skorFinalGuru, j.skorAi, 0.0) >= 60 AND COALESCE(j.skorFinalGuru, j.skorAi, 0.0) < 80 THEN 1 ELSE 0 END), 0), " +
           "COALESCE(SUM(CASE WHEN COALESCE(j.skorFinalGuru, j.skorAi, 0.0) < 60 THEN 1 ELSE 0 END), 0) " +
           "FROM JawabanSiswa j")
    List<Object[]> countScoreDistributionAll();

    @Query("SELECT " +
           "COALESCE(SUM(CASE WHEN COALESCE(j.skorFinalGuru, j.skorAi, 0.0) >= 80 THEN 1 ELSE 0 END), 0), " +
           "COALESCE(SUM(CASE WHEN COALESCE(j.skorFinalGuru, j.skorAi, 0.0) >= 60 AND COALESCE(j.skorFinalGuru, j.skorAi, 0.0) < 80 THEN 1 ELSE 0 END), 0), " +
           "COALESCE(SUM(CASE WHEN COALESCE(j.skorFinalGuru, j.skorAi, 0.0) < 60 THEN 1 ELSE 0 END), 0) " +
           "FROM JawabanSiswa j WHERE j.soalEssay.ujianMapel.guru.id = :guruId")
    List<Object[]> countScoreDistributionByGuruId(@Param("guruId") Long guruId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query(value = "DELETE FROM tb_jawaban_siswa WHERE soal_id = :soalEssayId", nativeQuery = true)
    void deleteBySoalEssayId(@Param("soalEssayId") Long soalEssayId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query(value = "DELETE FROM tb_jawaban_siswa WHERE soal_id IN (SELECT id FROM tb_soal_essay WHERE ujian_mapel_id = :ujianId)", nativeQuery = true)
    void deleteByUjianMapelId(@Param("ujianId") Long ujianId);
}
