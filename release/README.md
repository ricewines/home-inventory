# release 发布目录

本目录集中管理 home-inventory 的三条制品发布链路与配套配置。

> 池老师出品

## 文件清单

| 文件 | 用途 |
|---|---|
| `HELP.md` | 发布操作手册：环境准备、版本管理、GitHub 版本发布、Maven Central 发布、npm 发布、站点文档发布、GPG 配置、CI 自动发布、检查清单 |
| `version.txt` | 统一版本源（`1.0.0`），发布前写入 Maven 与前端 package.json |
| `settings-central.xml.example` | Maven Central / GPG 凭据的 settings 模板（敏感值走环境变量） |
| `http/` | 发布后用于验证 Central 与 npm 制品可访问性的 HTTP 请求样例 |

## 三条发布链路

| 目标 | 产物 | 触发方式 | 目标地址 |
|---|---|---|---|
| GitHub | 源码 Tag / Release、站点文档 | `git push origin v<Version>` | `https://github.com/ricewines/home-inventory` |
| Maven Central | 后端 4 个 jar + sources + javadoc（GPG 签名） | `mvn clean deploy` 或 Tag 触发 CI | `https://central.sonatype.com` |
| npm | 前端 `inventory-frontend` 包 | `npm publish` 或 Tag 触发 CI | `https://www.npmjs.com` |

## 快速入口

- 完整步骤见 [HELP.md](HELP.md)
- Docker 部署见 [../deploy/README.md](../deploy/README.md)
- CI 工作流见 [../.github/workflows/release.yml](../.github/workflows/release.yml)
