# home-inventory Docker 部署操作手册（deploy/HELP.md）

> **池老师出品** — 本文件是 deploy 目录的**实际操作手册**，按步骤执行即可完成构建与部署；目录定位、文件清单与架构简介见 [README.md](README.md)。
> 参考 `home-deploy/chixuehuidocker/invest-page` 组织方式，将家庭全屋库存管理系统一键发布到 Docker。
> 与 invest-page 的区别：**源码统一从 GitHub 克隆**（后端 + 前端完整工程），不使用 `npm pack` 拉取前端包。

## 部署架构

| 服务（compose） | 镜像 | 宿主机端口 → 容器端口 | 说明 |
|---|---|---|---|
| `inventory-nginx` | `nginx:1.31` | `5080 → 80` | **统一入口**：托管前端 `dist`，`/api/` 反向代理到网关 |
| `inventory-gateway` | `liberica-runtime-container:jre-25-slim-musl` | `6081 → 8080` | Spring Cloud Gateway，`lb://inventory-service` 路由 |
| `inventory-service` | 同上 | `127.0.0.1:6091 → 9091` | 业务服务（H2 文件库，卷挂载 `/database`）；**仅本地可访问，外部网络不可达** |
| `inventory-eureka-peer1` | 同上 | `8761 → 8761` | Eureka 集群节点 1（`chixuehuidocker`） |
| `inventory-eureka-peer2` | 同上 | `8762 → 8761` | Eureka 集群节点 2（`chixuehuidocker,peer2`） |
| `inventory-eureka-peer3` | 同上 | `8763 → 8761` | Eureka 集群节点 3（`chixuehuidocker,peer3`） |

- 所有容器加入外部网络 `shared`（与其它 chixuehuidocker 项目共用）。
- 版本号通过 `INVENTORY_VERSION` 控制（默认 `1.0.0`），容器挂载 `~/run/home-inventory/.../<artifact>-${INVENTORY_VERSION}.jar`。
- 数据卷：`D:\Users\CXH\chixuehui-data\database:/database`，容器内 H2 路径 `jdbc:h2:/database/home-inventory/service`，与本地调试使用的数据库文件一致。

## 一键发布

### 前置条件

| 项 | 要求 |
|---|---|
| Docker Desktop | 已启动，可执行 `docker compose` |
| JDK | 21+（脚本自动探测 `JAVA_HOME` → `~/.jdks/ms-21*`） |
| Maven | 3.9+（`PATH` 中 `mvn` 或内置 `~/.workbuddy/binaries/maven/...`） |
| Node.js / npm | 18+（`PATH` 中 `npm`，或 JetBrains 内置 Node） |
| Git | 已安装（从 GitHub 克隆源码时需要） |
| 网络 | 可访问 GitHub（`https://github.com/ricewines/home-inventory.git`）；如需内网/私有仓库用 `-RepoUrl` 覆盖 |

### 执行

```powershell
# Windows PowerShell（在 home-inventory 根目录；若脚本执行策略受限，用 Bypass）
powershell -ExecutionPolicy Bypass -File deploy\publish.ps1

# 指定版本 / 拉取镜像 / 跳过测试
powershell -ExecutionPolicy Bypass -File deploy\publish.ps1 -Version 1.0.0 -Pull -SkipTests
```

```bash
# Git Bash / Linux / macOS（在 home-inventory 根目录）
bash deploy/publish.sh
bash deploy/publish.sh --version 1.0.0 --pull --skip-tests
```

### 脚本做了什么

1. **获取源码**：克隆/更新 GitHub 仓库到 `~/run/home-inventory`（已有 `.git` 则 `fetch --tags` 复用）；优先检出标签 `v<Version>`，标签不存在时使用默认分支并告警。
2. **构建后端**：`mvn -B clean package`（默认执行后端全部测试，`-SkipTests` / `--skip-tests` 可跳过），生成 3 个可执行 jar。
3. **构建前端**：`npm install --prefer-offline` + `npm run build`（`vue-tsc --noEmit && vite build`）生成 `dist`；`package-lock.json` 不入库，统一用 `npm install`。
4. **校验与同步**：校验版本号对应的 jar 与 `dist` 存在；使用 `-SourceDir` 本地源码构建时，将构建产物同步到 `~/run/home-inventory` 供容器挂载。
5. **启动容器**：确保 `shared` 网络存在，执行 `docker compose up -d --remove-orphans`。
6. **健康检查**：轮询 `POST http://localhost:5080/api/auth/login` 直到返回 `code=0`（Nginx → Gateway → Service → H2 全链路），超时输出 `docker compose ps` 并报错。

### 参数说明

| PowerShell 参数 | bash 参数 | 环境变量 | 默认 | 说明 |
|---|---|---|---|---|
| `-RepoUrl` | `--repo` | `INVENTORY_REPO` | `https://github.com/ricewines/home-inventory.git` | GitHub 仓库地址 |
| `-Version` | `--version` | `INVENTORY_VERSION` | `1.0.0` | 发布版本号（对应 jar 文件名与 git 标签 `v<Version>`） |
| `-SourceDir` | `--source-dir` | `INVENTORY_SOURCE_DIR` | 空 | 用本地源码目录替代 GitHub 克隆（本地验证/离线用） |
| `-SkipTests` | `--skip-tests` | — | 否 | 跳过 Maven 测试 |
| `-Pull` | `--pull` | — | 否 | 启动前 `docker compose pull` 更新基础镜像 |
| `-RunDir` | —（固定 `~/run/home-inventory`） | `INVENTORY_RUN_DIR`（bash） | `~/run/home-inventory` | 容器挂载的构建运行目录 |

