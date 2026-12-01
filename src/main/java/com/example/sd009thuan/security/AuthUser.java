package com.example.sd009thuan.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Người đang gọi API, lấy từ token đã được backend ký (không tin dữ liệu client tự khai).
 *
 * @param type STAFF (nhân viên / quản trị) hoặc CUSTOMER (khách hàng website)
 * @param id   id nhân viên hoặc id khách hàng
 * @param role ADMIN, NV (nhân viên) hoặc KH (khách hàng)
 */
public record AuthUser(String type, Long id, String role) {

    public static final String TYPE_STAFF = "STAFF";
    public static final String TYPE_CUSTOMER = "CUSTOMER";
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_STAFF = "NV";
    public static final String ROLE_CUSTOMER = "KH";

    /** Tên attribute mà AuthInterceptor gắn vào request sau khi xác thực token. */
    public static final String REQUEST_ATTRIBUTE = "authUser";

    public boolean isStaff() {
        return TYPE_STAFF.equals(type);
    }

    public boolean isAdmin() {
        return isStaff() && ROLE_ADMIN.equals(role);
    }

    public boolean isCustomer() {
        return TYPE_CUSTOMER.equals(type);
    }

    /** Lấy người dùng hiện tại của request, hoặc null nếu request không có token hợp lệ. */
    public static AuthUser current(HttpServletRequest request) {
        Object value = request == null ? null : request.getAttribute(REQUEST_ATTRIBUTE);
        return value instanceof AuthUser user ? user : null;
    }
}
