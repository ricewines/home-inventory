# 家庭全屋库存管理系统 — 接口设计文档

| 文档属性 | 内容 |
|---|---|
| 文档名称 | 接口设计说明书 |
| 版本 | v1.0 |
| 作者 | 池老师 |
| 对应 PRD | PRD v1.0 |
| 对应数据库 | DATABASE v1.0 / schema.sql |
| 适用形态 | 前后端分离：前端 Vue 3 + Vant 4，后端 Spring Cloud，REST over HTTP 对接 |
| 对应工程 | `backend/inventory-service`、`frontend/src/api` |

> 设计约定：前端只调用 REST API，后端 Service 层编排事务与流水，保证"一次业务动作 = 一次原子写入 + 对应流水"。领域类型以前端 `src/types` 与后端 DTO 双向对齐。

---

## 1. 设计约定

| 编号 | 约定 | 说明 |
|---|---|---|
| C-01 | 前后端异步 / 后端同步 | 前端 Axios 调用返回 Promise；后端 Service 使用 jOOQ 同步执行，由 Spring 事务保证原子性 |
| C-02 | 统一分页 | 列表查询统一入参 `{ page, size }`，从 1 开始 |
| C-03 | 统一错误 | 所有异常抛出 `AppError`，含 `code` 与 `message` |
| C-04 | 流水内建 | 数量变动由 Service 写 `stock_txn`，字段变更由 Service 写 `change_log` |
| C-05 | 口径不落库 | 临期/补货/估值由 Service 实时计算，与 `v_item_snapshot` 对齐 |
| C-06 | 只读流水 | Repository 不暴露流水的 update/delete 方法 |
| C-07 | DTO 隔离 | 上层传 `Input` 类型，不直接传数据库实体 |

---

## 2. 核心类型定义（TypeScript）

```typescript
type ID = number;
type ExpiryStatus = 'untracked' | 'expired' | 'urgent' | 'warn' | 'normal';
type StockStatus  = 'untracked' | 'low' | 'normal';
type ItemStatus   = 'active' | 'archived' | 'deleted';
type ReminderType = 'expiry' | 'low_stock' | 'warranty' | 'loan_overdue' | 'predicted_restock';
type ForecastStatus = 'normal' | 'predicted' | 'insufficient' | 'idle';
type TxType       = 'in' | 'out' | 'scrap' | 'return' | 'loan_out';

interface Item {
  id: ID;
  name: string;
  categoryId: ID;
  brand?: string;
  model?: string;
  qty: number;
  unit: string;
  locationCode: string;
  price?: number;
  purchaseDate?: string;   // YYYY-MM-DD
  expiryDate?: string;
  warrantyDate?: string;
  useYears?: number;
  lowStock?: number;
  targetStock?: number;
  barcode?: string;
  photoPath?: string;
  note?: string;
  status: ItemStatus;
  createdAt: string;       // ISO 8601
  updatedAt: string;
}

interface LocationNode {
  id: ID;
  code: string;            // H01.R03.Z02.C01.S02
  name: string;
  level: 'H' | 'R' | 'Z' | 'C' | 'S';
  parentId?: ID;
  sortOrder: number;
}

interface StockTxn {
  id: ID;
  itemId: ID;
  txnType: TxType;
  qtyDelta: number;
  qtyAfter: number;
  refId?: ID;
  note?: string;
  createdAt: string;
}

interface LoanRecord {
  id: ID;
  itemId: ID;
  borrower: string;
  borrowDate: string;
  dueDate: string;
  returnDate?: string;
  note?: string;
}

interface Reminder {
  id: ID;
  itemId: ID;
  type: ReminderType;
  level: 'urgent' | 'warn' | 'info';
  dueDate?: string;
  status: 'pending' | 'handled' | 'ignored';
  createdAt: string;
  handledAt?: string;
}

interface ItemSnapshot {
  item: Item;
  daysLeft?: number;
  expiryStatus: ExpiryStatus;
  stockStatus: StockStatus;
  suggestedQty?: number;
  currentValue?: number;
  warrantyStatus: 'untracked' | 'due' | 'normal';
  isLoaned: boolean;
}

interface ConsumptionProfile {
  itemId: ID;
  sampleCount: number;      // 窗口内有效出库样本数
  totalConsumed: number;    // 窗口内出库总量
  windowDays: number;       // 实际统计天数
  dailyRate: number;        // 消耗速率 R（单位/天）
  daysLeft?: number;        // 预计剩余天数
  predictedEmptyDate?: string;
  alertDays?: number;       // 单品提醒提前量，覆盖全局
  status: ForecastStatus;
  reason?: string;          // 样本不足/速率为零等原因
  computedAt: string;
}

interface ConsumptionForecast {
  itemId: ID;
  name: string;
  qty: number;
  unit: string;
  locationCode: string;
  dailyRate: number;
  daysLeft?: number;
  predictedEmptyDate?: string;
  suggestedQty: number;
  status: ForecastStatus;
}

interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

class AppError extends Error {
  constructor(
    public code: string,
    message: string,
    public detail?: unknown
  ) { super(message); }
}
```

