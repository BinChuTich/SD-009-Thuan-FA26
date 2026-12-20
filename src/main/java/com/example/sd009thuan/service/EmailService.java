package com.example.sd009thuan.service;

import com.example.sd009thuan.entity.ChiTietHoaDon;
import com.example.sd009thuan.entity.HoaDon;
import com.example.sd009thuan.entity.KhachHang;
import com.example.sd009thuan.entity.PhieuGiamGia;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @org.springframework.beans.factory.annotation.Value("${spring.mail.username:thuanminh2908200334.1@gmail.com}")
    private String senderEmail;

    @org.springframework.beans.factory.annotation.Value("${app.client-base-url:http://localhost:5174}")
    private String clientBaseUrl;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private String formatMoney(BigDecimal amount) {
        if (amount == null) return "0 đ";
        return String.format("%,d đ", amount.longValue()).replace(',', '.');
    }

    private String formatGiaTriGiam(PhieuGiamGia phieu) {
        if (phieu.getLoaiPhieuGiamGia() == 1) {
            return phieu.getGiaTriGiamGia() + "%";
        } else {
            return formatMoney(phieu.getGiaTriGiamGia());
        }
    }

    private String buildGiamToiDaHtml(PhieuGiamGia phieu) {
        if (phieu.getLoaiPhieuGiamGia() == 1 && phieu.getGiamToiDa() != null) {
            return """
                <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                    <span style="font-weight: 700; color: #4a3427;">Giảm tối đa:&nbsp;</span>
                    <span style="color: #b91c1c; font-weight: 600;">%s</span>
                </div>
            """.formatted(formatMoney(phieu.getGiamToiDa()));
        }
        return "";
    }

    private String formatTime(Instant instant) {
        if (instant == null) return "Không giới hạn";
        return DATE_FORMATTER.format(instant);
    }

    @Async
    public void sendVoucherIssuedEmail(KhachHang kh, PhieuGiamGia phieu) {
        if (kh == null || kh.getEmail() == null || kh.getEmail().trim().isEmpty()) {
            log.info("==> [EmailService] Bỏ qua gửi email phát hành voucher vì khách hàng không có email hợp lệ.");
            return;
        }
        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email phát hành voucher {} tới {}", phieu.getMaPhieuGiamGia(), kh.getEmail());
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(kh.getEmail().trim());
            helper.setSubject("[FF T-Shirt] Bạn vừa nhận được Phiếu giảm giá: " + phieu.getMaPhieuGiamGia());

            String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                </head>
                <body style="margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
                <div style="max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <h2 style="margin: 0 0 14px 0; text-align: center; color: #4a3427; font-size: 20px; font-weight: 700;">
                        Chào %s,
                    </h2>
                    <p style="margin: 0 0 24px 0; text-align: center; color: #555555; font-size: 14px; line-height: 1.6;">
                        Cảm ơn bạn đã luôn đồng hành cùng <b>FF T-Shirt</b>. Chúng tôi xin dành tặng riêng bạn một phần quà đặc biệt:
                    </p>

                    <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-left: 4px solid #8c6d58; border-radius: 8px; padding: 20px 24px; margin: 0 0 24px 0; text-align: left;">
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Voucher:</span> %s
                        </div>
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427; margin-right: 8px;">Mã sử dụng:</span>
                            <span style="display: inline-block; background-color: #f1ebe5; color: #4a3427; font-weight: 700; font-size: 14px; padding: 3px 12px; border-radius: 4px; letter-spacing: 0.5px;">%s</span>
                        </div>
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Giá trị giảm:</span> <span style="color: #b91c1c; font-weight: 700;">%s</span>
                        </div>
                        %s
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Áp dụng cho đơn từ:</span> %s
                        </div>
                        <div style="font-size: 14px; color: #333333; line-height: 1.5;">
                            <span style="font-weight: 700; color: #4a3427;">Thời gian áp dụng:</span> Từ %s đến hết ngày %s
                        </div>
                    </div>

                    <p style="margin: 0 0 24px 0; text-align: center; color: #666666; font-size: 13.5px; line-height: 1.5;">
                        Hãy nhanh tay sử dụng mã giảm giá này cho lần mua sắm tiếp theo nhé!
                    </p>

                    <div style="text-align: center; margin: 0 0 10px 0;">
                        <a href="http://localhost:5173" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 600; padding: 11px 34px; border-radius: 24px; box-shadow: 0 2px 6px rgba(123,89,67,0.25);">
                            Mua sắm ngay
                        </a>
                    </div>
                </div>
                </body>
                </html>
            """.formatted(
                    kh.getTenKhachHang() != null ? kh.getTenKhachHang() : "Khách hàng",
                    phieu.getTenPhieuGiamGia(),
                    phieu.getMaPhieuGiamGia(),
                    formatGiaTriGiam(phieu),
                    buildGiamToiDaHtml(phieu),
                    formatMoney(phieu.getHoaDonToiThieu()),
                    formatTime(phieu.getNgayBatDau()),
                    formatTime(phieu.getNgayKetThuc())
            );

            helper.setText(html, true);
            log.info("==> [EmailService] Đang gửi email phát hành voucher tới: {}", kh.getEmail());
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email phát hành voucher THÀNH CÔNG tới: {}", kh.getEmail());
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email phát hành tới {}: {}", kh.getEmail(), e.getMessage());
        }
    }

    @Async
    public void sendVoucherUpdatedEmail(KhachHang kh, PhieuGiamGia phieu) {
        if (kh == null || kh.getEmail() == null || kh.getEmail().trim().isEmpty()) {
            log.info("==> [EmailService] Bỏ qua gửi email cập nhật voucher vì khách hàng không có email hợp lệ.");
            return;
        }
        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email cập nhật voucher {} tới {}", phieu.getMaPhieuGiamGia(), kh.getEmail());
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(kh.getEmail().trim());
            helper.setSubject("[FF T-Shirt] Cập nhật thông tin ưu đãi Phiếu giảm giá: " + phieu.getMaPhieuGiamGia());

            String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                </head>
                <body style="margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
                <div style="max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <h2 style="margin: 0 0 14px 0; text-align: center; color: #4a3427; font-size: 20px; font-weight: 700;">
                        Chào %s,
                    </h2>
                    <p style="margin: 0 0 24px 0; text-align: center; color: #555555; font-size: 14px; line-height: 1.6;">
                        Phiếu giảm giá của bạn tại <b>FF T-Shirt</b> vừa được cập nhật thêm các ưu đãi và thời hạn mới:
                    </p>

                    <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-left: 4px solid #8c6d58; border-radius: 8px; padding: 20px 24px; margin: 0 0 24px 0; text-align: left;">
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Voucher:</span> %s
                        </div>
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427; margin-right: 8px;">Mã sử dụng:</span>
                            <span style="display: inline-block; background-color: #f1ebe5; color: #4a3427; font-weight: 700; font-size: 14px; padding: 3px 12px; border-radius: 4px; letter-spacing: 0.5px;">%s</span>
                        </div>
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Giá trị giảm:</span> <span style="color: #b91c1c; font-weight: 700;">%s</span>
                        </div>
                        %s
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Áp dụng cho đơn từ:</span> %s
                        </div>
                        <div style="font-size: 14px; color: #333333; line-height: 1.5;">
                            <span style="font-weight: 700; color: #4a3427;">Thời gian áp dụng:</span> Từ %s đến hết ngày %s
                        </div>
                    </div>

                    <p style="margin: 0 0 24px 0; text-align: center; color: #666666; font-size: 13.5px; line-height: 1.5;">
                        Hãy nhanh tay sử dụng mã giảm giá này cho lần mua sắm tiếp theo nhé!
                    </p>

                    <div style="text-align: center; margin: 0 0 10px 0;">
                        <a href="http://localhost:5173" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 600; padding: 11px 34px; border-radius: 24px; box-shadow: 0 2px 6px rgba(123,89,67,0.25);">
                            Mua sắm ngay
                        </a>
                    </div>
                </div>
                </body>
                </html>
            """.formatted(
                    kh.getTenKhachHang() != null ? kh.getTenKhachHang() : "Khách hàng",
                    phieu.getTenPhieuGiamGia(),
                    phieu.getMaPhieuGiamGia(),
                    formatGiaTriGiam(phieu),
                    buildGiamToiDaHtml(phieu),
                    formatMoney(phieu.getHoaDonToiThieu()),
                    formatTime(phieu.getNgayBatDau()),
                    formatTime(phieu.getNgayKetThuc())
            );

            helper.setText(html, true);
            log.info("==> [EmailService] Đang gửi email CẬP NHẬT voucher tới: {}", kh.getEmail());
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email cập nhật voucher THÀNH CÔNG tới: {}", kh.getEmail());
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email cập nhật tới {}: {}", kh.getEmail(), e.getMessage());
        }
    }

    @Async
    public void sendVoucherRevokedEmail(KhachHang kh, PhieuGiamGia phieu) {
        if (kh == null || kh.getEmail() == null || kh.getEmail().trim().isEmpty()) {
            log.info("==> [EmailService] Bỏ qua gửi email thu hồi voucher vì khách hàng không có email hợp lệ.");
            return;
        }
        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email thu hồi voucher {} tới {}", phieu.getMaPhieuGiamGia(), kh.getEmail());
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(kh.getEmail().trim());
            helper.setSubject("[FF T-Shirt] Thông báo kết thúc áp dụng Phiếu giảm giá: " + phieu.getMaPhieuGiamGia());

            String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                </head>
                <body style="margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
                <div style="max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <h2 style="margin: 0 0 14px 0; text-align: center; color: #4a3427; font-size: 20px; font-weight: 700;">
                        Chào %s,
                    </h2>
                    <p style="margin: 0 0 24px 0; text-align: center; color: #555555; font-size: 14px; line-height: 1.6;">
                        Hệ thống xin thông báo: Phiếu giảm giá <b>%s</b> (%s) đã kết thúc áp dụng cho tài khoản của bạn theo chính sách cập nhật của chương trình.
                    </p>
                    <p style="margin: 0 0 24px 0; text-align: center; color: #666666; font-size: 13.5px; line-height: 1.5;">
                        Chúng tôi sẽ sớm gửi tới bạn các chương trình ưu đãi hấp dẫn khác trong thời gian tới. Cảm ơn bạn đã luôn đồng hành cùng <b>FF T-Shirt</b>!
                    </p>
                    <div style="text-align: center; margin: 0 0 10px 0;">
                        <a href="http://localhost:5173" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 600; padding: 11px 34px; border-radius: 24px; box-shadow: 0 2px 6px rgba(123,89,67,0.25);">
                            Khám phá cửa hàng
                        </a>
                    </div>
                </div>
                </body>
                </html>
            """.formatted(
                    kh.getTenKhachHang() != null ? kh.getTenKhachHang() : "Khách hàng",
                    phieu.getMaPhieuGiamGia(),
                    phieu.getTenPhieuGiamGia()
            );

            helper.setText(html, true);
            log.info("==> [EmailService] Đang gửi email THU HỒI voucher tới: {}", kh.getEmail());
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email thu hồi voucher THÀNH CÔNG tới: {}", kh.getEmail());
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email thu hồi tới {}: {}", kh.getEmail(), e.getMessage());
        }
    }

    @Async
    public void sendVoucherDeactivatedEmail(KhachHang kh, PhieuGiamGia phieu) {
        if (kh == null || kh.getEmail() == null || kh.getEmail().trim().isEmpty()) {
            log.info("==> [EmailService] Bỏ qua gửi email ngừng hoạt động: Khách hàng không có email hợp lệ.");
            return;
        }
        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email ngừng hoạt động voucher {} tới {}", phieu.getMaPhieuGiamGia(), kh.getEmail());
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(kh.getEmail().trim());
            helper.setSubject("[FF T-Shirt] Thông báo tạm ngừng hoạt động Phiếu giảm giá: " + phieu.getMaPhieuGiamGia());

            String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                </head>
                <body style="margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
                <div style="max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <h2 style="margin: 0 0 14px 0; text-align: center; color: #4a3427; font-size: 20px; font-weight: 700;">
                        Chào %s,
                    </h2>
                    <p style="margin: 0 0 24px 0; text-align: center; color: #555555; font-size: 14px; line-height: 1.6;">
                        Hệ thống xin thông báo: Phiếu giảm giá <b>%s</b> (%s) bạn đang sở hữu đã <b>tạm ngừng hoạt động</b> theo quyết định từ ban quản lý cửa hàng <b>FF T-Shirt</b>.
                    </p>

                    <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-left: 4px solid #8c6d58; border-radius: 8px; padding: 20px 24px; margin: 0 0 24px 0; text-align: left;">
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Voucher:</span> %s
                        </div>
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427; margin-right: 8px;">Mã sử dụng:</span>
                            <span style="display: inline-block; background-color: #f1ebe5; color: #4a3427; font-weight: 700; font-size: 14px; padding: 3px 12px; border-radius: 4px; letter-spacing: 0.5px;">%s</span>
                        </div>
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Trạng thái:&nbsp;</span>
                            <span style="color: #b91c1c; font-weight: 700;">Tạm ngừng hoạt động</span>
                        </div>
                        <div style="font-size: 14px; color: #333333; line-height: 1.5;">
                            <span style="font-weight: 700; color: #4a3427;">Thời gian thông báo:</span> %s
                        </div>
                    </div>

                    <p style="margin: 0 0 24px 0; text-align: center; color: #666666; font-size: 13.5px; line-height: 1.5;">
                        Mã giảm giá này hiện không thể áp dụng khi thanh toán. Chúng tôi sẽ thông báo lại tới bạn ngay khi mã được kích hoạt trở lại. Cảm ơn bạn đã luôn đồng hành cùng <b>FF T-Shirt</b>!
                    </p>
                    <div style="text-align: center; margin: 0 0 10px 0;">
                        <a href="http://localhost:5173" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 600; padding: 11px 34px; border-radius: 24px; box-shadow: 0 2px 6px rgba(123,89,67,0.25);">
                            Khám phá cửa hàng
                        </a>
                    </div>
                </div>
                </body>
                </html>
            """.formatted(
                    kh.getTenKhachHang() != null ? kh.getTenKhachHang() : "Khách hàng",
                    phieu.getMaPhieuGiamGia(),
                    phieu.getTenPhieuGiamGia(),
                    phieu.getTenPhieuGiamGia(),
                    phieu.getMaPhieuGiamGia(),
                    formatTime(Instant.now())
            );

            helper.setText(html, true);
            log.info("==> [EmailService] Đang gửi email NGỪNG HOẠT ĐỘNG voucher tới: {}", kh.getEmail());
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email ngừng hoạt động voucher THÀNH CÔNG tới: {}", kh.getEmail());
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email ngừng hoạt động tới {}: {}", kh.getEmail(), e.getMessage());
        }
    }

    public boolean sendAccountInfoEmail(String toEmail, String employeeName, String code, String account, String password) {
        if (toEmail == null || toEmail.trim().isEmpty()) {
            return false;
        }
        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi thông tin tài khoản nhân viên {} tới {}", code, toEmail);
                return true;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject("[FF T-Shirt] Cung cấp thông tin tài khoản nhân viên mới - " + code);

            String html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                </head>
                <body style="margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
                <div style="max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <h2 style="margin: 0 0 14px 0; text-align: center; color: #4a3427; font-size: 20px; font-weight: 700;">
                        Chào mừng %s,
                    </h2>
                    <p style="margin: 0 0 24px 0; text-align: center; color: #555555; font-size: 14px; line-height: 1.6;">
                        Chào mừng bạn đã gia nhập đội ngũ <b>FF T-Shirt</b>. Dưới đây là thông tin tài khoản làm việc của bạn:
                    </p>

                    <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-left: 4px solid #8c6d58; border-radius: 8px; padding: 20px 24px; margin: 0 0 24px 0; text-align: left;">
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Mã nhân viên:&nbsp;</span>
                            <span style="display: inline-block; background-color: #f1ebe5; color: #4a3427; font-weight: 700; font-size: 14px; padding: 3px 12px; border-radius: 4px; letter-spacing: 0.5px; margin-left: 6px;">%s</span>
                        </div>
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Tên tài khoản:&nbsp;</span>
                            <span style="font-weight: 600; color: #1e3a8a; margin-left: 6px;">%s</span>
                        </div>
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Mật khẩu tạm thời:&nbsp;</span>
                            <span style="font-weight: 700; color: #b91c1c; font-size: 15px; margin-left: 6px; letter-spacing: 1px;">%s</span>
                        </div>
                        <div style="font-size: 13px; color: #666666; line-height: 1.5; margin-top: 14px; border-top: 1px dashed #d5cbc1; padding-top: 10px;">
                            <i>Lưu ý: Vì lý do bảo mật, vui lòng đăng nhập và đổi mật khẩu trong lần đầu tiên sử dụng hệ thống.</i>
                        </div>
                    </div>

                    <div style="text-align: center; margin: 0 0 10px 0;">
                        <a href="http://localhost:5173" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 600; padding: 11px 34px; border-radius: 24px; box-shadow: 0 2px 6px rgba(123,89,67,0.25);">
                            Đăng nhập hệ thống
                        </a>
                    </div>
                </div>
                </body>
                </html>
            """.formatted(
                    employeeName != null ? employeeName : "Bạn",
                    code,
                    account,
                    password
            );

            helper.setText(html, true);
            log.info("==> [EmailService] Đang gửi thông tin tài khoản nhân viên tới: {}", toEmail);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi thông tin tài khoản nhân viên THÀNH CÔNG tới: {}", toEmail);
            return true;
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email tài khoản tới {}: {}", toEmail, e.getMessage());
            return false;
        }
    }

    public record AccountEmailDto(String email, String name, String code, String account, String password) {}

    /**
     * Gửi email thông báo lịch làm việc vừa được phân (phân ca hàng loạt) tới nhân viên.
     */
    @Async
    public void sendShiftAssignmentEmail(String toEmail, String employeeName, String employeeCode,
                                         String tenCa, String maCa, java.time.LocalTime gioBatDau, java.time.LocalTime gioKetThuc,
                                         java.util.List<java.time.LocalDate> dates, String ghiChu) {
        if (toEmail == null || toEmail.isBlank() || dates == null || dates.isEmpty()) {
            return;
        }
        java.util.List<java.time.LocalDate> sorted = dates.stream().sorted().toList();
        DateTimeFormatter dayFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");
        String[] thu = {"Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ Nhật"};
        String khungGio = (gioBatDau != null ? timeFmt.format(gioBatDau) : "--:--") + " - "
                + (gioKetThuc != null ? timeFmt.format(gioKetThuc) : "--:--");
        String caLabel = escapeHtml(tenCa) + (maCa != null && !maCa.isBlank() ? " (" + escapeHtml(maCa) + ")" : "");

        StringBuilder rows = new StringBuilder();
        int stt = 1;
        for (java.time.LocalDate d : sorted) {
            rows.append("""
                <tr>
                    <td style="padding: 8px 10px; border-bottom: 1px solid #f0eae1; text-align: center;">%d</td>
                    <td style="padding: 8px 10px; border-bottom: 1px solid #f0eae1;">%s</td>
                    <td style="padding: 8px 10px; border-bottom: 1px solid #f0eae1; font-weight: 600;">%s</td>
                    <td style="padding: 8px 10px; border-bottom: 1px solid #f0eae1;">%s</td>
                    <td style="padding: 8px 10px; border-bottom: 1px solid #f0eae1; text-align: center; color: #7b5943; font-weight: 600;">%s</td>
                </tr>
            """.formatted(stt++, thu[d.getDayOfWeek().getValue() - 1], dayFmt.format(d), caLabel, khungGio));
        }

        String ghiChuHtml = (ghiChu != null && !ghiChu.isBlank())
                ? "<div style=\"margin-top: 14px; font-size: 13px; color: #555555;\"><b style=\"color: #4a3427;\">Ghi chú:</b> " + escapeHtml(ghiChu.trim()) + "</div>"
                : "";

        String range = sorted.size() == 1
                ? dayFmt.format(sorted.get(0))
                : dayFmt.format(sorted.get(0)) + " - " + dayFmt.format(sorted.get(sorted.size() - 1));

        if (mailSender == null) {
            log.info("==> [EmailService Mock] Thông báo phân ca '{}' ({} ngày) cho nhân viên {} tới {}", tenCa, sorted.size(), employeeCode, toEmail);
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject("[FF T-Shirt] Thông báo lịch làm việc - " + tenCa + " (" + range + ")");

            String html = """
                <!DOCTYPE html>
                <html>
                <head><meta http-equiv="Content-Type" content="text/html; charset=UTF-8" /></head>
                <body style="margin: 0; padding: 0; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
                <div style="max-width: 620px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 32px 28px; color: #333333; line-height: 1.6;">
                    <h2 style="margin: 0 0 12px 0; text-align: center; color: #4a3427; font-size: 20px; font-weight: 700;">Thông báo lịch làm việc</h2>
                    <p style="margin: 0 0 20px 0; font-size: 14px; color: #555555;">
                        Xin chào <b>%s</b>%s,<br/>
                        Bạn vừa được phân công <b>%d</b> ca làm việc. Chi tiết như sau:
                    </p>
                    <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-left: 4px solid #8c6d58; border-radius: 8px; padding: 14px 18px; margin-bottom: 18px; font-size: 14px;">
                        <div><b style="color: #4a3427;">Ca làm việc:</b> %s</div>
                        <div><b style="color: #4a3427;">Giờ vào ca:</b> <span style="color: #b91c1c; font-weight: 700;">%s</span></div>
                        <div><b style="color: #4a3427;">Thời gian:</b> %s</div>
                    </div>
                    <table style="width: 100%%; border-collapse: collapse; font-size: 13px;">
                        <thead>
                            <tr style="background-color: #f1ebe5; color: #4a3427;">
                                <th style="padding: 8px 10px; text-align: center;">STT</th>
                                <th style="padding: 8px 10px; text-align: left;">Thứ</th>
                                <th style="padding: 8px 10px; text-align: left;">Ngày</th>
                                <th style="padding: 8px 10px; text-align: left;">Ca</th>
                                <th style="padding: 8px 10px; text-align: center;">Khung giờ</th>
                            </tr>
                        </thead>
                        <tbody>%s</tbody>
                    </table>
                    %s
                    <p style="margin: 22px 0 0 0; font-size: 13px; color: #666666;">
                        Vui lòng có mặt đúng giờ. Nếu có thắc mắc hoặc cần đổi ca, hãy liên hệ quản lý cửa hàng.
                    </p>
                    <p style="margin: 14px 0 0 0; font-size: 13px; color: #4a3427;">Trân trọng,<br/>Ban quản lý FF T-Shirt</p>
                </div>
                </body>
                </html>
            """.formatted(
                    escapeHtml(employeeName != null && !employeeName.isBlank() ? employeeName : "bạn"),
                    employeeCode != null && !employeeCode.isBlank() ? " (" + escapeHtml(employeeCode) + ")" : "",
                    sorted.size(),
                    caLabel,
                    khungGio,
                    range,
                    rows.toString(),
                    ghiChuHtml
            );

            helper.setText(html, true);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email thông báo phân ca ({} ngày) THÀNH CÔNG tới: {}", sorted.size(), toEmail);
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email thông báo phân ca tới {}: {}", toEmail, e.getMessage());
        }
    }

    @Async
    public void sendBulkAccountInfoEmailsAsync(java.util.List<AccountEmailDto> emailsToSend) {
        if (emailsToSend == null || emailsToSend.isEmpty()) {
            return;
        }
        log.info("==> [EmailService Async] Bắt đầu gửi email chạy ngầm cho {} nhân viên mới...", emailsToSend.size());
        for (AccountEmailDto item : emailsToSend) {
            try {
                sendAccountInfoEmail(item.email(), item.name(), item.code(), item.account(), item.password());
            } catch (Exception ex) {
                log.warn("==> [EmailService Async] Không thể gửi email thông tin tài khoản tới {}: {}", item.email(), ex.getMessage());
            }
        }
        log.info("==> [EmailService Async] Hoàn tất tiến trình gửi email chạy ngầm cho {} nhân viên mới.", emailsToSend.size());
    }

    public boolean sendCustomEmail(String toEmail, String fullName, String subject, String content) {
        if (toEmail == null || toEmail.isBlank()) {
            log.warn("Không thể gửi email vì địa chỉ email trống.");
            return false;
        }

        String actualSubject = (subject == null || subject.isBlank()) ? "[FF-Tshirt] Thông báo hệ thống" : subject.trim();
        String fullContent = String.format(
                "Xin chào %s,\n\n" +
                "%s\n\n" +
                "Trân trọng,\n" +
                "Ban quản trị hệ thống FF-Tshirt",
                (fullName != null && !fullName.isBlank()) ? fullName : "bạn",
                (content != null && !content.isBlank()) ? content.trim() : "Bạn nhận được thông báo này từ hệ thống."
        );

        if (mailSender == null) {
            log.warn("JavaMailSender chưa được cấu hình. Nội dung email gửi tới {}:\n{}", toEmail, fullContent);
            return false;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject(actualSubject);
            helper.setText(fullContent, false);
            mailSender.send(message);
            log.info("Đã gửi email thông báo thành công tới: {}", toEmail);
            return true;
        } catch (Exception e) {
            log.error("Gửi email thất bại cho {}: {}", toEmail, e.getMessage());
            return false;
        }
    }

    @Async
    public void sendOrderConfirmationEmail(HoaDon hoaDon, java.util.List<ChiTietHoaDon> items, String recipientEmail) {
        sendOrderStatusEmail(hoaDon, items, recipientEmail, true);
    }

    @Async
    public void sendOrderPlacedEmail(HoaDon hoaDon, java.util.List<ChiTietHoaDon> items, String recipientEmail) {
        sendOrderStatusEmail(hoaDon, items, recipientEmail, false);
    }

    private void sendOrderStatusEmail(HoaDon hoaDon, java.util.List<ChiTietHoaDon> items, String recipientEmail, boolean confirmed) {
        if (recipientEmail == null || recipientEmail.trim().isEmpty() || !recipientEmail.contains("@")) {
            log.info("==> [EmailService] Bỏ qua gửi email đơn hàng: Địa chỉ email người nhận không hợp lệ ('{}')", recipientEmail);
            return;
        }
        if (hoaDon == null) {
            return;
        }

        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email {} đơn hàng {} tới {}", confirmed ? "xác nhận" : "cảm ơn đặt", hoaDon.getMaHoaDon(), recipientEmail);
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(recipientEmail.trim());
            helper.setSubject(confirmed
                    ? "[FF T-Shirt] Đơn hàng đã được xác nhận #" + (hoaDon.getMaHoaDon() != null ? hoaDon.getMaHoaDon() : "")
                    : "[FF T-Shirt] Cảm ơn bạn đã đặt hàng #" + (hoaDon.getMaHoaDon() != null ? hoaDon.getMaHoaDon() : ""));

            // Build item rows HTML
            String itemsHtml = buildOrderItemsHtml(items);

            BigDecimal subtotal = hoaDon.getTongTien() != null ? hoaDon.getTongTien() : BigDecimal.ZERO;
            BigDecimal shipping = hoaDon.getPhiVanChuyen() != null ? hoaDon.getPhiVanChuyen() : BigDecimal.ZERO;
            BigDecimal discount = hoaDon.getTongTienGiamGia() != null ? hoaDon.getTongTienGiamGia() : BigDecimal.ZERO;
            BigDecimal finalTotal = hoaDon.getTienSauGiamGia() != null ? hoaDon.getTienSauGiamGia() : subtotal.add(shipping).subtract(discount);

            String voucherRowHtml = "";
            if (discount.compareTo(BigDecimal.ZERO) > 0) {
                String voucherName = hoaDon.getIdPhieuGiamGia() != null ? hoaDon.getIdPhieuGiamGia().getTenPhieuGiamGia() : "Phiếu giảm giá";
                voucherRowHtml = "<div style=\"display: flex; justify-content: space-between; margin-bottom: 6px; font-size: 13.5px; color: #16a34a;\">" +
                        "<span style=\"margin-right: 6px;\">Giảm giá (" + voucherName + "):&nbsp;</span>" +
                        "<span style=\"font-weight: 600;\">-" + formatMoney(discount) + "</span>" +
                        "</div>";
            }

            String customerName = hoaDon.getTenKhachHangHienThi() != null ? hoaDon.getTenKhachHangHienThi() : "Quý khách";
            String paymentMethodLabel = resolvePaymentMethodLabel(hoaDon);
            String paymentStatusText = buildPaymentStatusHtml(hoaDon, paymentMethodLabel);
            String deliveryAddress = (hoaDon.getDiaChiNhanHang() != null && !hoaDon.getDiaChiNhanHang().isBlank())
                    ? hoaDon.getDiaChiNhanHang()
                    : (Integer.valueOf(1).equals(hoaDon.getLoaiDon()) ? "Nhận trực tiếp tại quầy" : "Chưa cập nhật");
            String phone = (hoaDon.getSoDienThoaiKhachHang() != null && !hoaDon.getSoDienThoaiKhachHang().isBlank())
                    ? hoaDon.getSoDienThoaiKhachHang()
                    : "---";

            String maDon = hoaDon.getMaHoaDon() != null ? hoaDon.getMaHoaDon() : "";
            String orderUrl = clientBaseUrl.replaceAll("/+$", "") + "/tra-cuu?code="
                    + java.net.URLEncoder.encode(maDon, java.nio.charset.StandardCharsets.UTF_8);
            String orderDate = formatTime(hoaDon.getNgayTao());
            String bannerBackground = confirmed ? "#ecfdf5" : "#eff6ff";
            String bannerBorder = confirmed ? "#a7f3d0" : "#bfdbfe";
            String bannerTitleColor = confirmed ? "#065f46" : "#1d4ed8";
            String bannerTextColor = confirmed ? "#047857" : "#1e40af";
            String bannerTitle = confirmed ? "Đơn hàng đã được xác nhận thành công!" : "Cảm ơn bạn đã đặt hàng tại FF T-Shirt!";
            String bannerSubtitle = confirmed
                    ? "Chúng tôi đang chuẩn bị đơn hàng để giao đến bạn sớm nhất."
                    : "Đơn hàng của bạn đã được tiếp nhận và đang chờ nhân viên xác nhận.";

            String template = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                </head>
                <body style="margin: 0; padding: 0; background-color: #f4f6f8; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;">
                <div style="max-width: 620px; margin: 24px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; overflow: hidden; box-shadow: 0 4px 18px rgba(0,0,0,0.06); color: #333333; line-height: 1.6;">
                    
                    <!-- Header -->
                    <div style="background: linear-gradient(135deg, #4a3427 0%, #7b5943 100%); padding: 28px 32px; text-align: center; color: #ffffff;">
                        <h1 style="margin: 0; font-size: 24px; font-weight: 800; letter-spacing: 1.5px; text-transform: uppercase;">FF T-SHIRT STORE</h1>
                        <p style="margin: 6px 0 0; font-size: 13.5px; opacity: 0.9;">Thời trang áo phông cao cấp • Hotline: 0988.888.888</p>
                    </div>

                    <!-- Main body -->
                    <div style="padding: 32px 30px;">
                        
                        <!-- Confirmation Banner -->
                        <div style="background-color: {{bannerBackground}}; border: 1px solid {{bannerBorder}}; border-radius: 10px; padding: 16px 20px; margin-bottom: 24px; text-align: center;">
                            <div style="font-size: 18px; font-weight: 700; color: {{bannerTitleColor}}; margin-bottom: 4px;">
                                {{bannerTitle}}
                            </div>
                            <div style="font-size: 13.5px; color: {{bannerTextColor}};">
                                {{bannerSubtitle}}
                            </div>
                        </div>

                        <!-- Greeting -->
                        <p style="margin: 0 0 16px; font-size: 14.5px; color: #333;">
                            Xin chào <b>{{customerName}}</b>,
                        </p>

                        <!-- Order info summary -->
                        <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-radius: 10px; padding: 18px 20px; margin-bottom: 24px;">
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Mã đơn hàng:&nbsp;</span>
                                <span style="font-weight: 700; color: #4a3427; font-family: monospace; font-size: 14px;">{{maDon}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Thời gian đặt:&nbsp;</span>
                                <span style="font-weight: 600; color: #333;">{{orderDate}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Phương thức thanh toán:&nbsp;</span>
                                <span style="font-weight: 600; color: #333;">{{paymentMethodLabel}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Trạng thái thanh toán:&nbsp;</span>
                                <span>{{paymentStatusText}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Số điện thoại:&nbsp;</span>
                                <span style="font-weight: 600; color: #333;">{{phone}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; font-size: 13.5px;">
                                <span style="color: #666; flex-shrink: 0; margin-right: 12px;">Địa chỉ nhận hàng:&nbsp;</span>
                                <span style="font-weight: 600; color: #333; text-align: right;">{{deliveryAddress}}</span>
                            </div>
                        </div>

                        <!-- Product List Table -->
                        <div style="margin-bottom: 24px;">
                            <div style="font-weight: 700; font-size: 15px; color: #4a3427; margin-bottom: 12px;">
                                Chi tiết sản phẩm đã đặt:
                            </div>
                            <table style="width: 100%; border-collapse: collapse; border: 1px solid #ebd9c8; border-radius: 8px; overflow: hidden;">
                                <thead>
                                    <tr style="background-color: #f7f2ea; border-bottom: 2px solid #ebd9c8; font-size: 13px; color: #4a3427;">
                                        <th style="padding: 10px 8px; text-align: center; width: 35px;">#</th>
                                        <th style="padding: 10px 8px; text-align: left;">Sản phẩm</th>
                                        <th style="padding: 10px 8px; text-align: center; width: 50px;">SL</th>
                                        <th style="padding: 10px 8px; text-align: right; width: 85px;">Đơn giá</th>
                                        <th style="padding: 10px 8px; text-align: right; width: 95px;">Thành tiền</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {{itemsHtml}}
                                </tbody>
                            </table>
                        </div>

                        <!-- Price calculation summary -->
                        <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-radius: 10px; padding: 18px 20px; margin-bottom: 28px;">
                            <div style="display: flex; justify-content: space-between; margin-bottom: 6px; font-size: 13.5px; color: #555;">
                                <span style="margin-right: 6px;">Tiền hàng:&nbsp;</span>
                                <span style="font-weight: 600;">{{subtotal}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 6px; font-size: 13.5px; color: #555;">
                                <span style="margin-right: 6px;">Phí vận chuyển:&nbsp;</span>
                                <span style="font-weight: 600;">{{shipping}}</span>
                            </div>
                            {{voucherRowHtml}}
                            <div style="border-top: 1px dashed #d5cbc1; margin: 10px 0;"></div>
                            <div style="display: flex; justify-content: space-between; font-size: 15.5px;">
                                <span style="font-weight: 700; color: #2b353b; margin-right: 6px;">Tổng thanh toán:&nbsp;</span>
                                <span style="font-weight: 800; color: #b91c1c; font-size: 17px;">{{finalTotal}}</span>
                            </div>
                        </div>

                        <!-- Button CTA -->
                        <div style="text-align: center; margin-bottom: 10px;">
                            <a href="{{orderUrl}}" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14.5px; font-weight: 600; padding: 12px 36px; border-radius: 24px; box-shadow: 0 2px 8px rgba(123,89,67,0.3);">
                                Xem chi tiết đơn hàng
                            </a>
                        </div>
                    </div>

                    <!-- Footer -->
                    <div style="background-color: #f7f5ef; border-top: 1px solid #e8e4de; padding: 20px 30px; text-align: center; font-size: 12.5px; color: #777;">
                        <p style="margin: 0 0 6px;">Mọi thắc mắc về đơn hàng, vui lòng liên hệ Hotline: <b>0988.888.888</b> hoặc email hỗ trợ.</p>
                        <p style="margin: 0; color: #999;">&copy; 2026 FF T-Shirt Store. All rights reserved.</p>
                    </div>
                </div>
                </body>
                </html>
            """;

            String html = template
                    .replace("{{bannerBackground}}", bannerBackground)
                    .replace("{{bannerBorder}}", bannerBorder)
                    .replace("{{bannerTitleColor}}", bannerTitleColor)
                    .replace("{{bannerTextColor}}", bannerTextColor)
                    .replace("{{bannerTitle}}", bannerTitle)
                    .replace("{{bannerSubtitle}}", bannerSubtitle)
                    .replace("{{customerName}}", customerName)
                    .replace("{{maDon}}", maDon)
                    .replace("{{orderUrl}}", escapeHtml(orderUrl))
                    .replace("{{orderDate}}", orderDate)
                    .replace("{{paymentMethodLabel}}", escapeHtml(paymentMethodLabel))
                    .replace("{{paymentStatusText}}", paymentStatusText)
                    .replace("{{phone}}", phone)
                    .replace("{{deliveryAddress}}", deliveryAddress)
                    .replace("{{itemsHtml}}", itemsHtml)
                    .replace("{{subtotal}}", formatMoney(subtotal))
                    .replace("{{shipping}}", formatMoney(shipping))
                    .replace("{{voucherRowHtml}}", voucherRowHtml)
                    .replace("{{finalTotal}}", formatMoney(finalTotal));

            helper.setText(html, true);
            log.info("==> [EmailService] Đang kết nối SMTP gửi email xác nhận đơn hàng {} tới {}", maDon, recipientEmail);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email xác nhận đơn hàng {} THÀNH CÔNG tới {}", maDon, recipientEmail);
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email xác nhận đơn hàng tới {}: {}", recipientEmail, e.getMessage());
            e.printStackTrace();
        }
    }

    public static String resolvePaymentMethodLabel(HoaDon hoaDon) {
        if (hoaDon == null) {
            return "Thanh toán khi nhận hàng (COD)";
        }
        try {
            String method = hoaDon.getPhuongThucThanhToan();
            if (method != null && !method.isBlank()) {
                return method;
            }
        } catch (Exception ignored) {
            // Fallback đọc từ ghiChu nếu lazy collection không truy cập được trong thread @Async
        }
        String note = hoaDon.getGhiChu() != null ? hoaDon.getGhiChu().toUpperCase(java.util.Locale.ROOT) : "";
        if (note.contains("KẾT HỢP") || note.contains("KET_HOP")) return "Kết hợp";
        if (note.contains("VNPAY")) return "Cổng thanh toán VNPAY";
        if (note.contains("MOMO")) return "Ví MoMo";
        if (note.contains("VIETQR") || note.contains("CHUYỂN KHOẢN")) return "Chuyển khoản VietQR";
        if (note.contains("COD") || note.contains("NHẬN HÀNG") || note.contains("THANH TOÁN KHI NHẬN HÀNG")) {
            return "Thanh toán khi nhận hàng (COD)";
        }
        return Integer.valueOf(1).equals(hoaDon.getLoaiDon()) ? "Tiền mặt" : "Thanh toán khi nhận hàng (COD)";
    }

    public static String buildPaymentStatusHtml(HoaDon hoaDon, String paymentMethodLabel) {
        String method = (paymentMethodLabel != null && !paymentMethodLabel.isBlank())
                ? paymentMethodLabel
                : resolvePaymentMethodLabel(hoaDon);
        if (hoaDon != null && Integer.valueOf(1).equals(hoaDon.getTrangThaiThanhToan())) {
            return "<span style=\"color: #16a34a; font-weight: 700;\">Đã thanh toán (" + escapeHtmlStatic(method) + ")</span>";
        }
        String lower = method.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("cod") || lower.contains("nhận hàng")) {
            return "<span style=\"color: #d97706; font-weight: 700;\">Chưa thanh toán (Thanh toán khi nhận hàng - COD)</span>";
        }
        return "<span style=\"color: #d97706; font-weight: 700;\">Chưa thanh toán (Chờ thanh toán - " + escapeHtmlStatic(method) + ")</span>";
    }

    private static String escapeHtmlStatic(String raw) {
        if (raw == null) return "";
        return raw.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public boolean sendUnpaidOrderReminderEmail(HoaDon hoaDon, java.util.List<ChiTietHoaDon> items, String recipientEmail) {
        if (hoaDon == null || recipientEmail == null || !recipientEmail.contains("@")) return false;
        String code = hoaDon.getMaHoaDon() != null ? hoaDon.getMaHoaDon() : "";
        String customerName = hoaDon.getTenKhachHangHienThi() != null ? hoaDon.getTenKhachHangHienThi() : "Quý khách";
        String method = hoaDon.getPhuongThucThanhToan();
        BigDecimal subtotal = hoaDon.getTongTien() != null ? hoaDon.getTongTien() : BigDecimal.ZERO;
        BigDecimal shipping = hoaDon.getPhiVanChuyen() != null ? hoaDon.getPhiVanChuyen() : BigDecimal.ZERO;
        BigDecimal discount = hoaDon.getTongTienGiamGia() != null ? hoaDon.getTongTienGiamGia() : BigDecimal.ZERO;
        BigDecimal amount = hoaDon.getTienSauGiamGia() != null ? hoaDon.getTienSauGiamGia() : subtotal.add(shipping).subtract(discount);
        String phone = hoaDon.getSoDienThoaiHienThi() != null ? hoaDon.getSoDienThoaiHienThi() : "---";
        String address = hoaDon.getDiaChiNhanHang() != null && !hoaDon.getDiaChiNhanHang().isBlank()
                ? hoaDon.getDiaChiNhanHang() : "Chưa cập nhật";
        String itemRows = buildOrderItemsHtml(items);
        String discountRow = discount.compareTo(BigDecimal.ZERO) > 0
                ? "<div style=\"display:flex;justify-content:space-between;margin-bottom:7px;color:#16a34a\"><span style=\"margin-right:6px\">Giảm giá:&nbsp;</span><strong>-" + formatMoney(discount) + "</strong></div>"
                : "";
        // Giữ nguyên origin đã cấu hình. localStorage/cookie đăng nhập bị tách theo origin,
        // nên tự đổi localhost thành IP LAN sẽ làm cùng trình duyệt trông như chưa đăng nhập.
        String orderUrl = clientBaseUrl.replaceAll("/+$", "") + "/tra-cuu?code="
                + java.net.URLEncoder.encode(code, java.nio.charset.StandardCharsets.UTF_8);
        if (mailSender == null) {
            log.info("==> [EmailService Mock] Nhắc thanh toán đơn {} tới {}: {}", code, recipientEmail, orderUrl);
            return true;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(recipientEmail.trim());
            String reminderId = java.util.UUID.randomUUID().toString();
            String sentAt = formatTime(Instant.now());
            // Tiêu đề và mã tham chiếu riêng giúp Gmail không gom nhiều email nhắc
            // vào cùng một chuỗi rồi chèn nút "..." để rút gọn nội dung lặp lại.
            helper.setSubject("[FF T-Shirt] Nhắc thanh toán đơn " + code + " - " + sentAt);
            message.setHeader("X-Entity-Ref-ID", reminderId);
            String html = """
                <!doctype html><html><body style="margin:0;background:#f4f6f8;font-family:Arial,sans-serif;color:#333">
                <div style="max-width:650px;margin:24px auto;background:#fff;border:1px solid #e8e4de;border-radius:16px;overflow:hidden;box-shadow:0 4px 18px rgba(0,0,0,.06)">
                  <div style="padding:26px 30px;text-align:center;color:#fff;background:linear-gradient(135deg,#4a3427,#7b5943)"><h1 style="margin:0;font-size:23px;letter-spacing:1px">FF T-SHIRT STORE</h1><p style="margin:5px 0 0;font-size:13px">Thời trang áo phông cao cấp • Hotline: 0988.888.888</p></div>
                  <div style="padding:30px">
                    <div style="padding:15px 18px;margin-bottom:22px;text-align:center;background:#fff7ed;border:1px solid #fed7aa;border-radius:10px"><strong style="display:block;color:#c2410c;font-size:18px">Đơn hàng đang chờ thanh toán</strong><span style="color:#9a3412;font-size:13px">Vui lòng hoàn tất thanh toán để cửa hàng tiếp tục xử lý đơn.</span></div>
                    <p>Xin chào <strong>%s</strong>,</p>
                    <div style="padding:17px 19px;margin:18px 0 23px;background:#faf7f2;border:1px solid #f0eae1;border-radius:10px;line-height:1.8">
                      <div>Mã đơn hàng: <strong>%s</strong></div><div>Thời gian đặt: <strong>%s</strong></div>
                      <div>Trạng thái thanh toán: <strong style="color:#d97706">Chưa thanh toán (%s)</strong></div>
                      <div>Số điện thoại: <strong>%s</strong></div><div>Địa chỉ nhận hàng: <strong>%s</strong></div>
                    </div>
                    <h3 style="margin:0 0 12px;color:#4a3427;font-size:15px">Chi tiết sản phẩm đã đặt:</h3>
                    <table style="width:100%%;border-collapse:collapse;margin-bottom:23px;border:1px solid #ebd9c8"><thead><tr style="background:#f7f2ea;color:#4a3427;font-size:13px"><th style="padding:10px 8px">#</th><th style="padding:10px 8px;text-align:left">Sản phẩm</th><th style="padding:10px 8px">SL</th><th style="padding:10px 8px;text-align:right">Đơn giá</th><th style="padding:10px 8px;text-align:right">Thành tiền</th></tr></thead><tbody>%s</tbody></table>
                    <div style="padding:17px 19px;background:#faf7f2;border:1px solid #f0eae1;border-radius:10px;font-size:13.5px">
                      <div style="display:flex;justify-content:space-between;margin-bottom:7px"><span style="margin-right:6px">Tiền hàng:&nbsp;</span><strong>%s</strong></div>
                      <div style="display:flex;justify-content:space-between;margin-bottom:7px"><span style="margin-right:6px">Phí vận chuyển:&nbsp;</span><strong>%s</strong></div>%s
                      <div style="border-top:1px dashed #d5cbc1;margin:10px 0"></div><div style="display:flex;justify-content:space-between;font-size:16px"><strong style="margin-right:6px">Tổng thanh toán:&nbsp;</strong><strong style="color:#b91c1c;font-size:18px">%s</strong></div>
                    </div>
                    <div style="text-align:center;margin:26px 0 12px"><a href="%s" style="display:inline-block;padding:13px 30px;background:#7b5943;color:#fff;text-decoration:none;border-radius:24px;font-weight:700">Mở đơn hàng &amp; tiếp tục thanh toán</a></div>
                    <p style="text-align:center;font-size:12.5px;color:#777">Nếu bạn đã thanh toán, vui lòng bỏ qua email này hoặc liên hệ cửa hàng để được kiểm tra.</p>
                    <p style="text-align:center;font-size:11px;color:#a1a1aa;margin-top:14px">Email được gửi lúc %s • Mã nhắc: %s</p>
                  </div>
                </div></body></html>
                """.formatted(
                    escapeHtml(customerName), escapeHtml(code), formatTime(hoaDon.getNgayTao()), escapeHtml(method),
                    escapeHtml(phone), escapeHtml(address), itemRows, formatMoney(subtotal), formatMoney(shipping),
                    discountRow, formatMoney(amount), orderUrl, sentAt, reminderId.substring(0, 8).toUpperCase()
                );
            helper.setText(html, true);
            mailSender.send(message);
            return true;
        } catch (Exception e) {
            log.error("Không thể gửi email nhắc thanh toán đơn {} tới {}: {}", code, recipientEmail, e.getMessage());
            return false;
        }
    }

    @Async
    public void sendOrderAutoCancelledEmail(HoaDon hoaDon, java.util.List<ChiTietHoaDon> items, String recipientEmail, String cancelReason) {
        if (hoaDon == null || recipientEmail == null || recipientEmail.trim().isEmpty() || !recipientEmail.contains("@")) {
            log.info("==> [EmailService] Bỏ qua gửi email thông báo tự động hủy đơn: email người nhận không hợp lệ ('{}')", recipientEmail);
            return;
        }
        String code = hoaDon.getMaHoaDon() != null ? hoaDon.getMaHoaDon() : "";
        String customerName = hoaDon.getTenKhachHangHienThi() != null ? hoaDon.getTenKhachHangHienThi() : "Quý khách";
        String method = hoaDon.getPhuongThucThanhToan() != null ? hoaDon.getPhuongThucThanhToan() : "Thanh toán online";
        String reasonText = (cancelReason != null && !cancelReason.isBlank())
                ? cancelReason.trim()
                : "Hệ thống tự động hủy đơn do quá hạn thanh toán online (5 phút)";
        BigDecimal subtotal = hoaDon.getTongTien() != null ? hoaDon.getTongTien() : BigDecimal.ZERO;
        BigDecimal shipping = hoaDon.getPhiVanChuyen() != null ? hoaDon.getPhiVanChuyen() : BigDecimal.ZERO;
        BigDecimal discount = hoaDon.getTongTienGiamGia() != null ? hoaDon.getTongTienGiamGia() : BigDecimal.ZERO;
        BigDecimal amount = hoaDon.getTienSauGiamGia() != null ? hoaDon.getTienSauGiamGia() : subtotal.add(shipping).subtract(discount);
        String phone = hoaDon.getSoDienThoaiHienThi() != null ? hoaDon.getSoDienThoaiHienThi() : "---";
        String address = hoaDon.getDiaChiNhanHang() != null && !hoaDon.getDiaChiNhanHang().isBlank()
                ? hoaDon.getDiaChiNhanHang() : "Chưa cập nhật";
        String itemRows = buildOrderItemsHtml(items);
        String discountRow = discount.compareTo(BigDecimal.ZERO) > 0
                ? "<div style=\"display:flex;justify-content:space-between;margin-bottom:7px;color:#16a34a\"><span style=\"margin-right:6px\">Giảm giá:&nbsp;</span><strong>-" + formatMoney(discount) + "</strong></div>"
                : "";
        String orderDate = formatTime(hoaDon.getNgayTao());
        String cancelledAt = formatTime(hoaDon.getNgayCapNhat() != null ? hoaDon.getNgayCapNhat() : Instant.now());
        String orderUrl = clientBaseUrl.replaceAll("/+$", "") + "/tra-cuu?code="
                + java.net.URLEncoder.encode(code, java.nio.charset.StandardCharsets.UTF_8);

        if (mailSender == null) {
            log.info("==> [EmailService Mock] Đã gửi email thông báo tự động hủy đơn {} tới {}", code, recipientEmail);
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(recipientEmail.trim());
            helper.setSubject("[FF T-Shirt] Đơn hàng #" + code + " đã bị tự động hủy do quá hạn thanh toán");

            String html = """
                <!doctype html><html><body style="margin:0;background:#f4f6f8;font-family:Arial,sans-serif;color:#333">
                <div style="max-width:650px;margin:24px auto;background:#fff;border:1px solid #e8e4de;border-radius:16px;overflow:hidden;box-shadow:0 4px 18px rgba(0,0,0,.06)">
                  <div style="padding:26px 30px;text-align:center;color:#fff;background:linear-gradient(135deg,#4a3427,#7b5943)"><h1 style="margin:0;font-size:23px;letter-spacing:1px">FF T-SHIRT STORE</h1><p style="margin:5px 0 0;font-size:13px">Thời trang áo phông cao cấp • Hotline: 0988.888.888</p></div>
                  <div style="padding:30px">
                    <div style="padding:15px 18px;margin-bottom:22px;text-align:center;background:#fef2f2;border:1px solid #fecaca;border-radius:10px"><strong style="display:block;color:#b91c1c;font-size:18px">Đơn hàng đã bị tự động hủy sau 5 phút chưa thanh toán</strong><span style="color:#991b1b;font-size:13px">Đơn hàng của bạn quá thời hạn thanh toán online nên hệ thống đã tự động hủy.</span></div>
                    <p>Xin chào <strong>%s</strong>,</p>
                    <p style="margin:0 0 16px;color:#555;font-size:14px;line-height:1.6">Rất tiếc, đơn hàng <strong>#%s</strong> của bạn đã quá 5 phút mà chưa ghi nhận thanh toán thành công qua <strong>%s</strong>, nên hệ thống đã tự động hủy đơn và hoàn lại sản phẩm về kho.</p>
                    <div style="padding:17px 19px;margin:18px 0 23px;background:#faf7f2;border:1px solid #f0eae1;border-radius:10px;line-height:1.8">
                      <div>Mã đơn hàng: <strong>%s</strong></div>
                      <div>Thời gian đặt: <strong>%s</strong></div>
                      <div>Thời gian hủy: <strong>%s</strong></div>
                      <div>Lý do hủy: <strong style="color:#b91c1c">%s</strong></div>
                      <div>Số điện thoại: <strong>%s</strong></div>
                      <div>Địa chỉ nhận hàng: <strong>%s</strong></div>
                    </div>
                    <h3 style="margin:0 0 12px;color:#4a3427;font-size:15px">Chi tiết sản phẩm trong đơn:</h3>
                    <table style="width:100%%;border-collapse:collapse;margin-bottom:23px;border:1px solid #ebd9c8"><thead><tr style="background:#f7f2ea;color:#4a3427;font-size:13px"><th style="padding:10px 8px">#</th><th style="padding:10px 8px;text-align:left">Sản phẩm</th><th style="padding:10px 8px">SL</th><th style="padding:10px 8px;text-align:right">Đơn giá</th><th style="padding:10px 8px;text-align:right">Thành tiền</th></tr></thead><tbody>%s</tbody></table>
                    <div style="padding:17px 19px;background:#faf7f2;border:1px solid #f0eae1;border-radius:10px;font-size:13.5px">
                      <div style="display:flex;justify-content:space-between;margin-bottom:7px"><span style="margin-right:6px">Tiền hàng:&nbsp;</span><strong>%s</strong></div>
                      <div style="display:flex;justify-content:space-between;margin-bottom:7px"><span style="margin-right:6px">Phí vận chuyển:&nbsp;</span><strong>%s</strong></div>%s
                      <div style="border-top:1px dashed #d5cbc1;margin:10px 0"></div><div style="display:flex;justify-content:space-between;font-size:16px"><strong style="margin-right:6px">Tổng giá trị đơn:&nbsp;</strong><strong style="color:#b91c1c;font-size:18px">%s</strong></div>
                    </div>
                    <div style="text-align:center;margin:26px 0 12px"><a href="%s" style="display:inline-block;padding:13px 30px;background:#7b5943;color:#fff;text-decoration:none;border-radius:24px;font-weight:700">Xem chi tiết đơn hàng</a></div>
                    <p style="text-align:center;font-size:12.5px;color:#777">Nếu bạn vẫn muốn mua sản phẩm, vui lòng đặt lại đơn hàng mới trên website. Nếu bạn đã chuyển khoản thành công trước thời điểm hủy, hãy liên hệ cửa hàng kèm mã đơn hàng để được hỗ trợ kiểm tra ngay.</p>
                  </div>
                </div></body></html>
                """.formatted(
                    escapeHtml(customerName), escapeHtml(code), escapeHtml(method),
                    escapeHtml(code), orderDate, cancelledAt, escapeHtml(reasonText),
                    escapeHtml(phone), escapeHtml(address), itemRows,
                    formatMoney(subtotal), formatMoney(shipping), discountRow, formatMoney(amount),
                    orderUrl
                );
            helper.setText(html, true);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email thông báo tự động hủy đơn {} tới {}", code, recipientEmail);
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email thông báo hủy đơn quá hạn {} tới {}: {}", code, recipientEmail, e.getMessage(), e);
        }
    }

    private String buildOrderItemsHtml(java.util.List<ChiTietHoaDon> items) {
        StringBuilder itemsHtml = new StringBuilder();
        if (items != null && !items.isEmpty()) {
            int idx = 1;
            for (ChiTietHoaDon item : items) {
                String productName = "Sản phẩm";
                String variantInfo = "";
                String productCode = item.getMaHoaDonChiTiet() != null ? item.getMaHoaDonChiTiet() : "";
                if (item.getIdChiTietSanPham() != null) {
                    var ctsp = item.getIdChiTietSanPham();
                    if (ctsp.getIdSanPham() != null && ctsp.getIdSanPham().getTenSanPham() != null) {
                        productName = ctsp.getIdSanPham().getTenSanPham();
                    }
                    if (ctsp.getMaChiTietSanPham() != null) {
                        productCode = ctsp.getMaChiTietSanPham();
                    }
                    String color = (ctsp.getIdMauSac() != null && ctsp.getIdMauSac().getTenMauSac() != null) ? ctsp.getIdMauSac().getTenMauSac() : "";
                    String size = (ctsp.getIdKichCo() != null && ctsp.getIdKichCo().getTenKichCo() != null) ? ctsp.getIdKichCo().getTenKichCo() : "";
                    if (!color.isEmpty() || !size.isEmpty()) {
                        variantInfo = (color.isEmpty() ? "" : color) + (!color.isEmpty() && !size.isEmpty() ? " / " : "") + (!size.isEmpty() ? ("Size " + size) : "");
                    }
                }

                int qty = item.getSoLuong() != null ? item.getSoLuong() : 1;
                BigDecimal price = item.getDonGia() != null ? item.getDonGia() : BigDecimal.ZERO;
                BigDecimal total = item.getThanhTien() != null ? item.getThanhTien() : price.multiply(BigDecimal.valueOf(qty));

                itemsHtml.append("<tr style=\"border-bottom: 1px solid #ebd9c8;\">")
                        .append("<td style=\"padding: 10px 8px; text-align: center; color: #777; font-size: 13px;\">").append(idx++).append("</td>")
                        .append("<td style=\"padding: 10px 8px;\">")
                        .append("<div style=\"font-weight: 600; color: #333; font-size: 13.5px;\">").append(escapeHtml(productName)).append("</div>");
                if (!variantInfo.isEmpty()) {
                    itemsHtml.append("<div style=\"font-size: 12px; color: #8c6d58; margin-top: 2px;\">Phân loại: ").append(escapeHtml(variantInfo)).append("</div>");
                }
                if (!productCode.isEmpty()) {
                    itemsHtml.append("<div style=\"font-size: 11px; color: #999; margin-top: 1px;\">Mã: ").append(escapeHtml(productCode)).append("</div>");
                }
                itemsHtml.append("</td>")
                        .append("<td style=\"padding: 10px 8px; text-align: center; font-weight: 600; color: #333; font-size: 13.5px;\">").append(qty).append("</td>")
                        .append("<td style=\"padding: 10px 8px; text-align: right; color: #555; font-size: 13px;\">").append(formatMoney(price)).append("</td>")
                        .append("<td style=\"padding: 10px 8px; text-align: right; font-weight: 700; color: #b91c1c; font-size: 13.5px;\">").append(formatMoney(total)).append("</td>")
                        .append("</tr>");
            }
        } else {
            itemsHtml.append("<tr><td colspan=\"5\" style=\"padding: 16px; text-align: center; color: #888;\">Không có chi tiết sản phẩm.</td></tr>");
        }
        return itemsHtml.toString();
    }

    /**
     * Gửi email thông báo hủy đơn hàng online đã thanh toán và hoàn tiền do sản phẩm trong kho không đủ.
     */
    @Async
    public void sendOrderOutOfStockRefundEmail(HoaDon hoaDon, java.util.List<ChiTietHoaDon> items, String recipientEmail, String refundReason) {
        if (recipientEmail == null || recipientEmail.trim().isEmpty() || !recipientEmail.contains("@")) {
            log.info("==> [EmailService] Bỏ qua gửi email hoàn tiền: Địa chỉ email người nhận không hợp lệ ('{}')", recipientEmail);
            return;
        }
        if (hoaDon == null) {
            return;
        }

        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email thông báo hoàn tiền đơn hàng {} tới {}", hoaDon.getMaHoaDon(), recipientEmail);
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            String maDon = hoaDon.getMaHoaDon() != null ? hoaDon.getMaHoaDon() : "";
            String orderUrl = clientBaseUrl.replaceAll("/+$", "") + "/tra-cuu?code="
                    + java.net.URLEncoder.encode(maDon, java.nio.charset.StandardCharsets.UTF_8);
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(recipientEmail.trim());
            helper.setSubject("[FF T-Shirt] Thông báo hủy đơn hàng & Hoàn tiền #" + maDon);

            String itemsHtml = buildOrderItemsHtml(items);
            BigDecimal subtotal = hoaDon.getTongTien() != null ? hoaDon.getTongTien() : BigDecimal.ZERO;
            BigDecimal shipping = hoaDon.getPhiVanChuyen() != null ? hoaDon.getPhiVanChuyen() : BigDecimal.ZERO;
            BigDecimal discount = hoaDon.getTongTienGiamGia() != null ? hoaDon.getTongTienGiamGia() : BigDecimal.ZERO;
            BigDecimal refundTotal = hoaDon.getTienSauGiamGia() != null ? hoaDon.getTienSauGiamGia() : subtotal.add(shipping).subtract(discount);
            if (refundTotal.compareTo(BigDecimal.ZERO) < 0) refundTotal = BigDecimal.ZERO;

            String customerName = escapeHtml(hoaDon.getTenKhachHangHienThi() != null ? hoaDon.getTenKhachHangHienThi() : "Quý khách");
            String phone = escapeHtml((hoaDon.getSoDienThoaiKhachHang() != null && !hoaDon.getSoDienThoaiKhachHang().isBlank()) ? hoaDon.getSoDienThoaiKhachHang() : "---");
            String orderDate = escapeHtml(formatTime(hoaDon.getNgayTao()));
            String safeReason = escapeHtml((refundReason != null && !refundReason.isBlank()) ? refundReason.trim() : "Sản phẩm trong kho hiện đã hết hàng.");
            boolean refundAfterCancellation = refundReason != null && refundReason.toLowerCase().contains("đơn hàng online đã hủy");
            String refundHeading = refundAfterCancellation
                    ? "Xác nhận hoàn tiền đơn hàng"
                    : "Thông báo hủy đơn hàng &amp; Hoàn tiền";
            String refundMessage = refundAfterCancellation
                    ? "Đơn hàng đã được hủy theo yêu cầu. Bộ phận CSKH đã ghi nhận hoàn lại số tiền quý khách thanh toán qua chuyển khoản."
                    : "Rất xin lỗi quý khách! Sản phẩm trong đơn hàng hiện không còn đủ số lượng trong kho để xuất giao. Bộ phận CSKH sẽ hoàn lại toàn bộ số tiền quý khách đã thanh toán.";

            String template = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                </head>
                <body style="margin: 0; padding: 0; background-color: #f4f6f8; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;">
                <div style="max-width: 620px; margin: 24px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; overflow: hidden; box-shadow: 0 4px 18px rgba(0,0,0,0.06); color: #333333; line-height: 1.6;">
                    <div style="background: linear-gradient(135deg, #4a3427 0%, #7b5943 100%); padding: 28px 32px; text-align: center; color: #ffffff;">
                        <h1 style="margin: 0; font-size: 24px; font-weight: 800; letter-spacing: 1.5px; text-transform: uppercase;">FF T-SHIRT STORE</h1>
                        <p style="margin: 6px 0 0; font-size: 13.5px; opacity: 0.9;">Thời trang áo phông cao cấp • Hotline: 0988.888.888</p>
                    </div>

                    <div style="padding: 32px 30px;">
                        <div style="background-color: #fff7ed; border: 1px solid #fdba74; border-radius: 10px; padding: 16px 20px; margin-bottom: 24px; text-align: center;">
                            <div style="font-size: 18px; font-weight: 700; color: #9a3412; margin-bottom: 4px;">
                                {{refundHeading}}
                            </div>
                            <div style="font-size: 13.5px; color: #c2410c;">
                                {{refundMessage}}
                            </div>
                        </div>

                        <p style="margin: 0 0 16px; font-size: 14.5px; color: #333;">
                            Xin chào <b>{{customerName}}</b>,
                        </p>

                        <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-radius: 10px; padding: 18px 20px; margin-bottom: 24px;">
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Mã đơn hàng:&nbsp;</span>
                                <span style="font-weight: 700; color: #4a3427; font-family: monospace; font-size: 14px;">{{maDon}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Thời gian đặt:&nbsp;</span>
                                <span style="font-weight: 600; color: #333;">{{orderDate}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Số điện thoại:&nbsp;</span>
                                <span style="font-weight: 600; color: #333;">{{phone}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13.5px;">
                                <span style="color: #666; margin-right: 6px;">Số tiền hoàn lại:&nbsp;</span>
                                <span style="font-weight: 800; color: #b91c1c; font-size: 15px;">{{refundTotal}}</span>
                            </div>
                            <div style="display: flex; justify-content: space-between; font-size: 13.5px;">
                                <span style="color: #666; flex-shrink: 0; margin-right: 12px;">Lý do:&nbsp;</span>
                                <span style="font-weight: 600; color: #9a3412; text-align: right;">{{safeReason}}</span>
                            </div>
                        </div>

                        <div style="margin-bottom: 24px;">
                            <div style="font-weight: 700; font-size: 15px; color: #4a3427; margin-bottom: 12px;">
                                Chi tiết sản phẩm trong đơn hàng:
                            </div>
                            <table style="width: 100%; border-collapse: collapse; border: 1px solid #ebd9c8; border-radius: 8px; overflow: hidden;">
                                <thead>
                                    <tr style="background-color: #f7f2ea; border-bottom: 2px solid #ebd9c8; font-size: 13px; color: #4a3427;">
                                        <th style="padding: 10px 8px; text-align: center; width: 35px;">#</th>
                                        <th style="padding: 10px 8px; text-align: left;">Sản phẩm</th>
                                        <th style="padding: 10px 8px; text-align: center; width: 50px;">SL</th>
                                        <th style="padding: 10px 8px; text-align: right; width: 85px;">Đơn giá</th>
                                        <th style="padding: 10px 8px; text-align: right; width: 95px;">Thành tiền</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    {{itemsHtml}}
                                </tbody>
                            </table>
                        </div>

                        <div style="text-align: center; margin-bottom: 10px;">
                            <a href="{{orderUrl}}" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14.5px; font-weight: 600; padding: 12px 36px; border-radius: 24px; box-shadow: 0 2px 8px rgba(123,89,67,0.3);">
                                Kiểm tra trạng thái đơn hàng
                            </a>
                        </div>
                    </div>

                    <div style="background-color: #f7f5ef; border-top: 1px solid #e8e4de; padding: 20px 30px; text-align: center; font-size: 12.5px; color: #777;">
                        <p style="margin: 0 0 6px;">Nếu cần hỗ trợ nhanh về hoàn tiền, vui lòng liên hệ Hotline: <b>0988.888.888</b>.</p>
                        <p style="margin: 0; color: #999;">&copy; 2026 FF T-Shirt Store. All rights reserved.</p>
                    </div>
                </div>
                </body>
                </html>
            """;

            String html = template
                    .replace("{{customerName}}", customerName)
                    .replace("{{maDon}}", escapeHtml(maDon))
                    .replace("{{orderUrl}}", escapeHtml(orderUrl))
                    .replace("{{orderDate}}", orderDate)
                    .replace("{{phone}}", phone)
                    .replace("{{refundTotal}}", escapeHtml(formatMoney(refundTotal)))
                    .replace("{{refundHeading}}", refundHeading)
                    .replace("{{refundMessage}}", refundMessage)
                    .replace("{{safeReason}}", safeReason)
                    .replace("{{itemsHtml}}", itemsHtml);

            helper.setText(html, true);
            log.info("==> [EmailService] Đang gửi email thông báo hoàn tiền đơn hàng {} tới {}", maDon, recipientEmail);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email thông báo hoàn tiền đơn hàng {} THÀNH CÔNG tới {}", maDon, recipientEmail);
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email thông báo hoàn tiền tới {}: {}", recipientEmail, e.getMessage());
        }
    }

    public boolean sendRevenueReportEmail(String toEmail, String subject, String htmlContent) {
        if (toEmail == null || toEmail.trim().isEmpty() || !toEmail.contains("@")) {
            log.warn("==> [EmailService] Bỏ qua gửi email báo cáo doanh thu: Địa chỉ email người nhận không hợp lệ ('{}')", toEmail);
            return false;
        }

        try {
            if (mailSender == null) {
                log.info("==> [EmailService Mock] Đã gửi email báo cáo doanh thu tới {}", toEmail);
                return true;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt Analytics");
            helper.setTo(toEmail.trim());
            helper.setSubject(subject);
            helper.setText(htmlContent, true);

            log.info("==> [EmailService] Đang gửi email báo cáo doanh thu tới {}", toEmail);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email báo cáo doanh thu THÀNH CÔNG tới {}", toEmail);
            return true;
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email báo cáo doanh thu tới {}: {}", toEmail, e.getMessage(), e);
            throw new RuntimeException("Lỗi gửi email: " + e.getMessage(), e);
        }
    }

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    @Async
    public void sendContactEmail(String name, String phone, String email, String messageContent) {
        String recipientEmail = "fftshirt.vn@gmail.com";
        if (mailSender == null) {
            log.warn("==> [EmailService] JavaMailSender chưa sẵn sàng. Không thể gửi email liên hệ.");
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(senderEmail, "FF T-Shirt Official");
            helper.setTo(recipientEmail);
            if (email != null && !email.isBlank()) {
                helper.setReplyTo(email.trim());
            }
            helper.setSubject("[FF T-Shirt Hỗ Trợ] Yêu cầu mới từ " + (name != null ? name : "Khách hàng"));

            String timeNow = DATE_FORMATTER.format(Instant.now());

            String content = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; max-width: 600px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 14px; overflow: hidden; box-shadow: 0 4px 18px rgba(0,0,0,0.06); color: #333333; line-height: 1.6;">
                    <div style="background: linear-gradient(135deg, #1e293b 0%, #334155 100%); padding: 24px; text-align: center; color: #ffffff;">
                        <h2 style="margin: 0; font-size: 20px; font-weight: 800; letter-spacing: 1px;">YÊU CẦU LIÊN HỆ & HỖ TRỢ KHÁCH HÀNG</h2>
                        <p style="margin: 6px 0 0; font-size: 13px; color: #ecd8af;">Hệ Thống Website FF T-Shirt</p>
                    </div>
                    <div style="padding: 24px;">
                        <p style="font-size: 14px; color: #64748b; margin-top: 0;">Thời gian tiếp nhận: <strong>{{timeNow}}</strong></p>
                        
                        <div style="background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 16px; margin-bottom: 20px;">
                            <p style="margin: 0 0 8px; font-size: 14px;"><strong>Họ và tên khách hàng:</strong> {{name}}</p>
                            <p style="margin: 0 0 8px; font-size: 14px;"><strong>Số điện thoại:</strong> <a href="tel:{{phone}}" style="color: #0284c7; text-decoration: none; font-weight: 700;">{{phone}}</a></p>
                            <p style="margin: 0; font-size: 14px;"><strong>Email liên hệ:</strong> <a href="mailto:{{email}}" style="color: #0284c7; text-decoration: none;">{{email}}</a></p>
                        </div>

                        <div style="margin-bottom: 15px;">
                            <strong style="font-size: 14.5px; color: #1e293b;">Nội dung tin nhắn cần hỗ trợ:</strong>
                            <div style="background-color: #fffdfa; border-left: 4px solid #d2a764; border-radius: 4px; padding: 16px; margin-top: 8px; font-size: 14px; color: #334155; line-height: 1.6; white-space: pre-wrap;">{{messageContent}}</div>
                        </div>
                    </div>
                    <div style="background-color: #f8fafc; border-top: 1px solid #e2e8f0; padding: 14px 20px; text-align: center; font-size: 12px; color: #94a3b8;">
                        Email này được gửi tự động từ hệ thống website FF T-Shirt trực tiếp tới hòm thư <strong>fftshirt.vn@gmail.com</strong>.
                    </div>
                </div>
            """
            .replace("{{timeNow}}", timeNow)
            .replace("{{name}}", name != null ? name : "Chưa cung cấp")
            .replace("{{phone}}", phone != null ? phone : "Chưa cung cấp")
            .replace("{{email}}", (email != null && !email.isBlank()) ? email : "Chưa cung cấp")
            .replace("{{messageContent}}", messageContent != null ? messageContent : "");

            helper.setText(content, true);
            log.info("==> [EmailService] Đang kết nối SMTP gửi email liên hệ của {} tới {}", name, recipientEmail);
            mailSender.send(message);
            log.info("==> [EmailService] Đã gửi email liên hệ tới {} THÀNH CÔNG!", recipientEmail);
        } catch (Exception e) {
            log.error("==> [EmailService Lỗi] Không thể gửi email liên hệ tới {}: {}", recipientEmail, e.getMessage(), e);
        }
    }

    @Async
    public void sendForgotPasswordEmail(String toEmail, String fullName, String employeeCode, String account, String newPassword) {
        if (toEmail == null || toEmail.isBlank() || !toEmail.contains("@")) {
            log.warn("Bỏ qua email cấp lại mật khẩu vì địa chỉ email không hợp lệ: {}", toEmail);
            return;
        }

        try {
            if (mailSender == null) {
                log.info("[EmailService Mock] Cấp lại mật khẩu cho tài khoản '{}' ({}) thành công. Mật khẩu mới: {}", account, toEmail, newPassword);
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject("[FF T-Shirt] Cấp lại mật khẩu đăng nhập tài khoản " + (account != null ? account : employeeCode));

            String safeName = escapeHtml(fullName != null && !fullName.isBlank() ? fullName : "bạn");
            String safeCode = escapeHtml(employeeCode != null && !employeeCode.isBlank() ? employeeCode : "---");
            String safeAccount = escapeHtml(account != null && !account.isBlank() ? account : "Không xác định");
            String safePassword = escapeHtml(newPassword != null ? newPassword : "");

            String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <div style="text-align: center; margin-bottom: 24px;">
                        <h2 style="color: #4a3427; margin: 0 0 6px 0; font-size: 22px; font-weight: 700;">FF T-Shirt</h2>
                        <p style="color: #777; margin: 0; font-size: 14px;">Thông báo cấp lại mật khẩu tài khoản</p>
                    </div>

                    <p style="margin: 0 0 12px 0; font-size: 14px;">Xin chào <strong>%s</strong>,</p>
                    <p style="margin: 0 0 20px 0; font-size: 14px; color: #555555; line-height: 1.6;">
                        Hệ thống đã nhận được yêu cầu cấp lại mật khẩu cho tài khoản của bạn. Mật khẩu đăng nhập mới đã được tạo thành công như sau:
                    </p>

                    <div style="background-color: #faf7f2; border: 1px solid #f0eae1; border-left: 4px solid #8c6d58; border-radius: 8px; padding: 20px 24px; margin: 0 0 24px 0; text-align: left;">
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Mã nhân viên:&nbsp;</span>
                            <span style="display: inline-block; background-color: #f1ebe5; color: #4a3427; font-weight: 700; font-size: 13.5px; padding: 2px 10px; border-radius: 4px; letter-spacing: 0.5px; margin-left: 6px;">%s</span>
                        </div>
                        <div style="margin-bottom: 12px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Tên tài khoản:&nbsp;</span>
                            <span style="font-weight: 600; color: #1e3a8a; margin-left: 6px;">%s</span>
                        </div>
                        <div style="margin-bottom: 10px; font-size: 14px; color: #333333;">
                            <span style="font-weight: 700; color: #4a3427;">Mật khẩu mới:&nbsp;</span>
                            <span style="display: inline-block; background-color: #fce7e7; color: #b91c1c; font-weight: 700; font-size: 16px; padding: 4px 14px; border-radius: 4px; letter-spacing: 1px; margin-left: 6px; border: 1px dashed #f87171;">%s</span>
                        </div>
                        <div style="font-size: 13px; color: #666666; line-height: 1.5; margin-top: 14px; border-top: 1px dashed #d5cbc1; padding-top: 10px;">
                            <i>Lưu ý: Vì lý do bảo mật, vui lòng đăng nhập ngay và đổi mật khẩu trong phần cài đặt tài khoản.</i>
                        </div>
                    </div>

                    <div style="text-align: center; margin: 0 0 16px 0;">
                        <a href="http://localhost:5173" style="display: inline-block; background-color: #7b5943; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 600; padding: 11px 34px; border-radius: 24px; box-shadow: 0 2px 6px rgba(123,89,67,0.25);">
                            Đăng nhập hệ thống
                        </a>
                    </div>

                    <p style="font-size: 12.5px; color: #888888; text-align: center; margin: 0 0 4px 0;">
                        Nếu bạn không yêu cầu cấp lại mật khẩu, vui lòng liên hệ ngay với Quản trị viên để được hỗ trợ.
                    </p>
                    <p style="font-size: 12px; color: #aaaaaa; text-align: center; margin: 0;">
                        Email tự động từ hệ thống FF T-Shirt. Vui lòng không trả lời email này.
                    </p>
                </div>
                """.formatted(safeName, safeCode, safeAccount, safePassword);

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Đã gửi email cấp lại mật khẩu mới tới {}", toEmail);
        } catch (Exception e) {
            log.error("Không thể gửi email cấp lại mật khẩu tới {}: {}", toEmail, e.getMessage(), e);
        }
    }

    @Async
    public void sendResetPasswordEmail(String toEmail, String fullName, String account,
                                       String resetToken, String resetUrl) {
        if (resetUrl != null && !resetUrl.startsWith("http://") && !resetUrl.startsWith("https://")) {
            sendForgotPasswordEmail(toEmail, fullName, account, resetToken, resetUrl);
            return;
        }

        if (toEmail == null || toEmail.isBlank() || !toEmail.contains("@")) {
            log.warn("Bỏ qua email đặt lại mật khẩu vì địa chỉ email không hợp lệ.");
            return;
        }

        try {
            if (mailSender == null) {
                log.info("[EmailService Mock] Đặt lại mật khẩu cho tài khoản '{}': URL: {}", account, resetUrl);
                return;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject("[FF T-Shirt] Yêu cầu đặt lại mật khẩu tài khoản " + account);

            String safeName = escapeHtml(fullName != null && !fullName.isBlank() ? fullName : "bạn");
            String safeAccount = escapeHtml(account != null && !account.isBlank() ? account : "Không xác định");
            String safeUrl = escapeHtml(resetUrl != null ? resetUrl : "http://localhost:5173");

            String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <h2 style="color: #4a3427; text-align: center; margin-bottom: 20px;">Đặt lại mật khẩu FF T-Shirt</h2>
                    <p>Xin chào <strong>%s</strong>,</p>
                    <p>Hệ thống nhận được yêu cầu đặt lại mật khẩu cho tài khoản <strong>%s</strong>.</p>
                    <p>Vui lòng bấm vào nút bên dưới để tiến hành thiết lập mật khẩu mới (liên kết có hiệu lực trong vòng 15 phút):</p>
                    <div style="text-align: center; margin: 25px 0;">
                        <a href="%s" style="background-color: #7b5943; color: #ffffff; padding: 12px 28px; text-decoration: none; border-radius: 6px; font-weight: 700; display: inline-block;">
                            Đặt lại mật khẩu ngay
                        </a>
                    </div>
                </div>
            """.formatted(safeName, safeAccount, safeUrl);

            helper.setText(html, true);
            mailSender.send(message);
        } catch (Exception e) {
            log.error("Không thể gửi email đặt lại mật khẩu tới {}: {}", toEmail, e.getMessage(), e);
        }
    }

    public boolean sendOtpVerificationEmail(String toEmail, String fullName, String otpCode) {
        if (toEmail == null || toEmail.isBlank() || !toEmail.contains("@")) {
            log.warn("Bỏ qua email xác thực OTP vì địa chỉ email không hợp lệ: {}", toEmail);
            return false;
        }

        try {
            if (mailSender == null) {
                log.info("[EmailService Mock] Gửi mã OTP xác thực tới '{}' (Tên: {}): Mã OTP: {}", toEmail, fullName, otpCode);
                return true;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject("[FF T-Shirt] Mã xác thực đăng ký tài khoản: " + otpCode);

            String safeName = escapeHtml(fullName != null && !fullName.isBlank() ? fullName : "Quý khách");
            String safeOtp = escapeHtml(otpCode != null ? otpCode : "");

            String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <div style="text-align: center; margin-bottom: 24px;">
                        <h2 style="color: #4a3427; margin: 0 0 6px 0; font-size: 24px; font-weight: 700;">FF T-Shirt</h2>
                        <p style="color: #7b5943; margin: 0; font-size: 15px; font-weight: 600;">Xác thực đăng ký tài khoản</p>
                    </div>

                    <p style="margin: 0 0 14px 0; font-size: 15px;">Xin chào <strong>%s</strong>,</p>
                    <p style="margin: 0 0 16px 0; font-size: 14px; color: #555555; line-height: 1.6;">
                        Cảm ơn bạn đã đăng ký tài khoản thành viên tại <strong>FF T-Shirt Store</strong>. 
                        Dưới đây là mã xác thực (OTP) để hoàn tất quá trình kích hoạt tài khoản của bạn:
                    </p>

                    <div style="text-align: center; margin: 28px 0; background-color: #fdf8f4; border: 2px dashed #7b5943; border-radius: 12px; padding: 20px;">
                        <span style="font-size: 34px; font-weight: 800; letter-spacing: 8px; color: #7b5943; font-family: 'Courier New', monospace;">%s</span>
                        <p style="margin: 8px 0 0 0; font-size: 13px; color: #888;">Mã xác thực có hiệu lực trong vòng <strong>10 phút</strong></p>
                    </div>

                    <p style="margin: 0 0 12px 0; font-size: 13px; color: #666666; line-height: 1.6;">
                        ⚠️ <strong>Lưu ý bảo mật:</strong> Tuyệt đối không chia sẻ mã xác thực này cho bất kỳ ai để đảm bảo an toàn cho tài khoản của bạn.
                    </p>

                    <hr style="border: none; border-top: 1px solid #eee; margin: 24px 0;" />
                    <p style="margin: 0; font-size: 12px; color: #999999; text-align: center;">
                        Nếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email hoặc liên hệ với bộ phận hỗ trợ khách hàng của FF T-Shirt.
                    </p>
                </div>
            """.formatted(safeName, safeOtp);

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Đã gửi email mã xác thực OTP thành công tới {}", toEmail);
            return true;
        } catch (Exception e) {
            log.error("Không thể gửi email mã xác thực OTP tới {}: {}", toEmail, e.getMessage(), e);
            return false;
        }
    }
    public boolean sendPasswordResetOtpEmail(String toEmail, String fullName, String otpCode) {
        if (toEmail == null || toEmail.isBlank() || !toEmail.contains("@")) {
            log.warn("Bỏ qua email xác thực OTP đặt lại mật khẩu vì địa chỉ email không hợp lệ: {}", toEmail);
            return false;
        }

        try {
            if (mailSender == null) {
                log.info("[EmailService Mock] Gửi mã OTP đặt lại mật khẩu tới '{}' (Tên: {}): Mã OTP: {}", toEmail, fullName, otpCode);
                return true;
            }

            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(senderEmail, "FF T-Shirt");
            helper.setTo(toEmail.trim());
            helper.setSubject("[FF T-Shirt] Mã xác thực đặt lại mật khẩu: " + otpCode);

            String safeName = escapeHtml(fullName != null && !fullName.isBlank() ? fullName : "Quý khách");
            String safeOtp = escapeHtml(otpCode != null ? otpCode : "");

            String html = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; max-width: 580px; margin: 20px auto; background-color: #ffffff; border: 1px solid #e8e4de; border-radius: 16px; padding: 36px 32px; box-shadow: 0 4px 18px rgba(0,0,0,0.04); color: #333333; line-height: 1.6;">
                    <div style="text-align: center; margin-bottom: 24px;">
                        <h2 style="color: #4a3427; margin: 0 0 6px 0; font-size: 24px; font-weight: 700;">FF T-Shirt</h2>
                        <p style="color: #7b5943; margin: 0; font-size: 15px; font-weight: 600;">Yêu cầu cấp lại mật khẩu</p>
                    </div>

                    <p style="margin: 0 0 14px 0; font-size: 15px;">Xin chào <strong>%s</strong>,</p>
                    <p style="margin: 0 0 16px 0; font-size: 14px; color: #555555; line-height: 1.6;">
                        Chúng tôi nhận được yêu cầu cấp lại mật khẩu cho tài khoản thành viên của bạn tại <strong>FF T-Shirt Store</strong>. 
                        Dưới đây là mã xác thực (OTP) 6 số để tạo mật khẩu mới:
                    </p>

                    <div style="text-align: center; margin: 28px 0; background-color: #fdf8f4; border: 2px dashed #7b5943; border-radius: 12px; padding: 20px;">
                        <span style="font-size: 34px; font-weight: 800; letter-spacing: 8px; color: #7b5943; font-family: 'Courier New', monospace;">%s</span>
                        <p style="margin: 8px 0 0 0; font-size: 13px; color: #888;">Mã xác thực có hiệu lực trong vòng <strong>10 phút</strong></p>
                    </div>

                    <p style="margin: 0 0 12px 0; font-size: 13px; color: #666666; line-height: 1.6;">
                        ⚠️ <strong>Lưu ý bảo mật:</strong> Tuyệt đối không chia sẻ mã này cho bất kỳ ai. Nếu bạn không gửi yêu cầu này, vui lòng bỏ qua email và mật khẩu của bạn vẫn an toàn.
                    </p>

                    <hr style="border: none; border-top: 1px solid #eee; margin: 24px 0;" />
                    <p style="margin: 0; font-size: 12px; color: #999999; text-align: center;">
                        Trân trọng cảm ơn quý khách đã đồng hành cùng FF T-Shirt.
                    </p>
                </div>
            """.formatted(safeName, safeOtp);

            helper.setText(html, true);
            mailSender.send(message);
            log.info("Đã gửi email mã xác thực OTP đặt lại mật khẩu thành công tới {}", toEmail);
            return true;
        } catch (Exception e) {
            log.error("Không thể gửi email mã xác thực OTP đặt lại mật khẩu tới {}: {}", toEmail, e.getMessage(), e);
            return false;
        }
    }
}
