package com.example.sd009thuan.security;

import com.example.sd009thuan.entity.HoaDon;
import com.example.sd009thuan.repository.HoaDonRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Kiểm tra quyền cho mọi request /api/**.
 *
 * Toàn bộ quy tắc phân quyền nằm trong {@link #RULES}: quy tắc đầu tiên khớp (method + đường dẫn) sẽ được áp dụng.
 * API không khớp quy tắc nào mặc định chỉ cho nhân viên/quản trị viên (STAFF) — thêm API mới mà quên khai báo
 * thì sẽ bị khóa chứ không bị lộ.
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    enum Access {
        /** Ai cũng gọi được, kể cả chưa đăng nhập. */
        PUBLIC,
        /** Chỉ khách hàng đã đăng nhập. */
        CUSTOMER,
        /** Nhân viên/quản trị, hoặc chính khách hàng có id = {id} trên đường dẫn. */
        CUSTOMER_SELF_OR_STAFF,
        /** Nhân viên/quản trị, hoặc khách hàng sở hữu hóa đơn có id = {id} trên đường dẫn. */
        ORDER_OWNER_OR_STAFF,
        /** Nhân viên bán hàng hoặc quản trị viên. */
        STAFF,
        /** Chỉ quản trị viên (vai trò ADMIN hoặc QL). */
        ADMIN
    }

    private record Rule(Set<String> methods, String pattern, Access access) {
        boolean matches(String method, String path, AntPathMatcher matcher) {
            return (methods == null || methods.contains(method)) && matcher.match(pattern, path);
        }
    }

    private static final Set<String> GET = Set.of("GET");
    private static final Set<String> POST = Set.of("POST");
    private static final Set<String> PUT = Set.of("PUT");
    private static final Set<String> WRITE = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> ANY = null;

    private static Rule rule(Set<String> methods, String pattern, Access access) {
        return new Rule(methods, pattern, access);
    }

    private static final String ID = "{id:\\d+}";

    private static final List<Rule> RULES = List.of(
            // ===== Nhân viên =====
            rule(POST, "/api/nhan-vien/login", Access.PUBLIC),
            rule(POST, "/api/nhan-vien/forgot-password", Access.PUBLIC),
            rule(ANY, "/api/nhan-vien/export-excel", Access.ADMIN),
            rule(ANY, "/api/nhan-vien/export", Access.ADMIN),
            rule(ANY, "/api/nhan-vien/excel-template", Access.ADMIN),
            rule(GET, "/api/nhan-vien/**", Access.STAFF),
            rule(GET, "/api/nhan-vien", Access.STAFF),
            rule(WRITE, "/api/nhan-vien/**", Access.ADMIN),
            rule(WRITE, "/api/nhan-vien", Access.ADMIN),

            // ===== Thống kê, ca làm việc, lịch làm việc =====
            rule(ANY, "/api/thong-ke/**", Access.ADMIN),
            rule(GET, "/api/ca-lam-viec/**", Access.STAFF),
            rule(GET, "/api/ca-lam-viec", Access.STAFF),
            rule(WRITE, "/api/ca-lam-viec/**", Access.ADMIN),
            rule(WRITE, "/api/ca-lam-viec", Access.ADMIN),
            rule(GET, "/api/lich-lam-viec/**", Access.STAFF),
            rule(WRITE, "/api/lich-lam-viec/**", Access.ADMIN),
            rule(WRITE, "/api/lich-lam-viec", Access.ADMIN),

            // ===== Khách hàng =====
            rule(POST, "/api/khach-hang", Access.PUBLIC), // đăng ký tài khoản (và nhân viên tạo khách tại quầy)
            rule(GET, "/api/khach-hang/check-email", Access.PUBLIC),
            rule(GET, "/api/khach-hang/check-phone", Access.PUBLIC),
            rule(POST, "/api/khach-hang/gui-otp", Access.PUBLIC),
            rule(POST, "/api/khach-hang/send-otp", Access.PUBLIC),
            rule(POST, "/api/khach-hang/quen-mat-khau/**", Access.PUBLIC),
            rule(POST, "/api/khach-hang/forgot-password/**", Access.PUBLIC),
            rule(POST, "/api/khach-hang/xac-thuc-otp", Access.PUBLIC),
            rule(POST, "/api/khach-hang/verify-otp", Access.PUBLIC),
            rule(POST, "/api/khach-hang/dang-nhap", Access.PUBLIC),
            rule(POST, "/api/khach-hang/login", Access.PUBLIC),
            rule(POST, "/api/khach-hang/dang-nhap-google", Access.PUBLIC),
            rule(POST, "/api/khach-hang/login-google", Access.PUBLIC),
            rule(ANY, "/api/khach-hang/" + ID + "/toggle-status", Access.STAFF),
            rule(Set.of("DELETE"), "/api/khach-hang/" + ID, Access.STAFF),
            rule(Set.of("GET", "PUT"), "/api/khach-hang/" + ID, Access.CUSTOMER_SELF_OR_STAFF),
            rule(ANY, "/api/khach-hang/" + ID + "/dia-chi", Access.CUSTOMER_SELF_OR_STAFF),
            rule(ANY, "/api/khach-hang/" + ID + "/dia-chi/**", Access.CUSTOMER_SELF_OR_STAFF),

            // ===== Sản phẩm, thuộc tính, giảm giá: khách xem được, chỉ quản trị viên sửa =====
            rule(GET, "/api/san-pham/export-excel", Access.STAFF),
            rule(GET, "/api/san-pham/excel-template", Access.STAFF),
            rule(GET, "/api/san-pham/next-code", Access.STAFF),
            rule(GET, "/api/san-pham/check-duplicate", Access.STAFF),
            rule(GET, "/api/san-pham", Access.PUBLIC),
            rule(GET, "/api/san-pham/**", Access.PUBLIC),
            rule(WRITE, "/api/san-pham/**", Access.ADMIN),
            rule(WRITE, "/api/san-pham", Access.ADMIN),
            rule(GET, "/api/chi-tiet-san-pham/export-excel", Access.STAFF),
            rule(GET, "/api/chi-tiet-san-pham/**", Access.PUBLIC),
            rule(WRITE, "/api/chi-tiet-san-pham/**", Access.ADMIN),
            rule(WRITE, "/api/chi-tiet-san-pham", Access.ADMIN),
            rule(GET, "/api/thuoc-tinh/**", Access.PUBLIC),
            rule(GET, "/api/thuoc-tinh", Access.PUBLIC),
            rule(WRITE, "/api/thuoc-tinh/**", Access.ADMIN),
            rule(GET, "/api/dot-giam-gia/**", Access.PUBLIC),
            rule(GET, "/api/dot-giam-gia", Access.PUBLIC),
            rule(WRITE, "/api/dot-giam-gia/**", Access.ADMIN),
            rule(WRITE, "/api/dot-giam-gia", Access.ADMIN),
            rule(GET, "/api/phieu-giam-gia/**", Access.PUBLIC),
            rule(GET, "/api/phieu-giam-gia", Access.PUBLIC),
            rule(WRITE, "/api/phieu-giam-gia/**", Access.ADMIN),
            rule(WRITE, "/api/phieu-giam-gia", Access.ADMIN),

            // ===== Phí ship, GHN =====
            rule(POST, "/api/cau-hinh-phi-ship/preview-fee", Access.PUBLIC),
            rule(POST, "/api/shipping-config/preview-fee", Access.PUBLIC),
            rule(GET, "/api/cau-hinh-phi-ship", Access.PUBLIC),
            rule(GET, "/api/shipping-config", Access.PUBLIC),
            rule(WRITE, "/api/cau-hinh-phi-ship/**", Access.ADMIN),
            rule(WRITE, "/api/cau-hinh-phi-ship", Access.ADMIN),
            rule(WRITE, "/api/shipping-config/**", Access.ADMIN),
            rule(WRITE, "/api/shipping-config", Access.ADMIN),
            rule(ANY, "/api/ghn/create-order", Access.STAFF),
            rule(ANY, "/api/ghn/**", Access.PUBLIC),

            // ===== Hóa đơn =====
            rule(GET, "/api/hoa-don/cua-toi", Access.CUSTOMER),
            rule(GET, "/api/hoa-don/tra-cuu", Access.PUBLIC),
            rule(POST, "/api/hoa-don/dat-hang-online", Access.PUBLIC),
            // Các thao tác của khách theo mã hóa đơn (trang thanh toán, tra cứu đơn, đơn hàng của tôi)
            rule(GET, "/api/hoa-don/code/{ma}", Access.PUBLIC),
            rule(GET, "/api/hoa-don/code/{ma}/chi-tiet", Access.PUBLIC),
            rule(GET, "/api/hoa-don/code/{ma}/lich-su", Access.PUBLIC),
            rule(GET, "/api/hoa-don/code/{ma}/thanh-toan", Access.PUBLIC),
            rule(POST, "/api/hoa-don/code/{ma}/cancel-expired-vnpay", Access.PUBLIC),
            rule(POST, "/api/hoa-don/code/{ma}/send-email", Access.PUBLIC),
            rule(PUT, "/api/hoa-don/code/{ma}/doi-phuong-thuc-thanh-toan", Access.PUBLIC),
            rule(PUT, "/api/hoa-don/code/{ma}/khach-sua-thong-tin", Access.PUBLIC),
            // Các thao tác của khách theo id hóa đơn: chỉ chủ đơn hoặc nhân viên
            rule(GET, "/api/hoa-don/" + ID + "/chi-tiet", Access.ORDER_OWNER_OR_STAFF),
            rule(PUT, "/api/hoa-don/" + ID + "/khach-sua-thong-tin", Access.ORDER_OWNER_OR_STAFF),
            rule(PUT, "/api/hoa-don/" + ID + "/trang-thai", Access.ORDER_OWNER_OR_STAFF),
            rule(ANY, "/api/hoa-don/**", Access.STAFF),
            rule(ANY, "/api/hoa-don", Access.STAFF),

            // ===== Thanh toán =====
            rule(ANY, "/api/payment/confirm-transfer", Access.STAFF),
            rule(ANY, "/api/payment/simulate-transfer", Access.STAFF),
            rule(ANY, "/api/payment/reset-status/**", Access.STAFF),
            rule(ANY, "/api/payment/**", Access.PUBLIC), // transfer-info, check-status, demo, VNPay return/IPN, webhook (có API key riêng)
            rule(ANY, "/api/vnpay/**", Access.PUBLIC),
            rule(ANY, "/api/momo/**", Access.PUBLIC),

            // ===== Chat: khách chat theo id cuộc hội thoại, nhân viên quản lý danh sách =====
            rule(GET, "/api/chat/cuoc-hoi-thoai", Access.STAFF),
            rule(GET, "/api/chat/thong-bao-admin", Access.STAFF),
            rule(PUT, "/api/chat/cuoc-hoi-thoai/{id}/dong", Access.STAFF),
            rule(PUT, "/api/chat/cuoc-hoi-thoai/{id}/tiep-nhan", Access.STAFF),
            rule(PUT, "/api/chat/cuoc-hoi-thoai/{id}/danh-gia/da-xu-ly", Access.STAFF),
            rule(Set.of("DELETE"), "/api/chat/**", Access.STAFF),
            rule(ANY, "/api/chat/**", Access.PUBLIC),

            // ===== Tiện ích công khai =====
            rule(ANY, "/api/ai-chat/**", Access.PUBLIC),
            rule(ANY, "/api/lien-he/**", Access.PUBLIC),
            rule(ANY, "/api/pos-sync/**", Access.PUBLIC) // điện thoại quét mã theo sessionId, EventSource không gửi được header
    );

    private final AntPathMatcher matcher = new AntPathMatcher();
    private final AuthTokenService tokenService;
    private final HoaDonRepository hoaDonRepository;

    public AuthInterceptor(AuthTokenService tokenService, HoaDonRepository hoaDonRepository) {
        this.tokenService = tokenService;
        this.hoaDonRepository = hoaDonRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String method = request.getMethod().toUpperCase();
        if ("OPTIONS".equals(method)) return true; // CORS preflight

        String path = request.getRequestURI().substring(request.getContextPath().length());
        AuthUser user = tokenService.verify(readBearerToken(request));
        if (user != null) request.setAttribute(AuthUser.REQUEST_ATTRIBUTE, user);

        Rule rule = RULES.stream().filter(r -> r.matches(method, path, matcher)).findFirst().orElse(null);
        Access access = rule == null ? Access.STAFF : rule.access();

        if (access == Access.PUBLIC) return true;
        if (user == null) {
            return reject(response, HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập để thực hiện thao tác này.");
        }

        boolean allowed = switch (access) {
            case CUSTOMER -> user.isCustomer();
            case STAFF -> user.isStaff();
            case ADMIN -> user.isAdmin();
            case CUSTOMER_SELF_OR_STAFF -> user.isStaff()
                    || (user.isCustomer() && user.id().equals(pathId(rule, path)));
            case ORDER_OWNER_OR_STAFF -> user.isStaff()
                    || (user.isCustomer() && customerOwnsOrder(user.id(), pathId(rule, path)));
            case PUBLIC -> true;
        };
        if (!allowed) {
            return reject(response, HttpStatus.FORBIDDEN, "Tài khoản của bạn không có quyền thực hiện thao tác này.");
        }
        return true;
    }

    private String readBearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) return null;
        return header.substring(7).trim();
    }

    private Long pathId(Rule rule, String path) {
        // Chỉ lấy phần đường dẫn trước "/**" để đọc biến {id}
        String pattern = rule.pattern().endsWith("/**")
                ? rule.pattern().substring(0, rule.pattern().length() - 3)
                : rule.pattern();
        String prefixPath = path;
        if (!matcher.match(pattern, prefixPath)) {
            int segments = pattern.split("/").length;
            String[] parts = path.split("/");
            if (parts.length < segments) return null;
            prefixPath = String.join("/", java.util.Arrays.copyOf(parts, segments));
        }
        Map<String, String> vars = matcher.extractUriTemplateVariables(pattern, prefixPath);
        try {
            return Long.valueOf(vars.get("id"));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean customerOwnsOrder(Long customerId, Long orderId) {
        if (orderId == null) return false;
        Optional<HoaDon> order = hoaDonRepository.findById(orderId);
        return order.map(HoaDon::getIdKhachHang)
                .map(kh -> customerId.equals(kh.getId()))
                .orElse(false);
    }

    private boolean reject(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"success\":false,\"status\":" + status.value()
                + ",\"message\":\"" + message.replace("\"", "\\\"") + "\"}");
        return false;
    }
}