## 手动发布（等价步骤，PowerShell）

```powershell
# 1. 从 GitHub 拉取完整源码（替代 npm pack）
New-Item -ItemType Directory -Path $HOME\run -Force | Out-Null
cd $HOME\run; if (Test-Path home-inventory) { Remove-Item -Recurse -Force home-inventory }
git clone https://github.com/ricewines/home-inventory.git
cd home-inventory; git checkout v1.0.1    # 标签不存在时可省略

# 2. 构建后端（JDK 21+，本项目使用系统 Maven，无 mvnw 包装器）
cd .\backend\; .\mvnw clean package "-Dmaven.javadoc.skip=true" "-Dmaven.source.skip=true"; cd ..

# 3. 构建前端（Node 18+）
cd .\frontend\; npm install; npm run build; cd ..
```

```powershell
# 4. 启动容器
cd ~\IdeaProjects\ricewines\home-inventory\deploy
# 先判断再创建：已存在则跳过，避免 "network with name shared already exists" 报错
if (-not (docker network ls --format '{{.Name}}' | Select-String -SimpleMatch 'shared')) { docker network create shared }
$env:INVENTORY_VERSION = "1.0.1"
docker compose pull; docker compose down
docker compose up -d
```

## 验证

```bash
# 1. 容器状态（6 个容器均 Up）
docker compose ps

# 2. 前端入口
curl -I http://localhost:5080/

# 3. 登录（经 Nginx → 网关 → 业务服务）
curl -s -X POST http://localhost:5080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"123456"}'

# 4. Eureka 三节点注册表：均应包含 INVENTORY-SERVICE / INVENTORY-GATEWAY / 3 个 INVENTORY-EUREKA-SERVER
for p in 8761 8762 8763; do curl -s "http://localhost:$p/eureka/apps" -H "Accept: application/json"; echo; done
```

更多请求样例见 `http/Inventory.http`。

## 常用运维

```bash
# 查看日志
docker compose logs -f inventory-service
docker compose logs -f inventory-gateway
docker compose logs -f inventory-eureka-peer1

# 停止（保留数据卷与构建目录）
docker compose down

# 重新发布新版本
powershell -ExecutionPolicy Bypass -File deploy\publish.ps1 -Version 1.0.1
```

## 本地调试 vs Docker 部署

| 场景 | Eureka 模式 | 激活方式 | 数据源 | 客户端 `defaultZone` |
|---|---|---|---|---|
| 本地调试 | **单机**（5102，不注册/不拉取） | 默认 `application.yml`，无需 profile | `D:\Users\CXH\chixuehui-data\database\home-inventory/service` | `http://localhost:5102/eureka/` |
| Docker 部署 | **3 节点集群**（peer 对等复制） | `application.yml` 的 `chixuehuidocker` profile 段（原 `application-chixuehuidocker.yml` 已合并）：`chixuehuidocker` / `chixuehuidocker,peer2` / `chixuehuidocker,peer3` | `jdbc:h2:/database/home-inventory/service`（卷挂载） | `http://inventory-eureka-peer1:8761/eureka/,...peer2...,...peer3...` |

> 集群模式下每个节点通过 `eureka.server.my-url` 声明自身完整 URL；同机多端口场景不配置时 `isThisMyUrl` 只比较 host，会把其余节点误判为自身，导致注册表不复制。

## 业务数据与端口冲突

- **数据**：宿主机 `D:\Users\CXH\chixuehui-data\database\home-inventory\service.mv.db`，Docker 与本地调试共用同一文件（不要同时启动两边，避免 H2 文件锁冲突）。
- **端口**：`5080`（入口）、`6081`（网关直连）、`6091`（业务服务）、`8761/8762/8763`（Eureka）。与 `invest-page`（7080）和 `seen-page`（9080）不冲突；如端口被占用，修改 `docker-compose.yaml` 中对应 `ports` 映射。

## 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 无法加载 `publish.ps1`（禁止运行脚本） | PowerShell 执行策略 | 用 `powershell -ExecutionPolicy Bypass -File deploy\publish.ps1` |
| `git clone 失败` | 网络或仓库地址/权限 | 确认可访问 GitHub；或 `-RepoUrl` 指定实际仓库；离线用 `-SourceDir` 本地源码 |
| 缺少构建产物 `<jar>` | 仓库代码版本号与 `-Version` 不一致 | 用与 `pom.xml` / `package.json` 一致的版本号（当前 `1.0.2`） |
| 健康检查超时 | 容器启动慢或上游报错 | `docker compose ps`，`docker compose logs --tail=200 inventory-service inventory-gateway` |
| `docker network create shared` 报已存在 | 其它项目已创建 | 忽略，脚本已自动判断 |
| 本地调试访问 5111/5112 失败 | 本地默认只有单机 5102 | 本地调试只启动 5102 即可；需要模拟三节点时用 `backend/inventory-eureka-server/scripts/start-cluster.*`（占用 5110/5111/5112） |
| 单机 Eureka 日志出现一次 `replica size seems to be empty` | 单机模式未配置对等节点，属正常提示 | 无需处理；集群模式才会复制注册表 |
| 外部访问 `http://<公网IP>:6091/h2-console` 不通 | 6091 仅绑定 `127.0.0.1`，设计上禁止外部网络访问 H2 控制台 | 正常安全策略；本地用 `http://localhost:6091/h2-console`（SA / 空密码）排查数据即可 |

---

池老师出品
