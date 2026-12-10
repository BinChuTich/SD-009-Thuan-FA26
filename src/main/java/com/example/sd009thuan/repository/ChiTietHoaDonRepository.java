package com.example.sd009thuan.repository;

import com.example.sd009thuan.entity.ChiTietHoaDon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ChiTietHoaDonRepository extends JpaRepository<ChiTietHoaDon, Long> {
    // Khớp theo trường `idHoaDon` và thuộc tính `id` của entity HoaDon
    @Query("SELECT c FROM ChiTietHoaDon c " +
           "LEFT JOIN FETCH c.idChiTietSanPham ct " +
           "LEFT JOIN FETCH ct.idSanPham " +
           "LEFT JOIN FETCH ct.idKichCo " +
           "LEFT JOIN FETCH ct.idMauSac " +
           "WHERE c.idHoaDon.id = :idHoaDon")
    List<ChiTietHoaDon> findByIdHoaDon_Id(@Param("idHoaDon") Long idHoaDon);

    // Khớp theo trường `idHoaDon` và thuộc tính `maHoaDon` của entity HoaDon
    @Query("SELECT c FROM ChiTietHoaDon c " +
           "LEFT JOIN FETCH c.idChiTietSanPham ct " +
           "LEFT JOIN FETCH ct.idSanPham " +
           "LEFT JOIN FETCH ct.idKichCo " +
           "LEFT JOIN FETCH ct.idMauSac " +
           "WHERE c.idHoaDon.maHoaDon = :maHoaDon")
    List<ChiTietHoaDon> findByIdHoaDon_MaHoaDon(@Param("maHoaDon") String maHoaDon);

    // Tổng số lượng đã bán theo sản phẩm (chỉ tính đơn đã hoàn thành: trangThai = 5): [idSanPham, tongSoLuong]
    @Query("SELECT ct.idSanPham.id, SUM(c.soLuong) FROM ChiTietHoaDon c " +
           "JOIN c.idChiTietSanPham ct JOIN c.idHoaDon h " +
           "WHERE h.trangThai = 5 " +
           "GROUP BY ct.idSanPham.id")
    List<Object[]> sumSoldQuantityByProduct();

    // Tổng số lượng đã bán theo từng biến thể (chỉ tính đơn đã hoàn thành: trangThai = 5): [idChiTietSanPham, tongSoLuong]
    @Query("SELECT ct.id, SUM(c.soLuong) FROM ChiTietHoaDon c " +
           "JOIN c.idChiTietSanPham ct JOIN c.idHoaDon h " +
           "WHERE h.trangThai = 5 " +
           "GROUP BY ct.id")
    List<Object[]> sumSoldQuantityByVariant();

    @Query("SELECT c FROM ChiTietHoaDon c WHERE c.idHoaDon.id = :idHoaDon")
    List<ChiTietHoaDon> findByHoaDonIdSimple(@Param("idHoaDon") Long idHoaDon);

    @Query("SELECT c FROM ChiTietHoaDon c WHERE c.idHoaDon.maHoaDon = :maHoaDon")
    List<ChiTietHoaDon> findByHoaDonMaSimple(@Param("maHoaDon") String maHoaDon);

    @Query("SELECT c FROM ChiTietHoaDon c " +
           "LEFT JOIN FETCH c.idChiTietSanPham ct " +
           "LEFT JOIN FETCH ct.idSanPham sp " +
           "LEFT JOIN FETCH sp.idThuongHieu " +
           "LEFT JOIN FETCH ct.idKichCo " +
           "LEFT JOIN FETCH ct.idMauSac " +
           "WHERE c.idHoaDon.id IN :hoaDonIds")
    List<ChiTietHoaDon> findByHoaDonIds(@Param("hoaDonIds") List<Long> hoaDonIds);
}
