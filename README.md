# 家庭全屋库存管理系统

> **池老师出品** — 全屋物品台账与主动提醒系统，解决"找不到、放到过期、用完才发现、贵重物品无底账"四类家庭痛点。

简体中文 | [English](README.en.md)

> **文档约定**：本文件与 [README.en.md](README.en.md) 为双语对照文档，章节结构、表格行、链接与数据一一对应；修改任意一份时必须同步修改另一份。

## 项目简介

| 项目属性 | 内容 |
|---|---|
| 部署形态 | 浏览器多端（电脑 / 平板 / 手机）+ 后端服务 + H2 数据库，本机或家庭局域网运行 |
| 技术路线 | **Vue 3 + Vant 4 + TypeScript + Vite**（前端）；**Spring Cloud 2026.0.1 + Spring Boot 4.2.1 + H2 + jOOQ + Flyway**（后端） |
| 核心场景 | 找得到东西 / 临期不浪费 / 囤货不缺货 / 资产可盘点 |
| 当前阶段 | 前后端完整工程已生成，含双时态数据模型、前后端单测与 Docker 一键发布（PRD v1.0、数据库 v1.1、接口 v1.1） |
| 在线服务 | [在线体验地址](https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX)（演示账号 `admin / 123456`） |
| 作者 | 池老师 |

## 设计主线

系统围绕一张**物品台账**展开，用**五级位置编码**解决"找得到"，用**效期与库存计算**解决"用得掉、不缺货"，用**折旧与借出记录**建立资产底账。所有计算口径集中定义，不散落在代码各处。

详细思路见 `docs/PRD.md`，核心判断是：家庭库存系统成败不在功能多，而在**录入摩擦**——所以扫码、OCR、语音通道的优先级高于报表分析。

## 文档导航

| 文档 | 路径 | 用途 |
|---|---|---|
| 产品需求文档 | [docs/PRD.md](docs/PRD.md) | 需求基线：目标、场景、功能编号、验收标准、量化口径、迭代规划 |
| 数据库设计 | [docs/DATABASE.md](docs/DATABASE.md) | ER 图、表结构、字段说明、索引、迁移策略（H2） |
| 建表脚本 | [sql/schema.sql](sql/schema.sql) | H2 语法建表脚本（基线），工程实际迁移脚本见 `backend/inventory-service/src/main/resources/db/migration` |
| 接口设计 | [docs/API.md](docs/API.md) | REST API、DTO、错误码、事件约定 |
| 前端工程 | [frontend/](frontend/) | Vue 3 + Vant 4 + TypeScript + Vite |
| 后端工程 | [backend/](backend/) | Spring Cloud + H2 + jOOQ + Flyway 多模块工程 |
| 制品发布（执行手册） | [release/HELP.md](release/HELP.md) | 统一版本管理；发布到 GitHub / Maven Central / npm 的实际操作手册 |
| 发布目录介绍 | [release/README.md](release/README.md) | release 目录定位、文件清单与发布链路概览 |
| Docker 部署（执行手册） | [deploy/HELP.md](deploy/HELP.md) | 一键构建并发布到 Docker 容器栈的实际操作手册 |
| 部署目录介绍 | [deploy/README.md](deploy/README.md) | deploy 目录定位、部署架构与文件清单 |
| 本文件 | README.md（[English](README.en.md)） | 项目总览与评审指南 |

## 关键口径速查

