# deploy 部署目录（Docker 一键发布）

> **池老师出品** — 本文件仅介绍目录结构、部署架构与文件用途；**实际部署操作请按 [HELP.md](HELP.md) 执行**。

## 目录定位

| 文档 | 职责 |
|---|---|
| [HELP.md](HELP.md) | **部署操作手册**：前置条件、一键发布命令、参数说明、手动发布、验证、运维与常见问题 |
| README.md（本文件） | 目录介绍：部署形态、服务架构、文件清单与相关入口 |

## 部署架构

| 服务（compose） | 镜像 | 宿主机端口 → 容器端口 | 说明 |
|---|---|---|---|
| `inventory-nginx` | `nginx:1.31` | `5080 → 80` | **统一入口**：托管前端 `dist`，`/api/` 反向代理到网关 |
| `inventory-gateway` | `liberica-runtime-container:jre-25-slim-musl` | `6081 → 8080` | Spring Cloud Gateway，`lb://inventory-service` 路由 |
| `inventory-service` | 同上 | `127.0.0.1:6091 → 9091` | 业务服务（H2 文件库，卷挂载 `/database`）；**仅本地可访问，外部网络不可达** |
| `inventory-eureka-peer1` | 同上 | `8761 → 8761` | Eureka 集群节点 1（`chixuehuidocker`） |
| `inventory-eureka-peer2` | 同上 | `8762 → 8761` | Eureka 集群节点 2（`chixuehuidocker,peer2`） |
| `inventory-eureka-peer3` | 同上 | `8763 → 8761` | Eureka 集群节点 3（`chixuehuidocker,peer3`） |

- 所有容器加入外部网络 `shared`，与其它 chixuehuidocker 项目共用。
- 源码从 GitHub 仓库克隆后本地构建，不使用 `npm pack` 拉取前端包。
- 版本号由 `INVENTORY_VERSION` 控制（根目录 `version.txt` 为唯一版本源），`frontend/package-lock.json` 不入库，前端依赖统一 `npm install`。

## 文件清单

| 文件 | 用途 |
|---|---|
| `HELP.md` | **实际部署执行文档**（一键发布、手动发布、验证、运维、FAQ） |
| `docker-compose.yaml` | 6 个容器的编排：Nginx / Gateway / Service / 3 个 Eureka 节点 |
| `nginx.conf` | 前端静态资源托管与 `/api` 反向代理配置 |
| `publish.ps1` | Windows PowerShell 一键发布脚本（GitHub 拉源码 → 构建 → compose up → 健康检查） |
| `publish.sh` | Git Bash / Linux / macOS 一键发布脚本 |
| `http/Inventory.http` | 冒烟请求样例 |

## 发布后入口

- 本地发布：`http://localhost:5080/`；网关直连 `http://localhost:6081/api/`；Eureka `8761 / 8762 / 8763`。
- 在线演示：[https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX](https://home-inventory-16089.app.workbuddy.host/?sharecode=LEMZQD3HSX)（演示账号 `admin / 123456`）。

## 相关入口

- 实际部署执行：[HELP.md](HELP.md)
- 制品发布（GitHub / Maven Central / npm）：[../release/HELP.md](../release/HELP.md)
- 项目总览：[../README.md](../README.md)（English: [../README.en.md](../README.en.md)）
