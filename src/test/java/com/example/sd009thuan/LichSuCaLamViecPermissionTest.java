package com.example.sd009thuan;

import com.example.sd009thuan.dto.DongMoCaRequest;
import com.example.sd009thuan.entity.CaLamViec;
import com.example.sd009thuan.entity.LichSuCaLamViec;
import com.example.sd009thuan.entity.NhanVien;
import com.example.sd009thuan.repository.CaLamViecRepository;
import com.example.sd009thuan.repository.HinhThucThanhToanRepository;
import com.example.sd009thuan.repository.HoaDonRepository;
import com.example.sd009thuan.repository.LichLamViecRepository;
import com.example.sd009thuan.repository.LichSuCaLamViecRepository;
import com.example.sd009thuan.repository.NhanVienRepository;
import com.example.sd009thuan.service.impl.LichSuCaLamViecServiceImpl;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LichSuCaLamViecPermissionTest {

    @Test
    void nonAdminCannotCloseAnotherStaffOpenShift() {
        LichSuCaLamViecRepository repo = mock(LichSuCaLamViecRepository.class);
        LichSuCaLamViecServiceImpl service = createService(repo);

        LichSuCaLamViec openShift = buildOpenShift(10L, 2L);
        when(repo.findById(10L)).thenReturn(Optional.of(openShift));

        DongMoCaRequest req = buildCloseRequest(10L);

        assertThrows(SecurityException.class, () -> service.dongCa(req, 3L, false));
        assertThrows(SecurityException.class, () -> service.dongCa(req, null, false));
        verify(repo, never()).save(any());
    }

    @Test
    void shiftOwnerCanCloseOwnOpenShift() {
        LichSuCaLamViecRepository repo = mock(LichSuCaLamViecRepository.class);
        LichSuCaLamViecServiceImpl service = createService(repo);

        LichSuCaLamViec openShift = buildOpenShift(10L, 2L);
        when(repo.findById(10L)).thenReturn(Optional.of(openShift));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        DongMoCaRequest req = buildCloseRequest(10L);
        LichSuCaLamViec closed = service.dongCa(req, 2L, false);

        assertEquals(0, closed.getTrangThai());
        verify(repo).save(openShift);
    }

    @Test
    void adminCanCloseAnyOpenShift() {
        LichSuCaLamViecRepository repo = mock(LichSuCaLamViecRepository.class);
        LichSuCaLamViecServiceImpl service = createService(repo);

        LichSuCaLamViec openShift = buildOpenShift(10L, 2L);
        when(repo.findById(10L)).thenReturn(Optional.of(openShift));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        DongMoCaRequest req = buildCloseRequest(10L);
        LichSuCaLamViec closed = service.dongCa(req, 1L, true);

        assertEquals(0, closed.getTrangThai());
        verify(repo).save(openShift);
    }

    private LichSuCaLamViecServiceImpl createService(LichSuCaLamViecRepository repo) {
        NhanVienRepository nvRepo = mock(NhanVienRepository.class);
        CaLamViecRepository caRepo = mock(CaLamViecRepository.class);
        LichLamViecRepository llvRepo = mock(LichLamViecRepository.class);
        HoaDonRepository hdRepo = mock(HoaDonRepository.class);
        HinhThucThanhToanRepository htttRepo = mock(HinhThucThanhToanRepository.class);

        when(llvRepo.findByNgayLamViecBetweenAndTrangThaiOrderByNgayLamViecAsc(any(), any(), any())).thenReturn(Collections.emptyList());
        when(hdRepo.findByIdGiaoCa_Id(any())).thenReturn(Collections.emptyList());
        when(hdRepo.findByNhanVienAndNgayTaoBetween(any(), any(), any())).thenReturn(Collections.emptyList());
        when(htttRepo.findByNhanVienAndThoiGianBetween(any(), any(), any())).thenReturn(Collections.emptyList());

        return new LichSuCaLamViecServiceImpl(repo, nvRepo, caRepo, llvRepo, hdRepo, htttRepo);
    }

    private LichSuCaLamViec buildOpenShift(Long shiftHistoryId, Long staffId) {
        NhanVien owner = new NhanVien();
        owner.setId(staffId);
        owner.setTenNhanVien("Nhân viên mở ca");

        CaLamViec ca = new CaLamViec();
        ca.setId(1L);
        ca.setTenCa("Ca sáng");
        ca.setGioBatDau(LocalTime.of(8, 0));
        ca.setGioKetThuc(LocalTime.of(15, 0));

        LichSuCaLamViec ls = new LichSuCaLamViec();
        ls.setId(shiftHistoryId);
        ls.setNhanVien(owner);
        ls.setCaLamViec(ca);
        ls.setThoiGianMoCa(LocalDateTime.now().minusHours(2));
        ls.setTienMatDauCa(new BigDecimal("500000"));
        ls.setTrangThai(1);
        return ls;
    }

    private DongMoCaRequest buildCloseRequest(Long shiftHistoryId) {
        DongMoCaRequest req = new DongMoCaRequest();
        req.setId(shiftHistoryId);
        req.setTienMatCuoiCa(new BigDecimal("500000"));
        req.setTienChiTrongCa(BigDecimal.ZERO);
        return req;
    }
}
