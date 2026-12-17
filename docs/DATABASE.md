# 家庭全屋库存管理系统 — 数据库设计

| 文档属性 | 内容 |
|---|---|
| 文档名称 | 数据库设计说明书 |
| 版本 | v1.0 |
| 作者 | 池老师 |
| 对应 PRD | PRD v1.0 |
| 目标存储 | H2 文件数据库（本地持久化）；Flyway 版本化迁移，jOOQ 类型安全访问 |
| 对应工程 | `backend/inventory-service/src/main/resources/db/migration/` |

> 设计原则：业务层只依赖 Service / Repository 接口，不直接依赖具体存储实现。全部表结构由 Flyway 管理，jOOQ 代码生成保证 SQL 编译期类型安全。

---

## 1. 设计原则

| 编号 | 原则 | 说明 |
|---|---|---|
| DP-01 | 单一事实源 | 物品主数据只在 `item` 表，其余表通过外键引用 |
| DP-02 | 变更可追溯 | 库存与字段变更一律写流水，流水表只读不可改 |
| DP-03 | 软删除优先 | 删除置 `status=deleted`，保留 90 天后物理清除 |
| DP-04 | 编码稳定 | 位置编码删除后不回收、不重用，避免标签错乱 |
| DP-05 | 冗余最小化 | 估值、状态等由公式实时计算，不落库存储结果 |
| DP-06 | 计算口径集中 | 临期、补货、折旧口径只在配置表与代码中定义一次 |

---

## 2. 实体关系图（ER）

```mermaid
erDiagram
    LOCATION ||--o{ LOCATION : "parent_id 自关联"
    LOCATION ||--o{ ITEM : "location_code"
    ITEM ||--o{ STOCK_TXN : "item_id"
    ITEM ||--o{ CHANGE_LOG : "item_id"
    ITEM ||--o{ LOAN_RECORD : "item_id"
    ITEM ||--o{ ITEM_TAG : "item_id"
    TAG ||--o{ ITEM_TAG : "tag_id"
    CATEGORY ||--o{ ITEM : "category_id"
    BARCODE ||--o| ITEM : "barcode"
    ITEM ||--o{ REMINDER : "item_id"

    LOCATION {
        bigint id PK
        varchar code UK
        varchar name
        varchar level
        bigint parent_id FK
    }
    ITEM {
        bigint id PK
        varchar name
        bigint category_id FK
        decimal qty
        varchar unit
        varchar location_code FK
        decimal price
        date purchase_date
        date expiry_date
        date warranty_date
        decimal low_stock
        decimal target_stock
        varchar barcode
        varchar status
    }
    STOCK_TXN {
        bigint id PK
        bigint item_id FK
        varchar txn_type
        decimal qty_delta
        decimal qty_after
    }
    CHANGE_LOG {
        bigint id PK
        bigint item_id FK
        varchar field
        text old_value
        text new_value
    }
    LOAN_RECORD {
        bigint id PK
        bigint item_id FK
        varchar borrower
        date borrow_date
        date due_date
        date return_date
    }
    REMINDER {
        bigint id PK
        bigint item_id FK
        varchar type
        varchar level
        date due_date
        varchar status
    }
```

---

## 3. 表清单

| 序号 | 表名 | 中文名 | 用途 | 是否含流水 |
|---|---|---|---|---|
| 1 | location | 位置表 | 五级位置树与编码 | 否 |
| 2 | category | 分类字典 | 物品分类与默认折旧年限 | 否 |
| 3 | tag | 标签表 | 自定义标签 | 否 |
| 4 | item | 物品台账 | 核心主数据 | 否 |
| 5 | item_tag | 物品标签关联 | 多对多关系 | 否 |
| 6 | stock_txn | 库存流水 | 入库/出库/报废/归还 | 是（只读） |
| 7 | change_log | 变更流水 | 字段级修改记录 | 是（只读） |
| 8 | loan_record | 借出记录 | 借出/归还闭环 | 否 |
| 9 | reminder | 提醒记录 | 临期/低库存/保修/逾期/预测补货快照 | 否 |
| 10 | barcode | 条码库 | 本地条码-商品映射 | 否 |
| 11 | app_config | 系统配置 | 阈值、残值率、消耗预测参数 | 否 |
| 12 | consumption_profile | 消耗画像 | 消耗速率、预计耗尽日缓存 | 否 |
| 13 | app_user | 用户账号 | 登录认证、角色 | 否 |
| 14 | trusted_device | 可信设备 | 设备免登录识别 | 否 |
| 15 | user_feedback | 用户反馈 | 反馈闭环 | 否 |
| 16 | item_history | 物品历史版本 | 系统时间版本轨迹（双时态） | 是（只追加） |
| 17 | location_history | 位置历史版本 | 改名/删除留痕、编码不回收 | 是（只追加） |
| 18 | app_config_history | 配置历史版本 | 阈值/口径调整可追溯 | 是（只追加） |
| 19 | consumption_snapshot | 消耗预测快照 | 每物品每日预测结果留档 | 是（只追加） |

