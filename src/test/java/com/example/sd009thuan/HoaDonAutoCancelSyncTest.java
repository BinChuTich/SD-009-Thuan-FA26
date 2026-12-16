package com.example.sd009thuan;

import com.example.sd009thuan.entity.HoaDon;
import com.example.sd009thuan.entity.LichSuHoaDon;
import com.example.sd009thuan.repository.ChiTietHoaDonRepository;
import com.example.sd009thuan.repository.ChiTietSanPhamRepository;
import com.example.sd009thuan.repository.HinhAnhRepository;
import com.example.sd009thuan.repository.HinhThucThanhToanRepository;
import com.example.sd009thuan.repository.HoaDonRepository;
import com.example.sd009thuan.repository.KhachHangRepository;
import com.example.sd009thuan.repository.LichSuHoaDonRepository;
import com.example.sd009thuan.repository.NhanVienRepository;
import com.example.sd009thuan.repository.PhieuGiamGiaRepository;
import com.example.sd009thuan.repository.PhuongThucThanhToanRepository;
import com.example.sd009thuan.service.EmailService;
import com.example.sd009thuan.service.HoaDonService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HoaDonAutoCancelSyncTest {

    private HoaDonService createService(
            HoaDonRepository hoaDonRepo,
            LichSuHoaDonRepository lichSuRepo,
            EmailService emailService
    ) {
        ChiTietHoaDonRepository cthdRepo = mock(ChiTietHoaDonRepository.class);
        when(cthdRepo.findByIdHoaDon_Id(any())).thenReturn(List.of());
        HinhThucThanhToanRepository htttRepo = mock(HinhThucThanhToanRepository.class);
        when(htttRepo.findByIdHoaDon_Id(any())).thenReturn(List.of());

        HoaDonService service = new HoaDonService(
                hoaDonRepo,
                cthdRepo,
                lichSuRepo,
                htttRepo,
                mock(ChiTietSanPhamRepository.class),
                mock(KhachHangRepository.class),
                mock(PhuongThucThanhToanRepository.class),
                mock(PhieuGiamGiaRepository.class),
                mock(NhanVienRepository.class),
                mock(HinhAnhRepository.class)
        );
        ReflectionTestUtils.setField(service, "emailService", emailService);
        return service;
    }

    @Test
    void getAllAutoCancelsExpiredUnpaidOnlineTransferOrderImmediately() {
        HoaDonRepository hoaDonRepo = mock(HoaDonRepository.class);
        LichSuHoaDonRepository lichSuRepo = mock(LichSuHoaDonRepository.class);
        EmailService emailService = mock(EmailService.class);

        HoaDon expiredOnline = new HoaDon();
        expiredOnline.setId(12L);
        expiredOnline.setMaHoaDon("HD012");
        expiredOnline.setLoaiDon(2);
        expiredOnline.setTrangThai(1);
        expiredOnline.setTrangThaiThanhToan(0);
        expiredOnline.setNgayTao(Instant.now().minus(6, ChronoUnit.MINUTES));
        expiredOnline.setGhiChu("Đơn đặt hàng online qua website [Phương thức: MOMO] [EMAIL: khach@example.com]");

        when(hoaDonRepo.findAll()).thenReturn(List.of(expiredOnline));
        when(hoaDonRepo.findAllWithForeignKeysNewestFirst()).thenReturn(List.of(expiredOnline));
        when(hoaDonRepo.findById(12L)).thenReturn(Optional.of(expiredOnline));
        when(hoaDonRepo.save(any(HoaDon.class))).thenAnswer(inv -> inv.getArgument(0));
        when(lichSuRepo.save(any(LichSuHoaDon.class))).thenAnswer(inv -> inv.getArgument(0));

        HoaDonService service = createService(hoaDonRepo, lichSuRepo, emailService);
        List<HoaDon> result = service.getAll();

        assertEquals(1, result.size());
        assertEquals(6, result.get(0).getTrangThai());
        assertTrue(result.get(0).getGhiChu().contains("Hệ thống tự động hủy đơn do quá hạn thanh toán online (5 phút)"));
        verify(lichSuRepo, times(1)).save(any(LichSuHoaDon.class));
        verify(emailService, times(1)).sendOrderAutoCancelledEmail(
                any(HoaDon.class), anyList(), eq("khach@example.com"), contains("5 phút")
        );
    }

    @Test
    void cancelSingleVnPayOrderSkipsDuplicateLogWhenDbAlreadyCancelled() {
        HoaDonRepository hoaDonRepo = mock(HoaDonRepository.class);
        LichSuHoaDonRepository lichSuRepo = mock(LichSuHoaDonRepository.class);
        EmailService emailService = mock(EmailService.class);

        HoaDon staleInstance = new HoaDon();
        staleInstance.setId(99L);
        staleInstance.setMaHoaDon("HD099");
        staleInstance.setLoaiDon(2);
        staleInstance.setTrangThai(1);
        staleInstance.setTrangThaiThanhToan(0);
        staleInstance.setNgayTao(Instant.now().minus(7, ChronoUnit.MINUTES));
        staleInstance.setGhiChu("[Phương thức: VNPAY] [EMAIL: dup@example.com]");

        HoaDon dbState = new HoaDon();
        dbState.setId(99L);
        dbState.setMaHoaDon("HD099");
        dbState.setLoaiDon(2);
        dbState.setTrangThai(1);
        dbState.setTrangThaiThanhToan(0);
        dbState.setNgayTao(staleInstance.getNgayTao());
        dbState.setGhiChu("[Phương thức: VNPAY] [EMAIL: dup@example.com]");

        AtomicInteger calls = new AtomicInteger(0);
        when(hoaDonRepo.findById(99L)).thenAnswer(inv -> {
            if (calls.getAndIncrement() == 0) {
                return Optional.of(dbState);
            }
            return Optional.of(dbState);
        });
        when(hoaDonRepo.save(any(HoaDon.class))).thenAnswer(inv -> {
            HoaDon saved = inv.getArgument(0);
            dbState.setTrangThai(saved.getTrangThai());
            dbState.setGhiChu(saved.getGhiChu());
            dbState.setNgayCapNhat(saved.getNgayCapNhat());
            dbState.setNguoiCapNhat(saved.getNguoiCapNhat());
            return saved;
        });
        when(lichSuRepo.save(any(LichSuHoaDon.class))).thenAnswer(inv -> inv.getArgument(0));

        HoaDonService service = createService(hoaDonRepo, lichSuRepo, emailService);
        String reason = "Hệ thống tự động hủy đơn do quá hạn thanh toán online (5 phút)";

        HoaDon firstRef = new HoaDon();
        firstRef.setId(99L);
        firstRef.setMaHoaDon("HD099");
        firstRef.setLoaiDon(2);
        firstRef.setTrangThai(1);
        firstRef.setTrangThaiThanhToan(0);
        firstRef.setGhiChu("[Phương thức: VNPAY] [EMAIL: dup@example.com]");

        service.cancelSingleVnPayOrder(firstRef, reason);
        service.cancelSingleVnPayOrder(staleInstance, reason);

        assertEquals(6, firstRef.getTrangThai());
        assertEquals(6, staleInstance.getTrangThai());
        verify(lichSuRepo, times(1)).save(any(LichSuHoaDon.class));
        verify(emailService, times(1)).sendOrderAutoCancelledEmail(
                any(HoaDon.class), anyList(), eq("dup@example.com"), contains("5 phút")
        );
    }

    @Test
    void getAllUsesNewestFirstQueryAndSortsFallbackNewestFirst() {
        HoaDonRepository hoaDonRepo = mock(HoaDonRepository.class);
        LichSuHoaDonRepository lichSuRepo = mock(LichSuHoaDonRepository.class);
        EmailService emailService = mock(EmailService.class);

        Instant now = Instant.now();

        HoaDon older = new HoaDon();
        older.setId(1L);
        older.setMaHoaDon("HD001");
        older.setLoaiDon(1);
        older.setTrangThai(5);
        older.setNgayTao(now.minus(2, ChronoUnit.HOURS));

        HoaDon newer = new HoaDon();
        newer.setId(2L);
        newer.setMaHoaDon("HD002");
        newer.setLoaiDon(1);
        newer.setTrangThai(5);
        newer.setNgayTao(now.minus(1, ChronoUnit.HOURS));

        HoaDon tieSameTimeHigherId = new HoaDon();
        tieSameTimeHigherId.setId(3L);
        tieSameTimeHigherId.setMaHoaDon("HD003");
        tieSameTimeHigherId.setLoaiDon(1);
        tieSameTimeHigherId.setTrangThai(5);
        tieSameTimeHigherId.setNgayTao(newer.getNgayTao());

        when(hoaDonRepo.findAllWithForeignKeysNewestFirst())
                .thenReturn(List.of(tieSameTimeHigherId, newer, older));

        HoaDonService service = createService(hoaDonRepo, lichSuRepo, emailService);
        List<HoaDon> primaryResult = service.getAll();

        verify(hoaDonRepo, times(1)).findAllWithForeignKeysNewestFirst();
        assertEquals(List.of("HD003", "HD002", "HD001"),
                primaryResult.stream().map(HoaDon::getMaHoaDon).toList());

        HoaDonRepository fallbackRepo = mock(HoaDonRepository.class);
        when(fallbackRepo.findAllWithForeignKeysNewestFirst())
                .thenThrow(new RuntimeException("Simulated query failure"));
        when(fallbackRepo.findAll())
                .thenReturn(List.of(older, newer, tieSameTimeHigherId));

        HoaDonService fallbackService = createService(fallbackRepo, lichSuRepo, emailService);
        List<HoaDon> fallbackResult = fallbackService.getAll();

        assertEquals(List.of("HD003", "HD002", "HD001"),
                fallbackResult.stream().map(HoaDon::getMaHoaDon).toList());
    }
}
