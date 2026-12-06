package com.example.sd009thuan;

import com.example.sd009thuan.dto.PageResponse;
import com.example.sd009thuan.dto.SanPhamFilterRequest;
import com.example.sd009thuan.dto.SanPhamResponse;
import com.example.sd009thuan.entity.ChiTietSanPham;
import com.example.sd009thuan.entity.SanPham;
import com.example.sd009thuan.repository.ChiTietDotGiamGiaRepository;
import com.example.sd009thuan.repository.ChiTietSanPhamRepository;
import com.example.sd009thuan.repository.DotGiamGiaRepository;
import com.example.sd009thuan.repository.HinhAnhRepository;
import com.example.sd009thuan.repository.SanPhamRepository;
import com.example.sd009thuan.service.SanPhamService;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SanPhamFilterConHangTest {

    @SuppressWarnings("unchecked")
    @Test
    void addsExistsSubqueryWhenConHangIsTrue() {
        SanPhamRepository sanPhamRepository = mock(SanPhamRepository.class);
        SanPhamService service = createService(sanPhamRepository);
        when(sanPhamRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        SanPhamFilterRequest filter = new SanPhamFilterRequest();
        filter.setTrangThai(1);
        filter.setConHang(true);

        PageResponse<SanPhamResponse> result = service.getAll(filter);
        assertNotNull(result);

        ArgumentCaptor<Specification<SanPham>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        verify(sanPhamRepository).findAll(specCaptor.capture(), any(Pageable.class));

        Root<SanPham> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Subquery<Long> subquery = mock(Subquery.class);
        Root<ChiTietSanPham> ctRoot = mock(Root.class);

        Path<Object> idSanPhamPath = mock(Path.class);
        Path<Integer> trangThaiPath = mock(Path.class);
        Path<Integer> soLuongPath = mock(Path.class);
        Path<Object> rootTrangThaiPath = mock(Path.class);
        Predicate existsPredicate = mock(Predicate.class);
        Predicate combinedPredicate = mock(Predicate.class);

        when(root.get("trangThai")).thenReturn(rootTrangThaiPath);
        when(query.subquery(Long.class)).thenReturn(subquery);
        when(subquery.from(ChiTietSanPham.class)).thenReturn(ctRoot);
        when(subquery.select(any())).thenReturn(subquery);
        when(subquery.where(any(Predicate[].class))).thenReturn(subquery);

        when(ctRoot.get("idSanPham")).thenReturn(idSanPhamPath);
        when(ctRoot.<Integer>get("trangThai")).thenReturn(trangThaiPath);
        when(ctRoot.<Integer>get("soLuong")).thenReturn(soLuongPath);

        when(cb.literal(1L)).thenReturn(mock(jakarta.persistence.criteria.Expression.class));
        when(cb.equal(any(), any())).thenReturn(mock(Predicate.class));
        when(cb.greaterThan(eq(soLuongPath), eq(0))).thenReturn(mock(Predicate.class));
        when(cb.exists(subquery)).thenReturn(existsPredicate);
        when(cb.and(any(Predicate[].class))).thenReturn(combinedPredicate);

        Predicate actual = specCaptor.getValue().toPredicate(root, query, cb);
        assertEquals(combinedPredicate, actual);

        verify(query).subquery(Long.class);
        verify(subquery).from(ChiTietSanPham.class);
        verify(ctRoot).get("idSanPham");
        verify(ctRoot).get("trangThai");
        verify(ctRoot).get("soLuong");
        verify(cb).greaterThan(soLuongPath, 0);
        verify(cb).exists(subquery);
    }

    @SuppressWarnings("unchecked")
    @Test
    void doesNotAddExistsSubqueryWhenConHangIsNullOrFalse() {
        SanPhamRepository sanPhamRepository = mock(SanPhamRepository.class);
        SanPhamService service = createService(sanPhamRepository);
        when(sanPhamRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        SanPhamFilterRequest filterNull = new SanPhamFilterRequest();
        service.getAll(filterNull);

        SanPhamFilterRequest filterFalse = new SanPhamFilterRequest();
        filterFalse.setConHang(false);
        service.getAll(filterFalse);

        ArgumentCaptor<Specification<SanPham>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        verify(sanPhamRepository, org.mockito.Mockito.times(2)).findAll(specCaptor.capture(), any(Pageable.class));

        for (Specification<SanPham> spec : specCaptor.getAllValues()) {
            Root<SanPham> root = mock(Root.class);
            CriteriaQuery<?> query = mock(CriteriaQuery.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            Predicate combinedPredicate = mock(Predicate.class);
            when(cb.and(any(Predicate[].class))).thenReturn(combinedPredicate);

            Predicate actual = spec.toPredicate(root, query, cb);
            assertEquals(combinedPredicate, actual);
            verify(query, never()).subquery(Long.class);
            verify(cb, never()).exists(any());
        }
    }

    private SanPhamService createService(SanPhamRepository sanPhamRepository) {
        return new SanPhamService(
                sanPhamRepository,
                mock(ChiTietSanPhamRepository.class),
                mock(HinhAnhRepository.class),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                mock(ChiTietDotGiamGiaRepository.class),
                mock(DotGiamGiaRepository.class)
        );
    }
}