---

## 4. 表结构详解

### 4.1 location 位置表

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK, 自增 | 主键 |
| code | varchar(32) | UK, NOT NULL | 五级编码，如 H01.R03.Z02.C01.S02 |
| name | varchar(64) | NOT NULL | 节点名称，如"吊柜区" |
| level | varchar(1) | NOT NULL | 层级：H/R/Z/C/S |
| parent_id | bigint | FK → location.id, NULL | 父节点，房屋级为 NULL |
| sort_order | int | DEFAULT 0 | 同级排序 |
| created_at | timestamp | NOT NULL | 创建时间 |

索引：`uk_code(code)`、`idx_parent(parent_id)`、`idx_level(level)`

### 4.2 category 分类字典

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK, 自增 | 主键 |
| name | varchar(32) | UK, NOT NULL | 分类名 |
| default_years | int | NOT NULL | 默认折旧年限，见 PRD FR-G |
| icon | varchar(32) | NULL | 图标标识 |

预置数据：数码产品(3)、家用电器(8)、家具(10)、衣物箱包(5)、图书音像(20)、食品(0)、日化(0)、其他(5)。年限为 0 表示不参与折旧计算。

### 4.3 tag 标签表 / 4.4 item_tag 关联表

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| tag.id | bigint | PK | 主键 |
| tag.name | varchar(32) | UK | 标签名 |
| item_tag.item_id | bigint | PK, FK → item.id | 物品 |
| item_tag.tag_id | bigint | PK, FK → tag.id | 标签 |

### 4.5 item 物品台账（核心表）

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK, 自增 | 主键，生成二维码 |
| name | varchar(128) | NOT NULL | 物品名称 |
| category_id | bigint | FK → category.id, NOT NULL | 分类 |
| brand | varchar(64) | NULL | 品牌 |
| model | varchar(64) | NULL | 型号 |
| qty | decimal(10,1) | NOT NULL, ≥ 0 | 数量 |
| unit | varchar(16) | NOT NULL | 单位 |
| location_code | varchar(32) | FK → location.code, NOT NULL | 位置编码 |
| price | decimal(12,2) | NULL | 单价（元） |
| purchase_date | date | NULL | 购买日期 |
| expiry_date | date | NULL | 到期日，驱动临期预警 |
| warranty_date | date | NULL | 保修到期日 |
| use_years | int | NULL | 折旧年限，空则取分类默认值 |
| low_stock | decimal(10,1) | NULL | 安全库存阈值 |
| target_stock | decimal(10,1) | NULL | 目标库存，空则取 low_stock×2 |
| barcode | varchar(64) | NULL | 商品条码 |
| photo_path | varchar(256) | NULL | 本地照片相对路径 |
| note | text | NULL | 备注 |
| status | varchar(16) | NOT NULL, DEFAULT 'active' | active/archived/deleted |
| created_at | timestamp | NOT NULL | 创建时间 |
| updated_at | timestamp | NOT NULL | 更新时间 |

索引：`idx_name(name)`、`idx_category(category_id)`、`idx_location(location_code)`、`idx_expiry(expiry_date)`、`idx_status(status)`、`idx_barcode(barcode)`

约束：`chk_expiry_after_purchase`：当 purchase_date 与 expiry_date 均非空时，expiry_date ≥ purchase_date。

### 4.6 stock_txn 库存流水（只读）

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK, 自增 | 主键 |
| item_id | bigint | FK → item.id, NOT NULL | 物品 |
| txn_type | varchar(16) | NOT NULL | in/out/scrap/return/loan_out |
| qty_delta | decimal(10,1) | NOT NULL | 数量变动，入库为正、出库为负 |
| qty_after | decimal(10,1) | NOT NULL | 变动后库存，用于对账 |
| ref_id | bigint | NULL | 关联单据（借出记录 id 等） |
| note | varchar(256) | NULL | 说明 |
| biz_date | date | NOT NULL | 业务发生日期（业务时间），可回填，不得晚于当天；默认取当天 |
| created_at | timestamp | NOT NULL | 系统记录时间（与 `biz_date` 构成双时态） |