---

## 3. Repository 接口（数据访问层）

### 3.1 ItemRepository

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| create | `ItemCreateInput` | `Promise<Item>` | 新增物品，生成 id |
| update | `id, ItemPatchInput` | `Promise<Item>` | 更新字段，由 Service 写变更流水 |
| archive | `id` | `Promise<void>` | 归档（status=archived） |
| softDelete | `id` | `Promise<void>` | 软删除（status=deleted） |
| purge | `beforeDate` | `Promise<number>` | 物理清除超过 90 天的删除项 |
| get | `id` | `Promise<Item \| null>` | 按 id 查询 |
| query | `ItemQuery` | `Promise<Page<Item>>` | 多维筛选查询 |
| bulkCreate | `ItemCreateInput[]` | `Promise<BulkResult>` | 批量导入，逐行校验 |
| bulkUpdate | `ids[], ItemPatchInput` | `Promise<number>` | 批量修改限定字段 |
| countByStatus | — | `Promise<Record<ItemStatus, number>>` | 各状态数量统计 |

```typescript
interface ItemQuery {
  keyword?: string;
  categoryId?: ID;
  locationCode?: string;
  locationPrefix?: string;   // 下钻查询：以该编码为前缀
  expiryStatus?: ExpiryStatus;
  stockStatus?: StockStatus;
  status?: ItemStatus;
  tagIds?: ID[];
  barcode?: string;
  page?: number;             // 默认 1
  size?: number;             // 默认 50
  sortBy?: 'name' | 'expiry' | 'qty' | 'createdAt';
  sortOrder?: 'asc' | 'desc';
}

interface BulkResult {
  success: number;
  failed: number;
  errors: Array<{ row: number; message: string }>;
}
```

### 3.2 LocationRepository

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| tree | — | `Promise<LocationNode[]>` | 返回完整位置树 |
| get | `code` | `Promise<LocationNode \| null>` | 按编码查询 |
| children | `parentCode?` | `Promise<LocationNode[]>` | 查询子节点 |
| create | `{ parentCode?, name, level? }` | `Promise<LocationNode>` | 自动分配本级下一个编号 |
| rename | `code, name` | `Promise<LocationNode>` | 改名不影响编码 |
| remove | `code` | `Promise<void>` | 删除节点；编号不回收 |
| printLabel | `code` | `Promise<Blob>` | 生成含二维码的标签图 |
| itemCount | `code` | `Promise<number>` | 该节点下物品数量（含子节点） |

### 3.3 StockTxnRepository（只读）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| append | `StockTxnInput` | `Promise<StockTxn>` | 唯一写入入口，由 Service 调用 |
| byItem | `itemId, page?, size?` | `Promise<Page<StockTxn>>` | 查询某物品流水 |
| range | `from, to` | `Promise<StockTxn[]>` | 按时间范围查询 |
| reconcile | — | `Promise<ReconcileReport>` | 每日对账：qty_after 连续性校验 |

### 3.4 LoanRepository

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| lend | `LoanInput` | `Promise<LoanRecord>` | 借出，写入 loan_out 流水 |
| repay | `id, repayDate` | `Promise<LoanRecord>` | 归还，写入 return 流水 |
| activeByItem | `itemId` | `Promise<LoanRecord \| null>` | 查询未归还记录 |
| overdue | — | `Promise<LoanRecord[]>` | 查询逾期借出 |
| history | `itemId` | `Promise<LoanRecord[]>` | 查询借出历史 |

### 3.5 ReminderRepository

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| upsert | `ReminderInput` | `Promise<Reminder>` | 生成/更新提醒 |
| pending | `type?` | `Promise<Reminder[]>` | 查询待处理提醒 |
| handle | `ids[], status` | `Promise<number>` | 批量标记处理 |
| clearHandled | `beforeDate` | `Promise<number>` | 清理已处理提醒 |