| 口径 | 规则 | 默认值 |
|---|---|---|
| 临期阈值 | 距到期日 ≤ 阈值进入临期 | 30 天 |
| 紧急阈值 | 距到期日 ≤ 阈值进入紧急 | 7 天 |
| 补货建议量 | `max(0, target_stock - qty)` | target = low × 2 |
| 当前估值 | `price × (1 - r × 已用年限 / Y)`，下限 `price × r` | r = 5% |
| 保修提醒 | 保修到期日 ≤ 今天 + 提前量 | 30 天 |
| 位置编码 | `H01.R03.Z02.C01.S02` 五级，删除不回收 | — |
| 消耗速率 R | 窗口内出库总量 ÷ 窗口天数 | 窗口 W = 90 天 |
| 预计耗尽日 | 今天 + floor(qty ÷ R) | — |
| 预测采购通知 | 样本 ≥ 3 且 R > 0 且剩余天数 ≤ L | 提前量 L = 7 天 |
| 巡检周期 T_scan | 每日 1 次全量重算 + 事件驱动实时重算 + 启动补算，须 ≤ L / 2 | 1 天 / 08:00 |

> 完整口径与公式见 `docs/PRD.md` 第 7 节与 `docs/DATABASE.md` 第 8 节；H2 视图实现见 `backend/inventory-service/src/main/resources/db/migration/V1__schema.sql` 的 `v_item_snapshot` 与 `v_consumption_forecast`。
> 时态能力（系统时间版本 `*_history` + 业务时间 `biz_date` + 每日预测快照 `consumption_snapshot`）见 `docs/DATABASE.md` 第 9 节，查询接口 `/api/temporal/*` 见 `docs/API.md`。

## 评审建议

按以下顺序阅读，可在一次评审内对齐全部设计：

1. **PRD 第 2、4 节** — 确认四大场景与功能边界是否符合预期（含 4.6.1 消耗预测模块 FR-J）。
2. **PRD 第 7 节** — 确认所有量化口径（这是后续实现的唯一依据，含消耗速率与通知触发条件）。
3. **DATABASE 第 2、4 节** — 确认实体关系与字段是否覆盖需求（含 consumption_profile 画像表）。
4. **API 第 3、4 节** — 确认 REST 资源划分是否便于前端对接（含 ConsumptionService / NotificationService）。
5. **V1__schema.sql** — 评审两个计算视图是否与 PRD 口径一致。

## 技术路线

| 层次 | 技术选型 | 说明 |
|---|---|---|
| 前端框架 | Vue 3 + TypeScript + Vite | 组合式 API，类型安全，构建快 |
| 移动端 UI | Vant 4 | 移动端优先组件库，统一适配手机 / 平板 / 电脑 |
| 状态管理 | Pinia | 轻量状态管理，替代大型 Vuex 样板代码 |
| 路由 | Vue Router 4 | 页面导航与权限守卫 |
| HTTP | Axios | 统一请求封装、错误码映射 |
| 服务治理 | Spring Cloud 2026.0.1 + Spring Boot 4.2.1（JDK 21） | Gateway 网关 + Eureka 注册发现 |
| 通知方案 | 后端巡检写入 `reminder` 表 + 前端轮询 `/api/reminders` + 浏览器 Notification API | 免打扰时段只进看板不弹窗；不引入 OpenFeign 远程调用 |
| 数据库 | H2 2.5（文件模式，本地持久化） | 零安装、单文件、适合家庭场景 |
| 数据库迁移 | Flyway 12 | `V1__schema.sql`（基线）/ `V2__seed.sql`（种子）/ `V3__temporal.sql`（时态）/ `V4__add_medicine_category.sql`（药品分类） |
| 类型安全 SQL | jOOQ 3.21 | 由 Flyway 迁移后的 H2 schema 代码生成，编译期类型检查 |
| 构建 | Maven 多模块（父 pom 统一版本） | `inventory-common` / `inventory-eureka-server` / `inventory-gateway` / `inventory-service` |
| 工程坐标 | `groupId = io.github.ricewines`，根工程 `inventory-backend` | 后端 Java 包统一 `io.github.ricewines.inventory.*`，服务名 `inventory-*` |

