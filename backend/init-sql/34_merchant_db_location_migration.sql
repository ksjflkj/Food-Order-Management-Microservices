-- 依赖 init-sql/02_merchant_db.sql；为商家选点补充坐标，不自动推断或回填历史门店位置。
SET NAMES utf8mb4;
USE merchant_db;

SET @column_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
                       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'merchant'
                         AND COLUMN_NAME = 'longitude');
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE merchant_db.merchant ADD COLUMN longitude DECIMAL(10,6) NULL COMMENT ''店铺经度，未设置为NULL''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @column_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
                       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'merchant'
                         AND COLUMN_NAME = 'latitude');
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE merchant_db.merchant ADD COLUMN latitude DECIMAL(9,6) NULL COMMENT ''店铺纬度，未设置为NULL''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @column_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
                       WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'merchant'
                         AND COLUMN_NAME = 'coordinate_system');
SET @sql := IF(@column_exists = 0,
    'ALTER TABLE merchant_db.merchant ADD COLUMN coordinate_system VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT ''坐标系，当前仅支持GCJ-02；未设置为NULL''',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

SET @constraint_exists := (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
                           WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'merchant'
                             AND CONSTRAINT_NAME = 'chk_merchant_location');
SET @sql := IF(@constraint_exists = 0,
    'ALTER TABLE merchant_db.merchant ADD CONSTRAINT chk_merchant_location CHECK (
        (longitude IS NULL AND latitude IS NULL AND coordinate_system IS NULL)
        OR (longitude IS NOT NULL AND latitude IS NOT NULL AND coordinate_system IS NOT NULL
            AND longitude BETWEEN -180 AND 180 AND latitude BETWEEN -90 AND 90
            AND BINARY coordinate_system = BINARY ''GCJ-02''))',
    'SELECT 1');
PREPARE _migration FROM @sql; EXECUTE _migration; DEALLOCATE PREPARE _migration;

-- 幂等：可重复执行；历史店铺仍使用文字地址，禁止用(0,0)代替未设置。
