package com.example.sd009thuan.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Cấp và kiểm tra token đăng nhập.
 *
 * Token có dạng {@code payload.chuKy}:
 * - payload = base64url("loai|id|vaiTro|hetHan")
 * - chuKy   = base64url(HMAC-SHA256(payload, secret))
 *
 * Client không thể tự sửa id hay vai trò trong token vì sẽ sai chữ ký.
 */
@Service
public class AuthTokenService {

    private static final Logger log = LoggerFactory.getLogger(AuthTokenService.class);
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Duration STAFF_TOKEN_TTL = Duration.ofHours(12);
    private static final Duration CUSTOMER_TOKEN_TTL = Duration.ofDays(7);

    private final byte[] secret;

    public AuthTokenService(@Value("${app.auth.secret:}") String configuredSecret) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            // Không cấu hình secret: sinh ngẫu nhiên mỗi lần chạy. Token cũ sẽ hết hiệu lực khi restart server.
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secret = random;
            log.warn("Chưa cấu hình AUTH_SECRET: dùng secret ngẫu nhiên, người dùng phải đăng nhập lại sau mỗi lần restart server.");
        } else {
            this.secret = configuredSecret.trim().getBytes(StandardCharsets.UTF_8);
        }
    }

    public String issueStaffToken(Long staffId, String role) {
        String normalizedRole = AuthUser.ROLE_ADMIN.equals(role) ? AuthUser.ROLE_ADMIN : AuthUser.ROLE_STAFF;
        return issue(new AuthUser(AuthUser.TYPE_STAFF, staffId, normalizedRole), STAFF_TOKEN_TTL);
    }

    public String issueCustomerToken(Long customerId) {
        return issue(new AuthUser(AuthUser.TYPE_CUSTOMER, customerId, AuthUser.ROLE_CUSTOMER), CUSTOMER_TOKEN_TTL);
    }

    /**
     * Kiểm tra token. Trả về null nếu token sai định dạng, sai chữ ký hoặc đã hết hạn.
     */
    public AuthUser verify(String token) {
        if (token == null || token.isBlank()) return null;
        String[] parts = token.trim().split("\\.");
        if (parts.length != 2) return null;

        byte[] expectedSignature = sign(parts[0]);
        byte[] actualSignature;
        try {
            actualSignature = Base64.getUrlDecoder().decode(parts[1]);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (!MessageDigest.isEqual(expectedSignature, actualSignature)) return null;

        try {
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String[] fields = payload.split("\\|");
            if (fields.length != 4) return null;
            long expiresAt = Long.parseLong(fields[3]);
            if (Instant.now().getEpochSecond() > expiresAt) return null;
            return new AuthUser(fields[0], Long.parseLong(fields[1]), fields[2]);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String issue(AuthUser user, Duration ttl) {
        if (user.id() == null) throw new IllegalArgumentException("Không thể cấp token cho tài khoản không có id");
        long expiresAt = Instant.now().plus(ttl).getEpochSecond();
        String payload = user.type() + "|" + user.id() + "|" + user.role() + "|" + expiresAt;
        String encodedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(sign(encodedPayload));
        return encodedPayload + "." + signature;
    }

    private byte[] sign(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Không thể ký token", e);
        }
    }
}