### 3.6 ConfigRepository 与 BarcodeRepository

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| Config.get | `key` | `Promise<string \| null>` | 读取配置 |
| Config.set | `key, value` | `Promise<void>` | 写入配置 |
| Config.all | — | `Promise<Record<string, string>>` | 读取全部配置 |
| Barcode.lookup | `barcode` | `Promise<BarcodeInfo \| null>` | 本地条码库查询 |
| Barcode.upsert | `BarcodeInfo` | `Promise<void>` | 维护条码库 |
| Barcode.import | `BarcodeInfo[]` | `Promise<BulkResult>` | 批量导入条码库 |

### 3.7 ConsumptionProfileRepository

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| get | `itemId` | `Promise<ConsumptionProfile \| null>` | 查询单品画像 |
| upsert | `ConsumptionProfile` | `Promise<void>` | 写入/更新画像 |
| byStatus | `ForecastStatus` | `Promise<ConsumptionProfile[]>` | 按状态筛选（predicted 用于看板） |
| predicted | — | `Promise<ConsumptionProfile[]>` | 按预计耗尽日升序返回待采购画像 |
| reset | `itemId` | `Promise<void>` | 采购入库后重置画像 |
| bulkUpsert | `ConsumptionProfile[]` | `Promise<void>` | 每日批量重算写入 |

---

## 4. Service 层业务接口（计算与编排）

### 4.1 ItemService

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| addItem | `ItemCreateInput` | `Promise<Item>` | 校验 → 写 item → 写 in 流水 → 生成二维码 |
| adjustStock | `itemId, delta, note?` | `Promise<Item>` | 调库存 → 写流水 → 触发补货重算 |
| editItem | `id, ItemPatchInput` | `Promise<Item>` | 字段级 diff → 写 change_log |
| archiveItem | `id` | `Promise<void>` | 归档并退出所有看板 |
| getSnapshot | `id` | `Promise<ItemSnapshot>` | 返回含计算口径的快照 |

### 4.2 ExpiryService（临期）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| refreshAll | — | `Promise<ExpiryReport>` | 每日重算全部效期状态 |
| board | — | `Promise<ExpiryBoard>` | 按 expired/urgent/warn 分组 |
| handle | `ids[], action, payload?` | `Promise<void>` | used/discarded/deferred，写对应流水 |
| untrackedRate | — | `Promise<number>` | 未登记效期占比 |

```typescript
interface ExpiryBoard {
  expired: ItemSnapshot[];
  urgent: ItemSnapshot[];
  warn: ItemSnapshot[];
}
interface ExpiryReport {
  scanned: number;
  expired: number;
  urgent: number;
  warn: number;
  untracked: number;
}
```

> 计算口径严格对齐 PRD FR-E 与 `v_item_snapshot.expiry_status`。

### 4.3 RestockService（补货）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| list | — | `Promise<RestockItem[]>` | 库存状态为 low 的物品及建议量 |
| buildShoppingList | `ids[]` | `Promise<ShoppingList>` | 勾选生成购物清单 |
| markPurchased | `listId, itemId, qty` | `Promise<void>` | 采购入库，自动移出补货清单 |
| unconfigured | — | `Promise<Item[]>` | 未设安全库存的物品 |

```typescript
interface RestockItem {
  item: Item;
  suggestedQty: number;   // max(0, target_stock - qty)
  targetStock: number;    // target_stock 或 low_stock × 2
}
```

### 4.4 AssetService（资产与保修）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| totalValue | — | `Promise<number>` | 全部已登记单价物品当前估值之和 |
| byCategory | — | `Promise<Array<{ category, count, value }>>` | 分类汇总 |
| byLocation | — | `Promise<Array<{ code, count, value }>>` | 按位置汇总 |
| warrantyDue | — | `Promise<Item[]>` | 保修即将到期物品 |
| currentValue | `itemId` | `Promise<number>` | 单品当前估值 |

> 折旧公式对齐 PRD FR-G 与 `v_item_snapshot.current_value`。

### 4.5 SearchService（检索）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| search | `keyword, filters?` | `Promise<Page<ItemSnapshot>>` | 名称/品牌/型号/标签/条码/编码模糊匹配 |
| browseLocation | `code` | `Promise<{ children: LocationNode[]; items: ItemSnapshot[] }>` | 位置下钻浏览 |
| suggest | `keyword` | `Promise<string[]>` | 搜索词联想 |

