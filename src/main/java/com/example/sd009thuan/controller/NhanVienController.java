package com.example.sd009thuan.controller;

import com.example.sd009thuan.dto.BulkEmailRequest;
import com.example.sd009thuan.dto.BulkEmailResponse;
import com.example.sd009thuan.dto.ExcelImportResult;
import com.example.sd009thuan.dto.ForgotPasswordRequest;
import com.example.sd009thuan.dto.LoginRequest;
import com.example.sd009thuan.dto.NhanVienRequest;
import com.example.sd009thuan.dto.NhanVienResponse;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import com.example.sd009thuan.security.AuthTokenService;
import com.example.sd009thuan.security.AuthUser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.sd009thuan.entity.VaiTro;
import com.example.sd009thuan.service.ExcelExportService;
import com.example.sd009thuan.service.ExcelImportService;
import com.example.sd009thuan.service.NhanVienService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/nhan-vien")
public class NhanVienController {
    private final NhanVienService service;
    private final ExcelExportService excelExportService;
    private final ExcelImportService excelImportService;
    private final AuthTokenService authTokenService;
    private final ObjectMapper objectMapper;

    public NhanVienController(NhanVienService service, ExcelExportService excelExportService, ExcelImportService excelImportService,
                              AuthTokenService authTokenService, ObjectMapper objectMapper) {
        this.service = service;
        this.excelExportService = excelExportService;
        this.excelImportService = excelImportService;
        this.authTokenService = authTokenService;
        this.objectMapper = objectMapper;
    }

    /**
     * Đăng nhập nhân viên: trả về thông tin nhân viên như cũ, kèm thêm trường "token".
     * Frontend gửi token này trong header "Authorization: Bearer ..." ở các request sau.
     */
    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest req) {
        NhanVienResponse nv = service.login(req);
        Map<String, Object> body = new LinkedHashMap<>(objectMapper.convertValue(nv, new TypeReference<Map<String, Object>>() {}));
        body.put("token", authTokenService.issueStaffToken(nv.id(), staffRole(nv)));
        return ResponseEntity.ok(body);
    }

    /** ADMIN và QL (Quản lý) có toàn quyền như quản trị viên, các vai trò còn lại là nhân viên (NV) — giống frontend. */
    private static String staffRole(NhanVienResponse nv) {
        String code = nv.maVaiTro() == null ? "" : nv.maVaiTro().trim().toUpperCase();
        String name = nv.tenVaiTro() == null ? "" : nv.tenVaiTro().toLowerCase();
        boolean admin = code.equals("ADMIN") || code.equals("QL")
                || name.contains("quản trị") || name.contains("admin") || name.contains("quản lý");
        return admin ? AuthUser.ROLE_ADMIN : AuthUser.ROLE_STAFF;
    }

    /** Id nhân viên đang đăng nhập, lấy từ token (không dùng header X-Current-User-Id do client tự khai). */
    private static Long currentStaffId(HttpServletRequest request) {
        AuthUser user = AuthUser.current(request);
        return user != null && user.isStaff() ? user.id() : null;
    }

    @GetMapping
    public Page<NhanVienResponse> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long idVaiTro,
            @RequestParam(required = false) Integer trangThai,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {
        Sort sort = "asc".equalsIgnoreCase(direction) ? Sort.by(sortBy).ascending() : Sort.by(sortBy).descending();
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), sort);
        return service.search(keyword, idVaiTro, trangThai, pageable);
    }

    @GetMapping("/vai-tro")
    public List<VaiTro> roles() { return service.roles(); }

    @GetMapping("/next-code")
    public ResponseEntity<Map<String, String>> nextCode() {
        return ResponseEntity.ok(Map.of("code", service.nextCode()));
    }

    @GetMapping("/preview-code")
    public ResponseEntity<Map<String, String>> previewCode(@RequestParam(required = false) String name) {
        String code = service.generateEmployeeCode(name != null ? name : "Nhan Vien");
        return ResponseEntity.ok(Map.of("code", code));
    }

    @GetMapping("/check-email")
    public ResponseEntity<Map<String, Boolean>> checkEmail(
            @RequestParam String email,
            @RequestParam(required = false) Long id) {
        boolean exists = service.checkEmailExists(email, id);
        return ResponseEntity.ok(Map.of("exists", exists));
    }

    @GetMapping("/check-phone")
    public ResponseEntity<Map<String, Boolean>> checkPhone(
            @RequestParam String phone,
            @RequestParam(required = false) Long id) {
        boolean exists = service.checkPhoneExists(phone, id);
        return ResponseEntity.ok(Map.of("exists", exists));
    }

    @GetMapping({"/export-excel", "/export"})
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long idVaiTro,
            @RequestParam(required = false) Integer trangThai) {
        byte[] bytes = excelExportService.exportEmployees(service.findAllForExport(keyword, idVaiTro, trangThai));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("danh-sach-nhan-vien.xlsx").build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @PostMapping("/bulk-email")
    public ResponseEntity<BulkEmailResponse> bulkEmail(@RequestBody BulkEmailRequest req) {
        return ResponseEntity.ok(service.sendBulkEmail(req));
    }

    @PostMapping(value = "/import-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ExcelImportResult> importExcel(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(excelImportService.importEmployees(file));
    }

    @GetMapping("/excel-template")
    public ResponseEntity<byte[]> getExcelTemplate() {
        byte[] bytes = excelImportService.generateEmployeeTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("mau-nhap-nhan-vien.xlsx").build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/{id}")
    public NhanVienResponse get(@PathVariable Long id) { return service.get(id); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<NhanVienResponse> createMultipart(
            @RequestPart("data") NhanVienRequest req,
            @RequestPart(value = "file", required = false) MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(req, file));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<NhanVienResponse> createJson(@RequestBody NhanVienRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(req, null));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public NhanVienResponse updateMultipart(
            @PathVariable Long id,
            @RequestPart("data") NhanVienRequest req,
            @RequestPart(value = "file", required = false) MultipartFile file,
            HttpServletRequest request) {
        return service.update(id, req, file, currentStaffId(request));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public NhanVienResponse updateJson(
            @PathVariable Long id,
            @RequestBody NhanVienRequest req,
            HttpServletRequest request) {
        return service.update(id, req, null, currentStaffId(request));
    }

    @PatchMapping("/{id}/toggle-status")
    public ResponseEntity<Void> toggle(
            @PathVariable Long id,
            HttpServletRequest request) {
        service.toggleStatus(id, currentStaffId(request));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            HttpServletRequest request) {
        service.deactivate(id, currentStaffId(request));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, Object>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req) {
        return ResponseEntity.ok(service.forgotPassword(req.email()));
    }
}