> 升级说明：Spring Boot 4.2 起 `spring-boot-starter-flyway`、`spring-boot-h2console` 独立提供迁移与 H2 控制台自动配置；Spring Cloud 2026.0.1 的网关 starter 坐标为 `spring-cloud-starter-gateway-server-webflux`，配置前缀为 `spring.cloud.gateway.server.webflux.*`（`routes` / `discovery.locator` / `globalcors`）。jOOQ 3.21 将 `DATE` 映射为 `LocalDate`、`TIMESTAMP` 映射为 `LocalDateTime`；`JooqConfig` 用 `TransactionAwareDataSourceProxy` 包装 DataSource，保证 `@Transactional` 内业务写与历史版本同事务提交/回滚。

## 工程结构

```
ricewines/home-inventory/
├── README.md                      # 项目总览（中文）
├── README.en.md                   # 项目总览（English，与 README.md 一一对应）
├── version.txt                    # 唯一版本源
├── docs/                          # 设计文档
├── sql/schema.sql                 # H2 基线建表脚本
├── deploy/                        # Docker 一键发布（compose + nginx + 发布脚本 + 说明）
│   ├── docker-compose.yaml        # Nginx / Gateway / Service / Eureka 3 节点集群
│   ├── nginx.conf                 # 前端静态资源 + /api 反向代理
│   ├── publish.ps1 / publish.sh   # 一键发布：GitHub 拉源码 → 构建 → compose up → 健康检查
│   ├── http/Inventory.http        # 冒烟请求样例
│   ├── HELP.md                    # 部署操作手册（实际执行文档）
│   └── README.md                  # 部署目录介绍（入口 http://localhost:5080/）
├── release/                       # 制品发布目录
│   ├── HELP.md                    # 发布操作手册（实际执行文档）
│   ├── README.md                  # 发布目录介绍
│   ├── settings-central.xml.example
│   └── http/
├── backend/                       # 根工程 inventory-backend（groupId: io.github.ricewines）
│   ├── pom.xml                    # 父工程（依赖与版本管理）
│   ├── inventory-common/          # 统一响应、异常、错误码
│   ├── inventory-eureka-server/   # 服务注册中心（本地默认单机 5102；Docker profile 下为 3 节点集群）
│   ├── inventory-gateway/         # API 网关（Spring Cloud Gateway）
│   └── inventory-service/         # 业务服务（H2 + Flyway + jOOQ）
│       ├── src/main/java/io/github/ricewines/inventory/
│       └── src/main/resources/db/migration/
└── frontend/                      # 工程名 inventory-frontend
    ├── package.json
    ├── vite.config.ts
    └── src/
        ├── api/                   # Axios 请求封装与模块
        ├── composables/           # 组合式函数（提醒轮询通知等）
        ├── types/                 # TypeScript 领域类型
        ├── router/                # 路由与导航
        ├── stores/                # Pinia 状态
        ├── utils/                 # 工具函数（计算器、设备识别、位置路径、提醒通知）
        ├── views/                 # 页面：概览/台账/位置/临期/预测/补货/表单/登录
        └── components/
```

### 后端命名映射

| 原模块 / 名称 | 现模块 / 名称 |
|---|---|
| 父工程 `home-inventory`（`com.example`） | `inventory-backend`（`io.github.ricewines`） |
| `common` | `inventory-common` |
| `eureka-server`（服务名 `eureka-server`） | `inventory-eureka-server`（服务名同名） |
| `gateway`（服务名 `api-gateway`） | `inventory-gateway`（服务名同名） |
| `inventory-service` | `inventory-service`（保持不变，已符合 `inventory` 前缀） |
| 包 `com.example.inventory.*` | `io.github.ricewines.inventory.*`（含 jOOQ 生成包 `io.github.ricewines.inventory.jooq`） |
| 前端 `home-inventory-frontend` | `inventory-frontend` |

> 服务发现：网关路由 `lb://inventory-service` 不变；本地单机调试时 Eureka 控制台（5102）显示 `INVENTORY-SERVICE`、`INVENTORY-GATEWAY`；Docker 集群部署时任一节点（8761/8762/8763）均会显示业务服务、网关及 3 个对等节点 `INVENTORY-EUREKA-SERVER`。

## 快速启动