> 写入约束：该表仅允许 INSERT，禁止 UPDATE/DELETE（V2.0 通过数据库权限实现，本地版通过 Repository 不暴露写接口实现）。

### 4.7 change_log 变更流水（只读）

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK | 主键 |
| item_id | bigint | FK → item.id | 物品 |
| field | varchar(32) | NOT NULL | 变更字段名 |
| old_value | text | NULL | 旧值 |
| new_value | text | NULL | 新值 |
| created_at | timestamp | NOT NULL | 变更时间 |

### 4.8 loan_record 借出记录

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK | 主键 |
| item_id | bigint | FK → item.id | 物品 |
| borrower | varchar(64) | NOT NULL | 借用人 |
| borrow_date | date | NOT NULL | 借出日期 |
| due_date | date | NOT NULL | 约定归还日 |
| return_date | date | NULL | 实际归还日，空表示未归还 |
| note | varchar(256) | NULL | 备注 |

约束：同一物品同时仅一条未归还记录（PostgreSQL 可用部分唯一索引 `UNIQUE(item_id) WHERE return_date IS NULL`；H2 迁移脚本由应用层在借出时校验 `return_date IS NULL` 唯一性）。

### 4.9 reminder 提醒记录

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK | 主键 |
| item_id | bigint | FK → item.id | 物品 |
| type | varchar(32) | NOT NULL | expiry/low_stock/warranty/loan_overdue/predicted_restock |
| level | varchar(16) | NOT NULL | urgent/warn/info |
| due_date | date | NULL | 触发依据日期 |
| status | varchar(16) | NOT NULL | pending/handled/ignored |
| created_at | timestamp | NOT NULL | 生成时间 |
| handled_at | timestamp | NULL | 处理时间 |

### 4.10 barcode 条码库

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| barcode | varchar(64) | PK | 条码号 |
| name | varchar(128) | NOT NULL | 商品名 |
| brand | varchar(64) | NULL | 品牌 |
| category_id | bigint | FK → category.id | 分类 |
| default_unit | varchar(16) | NULL | 常用单位 |

> 本地维护，不联网查询。用户可导入自定义条码库。

### 4.11 app_config 系统配置

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| key | varchar(64) | PK | 配置键 |
| value | varchar(128) | NOT NULL | 配置值（字符串存储，读取时转型） |
| description | varchar(256) | NULL | 说明 |

预置配置项：

| key | 默认值 | 类型 | 说明 |
|---|---|---|---|
| expiry_warn_days | 30 | int | 临期阈值 |
| expiry_urgent_days | 7 | int | 紧急阈值 |
| warranty_alert_days | 30 | int | 保修提前提醒天数 |
| residual_rate | 0.05 | decimal | 残值率 |
| qty_decimal_places | 1 | int | 数量小数位 |
| currency | ¥ | string | 货币符号 |
| date_format | YYYY-MM-DD | string | 日期格式 |
| consumption_window_days | 90 | int | 消耗速率统计窗口 W |
| consumption_alert_days | 7 | int | 预测采购提醒提前量 L（全局默认，单品可覆盖） |
| consumption_min_samples | 3 | int | 生成预测所需最小出库样本数 |
| scan_interval_days | 1 | int | 巡检周期 T_scan（天），须 ≤ consumption_alert_days / 2 |
| scan_time | 08:00 | string | 每日定时巡检时刻（HH:mm，24 小时制） |
| last_scan_date | — | date | 上次成功全量巡检日期，用于启动补算与幂等去重 |
| notify_quiet_hours | 22:00-08:00 | string | 通知免打扰时段（提醒仍进看板） |

---

### 4.12 consumption_profile 消耗画像表

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| item_id | bigint | PK, FK → item.id | 物品（一物一画像） |
| sample_count | int | NOT NULL, DEFAULT 0 | 窗口内有效出库样本数 |
| total_consumed | decimal(10,1) | NOT NULL, DEFAULT 0 | 窗口内出库总量 |
| window_days | int | NOT NULL, DEFAULT 0 | 实际统计天数 = min(首次出库日至今, W) |
| daily_rate | decimal(10,3) | NOT NULL, DEFAULT 0 | 消耗速率 R = total_consumed / window_days |
| days_left | int | NULL | 预计剩余天数 = floor(qty / R) |
| predicted_empty_date | date | NULL | 预计耗尽日 = 今天 + days_left |
| alert_days | int | NULL | 单品提醒提前量，空则取全局 L |
| status | varchar(16) | NOT NULL | normal/predicted/insufficient/idle |
| reason | varchar(64) | NULL | 无法预测原因：样本不足/速率为零 |
| computed_at | timestamp | NOT NULL | 最近计算时间 |

