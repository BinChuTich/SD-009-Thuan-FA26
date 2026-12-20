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

        ensureTrangThaiAllowsUpcoming("phieu_giam_gia", "CK_pgg_trang_thai");
        ensureTrangThaiAllowsUpcoming("dot_giam_gia", "CK_dot_giam_gia_trang_thai");
    }

    private void ensureTrangThaiAllowsUpcoming(String tableName, String constraintName) {
        String sql = """
            IF OBJECT_ID('dbo.%s', 'U') IS NOT NULL
            BEGIN
                DECLARE @cname SYSNAME;
                DECLARE @dropSql NVARCHAR(MAX);
                WHILE 1 = 1
                BEGIN
                    SET @cname = NULL;
                    SELECT TOP 1 @cname = cc.name
                    FROM sys.check_constraints cc
                    INNER JOIN sys.columns c
                        ON cc.parent_object_id = c.object_id
                       AND cc.parent_column_id = c.column_id
                    WHERE cc.parent_object_id = OBJECT_ID('dbo.%s')
                      AND c.name = 'trang_thai'
                      AND cc.definition NOT LIKE '%%2%%';

                    IF @cname IS NULL
                        BREAK;

                    SET @dropSql = N'ALTER TABLE dbo.%s DROP CONSTRAINT ' + QUOTENAME(@cname);
                    EXEC sp_executesql @dropSql;
                END

                IF NOT EXISTS (
                    SELECT 1
                    FROM sys.check_constraints cc
                    INNER JOIN sys.columns c
                        ON cc.parent_object_id = c.object_id
                       AND cc.parent_column_id = c.column_id
                    WHERE cc.parent_object_id = OBJECT_ID('dbo.%s')
                      AND c.name = 'trang_thai'
                      AND cc.definition LIKE '%%2%%'
                )
                BEGIN
                    DECLARE @addSql NVARCHAR(MAX) = N'ALTER TABLE dbo.%s ADD CONSTRAINT %s CHECK (trang_thai IN (0, 1, 2))';
                    EXEC sp_executesql @addSql;
                END
            END
            """.formatted(tableName, tableName, tableName, tableName, tableName, constraintName);
        jdbcTemplate.execute(sql);
    }
}
