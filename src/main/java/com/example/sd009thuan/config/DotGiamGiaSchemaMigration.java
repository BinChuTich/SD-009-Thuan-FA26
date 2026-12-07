package com.example.sd009thuan.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Đảm bảo cột mo_ta tồn tại trên bảng dot_giam_gia để lưu ghi chú / mô tả đợt giảm giá.
 */
@Component
public class DotGiamGiaSchemaMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public DotGiamGiaSchemaMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        jdbcTemplate.execute("""
            IF NOT EXISTS (
                SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_NAME = 'dot_giam_gia' AND COLUMN_NAME = 'mo_ta'
            )
                ALTER TABLE dot_giam_gia ADD mo_ta NVARCHAR(MAX) NULL;
            """);
    }
}