status 取值说明：

| 值 | 含义 | 触发条件 |
|---|---|---|
| normal | 正常监控中 | R > 0 且 D_left > L |
| predicted | 触发采购预测 | R > 0 且 样本 ≥ N_min 且 D_left ≤ L |
| insufficient | 样本不足 | 样本数 < N_min |
| idle | 长期无消耗 | R = 0（窗口内无出库） |

> 说明：本表为计算缓存，可由 stock_txn 全量重建。写入由 ConsumptionService 负责，上层只读。

### 4.13 app_user 用户账号

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK | 主键 |
| username | varchar(64) | UK, NOT NULL | 登录账号 |
| display_name | varchar(64) | NOT NULL | 显示名 |
| password_hash | varchar(128) | NOT NULL | BCrypt 哈希 |
| role | varchar(16) | NOT NULL, DEFAULT 'member' | admin/member |
| status | varchar(16) | NOT NULL, DEFAULT 'active' | active/disabled |
| created_at | timestamp | NOT NULL | 创建时间 |

### 4.14 trusted_device 可信设备

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| device_id | varchar(64) | PK | 浏览器生成的设备唯一标识 |
| user_id | bigint | FK → app_user.id, NOT NULL | 绑定的账号 |
| device_name | varchar(64) | NULL | 设备备注名，如"客厅平板" |
| last_login_at | timestamp | NOT NULL | 最近免登录时间 |
| created_at | timestamp | NOT NULL | 登记时间 |

> 命中可信设备时前端携带 `X-Device-Id`，后端校验通过后跳过密码登录。

### 4.15 user_feedback 用户反馈

| 字段名 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | bigint | PK | 主键 |
| user_id | bigint | FK → app_user.id, NULL | 提交账号，可匿名 |
| category | varchar(16) | NOT NULL | bug/feature/other |
| content | text | NOT NULL | 反馈内容 |
| contact | varchar(64) | NULL | 联系方式 |
| status | varchar(16) | NOT NULL, DEFAULT 'open' | open/processing/closed |
| created_at | timestamp | NOT NULL | 提交时间 |

---

## 5. H2 数据库与 jOOQ 映射

工程使用 **H2 文件数据库**（`jdbc:h2:file:./data/home-inventory`），Flyway 管理版本迁移，jOOQ 代码生成插件在 `generate-sources` 阶段依据迁移后的 H2 schema 生成强类型表/记录类（包 `io.github.ricewines.inventory.jooq.tables`）。业务层仅通过 jOOQ `DSLContext` 与生成的 `Tables.*` 访问，字段名在编译期即可校验。

| 关系表 | jOOQ 生成类 | 说明 |
|---|---|---|
| location | Location | 五级位置树 |
| category | Category | 分类字典 |
| tag / item_tag | Tag / ItemTag | 标签与多对多关联 |
| item | Item | 物品台账 |
| stock_txn | StockTxn | 库存流水（只读） |
| change_log | ChangeLog | 变更流水（只读） |
| loan_record | LoanRecord | 借出记录 |
| reminder | Reminder | 提醒记录 |
| barcode | Barcode | 条码库 |
| app_config | AppConfig | 系统配置 |
| consumption_profile | ConsumptionProfile | 消耗画像（派生缓存） |
| app_user / trusted_device / user_feedback | AppUser / TrustedDevice / UserFeedback | 账号、可信设备、反馈 |
| item_history / location_history / app_config_history | ItemHistory / LocationHistory / AppConfigHistory | 系统时间版本表（半开区间） |
| consumption_snapshot | ConsumptionSnapshot | 每日预测快照（item_id + snapshot_date 唯一） |

> jOOQ 3.21 类型映射：`DATE` → `LocalDate`，`TIMESTAMP` → `LocalDateTime`（不再映射 `java.sql.Timestamp`）。
> `JooqConfig` 用 `TransactionAwareDataSourceProxy` 包装 `DataSource`，使 `@Transactional` 内的业务写、流水写与历史版本写复用同一连接并同时提交/回滚。

