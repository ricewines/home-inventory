# release 发布目录（制品发布）

本文件仅介绍 release 目录定位与文件清单；**实际发布操作请按 [HELP.md](HELP.md) 执行**。

> 池老师出品

| 文档 | 职责 |
|---|---|
| [HELP.md](HELP.md) | **发布操作手册**：环境准备、版本管理、GitHub 版本发布、Maven Central 发布、npm 发布、站点文档发布、GPG 配置、CI 自动发布、检查清单 |
| README.md（本文件） | 目录介绍：文件清单、三条发布链路与相关入口 |

## 文件清单

| 文件 | 用途 |
|---|---|
| `HELP.md` | 发布操作手册（实际执行文档） |
| `settings-central.xml.example` | Maven Central / GPG 凭据的 settings 模板（敏感值走环境变量） |
| `http/` | 发布后用于验证 Central 与 npm 制品可访问性的 HTTP 请求样例 |

- 统一版本源位于仓库根目录 [`../version.txt`](../version.txt)（当前 `1.0.2`），发布前写入 Maven 与前端 `package.json`。
- 前端 `package-lock.json` 不入库，npm 依赖安装统一使用 `npm install`。

## 三条发布链路

| 目标 | 产物 | 触发方式 | 目标地址 |
|---|---|---|---|
| GitHub | 源码 Tag / Release、站点文档 | `git push origin v<Version>` | `https://github.com/ricewines/home-inventory` |
| Maven Central | 后端 4 个 jar + sources + javadoc（GPG 签名） | `mvn clean deploy` 或 Tag 触发 CI | `https://central.sonatype.com` |
| npm | 前端 `inventory-frontend` 包 | `npm publish` 或 Tag 触发 CI | `https://www.npmjs.com` |

## 快速入口

- 实际发布执行：[HELP.md](HELP.md)
- Docker 部署执行：[../deploy/HELP.md](../deploy/HELP.md)（目录介绍：[../deploy/README.md](../deploy/README.md)）
- 项目总览：[../README.md](../README.md)（English: [../README.en.md](../README.en.md)）
- CI 工作流见 [../.github/workflows/release.yml](../.github/workflows/release.yml)
