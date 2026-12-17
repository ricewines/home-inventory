-- ================================================================
-- V2__seed.sql - 幂等种子数据
-- 分类字典 / 系统配置 / 演示账号 / 位置树 / 演示物品与流水
-- 演示账号：admin/123456、池老师/8888（明文占位，启动时由 DataInitializer 升级为 BCrypt）
-- ================================================================

-- 1. 分类字典
MERGE INTO category (id, name, default_years, icon) KEY(name) VALUES
    (1, '数码产品', 3,  'phone'),
    (2, '家用电器', 8,  'fridge'),
    (3, '家具',     10, 'chair'),
    (4, '衣物箱包', 5,  'shirt'),
    (5, '图书音像', 20, 'book'),
    (6, '食品',     0,  'food'),
    (7, '日化',     0,  'soap'),
    (8, '其他',     5,  'box');

-- 2. 系统配置（默认值与 PRD FR-I 一致）
MERGE INTO app_config ("key", "value", description) KEY("key") VALUES
    ('expiry_warn_days',         '30',          '临期阈值（天）'),
    ('expiry_urgent_days',       '7',           '紧急阈值（天）'),
    ('warranty_alert_days',      '30',          '保修提前提醒天数'),
    ('residual_rate',            '0.05',        '残值率'),
    ('qty_decimal_places',       '1',           '数量小数位'),
    ('currency',                 '¥',           '货币符号'),
    ('date_format',              'YYYY-MM-DD',  '日期格式'),
    ('consumption_window_days',  '90',          '消耗速率统计窗口 W（天）'),
    ('consumption_alert_days',   '7',           '预测采购提醒提前量 L（天）'),
    ('consumption_min_samples',  '3',           '生成预测所需最小出库样本数'),
    ('scan_interval_days',       '1',           '巡检周期 T_scan（天）'),
    ('scan_time',                '08:00',       '每日定时巡检时刻'),
    ('last_scan_date',           '',            '上次成功全量巡检日期'),
    ('notify_quiet_hours',       '22:00-08:00', '通知免打扰时段');

-- 3. 演示账号（明文占位，应用启动由 DataInitializer 升级为 BCrypt 哈希）
MERGE INTO app_user (id, username, display_name, password_hash, role, status) KEY(username) VALUES
    (1, 'admin', '管理员', '123456', 'admin', 'active'),
    (2, '池老师', '池老师', '8888',   'admin', 'active');

-- 4. 位置树（演示：一套房子）
MERGE INTO location (id, code, name, level, parent_id, sort_order) KEY(code) VALUES
    (1, 'H01',               '我的家',   'H', NULL, 0),
    (2, 'H01.R01',           '客厅',     'R', 1,    0),
    (3, 'H01.R01.Z01',       '电视柜',   'Z', 2,    0),
    (4, 'H01.R01.Z01.C01',   '第一层抽屉','C', 3,   0),
    (5, 'H01.R01.Z01.C01.S01','左格',    'S', 4,    0),
    (6, 'H01.R02',           '厨房',     'R', 1,    1),
    (7, 'H01.R02.Z01',       '吊柜',     'Z', 6,    0),
    (8, 'H01.R02.Z02',       '储物柜',   'Z', 6,    1);

-- 5. 演示物品（覆盖：正常临期、低库存、可预测、未登记效期）
MERGE INTO item (id, name, category_id, qty, unit, location_code, price, purchase_date, expiry_date, low_stock, target_stock, status) KEY(id) VALUES
    (1, '抽纸',       7,  1.0, '提', 'H01.R02.Z02', 25.00, DATE '2026-10-01', NULL,            3.0, 12.0, 'active'),
    (2, '牛奶',       6,  2.0, '盒', 'H01.R02.Z01', 4.50,  DATE '2026-12-01', DATE '2026-12-20', 4.0, 8.0,  'active'),
    (3, '洗衣液',     7,  1.0, '瓶', 'H01.R02.Z02', 35.00, DATE '2026-09-15', NULL,            2.0, 4.0,  'active'),
    (4, 'iPhone 15', 1,  1.0, '台', 'H01.R01.Z01', 5999.00, DATE '2025-01-10', NULL,          NULL, NULL, 'active');

-- 6. 演示库存流水（抽纸近 30 天多次出库：总量 11 / 30 天 ≈ 0.367/天，剩 1 提 → 约 2 天耗尽，命中预测）
INSERT INTO stock_txn (item_id, txn_type, qty_delta, qty_after, note, created_at) VALUES
    (1, 'in',  12.0, 12.0, '初始入库', DATEADD('DAY', -60, CURRENT_TIMESTAMP)),
    (1, 'out', -1.0, 11.0, '领用', DATEADD('DAY', -30, CURRENT_TIMESTAMP)),
    (1, 'out', -2.0,  9.0, '领用', DATEADD('DAY', -20, CURRENT_TIMESTAMP)),
    (1, 'out', -1.0,  8.0, '领用', DATEADD('DAY', -10, CURRENT_TIMESTAMP)),
    (1, 'out', -7.0,  1.0, '领用', DATEADD('DAY', -2,  CURRENT_TIMESTAMP)),
    (2, 'in',   8.0,  8.0, '初始入库', DATEADD('DAY', -20, CURRENT_TIMESTAMP)),
    (2, 'out', -6.0,  2.0, '领用', DATEADD('DAY', -5,  CURRENT_TIMESTAMP)),
    (3, 'in',   4.0,  4.0, '初始入库', DATEADD('DAY', -90, CURRENT_TIMESTAMP)),
    (3, 'out', -3.0,  1.0, '领用', DATEADD('DAY', -45, CURRENT_TIMESTAMP)),
    (4, 'in',   1.0,  1.0, '购入', DATEADD('DAY', -300, CURRENT_TIMESTAMP));

-- 7. 自增序列重置：种子使用显式 ID 插入，需将各表 identity 起点推到已用 ID 之后
ALTER TABLE category   ALTER COLUMN id RESTART WITH 100;
ALTER TABLE app_user   ALTER COLUMN id RESTART WITH 100;
ALTER TABLE location   ALTER COLUMN id RESTART WITH 100;
ALTER TABLE item       ALTER COLUMN id RESTART WITH 100;
ALTER TABLE stock_txn  ALTER COLUMN id RESTART WITH 100;

-- ================================================================
-- 池老师出品
-- ================================================================