> `consumption_profile` 可由 `stock_txn` 全量重算；迁移时如需重建可直接清空后由 `ConsumptionService.recalcAll` 回填。
> 只读流水 `stock_txn` / `change_log` 仅由 Service 追加写入，Repository 不暴露更新/删除入口（应用层保证只读）。

---

## 6. 索引设计说明

| 索引 | 对应查询场景 | 来源需求 |
|---|---|---|
| idx_item_name | 名称模糊检索 | FR-D-01 |
| idx_item_location | 按位置浏览与下钻 | FR-B-03 |
| idx_item_expiry | 临期看板按到期日排序 | FR-E-02 |
| idx_item_status | 过滤归档/删除物品 | FR-A-02 |
| idx_item_barcode | 扫码命中本地条码库 | FR-C-02 |
| idx_txn_item | 查询某物品流水 | FR-A-02-1 |
| idx_reminder_type_status | 提醒看板筛选 | FR-E/F/G/J |
| idx_profile_status | 预测补货看板按状态筛选 | FR-J-02 |
| idx_profile_empty_date | 按预计耗尽日排序 | FR-J-03 |
| UNIQUE(item_id) WHERE return_date IS NULL | 借出唯一性 | FR-G-05 |

---

## 7. 数据迁移与版本管理（Flyway）

迁移脚本位于 `backend/inventory-service/src/main/resources/db/migration/`，命名遵循 `V<版本>__<描述>.sql`：

| 脚本 | 用途 |
|---|---|
| V1__schema.sql | 12 张业务表 + 3 张账号/设备/反馈表 + 索引 + 两个计算视图 |
| V2__seed.sql | 幂等种子数据：分类字典、系统配置、演示账号与位置树 |
| V3__temporal.sql | 双时态：`stock_txn.biz_date` 回填 + `idx_txn_item_biz`；`item_history` / `location_history` / `app_config_history` 三张版本表及基线版本（`valid_from = 2026-01-01 00:00:00`）；`consumption_snapshot` 每日快照表 |

| 场景 | 策略 |
|---|---|
| 字段新增 | 新增 `Vn__xxx.sql` 追加 nullable 字段，不修改既有字段类型 |
| 字段删除 | 先标记废弃，两个版本后物理移除 |
| 口径变更 | 变更 `app_config` 值，不改历史流水；估值/预测视图实时计算自动生效 |
| 备份恢复 | 通过 `POST /api/backup/export` 导出 JSON + 照片 ZIP；恢复时先校验 schema 版本 |
| jOOQ 代码更新 | 迁移脚本变更后执行 `mvn generate-sources` 重新生成强类型类 |

---

## 8. 数据一致性校验规则

| 编号 | 规则 | 处理 |
|---|---|---|
| C-01 | qty ≥ 0 | 写入拦截 |
| C-02 | expiry_date ≥ purchase_date | 写入拦截 |
| C-03 | stock_txn.qty_after = 上一笔 qty_after + qty_delta | 每日对账，异常告警 |
| C-04 | 未归还借出记录的物品不计入可用库存 | 检索时标记"已借出" |
| C-05 | 位置编码删除后不复用 | 编码生成器维护已用编号集合 |
| C-06 | consumption_profile.sample_count 与窗口内 out 类型流水条数一致 | 重算画像时校验 |
| C-07 | predicted 状态必须满足 样本≥N_min 且 R>0 且 D_left≤L | 写入画像前断言 |
| C-08 | scan_interval_days ≤ consumption_alert_days / 2 | 配置变更时警示，不强制拦截 |
| C-09 | 同一自然日内巡检 + 启动补算对同一 itemId 只生成 1 条 predicted 提醒 | 按 `itemId + 日期` 幂等去重 |
| C-10 | 每张版本表同一业务键在任意时刻最多一条 `valid_to IS NULL` 的有效行 | 写入新版本前先闭合旧行，同一事务内完成 |
| C-11 | 版本半开区间 `[valid_from, valid_to)` 内 `valid_to > valid_from`，事务内 `valid_from` 严格单调递增 | `TemporalService.nextTs()` 单调时间戳 + CHECK 约束 |
| C-12 | `consumption_snapshot` 每 `(item_id, snapshot_date)` 唯一，重算即覆盖当日快照 | `uq_cons_snapshot` + upsert |
| C-13 | `stock_txn.biz_date <= 当天`，回填允许；历史汇总 `asOf` 按 `biz_date <= asOf` 累加 `qty_delta` | `DateSupport.parseBizDate` 校验 E1000 |

---

## 9. 时态数据模型（双时间）

