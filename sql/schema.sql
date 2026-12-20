-- ================================================================
-- 家庭全屋库存管理系统 - 数据库建表脚本
-- @author 池老师
-- 版本: v1.1（技术路线对齐：H2 + Flyway + jOOQ）
-- 目标数据库: H2 2.x（MODE=PostgreSQL，兼容本脚本中的 PostgreSQL 语法）
-- 说明: 本脚本为基线参考；工程实际迁移脚本见
--       backend/inventory-service/src/main/resources/db/migration/V1__schema.sql。
-- 日期: 2026-12-16
-- ================================================================

-- ---------------------------------------------------------------
-- 1. 位置表（五级编码树，自关联）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS location (
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL UNIQUE,
    name        VARCHAR(64)  NOT NULL,
    level       VARCHAR(1)   NOT NULL CHECK (level IN ('H', 'R', 'Z', 'C', 'S')),
    parent_id   BIGINT       REFERENCES location(id),
    sort_order  INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE location IS '五级位置表：房屋H/房间R/区域Z/容器C/格位S';
COMMENT ON COLUMN location.code IS '稳定编码，删除后不回收不重用';

-- ---------------------------------------------------------------
-- 2. 分类字典
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS category (
    id             BIGSERIAL PRIMARY KEY,
    name           VARCHAR(32) NOT NULL UNIQUE,
    default_years  INTEGER     NOT NULL DEFAULT 5,
    icon           VARCHAR(32)
);

COMMENT ON COLUMN category.default_years IS '默认折旧年限，0表示不参与折旧';

-- ---------------------------------------------------------------
-- 3. 标签表
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tag (
    id    BIGSERIAL PRIMARY KEY,
    name  VARCHAR(32) NOT NULL UNIQUE
);

-- ---------------------------------------------------------------
-- 4. 物品台账（核心主表）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS item (
    id             BIGSERIAL PRIMARY KEY,
    name           VARCHAR(128)  NOT NULL,
    category_id    BIGINT        NOT NULL REFERENCES category(id),
    brand          VARCHAR(64),
    model          VARCHAR(64),
    qty            NUMERIC(10,1) NOT NULL DEFAULT 0 CHECK (qty >= 0),
    unit           VARCHAR(16)   NOT NULL,
    location_code  VARCHAR(32)   NOT NULL REFERENCES location(code),
    price          NUMERIC(12,2),
    purchase_date  DATE,
    expiry_date    DATE,
    warranty_date  DATE,
    use_years      INTEGER,
    low_stock      NUMERIC(10,1),
    target_stock   NUMERIC(10,1),
    barcode        VARCHAR(64),
    photo_path     VARCHAR(256),
    note           TEXT,
    status         VARCHAR(16)   NOT NULL DEFAULT 'active'
                   CHECK (status IN ('active', 'archived', 'deleted')),
    created_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_expiry_after_purchase
        CHECK (purchase_date IS NULL OR expiry_date IS NULL OR expiry_date >= purchase_date)
);

COMMENT ON TABLE item IS '物品台账：全系统唯一事实源';
COMMENT ON COLUMN item.location_code IS '关联 location.code，五级位置编码';
COMMENT ON COLUMN item.low_stock IS '安全库存阈值，为空不参与补货计算';
COMMENT ON COLUMN item.target_stock IS '目标库存，为空时取 low_stock × 2';

-- ---------------------------------------------------------------
-- 5. 物品标签关联表（多对多）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS item_tag (
    item_id  BIGINT NOT NULL REFERENCES item(id) ON DELETE CASCADE,
    tag_id   BIGINT NOT NULL REFERENCES tag(id)  ON DELETE CASCADE,
    PRIMARY KEY (item_id, tag_id)
);

-- ---------------------------------------------------------------
-- 6. 库存流水（只读，记录一切数量变动）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS stock_txn (
    id          BIGSERIAL PRIMARY KEY,
    item_id     BIGINT        NOT NULL REFERENCES item(id),
    txn_type    VARCHAR(16)   NOT NULL
                CHECK (txn_type IN ('in', 'out', 'scrap', 'return', 'loan_out')),
    qty_delta   NUMERIC(10,1) NOT NULL,
    qty_after   NUMERIC(10,1) NOT NULL,
    ref_id      BIGINT,
    note        VARCHAR(256),
    created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE stock_txn IS '库存流水：仅允许INSERT，禁止UPDATE/DELETE';
COMMENT ON COLUMN stock_txn.qty_after IS '变动后库存，用于每日对账';

-- ---------------------------------------------------------------
-- 7. 变更流水（只读，字段级修改记录）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS change_log (
    id          BIGSERIAL PRIMARY KEY,
    item_id     BIGINT      NOT NULL REFERENCES item(id),
    field       VARCHAR(32) NOT NULL,
    old_value   TEXT,
    new_value   TEXT,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE change_log IS '字段级变更流水：仅允许INSERT';

-- ---------------------------------------------------------------
-- 8. 借出记录（同一物品同时仅一条未归还）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS loan_record (
    id           BIGSERIAL PRIMARY KEY,
    item_id      BIGINT       NOT NULL REFERENCES item(id),
    borrower     VARCHAR(64)  NOT NULL,
    borrow_date  DATE         NOT NULL,
    due_date     DATE         NOT NULL,
    return_date  DATE,
    note         VARCHAR(256),
    CONSTRAINT chk_due_after_borrow CHECK (due_date >= borrow_date)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_loan_active
    ON loan_record(item_id) WHERE return_date IS NULL;

COMMENT ON INDEX uk_loan_active IS '保证同一物品同时只有一条未归还借出记录';

-- ---------------------------------------------------------------
-- 9. 提醒记录
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS reminder (
    id          BIGSERIAL PRIMARY KEY,
    item_id     BIGINT      NOT NULL REFERENCES item(id),
    type        VARCHAR(16) NOT NULL
                CHECK (type IN ('expiry', 'low_stock', 'warranty', 'loan_overdue', 'predicted_restock')),
    level       VARCHAR(16) NOT NULL CHECK (level IN ('urgent', 'warn', 'info')),
    due_date    DATE,
    status      VARCHAR(16) NOT NULL DEFAULT 'pending'
                CHECK (status IN ('pending', 'handled', 'ignored')),
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at  TIMESTAMP
);

-- ---------------------------------------------------------------
-- 10. 本地条码库（离线可用，不依赖外部服务）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS barcode (
    barcode       VARCHAR(64) PRIMARY KEY,
    name          VARCHAR(128) NOT NULL,
    brand         VARCHAR(64),
    category_id   BIGINT REFERENCES category(id),
    default_unit  VARCHAR(16)
);

-- ---------------------------------------------------------------
-- 11. 系统配置（一切口径参数集中于此）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS app_config (
    "key"          VARCHAR(64) PRIMARY KEY,
    "value"        VARCHAR(128) NOT NULL,
    description    VARCHAR(256)
);

-- ---------------------------------------------------------------
-- 12. 消耗画像（派生缓存，可由 stock_txn 全量重建）
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS consumption_profile (
    item_id               BIGINT PRIMARY KEY REFERENCES item(id),
    sample_count          INTEGER       NOT NULL DEFAULT 0,
    total_consumed        NUMERIC(10,1) NOT NULL DEFAULT 0,
    window_days           INTEGER       NOT NULL DEFAULT 0,
    daily_rate            NUMERIC(10,3) NOT NULL DEFAULT 0,
    days_left             INTEGER,
    predicted_empty_date  DATE,
    alert_days            INTEGER,
    status                VARCHAR(16)   NOT NULL DEFAULT 'insufficient'
                          CHECK (status IN ('normal', 'predicted', 'insufficient', 'idle')),
    reason                VARCHAR(64),
    computed_at           TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

COMMENT ON TABLE consumption_profile IS '消耗画像：速率/耗尽日缓存，由出库流水每日重算';
COMMENT ON COLUMN consumption_profile.daily_rate IS '消耗速率 R = total_consumed / window_days';
COMMENT ON COLUMN consumption_profile.status IS 'normal未触发/predicted待采购/insufficient样本不足/idle长期无出库';

-- ---------------------------------------------------------------
-- 索引
-- ---------------------------------------------------------------
CREATE INDEX IF NOT EXISTS idx_item_name       ON item(name);
CREATE INDEX IF NOT EXISTS idx_item_category   ON item(category_id);
CREATE INDEX IF NOT EXISTS idx_item_location   ON item(location_code);
CREATE INDEX IF NOT EXISTS idx_item_expiry     ON item(expiry_date);
CREATE INDEX IF NOT EXISTS idx_item_status     ON item(status);
CREATE INDEX IF NOT EXISTS idx_item_barcode    ON item(barcode);
CREATE INDEX IF NOT EXISTS idx_txn_item        ON stock_txn(item_id);
CREATE INDEX IF NOT EXISTS idx_txn_created     ON stock_txn(created_at);
CREATE INDEX IF NOT EXISTS idx_change_item     ON change_log(item_id);
CREATE INDEX IF NOT EXISTS idx_loan_item       ON loan_record(item_id);
CREATE INDEX IF NOT EXISTS idx_reminder_item   ON reminder(item_id);
CREATE INDEX IF NOT EXISTS idx_reminder_ts     ON reminder(type, status);
CREATE INDEX IF NOT EXISTS idx_location_parent ON location(parent_id);
CREATE INDEX IF NOT EXISTS idx_location_level  ON location(level);
CREATE INDEX IF NOT EXISTS idx_profile_status   ON consumption_profile(status);
CREATE INDEX IF NOT EXISTS idx_profile_empty    ON consumption_profile(predicted_empty_date);

-- ---------------------------------------------------------------
-- 预置数据：分类字典
-- ---------------------------------------------------------------
INSERT INTO category (name, default_years) VALUES
    ('数码产品', 3),
    ('家用电器', 8),
    ('家具',     10),
    ('衣物箱包', 5),
    ('图书音像', 20),
    ('食品',     0),
    ('日化',     0),
    ('药品',     0),
    ('其他',     5)
ON CONFLICT (name) DO NOTHING;

-- ---------------------------------------------------------------
-- 预置数据：系统配置（默认值与 PRD FR-I 一致）
-- ---------------------------------------------------------------
INSERT INTO app_config ("key", "value", description) VALUES
    ('expiry_warn_days',     '30',  '临期阈值（天）'),
    ('expiry_urgent_days',   '7',   '紧急阈值（天）'),
    ('warranty_alert_days',  '30',  '保修提前提醒天数'),
    ('residual_rate',        '0.05','残值率'),
    ('qty_decimal_places',   '1',   '数量小数位'),
    ('currency',             '¥',   '货币符号'),
    ('date_format',          'YYYY-MM-DD', '日期格式'),
    ('consumption_window_days','90', '消耗速率统计窗口 W（天）'),
    ('consumption_alert_days','7',  '预测采购提醒提前量 L（天，单品可覆盖）'),
    ('consumption_min_samples','3', '生成预测所需最小出库样本数'),
    ('scan_interval_days',  '1',   '巡检周期 T_scan（天），须 ≤ consumption_alert_days / 2'),
    ('scan_time',           '08:00','每日定时巡检时刻（24 小时制）'),
    ('last_scan_date',      '',    '上次成功全量巡检日期，运行时写入，用于启动补算与幂等'),
    ('notify_quiet_hours',   '22:00-08:00', '通知免打扰时段')
ON CONFLICT ("key") DO NOTHING;

-- ================================================================
-- 统一计算视图：临期状态 / 库存状态 / 补货建议量 / 当前估值
-- 所有上层应用读取本视图，保证计算口径唯一
-- ================================================================
CREATE OR REPLACE VIEW v_item_snapshot AS
SELECT
    i.id,
    i.name,
    i.category_id,
    c.name                          AS category_name,
    i.qty,
    i.unit,
    i.location_code,
    i.price,
    i.purchase_date,
    i.expiry_date,
    i.warranty_date,
    i.status,

    (i.expiry_date - CURRENT_DATE)  AS days_left,

    CASE
        WHEN i.expiry_date IS NULL THEN 'untracked'
        WHEN i.expiry_date < CURRENT_DATE THEN 'expired'
        WHEN i.expiry_date <= CURRENT_DATE +
             (SELECT "value"::int FROM app_config WHERE "key" = 'expiry_urgent_days') THEN 'urgent'
        WHEN i.expiry_date <= CURRENT_DATE +
             (SELECT "value"::int FROM app_config WHERE "key" = 'expiry_warn_days') THEN 'warn'
        ELSE 'normal'
    END                             AS expiry_status,

    CASE
        WHEN i.low_stock IS NULL THEN 'untracked'
        WHEN i.qty <= i.low_stock THEN 'low'
        ELSE 'normal'
    END                             AS stock_status,

    CASE
        WHEN i.low_stock IS NULL THEN NULL
        ELSE GREATEST(0, COALESCE(i.target_stock, i.low_stock * 2) - i.qty)
    END                             AS suggested_qty,

    CASE
        WHEN i.price IS NULL OR i.purchase_date IS NULL THEN NULL
        ELSE GREATEST(
            i.price * (SELECT "value"::numeric FROM app_config WHERE "key" = 'residual_rate'),
            i.price * (
                1 - (SELECT "value"::numeric FROM app_config WHERE "key" = 'residual_rate')
                  * EXTRACT(YEAR FROM AGE(CURRENT_DATE, i.purchase_date))
                  / NULLIF(COALESCE(i.use_years, c.default_years), 0)
            )
        )
    END                             AS current_value,

    CASE
        WHEN i.warranty_date IS NULL THEN 'untracked'
        WHEN i.warranty_date <= CURRENT_DATE +
             (SELECT "value"::int FROM app_config WHERE "key" = 'warranty_alert_days') THEN 'due'
        ELSE 'normal'
    END                             AS warranty_status

FROM item i
LEFT JOIN category c ON i.category_id = c.id
WHERE i.status = 'active';

COMMENT ON VIEW v_item_snapshot IS '统一快照视图：临期/库存/补货/折旧口径集中定义，上层只读不改';

-- ================================================================
-- 消耗预测视图：从出库流水实时计算速率与耗尽日
-- 与 consumption_profile 缓存互为校验；上层看板读取本视图
-- ================================================================
CREATE OR REPLACE VIEW v_consumption_forecast AS
WITH win AS (
    SELECT "value"::int AS days FROM app_config WHERE "key" = 'consumption_window_days'
), mini AS (
    SELECT "value"::int AS n FROM app_config WHERE "key" = 'consumption_min_samples'
), lead AS (
    SELECT "value"::int AS d FROM app_config WHERE "key" = 'consumption_alert_days'
), out_stat AS (
    SELECT
        t.item_id,
        COUNT(*)::int                                   AS sample_count,
        SUM(-t.qty_delta)                               AS total_consumed,
        GREATEST(1, LEAST((SELECT days FROM win),
            CURRENT_DATE - MIN(t.created_at::date)))    AS window_days
    FROM stock_txn t
    WHERE t.txn_type = 'out'
      AND t.created_at >= CURRENT_DATE - (SELECT days FROM win)
    GROUP BY t.item_id
)
SELECT
    i.id                                                AS item_id,
    i.name,
    i.qty,
    i.unit,
    i.location_code,
    COALESCE(s.sample_count, 0)                         AS sample_count,
    COALESCE(s.total_consumed, 0)                       AS total_consumed,
    COALESCE(s.window_days, 0)                          AS window_days,
    CASE WHEN s.window_days > 0
         THEN ROUND(s.total_consumed / s.window_days, 3)
         ELSE 0 END                                     AS daily_rate,
    CASE WHEN s.window_days > 0 AND s.total_consumed > 0
         THEN FLOOR(i.qty / (s.total_consumed / s.window_days))::int
         ELSE NULL END                                  AS days_left,
    CASE WHEN s.window_days > 0 AND s.total_consumed > 0
         THEN CURRENT_DATE + FLOOR(i.qty / (s.total_consumed / s.window_days))::int
         ELSE NULL END                                  AS predicted_empty_date,
    GREATEST(0, COALESCE(i.target_stock, i.low_stock * 2) - i.qty) AS suggested_qty,
    CASE
        WHEN COALESCE(s.total_consumed, 0) = 0 THEN 'idle'
        WHEN s.sample_count < (SELECT n FROM mini) THEN 'insufficient'
        WHEN FLOOR(i.qty / (s.total_consumed / s.window_days))::int
             <= COALESCE(NULLIF(p.alert_days, 0), (SELECT d FROM lead)) THEN 'predicted'
        ELSE 'normal'
    END                                                 AS forecast_status
FROM item i
LEFT JOIN out_stat s ON s.item_id = i.id
LEFT JOIN consumption_profile p ON p.item_id = i.id
WHERE i.status = 'active';

COMMENT ON VIEW v_consumption_forecast IS '消耗预测视图：速率/剩余天数/耗尽日/建议补货量实时计算，口径对齐 FR-J';

-- ================================================================
-- 池老师出品
-- ================================================================

-- ================================================================
-- 时态扩展（双时间）基线说明
-- 实际执行以 Flyway 迁移 V3__temporal.sql 为准（含 stock_txn.biz_date 回填、
-- item_history / location_history / app_config_history 版本表及基线版本、
-- consumption_snapshot 每日预测快照表）；本文件为 V1 基线脚本，不重复维护时态 DDL，
-- 详见 docs/DATABASE.md 第 9 节。
-- ================================================================
