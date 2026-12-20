package com.example.sd009thuan;

import com.example.sd009thuan.entity.HoaDon;
import com.example.sd009thuan.service.EmailService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailServicePaymentStatusTest {

    @Test
    void formatsPaidOnlineMethodsAndUnpaidMethodsAccurately() {
        HoaDon momoPaid = new HoaDon();
        momoPaid.setLoaiDon(2);
        momoPaid.setTrangThaiThanhToan(1);
        momoPaid.setGhiChu("Đơn đặt hàng online qua website [Phương thức: MOMO]");
        String momoLabel = EmailService.resolvePaymentMethodLabel(momoPaid);
        assertEquals("Ví MoMo", momoLabel);
        String momoHtml = EmailService.buildPaymentStatusHtml(momoPaid, momoLabel);
        assertTrue(momoHtml.contains("Đã thanh toán (Ví MoMo)"));

        HoaDon vietqrPaid = new HoaDon();
        vietqrPaid.setLoaiDon(2);
        vietqrPaid.setTrangThaiThanhToan(1);
        vietqrPaid.setGhiChu("Đơn đặt hàng online qua website [Phương thức: VIETQR]");
        String vietqrLabel = EmailService.resolvePaymentMethodLabel(vietqrPaid);
        assertEquals("Chuyển khoản VietQR", vietqrLabel);
        assertTrue(EmailService.buildPaymentStatusHtml(vietqrPaid, vietqrLabel)
                .contains("Đã thanh toán (Chuyển khoản VietQR)"));

        HoaDon vnpayPaid = new HoaDon();
        vnpayPaid.setLoaiDon(2);
        vnpayPaid.setTrangThaiThanhToan(1);
        vnpayPaid.setGhiChu("Đơn đặt hàng online qua website [Phương thức: VNPAY]");
        String vnpayLabel = EmailService.resolvePaymentMethodLabel(vnpayPaid);
        assertEquals("Cổng thanh toán VNPAY", vnpayLabel);
        assertTrue(EmailService.buildPaymentStatusHtml(vnpayPaid, vnpayLabel)
                .contains("Đã thanh toán (Cổng thanh toán VNPAY)"));

        HoaDon vietqrUnpaid = new HoaDon();
        vietqrUnpaid.setLoaiDon(2);
        vietqrUnpaid.setTrangThaiThanhToan(0);
        vietqrUnpaid.setGhiChu("Đơn đặt hàng online qua website [Phương thức: VIETQR]");
        assertTrue(EmailService.buildPaymentStatusHtml(vietqrUnpaid, "Chuyển khoản VietQR")
                .contains("Chưa thanh toán (Chờ thanh toán - Chuyển khoản VietQR)"));

        HoaDon codUnpaid = new HoaDon();
        codUnpaid.setLoaiDon(2);
        codUnpaid.setTrangThaiThanhToan(0);
        codUnpaid.setGhiChu("Đơn đặt hàng online qua website [Phương thức: COD]");
        String codLabel = EmailService.resolvePaymentMethodLabel(codUnpaid);
        assertEquals("Thanh toán khi nhận hàng (COD)", codLabel);
        assertTrue(EmailService.buildPaymentStatusHtml(codUnpaid, codLabel)
                .contains("Chưa thanh toán (Thanh toán khi nhận hàng - COD)"));
    }
}