```bash
# 后端（需要 JDK 21 + Maven 3.9+）
cd backend
mvn clean install          # 触发 Flyway 迁移 → jOOQ 代码生成 → 打包 4 个模块
mvn test                   # 63 个后端测试（纯单元 + MockMvc 接口集成，内存 H2 自动回滚）

# Eureka 注册中心：本地调试默认单机模式（5102，无需 profile）
mvn -pl inventory-eureka-server spring-boot:run   # http://localhost:5102

# 再分别开 2 个终端启动业务服务与网关（客户端 defaultZone 默认指向 localhost:5102）
mvn -pl inventory-service spring-boot:run         # http://localhost:5101（H2 控制台 /h2-console）
mvn -pl inventory-gateway spring-boot:run         # http://localhost:5100（前端统一入口）

# 前端（需要 Node 18+）
cd frontend
npm install
npm run dev                # http://localhost:5173，/api 默认代理到 Docker 网关 6081（可用 VITE_PROXY_TARGET 覆盖）
npm test                   # 53 个前端测试（Vitest + jsdom + @vue/test-utils）
npm run build              # vue-tsc 类型检查 + vite 构建
```

> 端口：本地运行环境统一使用 5100~5199（Eureka 单机 5102、业务服务 5101、网关 5100、前端 5173）；本地三节点集群脚本占用 5110 / 5111 / 5112；Docker 部署容器内仍为 8761 / 9091 / 8080，宿主机映射与统一入口为 5080、网关直连 6081。若被占用可修改各模块 `application.yml`（网关通过 Eureka 服务发现路由，业务端口变化无需改网关）。
> 前端代理：dev 模式 `/api` 默认指向 `http://localhost:6081`（Docker 网关）；若使用本地 `mvn spring-boot:run` 启动的网关 5100，在 `frontend/.env.local` 写入 `VITE_PROXY_TARGET=http://localhost:5100`。代理目标未启动时页面会报 503 Service Unavailable。
> 数据：本地 H2 文件库 `D:\Users\CXH\chixuehui-data\database\home-inventory\service.mv.db`（Docker 部署通过卷挂载同一目录到 `/database`），首次启动自动执行 Flyway V1~V4；种子账号明文密码在启动时自动升级为 BCrypt。
> 依赖：`frontend/package-lock.json` 不入库，前端依赖统一使用 `npm install`。

## Docker 部署（一键发布）

> 实际部署操作见 [deploy/HELP.md](deploy/HELP.md)，目录介绍见 [deploy/README.md](deploy/README.md)。源码通过 **git clone GitHub 仓库** 获取（不再 `npm pack`），构建后由 Nginx + Gateway + Service + Eureka 3 节点集群运行。

```powershell
# Windows PowerShell（在仓库根目录执行；如未放开脚本策略用 -ExecutionPolicy Bypass）
powershell -ExecutionPolicy Bypass -File deploy\publish.ps1
```

```bash
# Git Bash / Linux / macOS
bash deploy/publish.sh
```

本地发布后入口：`http://localhost:5080/`；网关直连 `http://localhost:6081/api/`；Eureka 控制台 `http://localhost:8761/ | :8762/ | :8763/`。

已部署的在线服务（可直接使用）：[https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX](https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX)（演示账号 `admin / 123456`）。

### Eureka 本地单机 / Docker 集群

- **本地调试（默认）**：`application.yml` 为单机模式（端口 5102，`register-with-eureka: false`、`fetch-registry: false`），`inventory-service` 与 `inventory-gateway` 默认 `defaultZone` 指向 `http://localhost:5102/eureka/`，直接单节点启动即可调试；同机三节点演练脚本使用 5110 / 5111 / 5112。
- **Docker 部署（集群）**：集群配置放在 `application.yml` 的 `chixuehuidocker` profile 段（单文件多文档，用 `---` 分隔，原 `application-chixuehuidocker.yml` 已合并），仅当 `--spring.profiles.active=chixuehuidocker`（可追加 `peer2` / `peer3`）时生效；3 个容器内统一监听 8761，通过 compose 服务名互访并在三节点间复制注册表。细节见 [backend/inventory-eureka-server/README.md](backend/inventory-eureka-server/README.md)。