### 4.6 BackupService（导入导出）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| exportJson | — | `Promise<Blob>` | 全表 JSON 导出 |
| exportCsv | `entity` | `Promise<Blob>` | 指定实体 CSV 导出 |
| exportAll | — | `Promise<Blob>` | 全量 ZIP（JSON + 照片） |
| import | `File, mode: 'merge' \| 'overwrite'` | `Promise<BulkResult>` | 导入，覆盖前需二次确认 |
| validate | `File` | `Promise<ValidationReport>` | 导入前预校验 |

### 4.7 ConsumptionService（消耗预测，FR-J）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| recalc | `itemId` | `Promise<ConsumptionProfile>` | 单品重算：统计窗口内 out 流水 → 速率 R → 耗尽日 → 画像 |
| recalcAll | `trigger?: 'scheduled' \| 'startup'` | `Promise<ScanResult>` | 全量重算画像；由定时巡检或启动补算触发，幂等 |
| forecast | `itemId` | `Promise<ConsumptionForecast>` | 返回单品预测结果 |
| forecastBoard | — | `Promise<ConsumptionForecast[]>` | 采购预测看板，按耗尽日升序 |
| mergedRestock | — | `Promise<MergedRestockItem[]>` | 预测补货 + 阈值补货合并去重 |
| handle | `itemId, action` | `Promise<void>` | purchased（重置画像入库）/ ignored / deferred |
| setAlertDays | `itemId, days` | `Promise<void>` | 设置单品提醒提前量，覆盖全局 L |

```typescript
interface MergedRestockItem {
  itemId: ID;
  sources: Array<'threshold' | 'predicted'>;
  suggestedQty: number;
  daysLeft?: number;          // 预测来源提供
  predictedEmptyDate?: string;
}

interface ScanResult {
  updated: number;            // 本次重算画像数
  predicted: number;          // 命中预测条件数
  skippedDedup: number;       // 当日已巡检、幂等跳过数
  scanDate: string;           // 写入 last_scan_date
}
```

> 计算口径严格对齐 PRD FR-J 与 `v_consumption_forecast` 视图：
> R = 窗口内出库总量 ÷ 窗口天数；D_left = floor(qty ÷ R)；
> 触发条件 = 样本数 ≥ N_min 且 R > 0 且 D_left ≤ L。
> 巡检调度：每日 `scan_time`（默认 08:00）全量巡检 + 事件驱动实时重算单品 + 冷启动跨天补算；
> 周期 `T_scan`（默认 1 天）须 ≤ L / 2；同一 `itemId + 日期` 幂等去重。

### 4.8 NotificationService（到期采购通知，FR-J）

| 方法 | 入参 | 返回 | 说明 |
|---|---|---|---|
| checkAndNotify | — | `Promise<NotificationResult>` | 巡检后扫描 predicted 项并发通知；由 recalcAll 调度触发 |
| requestPermission | — | `Promise<boolean>` | 申请浏览器通知权限 |
| isInQuietHours | `now?` | `Promise<boolean>` | 判断是否在免打扰时段 |
| markNotified | `itemId` | `Promise<void>` | 记录已通知，避免重复打扰 |

```typescript
interface NotificationResult {
  candidates: number;         // 符合条件的 predicted 项
  notified: number;           // 实际发出通知数
  skippedQuiet: number;       // 免打扰跳过数
}
```

> 通知由前端基于后端返回的 predicted 看板数据，通过浏览器 Notification API 触发；
> 免打扰时段内的项仍进看板，不丢失。后端提供 `GET /api/consumption/forecast` 作为通知数据源。

---

## 5. REST API 映射（已实现契约）

> 网关统一前缀 `/api`；本地运行环境端口统一在 5100~5199：业务服务 5101、网关 5100、Eureka 单机 5102（本地三节点模拟脚本用 5110/5111/5112），客户端 `defaultZone` 指向 `http://localhost:5102/eureka/`；Docker 部署时激活 `chixuehuidocker` profile，容器内端口保持业务服务 9091、网关 8080、注册中心为 3 节点集群（peer1 容器 8761 / 宿主机 8761、peer2 宿主机 8762 / peer3 宿主机 8763），客户端 `defaultZone` 列出三个 peer，经 Nginx 5080 统一入口访问。前端 Vite dev 通过 proxy 指向网关；服务通过 Eureka 注册以 `lb://inventory-service` 路由，端口变化无需改网关配置。
> 网关基于 Spring Cloud Gateway 5.1（`spring-cloud-starter-gateway-server-webflux`），配置前缀 `spring.cloud.gateway.server.webflux.*`；路由断言 `Path=/api/**`，开启服务发现路由与全局 CORS。

