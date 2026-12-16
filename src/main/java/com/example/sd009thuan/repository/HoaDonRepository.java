package com.example.sd009thuan.repository;

import com.example.sd009thuan.entity.HoaDon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface HoaDonRepository extends JpaRepository<HoaDon, Long> {
    Optional<HoaDon> findByMaHoaDon(String maHoaDon);

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "ORDER BY h.id DESC")
    List<HoaDon> findAllWithForeignKeys();

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "ORDER BY h.ngayTao ASC, h.id ASC")
    List<HoaDon> findAllWithForeignKeysOldestFirst();

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "ORDER BY h.ngayTao DESC, h.id DESC")
    List<HoaDon> findAllWithForeignKeysNewestFirst();

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "WHERE h.maHoaDon = :maHoaDon")
    Optional<HoaDon> findByMaHoaDonWithForeignKeys(@Param("maHoaDon") String maHoaDon);

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "WHERE h.id = :id")
    Optional<HoaDon> findByIdWithForeignKeys(@Param("id") Long id);

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "WHERE h.ngayTao >= :fromTime AND h.ngayTao <= :toTime " +
           "ORDER BY h.ngayTao ASC")
    List<HoaDon> findByNgayTaoBetween(
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime
    );

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "WHERE h.idGiaoCa.id = :idGiaoCa AND h.trangThai != 6")
    List<HoaDon> findByIdGiaoCa_Id(@Param("idGiaoCa") Long idGiaoCa);

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idNhanVien " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "LEFT JOIN FETCH h.idPhieuGiamGia " +
           "WHERE h.idNhanVien.id = :nhanVienId " +
           "AND h.ngayTao >= :fromTime AND h.ngayTao <= :toTime " +
           "AND h.trangThai != 6")
    List<HoaDon> findByNhanVienAndNgayTaoBetween(
            @Param("nhanVienId") Long nhanVienId,
            @Param("fromTime") Instant fromTime,
            @Param("toTime") Instant toTime
    );

    long countByTrangThai(Integer trangThai);

    long countByTrangThaiAndLoaiDon(Integer trangThai, Integer loaiDon);

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "WHERE h.loaiDon = :loaiDon AND h.trangThai = :trangThai " +
           "ORDER BY h.id DESC")
    List<HoaDon> findRecentOrdersByLoaiDonAndTrangThai(
            @Param("loaiDon") Integer loaiDon,
            @Param("trangThai") Integer trangThai,
            org.springframework.data.domain.Pageable pageable
    );

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "WHERE h.loaiDon = 2 AND h.trangThai = 6 AND h.trangThaiThanhToan = 1 " +
           "ORDER BY h.ngayCapNhat DESC, h.id DESC")
    List<HoaDon> findRecentPaidCancelledOnlineOrders(org.springframework.data.domain.Pageable pageable);

    @Query("SELECT h FROM HoaDon h " +
           "LEFT JOIN FETCH h.idKhachHang " +
           "ORDER BY h.id DESC")
    List<HoaDon> findRecentOrders(org.springframework.data.domain.Pageable pageable);
}