| 节点 | 激活 Profile | 容器内端口 / 宿主机端口 | `defaultZone`（指向其余节点） | `my-url` |
|---|---|---|---|---|
| peer1 | `chixuehuidocker` | 8761 / 8761 | `http://inventory-eureka-peer2:8761/eureka/,http://inventory-eureka-peer3:8761/eureka/` | `http://inventory-eureka-peer1:8761/eureka/` |
| peer2 | `chixuehuidocker,peer2` | 8761 / 8762 | `http://inventory-eureka-peer1:8761/eureka/,http://inventory-eureka-peer3:8761/eureka/` | `http://inventory-eureka-peer2:8761/eureka/` |
| peer3 | `chixuehuidocker,peer3` | 8761 / 8763 | `http://inventory-eureka-peer1:8761/eureka/,http://inventory-eureka-peer2:8761/eureka/` | `http://inventory-eureka-peer3:8761/eureka/` |

### 测试布局

| 层 | 位置 | 覆盖 |
|---|---|---|
| 后端纯计算单测 | `backend/inventory-service/src/test/java/io/github/ricewines/inventory/domain/` | `ForecastMath`（12）、`ValuationCalculator`（6）、`ExpiryPolicy`（3）、`LocationCodes`（5） |
| 后端接口集成测 | `backend/inventory-service/src/test/java/io/github/ricewines/inventory/` | `AuthApiTest`、`InventoryApiTest`、`LocationApiTest`、`ConsumptionApiTest`、`SystemApiTest`、`TemporalApiTest`、`H2ConsoleAccessTest`（真实 Spring 上下文 + 内存 H2 + 完整过滤链，`@Transactional` 回滚） |
| 前端单测 | `frontend/src/**/__tests__/*.spec.ts` | `calc`、`http`、`app`、`auth`、`AppShell`、`device`、`location`、`notify` |

> 集成测试使用 `src/test/resources/application-test.yml`（内存 H2、关闭 Eureka 客户端与定时巡检 `inventory.scan.enabled=false`），不影响本地文件库。

演示账号：`admin / 123456`、`池老师 / 8888`。

## 制品发布（GitHub / Maven Central / npm）

工程通过根目录 `version.txt` 统一版本源，一次发布同时覆盖三个目标：后端 jar 发布到 Maven Central、前端包发布到 npm、源码 Tag/Release 与站点文档发布到 GitHub。完整命令与凭据配置见 [release/HELP.md](release/HELP.md)（目录介绍见 [release/README.md](release/README.md)）。

| 目标 | 产物 | 触发 | 说明 |
|---|---|---|---|
| GitHub | 源码 Tag / Release、Maven 站点文档 | `git push origin v<Version>` | CI 自动创建 Release，站点发布到 `gh-pages` |
| Maven Central | 后端 4 个 jar + sources + javadoc（GPG 签名） | `mvn clean deploy -Dspring-boot.repackage.skip=true` | 坐标 `io.github.ricewines:inventory-*` |
| npm | 前端 `inventory-frontend` 包 | `npm publish --access public` | 含 `dist/` 与 `src/` |

- 版本统一：发布前将根目录 `version.txt` 写入 `backend/pom.xml`（`mvn versions:set`）与 `frontend/package.json`（`npm pkg set`）。
- CI 自动发布：`.github/workflows/release.yml` 在推送 `v*` 标签时执行上述三条链路，所需 Secrets（`MAVEN_CENTRAL_USERNAME/PASSWORD`、`GPG_PRIVATE_KEY`、`GPG_PASSPHRASE`、`NPM_TOKEN`）见 HELP.md 第八节。
- 验证请求样例见 `release/http/PublishVerify.http`。

---

池老师出品