| 方法 | 路径 | 说明 | 对应 Service |
|---|---|---|---|
| POST | /api/items | 新增物品 | ItemService.addItem |
| GET | /api/items | 查询物品（分页+筛选） | ItemRepository.query |
| GET | /api/items/{id} | 物品详情快照 | ItemService.getSnapshot |
| PATCH | /api/items/{id} | 编辑物品 | ItemService.editItem |
| DELETE | /api/items/{id} | 归档/删除 | ItemService.archiveItem |
| POST | /api/items/{id}/stock | 库存调整 | ItemService.adjustStock |
| GET | /api/locations | 位置树 | LocationRepository.tree |
| POST | /api/locations | 新增位置 | LocationRepository.create |
| GET | /api/locations/{code}/items | 位置下钻 | SearchService.browseLocation |
| GET | /api/expiry/board | 临期看板 | ExpiryService.board |
| POST | /api/expiry/handle | 批量处理临期 | ExpiryService.handle |
| GET | /api/restock | 补货清单（阈值+预测合并） | ConsumptionService.mergedRestock |
| POST | /api/restock/shopping-list | 生成购物清单 | RestockService.buildShoppingList |
| GET | /api/consumption/forecast | 采购预测看板 | ConsumptionService.forecastBoard |
| GET | /api/consumption/{itemId} | 单品消耗画像 | ConsumptionService.forecast |
| POST | /api/consumption/recalc | 批量重算画像（巡检 / 启动补算） | ConsumptionService.recalcAll |
| GET | /api/consumption/scan-config | 读取巡检周期与时刻 | Config.get |
| PATCH | /api/consumption/scan-config | 设置 T_scan / scan_time（校验 T_scan ≤ L/2） | Config.set |
| PATCH | /api/consumption/{itemId}/alert-days | 设置单品提醒提前量 | ConsumptionService.setAlertDays |
| POST | /api/consumption/{itemId}/handle | 处理预测项 | ConsumptionService.handle |
| GET | /api/assets/summary | 资产汇总 | AssetService.totalValue / byCategory |
| GET | /api/loans/overdue | 逾期借出 | LoanRepository.overdue |
| POST | /api/loans | 借出登记 | LoanRepository.lend |
| POST | /api/loans/{id}/repay | 归还 | LoanRepository.repay |
| GET | /api/search | 全局检索 | SearchService.search |
| POST | /api/backup/export | 导出备份 | BackupService.exportAll |
| POST | /api/backup/import | 导入备份 | BackupService.import |
| POST | /api/auth/login | 账号登录（可同时绑定可信设备） | AuthService.login |
| POST | /api/auth/register | 注册账号 | AuthService.register |
| POST | /api/auth/device-login | 可信设备免登录 | AuthService.deviceLogin |
| GET | /api/auth/me | 当前会话 | AuthService / SecurityContext |
| POST | /api/auth/trust-device | 绑定当前设备为可信设备 | AuthService.trustDevice |
| DELETE | /api/auth/trust-device/{deviceId} | 取消可信设备 | AuthService.untrustDevice |
| POST | /api/items/{id}/purchase | 采购入库（按实际采购量，可多可少；可带 `bizDate`） | OperationService.purchase |
| POST | /api/items/{id}/expiry-handle | 临期处理：used / discarded / deferred（可带 `bizDate`） | OperationService.handleExpiry |
| GET | /api/items/{id}/txns | 单品库存流水（返回 `bizDate` 与 `createdAt`） | InventoryService.txns |
| POST | /api/items/{id}/stock | 库存调整（可带 `bizDate`） | InventoryService.adjustStock |
| POST | /api/feedback | 提交用户反馈（匿名/登录均可） | OperationService.addFeedback |
| GET | /api/feedback | 反馈列表（需登录） | OperationService.feedbackList |
| GET | /api/temporal/items?asOf= | 某业务日末在册物品及 `qtyAsOf` | TemporalService.itemsAsOf |
| GET | /api/temporal/items/{id}?asOf= | 某业务日末物品版本 + 当日库存 | TemporalService.itemAsOf |
| GET | /api/temporal/items/{id}/history | 物品系统时间版本轨迹 | TemporalService.itemHistory |
| GET | /api/temporal/locations/tree?asOf= | 某业务日末位置树 | TemporalService.locationTreeAsOf |
| GET | /api/temporal/config?asOf= | 某业务日末配置快照（key → value） | TemporalService.configAsOf |
| GET | /api/temporal/config/{key}/history | 配置项版本轨迹 | TemporalService.configHistory |
| GET | /api/temporal/consumption/{itemId}/snapshots?from=&to= | 单品每日预测快照区间 | TemporalService.consumptionSnapshots |

