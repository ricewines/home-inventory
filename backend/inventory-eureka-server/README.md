# inventory-eureka-server

> **池老师出品** — 家庭全屋库存管理系统的服务注册与发现中心。
> 本地调试默认**单机模式**；Docker 部署时通过 `chixuehuidocker` profile 启用 **3 节点对等集群**。

## 模式一览

| 场景 | 配置来源 | 启动方式 | 端口 | 行为 |
|---|---|---|---|---|
| 本地调试（默认） | `src/main/resources/application.yml` | 无需 profile | 5102 | 单机；不向自身注册、不拉取注册表、关闭自我保护 |
| Docker 部署 | `src/main/resources/application.yml` 的 `chixuehuidocker` profile 段（原 `application-chixuehuidocker.yml` 已合并） | `--spring.profiles.active=chixuehuidocker[,peer2\|peer3]` | 容器内 8761（宿主机映射 8761/8762/8763） | 3 节点互为 peer，注册表对等复制、开启自我保护 |
| 本地模拟三节点（可选） | 同上 + `EUREKA_*` 环境变量覆盖 | `scripts/start-cluster.sh` / `scripts/start-cluster.cmd` | 5110 / 5111 / 5112 | 在本地用 `localhost` 端口模拟集群 |

## 本地调试（单机模式）

```bash
# 在 backend/ 下
mvn -pl inventory-eureka-server spring-boot:run       # http://localhost:5102

# 或运行已打包 jar
java -jar inventory-eureka-server/target/inventory-eureka-server-1.0.0.jar
```

- `register-with-eureka: false`、`fetch-registry: false`：单机不注册到自身、不拉取注册表。
- `enable-self-preservation: false`：调试时异常下线的实例可及时剔除。
- 业务客户端（`inventory-service`、`inventory-gateway`）默认 `defaultZone: http://localhost:5102/eureka/`；本地运行环境端口统一在 5100~5199（网关 5100、业务服务 5101、Eureka 单机 5102）。
- 单机启动日志会出现一次 `The replica size seems to be empty` 的 WARN，因为没有配置对等节点，属正常提示，不影响注册与发现。

## Docker 部署（集群模式）

部署栈与一键发布见仓库 [deploy/HELP.md](../../deploy/HELP.md)（实际部署操作）与 [deploy/README.md](../../deploy/README.md)（目录介绍）（`deploy/docker-compose.yaml` 启动 3 个 eureka 容器 + 业务服务 + 网关 + Nginx）。

| 节点 | compose 服务 / 容器 DNS | 激活 Profile | 容器内端口 | 宿主机端口 |
|---|---|---|---|---|
| peer1 | `inventory-eureka-peer1` | `chixuehuidocker` | 8761 | 8761 |
| peer2 | `inventory-eureka-peer2` | `chixuehuidocker,peer2` | 8761 | 8762 |
| peer3 | `inventory-eureka-peer3` | `chixuehuidocker,peer3` | 8761 | 8763 |

`application.yml` 的 `chixuehuidocker` / `peer2` / `peer3` profile 段中各节点配置：

| 节点 | `defaultZone`（指向其余节点，不含自身） | `my-url` |
|---|---|---|
| peer1 | `http://inventory-eureka-peer2:8761/eureka/,http://inventory-eureka-peer3:8761/eureka/` | `http://inventory-eureka-peer1:8761/eureka/` |
| peer2 | `http://inventory-eureka-peer1:8761/eureka/,http://inventory-eureka-peer3:8761/eureka/` | `http://inventory-eureka-peer2:8761/eureka/` |
| peer3 | `http://inventory-eureka-peer1:8761/eureka/,http://inventory-eureka-peer2:8761/eureka/` | `http://inventory-eureka-peer3:8761/eureka/` |

- 集群参数：`register-with-eureka: true`、`fetch-registry: true`、`enable-self-preservation: true`、`eviction-interval-timer-in-ms: 60000`、`peer-eureka-nodes-update-interval-ms: 60000`。
- **`my-url` 必填**：同机多端口部署时 Eureka 的 `PeerEurekaNodes.isThisMyUrl` 在未配置 `my-url` 时只比较 host，多个节点在同一 host 会被误判为自身，对等节点列表为空（日志 `The replica size seems to be empty`），注册表不会复制；显式声明各自完整 URL 后按 URL 精确识别。
- 客户端（`inventory-service`、`inventory-gateway`）在 `application.yml` 的 `chixuehuidocker` profile 段同时列出 3 个 peer 的容器地址，任一节点故障可自动切换。

## 本地模拟三节点集群（可选）

日常调试用单机即可；需要本地演练集群时使用脚本（脚本以 `chixuehuidocker` 集群配置启动，并通过 `EUREKA_PORT` / `EUREKA_HOST` / `EUREKA_MY_URL` / `EUREKA_DEFAULT_ZONE` 覆盖为 `localhost:5110/5111/5112`，均位于本地 5100~5199 端口段）：

| 环境 | 启动 | 停止 |
|---|---|---|
| Windows cmd | `scripts\start-cluster.cmd` | 关闭 3 个最小化的 `eureka-peerN` 窗口 |
| Git Bash / Linux / macOS | `bash scripts/start-cluster.sh` | `bash scripts/stop-cluster.sh` |

脚本会自动探测 JDK 21+、定位 jar（不存在则 Maven 打包）、等待三节点 `/actuator/health` 全部 `UP` 后打印地址；日志位于 `logs/peerN.log`（已加入 `.gitignore`）。

## 验证

```bash
# 单机
curl -s http://localhost:5102/actuator/health

# 集群：三节点健康检查 + 注册表（应含 INVENTORY-SERVICE / INVENTORY-GATEWAY / 3 个 INVENTORY-EUREKA-SERVER）
for p in 5110 5111 5112; do curl -s http://localhost:$p/actuator/health; echo; done
curl -s http://localhost:5110/eureka/apps -H "Accept: application/json" | grep -o '"instanceId":"[^"]*"'
```

## 配置与目录

```text
inventory-eureka-server/
├── README.md
├── pom.xml                                   # 模块坐标 io.github.ricewines:inventory-eureka-server
├── scripts/
│   ├── start-cluster.sh / stop-cluster.sh    # 本地模拟三节点（Git Bash / Linux / macOS）
│   └── start-cluster.cmd                     # 本地模拟三节点（Windows cmd）
└── src/main/
    ├── java/io/github/ricewines/inventory/eureka/InventoryEurekaServerApplication.java
    └── resources/
        └── application.yml                   # 本地单机（默认）+ Docker 集群（chixuehuidocker profile 段：peer1 默认 + peer2/peer3）
```

## 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 单机日志出现 `The replica size seems to be empty` | 单机模式无对等节点，属正常提示 | 无需处理 |
| 集群日志出现 `The replica size seems to be empty` 且注册表不同步 | 同机多端口未配置 `my-url`，其余节点被误判为自身 | 确认每个节点 `eureka.server.my-url` 与自身地址一致 |
| 本地模拟脚本提示端口被占用 | 上次实例未停或端口被占用 | 执行 `stop-cluster.sh` 或释放端口后重跑 |
| 提示未找到 JDK 21+ | 默认 `java` 低于 21 | 设置 `JAVA_HOME` 指向 JDK 21 |

---

池老师出品