为满足“任意时点可回看、口径调整可追溯、业务日期可回填”，系统同时维护两条时间轴：

| 时间维度 | 载体 | 回答的问题 | 是否可变 |
|---|---|---|---|
| 系统时间（有效时间） | `valid_from` / `valid_to`（三张 `*_history` 表） | “某个系统时点，这条记录是什么样子” | 只追加，不修改历史行 |
| 业务时间（发生时间） | `stock_txn.biz_date`、`consumption_snapshot.snapshot_date` | “某个业务日结束时，库存/预测是什么样子” | 业务日期可回填，系统时间不可改 |

### 9.1 版本表结构约定

以 `item_history` 为例（`location_history` / `app_config_history` 同构）：

| 字段 | 说明 |
|---|---|
| history_id | 自增主键 |
| item_id | 业务键（位置为 `location_id`，配置为 `config_key`） |
| 业务字段镜像 | 与主表字段同名同类型（不含 `created_at` 等系统字段） |
| valid_from | 本版本生效的系统时间，事务内单调递增 |
| valid_to | 失效系统时间；当前生效版本为 `NULL` |
| change_type | `INSERT` / `UPDATE` / `DELETE`（删除写墓碑行） |
| changed_by | 操作人（`CurrentUser.name()`，未登录为 `system`） |

约束：`CHECK (valid_to IS NULL OR valid_to > valid_from)`；索引 `(业务键, valid_from)` 与 `(valid_to)`。同一业务键任意时刻最多一条 `valid_to IS NULL` 的记录。

### 9.2 版本写入流程（同一事务）

1. `TemporalService.nextTs()` 取单调时间戳：取 `LocalDateTime.now()`，若不晚于上次发放值则取 `上次值 + 1µs`（`plusNanos(1000)`），避免同事务多次写入出现 `valid_to == valid_from` 或区间倒挂。
2. `UPDATE *_history SET valid_to = ts WHERE 业务键 = ? AND valid_to IS NULL` 闭合当前版本。
3. `INSERT` 一行新版本，`valid_from = ts`、`valid_to = NULL`、`change_type = INSERT|UPDATE|DELETE`。
4. 业务删除（`DELETE /api/locations/{code}` 等）：先从主表删行，再写 `change_type='DELETE'` 的墓碑版本；版本行本身保留，因此位置编码永久占位、不再分配（C-05 由“当前表 + 历史表”共同计算同级最大编号实现）。

覆盖动作：新增物品/位置/配置（INSERT）、编辑物品、归档物品、库存调整、位置改名、删除位置、配置修改、采购入库、临期处理、数据导入均写版本；同一 `@Transactional` 内与主表、流水一起提交或回滚。

### 9.3 业务时间与回看

| 能力 | 规则 |
|---|---|
| 流水业务日期 | 出库/入库/采购/临期处理/初始入库的 `biz_date` 缺省为当天；传入未来日期抛 E1000；`created_at` 恒为真实录入时间 |
| 某业务日库存 | `qtyAsOf(itemId, asOf) = asOf 及以前 qty_delta 之和`（按 `biz_date`），与系统时间 `valid_from <= asOf` 的版本行联合使用 |
| 某时点物品快照 | `GET /api/temporal/items/{id}?asOf=` 取 `valid_from <= asOf 当日末 && (valid_to IS NULL 或 valid_to > asOf 当日末)` 且非 DELETE 的版本，`qtyAsOf` 用 `biz_date <= asOf` 流水重算，不直接用版本行的 `qty` |
| 某时点列表 / 位置树 / 配置 | `itemsAsOf` 取每物品 `valid_from <= asOf` 的最新版本；位置树按 `location_history` 还原；配置按 `app_config_history` 还原 |
| 预测历史 | 每次 `ConsumptionService` 重算后写入 `consumption_snapshot`，按 `(item_id, snapshot_date)` upsert，可查某物品区间曲线 |

> 说明：`asOf` 为 `DATE`（业务日口径），系统时间版本按“该业务日末”`asOf 23:59:59.999999999` 判定有效版本（`valid_from <= ts && (valid_to IS NULL || valid_to > ts)`），业务时间按 `biz_date <= asOf` 汇总流水。若需精确到秒的系统时间回溯，可扩展 `asOf` 接受 `TIMESTAMP`。
> 历史写入由服务层在同一事务中完成（H2 无 PostgreSQL 原触发器语法），不在数据库层建触发器；所有写入入口集中在 `TemporalService.record*`。

---

**池老师出品**