> 业务日期入参：`bizDate` 均为 `yyyy-MM-dd` 字符串，留空/不传取当天，晚于当天返 **400 E1000**；`asOf` 必填，缺失或格式错误返 **400 E1000**。
> 鉴权：除 `/api/auth/login`、`/api/auth/register`、`/api/auth/device-login`、`POST /api/feedback` 外，其余 `/api/**` 均需 `Authorization: Bearer <token>`；`GET /api/feedback` 不再匿名开放。
> 历史 / 时态字段返回 `validFrom`、`validTo`、`changeType`、`changedBy`（ISO 字符串），`validTo=null` 表示当前有效版本。

---

## 6. 错误码约定

| 错误码 | 含义 | 触发场景 |
|---|---|---|
| E1000 | 参数校验失败 | 通用入参不合法（含 `bizDate` 晚于当天、`asOf` 缺失/格式错、缺少必填请求参数） |
| E1001 | 必填字段缺失 | 名称/分类/数量/单位/位置为空 |
| E1002 | 日期逻辑冲突 | 到期日早于购买日 |
| E1003 | 数量非法 | qty < 0 或精度超限 |
| E2000 | 数据不存在 | 按 id/code 查不到 |
| E2001 | 位置编码已存在 | 编码生成冲突 |
| E2002 | 唯一约束冲突 | 重复条码、重复未归还借出 |
| E3000 | 存储写入失败 | 数据库/磁盘容量不足 |
| E3001 | 事务失败 | 批量写入中途失败 |
| E4000 | 导入格式错误 | CSV/JSON 结构不合法 |
| E4001 | 字段映射失败 | 导入列无法映射 |
| E4100 | 通知权限被拒 | 用户拒绝浏览器通知授权 |
| E4101 | 样本不足无法预测 | 出库样本数 < N_min |
| E2003 | 账号或密码错误 | 登录失败、账号已禁用 |
| E2004 | 设备未授权 / 未登录 | 可信设备未绑定、凭证失效 |
| E4010 | 未登录 | 未携带有效 Token 访问受保护接口 |
| E5000 | 未知错误 | 兜底 |

```typescript
// 错误处理约定：上层统一捕获 AppError 并映射到用户可读提示
try {
  await itemService.addItem(input);
} catch (e) {
  if (e instanceof AppError) {
    showMessage(`${e.code}: ${e.message}`);
  }
}
```

---

## 7. 事件约定

业务动作完成后通过事件总线广播，供看板、提醒、统计模块刷新：

| 事件名 | 载荷 | 触发时机 |
|---|---|---|
| item:created | `{ itemId }` | 新增物品后 |
| item:stock-changed | `{ itemId, delta, qtyAfter }` | 库存调整后 |
| expiry:refreshed | `ExpiryReport` | 每日效期重算后 |
| restock:changed | `{ itemId, status }` | 补货状态变化后 |
| consumption:recalculated | `{ itemId, profile }` | 单品画像重算后 |
| consumption:predicted | `{ itemId, emptyDate }` | 物品进入 predicted 状态时 |
| scan:completed | `ScanResult` | 每日巡检 / 启动补算完成后 |
| notification:sent | `{ itemId, count }` | 采购通知发出后 |
| loan:overdue | `{ loanId }` | 借出逾期检测后 |
| backup:completed | `{ mode, count }` | 导入导出完成后 |

---

## 8. 接口与 PRD 需求对照

| PRD 需求 | 支撑接口 |
|---|---|
| FR-A 物品台账 | ItemRepository / ItemService |
| FR-B 位置编码 | LocationRepository |
| FR-C 快速录入 | ItemService + BarcodeRepository + OCR/语音适配器 |
| FR-D 检索定位 | SearchService |
| FR-E 临期预警 | ExpiryService |
| FR-F 低库存补货 | RestockService |
| FR-J 消耗预测与采购通知 | ConsumptionService + NotificationService + ConsumptionProfileRepository |
| FR-G 资产与借出 | AssetService + LoanRepository |
| FR-H 导入导出 | BackupService |
| FR-I 系统设置 | ConfigRepository |

---

**池老师出品**
