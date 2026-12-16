package com.example.sd009thuan;

import com.example.sd009thuan.dto.ThongKeOverviewDTO;
import com.example.sd009thuan.entity.HinhThucThanhToan;
import com.example.sd009thuan.entity.HoaDon;
import com.example.sd009thuan.entity.PhuongThucThanhToan;
import com.example.sd009thuan.repository.ChiTietHoaDonRepository;
import com.example.sd009thuan.repository.ChiTietSanPhamRepository;
import com.example.sd009thuan.repository.HinhAnhRepository;
import com.example.sd009thuan.repository.HinhThucThanhToanRepository;
import com.example.sd009thuan.repository.HoaDonRepository;
import com.example.sd009thuan.repository.NhanVienRepository;
import com.example.sd009thuan.repository.SanPhamRepository;
import com.example.sd009thuan.repository.ThuongHieuRepository;
import com.example.sd009thuan.service.EmailService;
import com.example.sd009thuan.service.impl.ThongKeServiceImpl;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ThongKeShippingExclusionTest {

    @Test
    void calculateInvoiceNetRevenueExcludesShippingAndClampsAtZero() {
        HoaDon onlineWithShip = new HoaDon();
        onlineWithShip.setTongTien(new BigDecimal("500000"));
        onlineWithShip.setPhiVanChuyen(new BigDecimal("35000"));
        onlineWithShip.setTienSauGiamGia(new BigDecimal("485000")); // 500k - 50k voucher + 35k ship
        assertEquals(new BigDecimal("450000"), ThongKeServiceImpl.calculateInvoiceNetRevenue(onlineWithShip));

        HoaDon posNoShip = new HoaDon();
        posNoShip.setTongTien(new BigDecimal("200000"));
        posNoShip.setPhiVanChuyen(BigDecimal.ZERO);
        posNoShip.setTienSauGiamGia(new BigDecimal("200000"));
        assertEquals(new BigDecimal("200000"), ThongKeServiceImpl.calculateInvoiceNetRevenue(posNoShip));

        HoaDon shipExceedsTotal = new HoaDon();
        shipExceedsTotal.setTongTien(new BigDecimal("20000"));
        shipExceedsTotal.setPhiVanChuyen(new BigDecimal("50000"));
        shipExceedsTotal.setTienSauGiamGia(new BigDecimal("30000"));
        assertEquals(BigDecimal.ZERO, ThongKeServiceImpl.calculateInvoiceNetRevenue(shipExceedsTotal));
    }

    @Test
    void overviewExcludesShippingFromActualExpectedCashTransferAndInvoiceStats() {
        HoaDonRepository hoaDonRepo = mock(HoaDonRepository.class);
        ChiTietHoaDonRepository cthdRepo = mock(ChiTietHoaDonRepository.class);
        HinhThucThanhToanRepository htttRepo = mock(HinhThucThanhToanRepository.class);
        SanPhamRepository spRepo = mock(SanPhamRepository.class);
        ChiTietSanPhamRepository ctspRepo = mock(ChiTietSanPhamRepository.class);
        HinhAnhRepository haRepo = mock(HinhAnhRepository.class);
        ThuongHieuRepository thRepo = mock(ThuongHieuRepository.class);
        NhanVienRepository nvRepo = mock(NhanVienRepository.class);
        EmailService emailService = mock(EmailService.class);

        ThongKeServiceImpl service = new ThongKeServiceImpl(
                hoaDonRepo, cthdRepo, htttRepo, spRepo, ctspRepo, haRepo, thRepo, nvRepo, emailService
        );

        // 1. Đơn Online hoàn thành, chuyển khoản (tổng thanh toán 530k gồm 30k ship -> doanh thu 500k)
        HoaDon hd1 = new HoaDon();
        hd1.setId(1L);
        hd1.setMaHoaDon("HD001");
        hd1.setLoaiDon(2);
        hd1.setTrangThai(5);
        hd1.setTrangThaiThanhToan(1);
        hd1.setNgayTao(Instant.now());
        hd1.setTongTien(new BigDecimal("500000"));
        hd1.setPhiVanChuyen(new BigDecimal("30000"));
        hd1.setTienSauGiamGia(new BigDecimal("530000"));

        // 2. Đơn tại quầy giao hàng, kết hợp tiền mặt + CK (tổng thanh toán 330k gồm 30k ship -> doanh thu 300k; tỷ lệ 1:2 -> 100k cash, 200k transfer)
        HoaDon hd2 = new HoaDon();
        hd2.setId(2L);
        hd2.setMaHoaDon("HD002");
        hd2.setLoaiDon(1);
        hd2.setTrangThai(5);
        hd2.setTrangThaiThanhToan(1);
        hd2.setNgayTao(Instant.now());
        hd2.setTongTien(new BigDecimal("300000"));
        hd2.setPhiVanChuyen(new BigDecimal("30000"));
        hd2.setTienSauGiamGia(new BigDecimal("330000"));

        // 3. Đơn chờ xác nhận chưa thanh toán (doanh thu dự kiến: 240k gồm 40k ship -> dự kiến 200k)
        HoaDon hd3 = new HoaDon();
        hd3.setId(3L);
        hd3.setMaHoaDon("HD003");
        hd3.setLoaiDon(2);
        hd3.setTrangThai(1);
        hd3.setTrangThaiThanhToan(0);
        hd3.setNgayTao(Instant.now());
        hd3.setTongTien(new BigDecimal("200000"));
        hd3.setPhiVanChuyen(new BigDecimal("40000"));
        hd3.setTienSauGiamGia(new BigDecimal("240000"));

        PhuongThucThanhToan cashMethod = new PhuongThucThanhToan();
        cashMethod.setTenPhuongThuc("Tiền mặt");
        PhuongThucThanhToan transferMethod = new PhuongThucThanhToan();
        transferMethod.setTenPhuongThuc("Chuyển khoản ngân hàng");

        HinhThucThanhToan p1 = new HinhThucThanhToan();
        p1.setIdHoaDon(hd1);
        p1.setIdPhuongThuc(transferMethod);
        p1.setSoTien(new BigDecimal("530000"));

        HinhThucThanhToan p2Cash = new HinhThucThanhToan();
        p2Cash.setIdHoaDon(hd2);
        p2Cash.setIdPhuongThuc(cashMethod);
        p2Cash.setSoTien(new BigDecimal("110000"));

        HinhThucThanhToan p2Transfer = new HinhThucThanhToan();
        p2Transfer.setIdHoaDon(hd2);
        p2Transfer.setIdPhuongThuc(transferMethod);
        p2Transfer.setSoTien(new BigDecimal("220000"));

        LocalDate today = LocalDate.now();
        when(hoaDonRepo.findByNgayTaoBetween(any(), any())).thenReturn(List.of(hd1, hd2, hd3));
        when(cthdRepo.findByHoaDonIds(anyList())).thenReturn(Collections.emptyList());
        when(htttRepo.findByHoaDonIds(anyList())).thenReturn(List.of(p1, p2Cash, p2Transfer));
        when(ctspRepo.findAllWithProductDetails()).thenReturn(Collections.emptyList());
        when(spRepo.findAll()).thenReturn(Collections.emptyList());

        ThongKeOverviewDTO overview = service.getOverview(today, today, "day", null, null);

        // Thực thu = 500k + 300k = 800k (không tính 60k ship)
        assertEquals(new BigDecimal("800000"), overview.getKpi().getTotalRevenue());
        assertEquals(new BigDecimal("100000"), overview.getKpi().getCashRevenue());
        assertEquals(new BigDecimal("700000"), overview.getKpi().getTransferRevenue());
        // Dự kiến = 200k (không tính 40k ship)
        assertEquals(new BigDecimal("200000"), overview.getKpi().getExpectedRevenue());
        // TimeSummary "Hôm nay" (hd1 + hd2 có trangThai == 5) = 500k + 300k = 800k (không tính 60k ship)
        assertEquals(new BigDecimal("800000"), overview.getTimeSummary().get(0).getTotalRevenue());
        // InvoiceStatDTO.doanhThuThuan
        assertEquals(3, overview.getInvoices().size());
        assertEquals(new BigDecimal("500000"),
                overview.getInvoices().stream().filter(i -> "HD001".equals(i.getMaHoaDon())).findFirst().orElseThrow().getDoanhThuThuan());
        assertEquals(new BigDecimal("30000"),
                overview.getInvoices().stream().filter(i -> "HD001".equals(i.getMaHoaDon())).findFirst().orElseThrow().getPhiVanChuyen());
    }

    @Test
    void confirmedUnpaidGoesToExpectedAndPaidPendingGoesToActualWithoutDoubleCounting() {
        HoaDonRepository hoaDonRepo = mock(HoaDonRepository.class);
        ChiTietHoaDonRepository cthdRepo = mock(ChiTietHoaDonRepository.class);
        HinhThucThanhToanRepository htttRepo = mock(HinhThucThanhToanRepository.class);
        SanPhamRepository spRepo = mock(SanPhamRepository.class);
        ChiTietSanPhamRepository ctspRepo = mock(ChiTietSanPhamRepository.class);
        HinhAnhRepository haRepo = mock(HinhAnhRepository.class);
        ThuongHieuRepository thRepo = mock(ThuongHieuRepository.class);
        NhanVienRepository nvRepo = mock(NhanVienRepository.class);
        EmailService emailService = mock(EmailService.class);

        ThongKeServiceImpl service = new ThongKeServiceImpl(
                hoaDonRepo, cthdRepo, htttRepo, spRepo, ctspRepo, haRepo, thRepo, nvRepo, emailService
        );

        // 1. Đơn online đã xác nhận nhưng chưa thanh toán (VD: HD017, 180.000đ) -> Doanh thu dự kiến
        HoaDon confirmedUnpaid = new HoaDon();
        confirmedUnpaid.setId(17L);
        confirmedUnpaid.setMaHoaDon("HD017");
        confirmedUnpaid.setLoaiDon(2);
        confirmedUnpaid.setTrangThai(2);
        confirmedUnpaid.setTrangThaiThanhToan(0);
        confirmedUnpaid.setNgayTao(Instant.now());
        confirmedUnpaid.setTongTien(new BigDecimal("180000"));
        confirmedUnpaid.setPhiVanChuyen(BigDecimal.ZERO);
        confirmedUnpaid.setTienSauGiamGia(new BigDecimal("180000"));

        LocalDate today = LocalDate.now();
        when(hoaDonRepo.findByNgayTaoBetween(any(), any())).thenReturn(List.of(confirmedUnpaid));
        when(cthdRepo.findByHoaDonIds(anyList())).thenReturn(Collections.emptyList());
        when(htttRepo.findByHoaDonIds(anyList())).thenReturn(Collections.emptyList());
        when(ctspRepo.findAllWithProductDetails()).thenReturn(Collections.emptyList());
        when(spRepo.findAll()).thenReturn(Collections.emptyList());

        ThongKeOverviewDTO onlyConfirmedUnpaid = service.getOverview(today, today, "day", null, null);
        assertEquals(new BigDecimal("180000"), onlyConfirmedUnpaid.getKpi().getExpectedRevenue());
        assertEquals(1L, onlyConfirmedUnpaid.getKpi().getExpectedOrders());
        assertEquals(BigDecimal.ZERO, onlyConfirmedUnpaid.getKpi().getTotalRevenue());
        assertEquals(1L, onlyConfirmedUnpaid.getKpi().getTotalOrders());

        // 2. Đơn online chờ xác nhận nhưng đã thanh toán (200k + 30k ship) -> Doanh thu thực tế 200k
        HoaDon paidPending = new HoaDon();
        paidPending.setId(18L);
        paidPending.setMaHoaDon("HD018");
        paidPending.setLoaiDon(2);
        paidPending.setTrangThai(1);
        paidPending.setTrangThaiThanhToan(1);
        paidPending.setNgayTao(Instant.now());
        paidPending.setTongTien(new BigDecimal("200000"));
        paidPending.setPhiVanChuyen(new BigDecimal("30000"));
        paidPending.setTienSauGiamGia(new BigDecimal("230000"));

        // 3. Đơn đã hủy -> loại trừ khỏi cả thực tế và dự kiến
        HoaDon cancelled = new HoaDon();
        cancelled.setId(19L);
        cancelled.setMaHoaDon("HD019");
        cancelled.setLoaiDon(2);
        cancelled.setTrangThai(6);
        cancelled.setTrangThaiThanhToan(0);
        cancelled.setNgayTao(Instant.now());
        cancelled.setTongTien(new BigDecimal("500000"));
        cancelled.setPhiVanChuyen(BigDecimal.ZERO);
        cancelled.setTienSauGiamGia(new BigDecimal("500000"));

        when(hoaDonRepo.findByNgayTaoBetween(any(), any())).thenReturn(List.of(confirmedUnpaid, paidPending, cancelled));

        ThongKeOverviewDTO combined = service.getOverview(today, today, "day", null, null);
        assertEquals(new BigDecimal("200000"), combined.getKpi().getTotalRevenue());
        assertEquals(new BigDecimal("180000"), combined.getKpi().getExpectedRevenue());
        assertEquals(1L, combined.getKpi().getExpectedOrders());
        assertEquals(3L, combined.getKpi().getTotalOrders());
    }
}
