# home-inventory 发布操作手册

本文档整理 home-inventory 的**统一版本管理**与三条发布链路：**GitHub 版本发布**、**Maven Central 制品发布**、**npm 包发布**，以及站点文档发布与 GPG 签名配置。

> 工程仓库：`https://github.com/ricewines/home-inventory.git`
> Maven 坐标：`io.github.ricewines:inventory-*`
> npm 包名：`inventory-frontend`
> 统一版本环境变量：`INVENTORY_VERSION`（与 `deploy/` 的 Docker 发布共用）

## 目录

- [一、环境准备](#一环境准备)
- [二、版本管理](#二版本管理)
- [三、Git / GitHub 版本发布](#三git--github-版本发布)
- [四、Maven Central 发布](#四maven-central-发布)
- [五、npm 包发布](#五npm-包发布)
- [六、站点文档发布](#六站点文档发布)
- [七、GPG 签名配置](#七gpg-签名配置)
- [八、CI 自动发布](#八ci-自动发布)
- [九、发布检查清单](#九发布检查清单)

---

## 一、环境准备

执行发布或构建前，先完成 JDK、Node、版本号与凭据环境变量配置。发布目录位于工程根的 `release/`。

### 1. macOS

读取 `release/version.txt`，配置 JDK 21 与版本变量：

```shell
cd ~/IdeaProjects/ricewines/home-inventory
export INVENTORY_VERSION=$(cat release/version.txt | tr -d '\n' | tr -d ' ')
export JAVA_HOME="~/Library/Java/JavaVirtualMachines/openjdk-21/Contents/Home"
export PATH="$HOME/AppData/Roaming/JetBrains/IntelliJIdea2026.3/node/versions/26.13.1/bin:$PATH"

# 校验配置
echo "INVENTORY_VERSION=$INVENTORY_VERSION"
echo "JAVA_HOME=$JAVA_HOME"
"$JAVA_HOME/bin/java" -version
mvn -v
node -v && npm -v
```

### 2. Windows 11 PowerShell

#### 配置环境变量

编辑本机私密环境变量文件（存放 `INVENTORY_VERSION`、`MAVEN_CENTRAL_USERNAME`、`MAVEN_CENTRAL_PASSWORD`、`GPG_PASSPHRASE`、`NPM_TOKEN` 等敏感值，**切勿提交到仓库**）：

```powershell
edit D:\Users\CXH\data\secret\.env.secret.txt
```

从文件加载环境变量到当前 PowerShell 进程，并配置 JDK 21 与 IDE 内置 Node：

```powershell
$secretFile = "D:\Users\CXH\data\secret\.env.secret.txt";
Get-Content $secretFile | ForEach-Object {
    $line = $_.Trim()
    if ($line -and !$line.StartsWith("#")) {
        $index = $line.IndexOf("=")
        $key = $line.Substring(0, $index).Trim()
        $value = $line.Substring($index + 1).Trim()
        [Environment]::SetEnvironmentVariable($key, $value, "Process")
    }
};
$env:JAVA_HOME = "C:\Users\chixu\.jdks\ms-21.0.13.1";
$env:PATH += ";" + $env:JAVA_HOME + "\bin;" + $env:USERPROFILE + "\AppData\Roaming\JetBrains\IntelliJIdea2026.3\node\versions\26.13.1\";

# 校验配置
echo "JAVA_HOME=$env:JAVA_HOME";
& "$env:JAVA_HOME\bin\java.exe" -version;
cd ~\IdeaProjects\ricewines\home-inventory\backend;
./mvnw -v;
node -v; npm -v;
echo "INVENTORY_VERSION=$env:INVENTORY_VERSION";

# 切换到工程目录
cd ~\IdeaProjects\ricewines\home-inventory;
```

> JDK 需 **21+**（jOOQ 3.21 代码生成插件要求）。Node 需 **18+**。

---

## 二、版本管理

`release/version.txt` 是唯一版本源。发布前把它写入全部 Maven 模块与前端 `package.json`，保持三处版本一致。

### 1. 确定版本号（唯一版本源：release/version.txt）

`release/version.txt` 是唯一权威版本源，**发布前必须存在且不能删除**。首次发布或升版本时，先改它，再由它驱动 Maven 与前端版本：

```powershell
# 升版本示例：把 1.0.0 改为 1.0.1（只改这一处，下面第 2/3 步会自动同步）
Set-Content release\version.txt -Value "1.0.1" -NoNewline -Encoding utf8;
$env:INVENTORY_VERSION = (Get-Content release\version.txt -Raw).Trim();
echo "INVENTORY_VERSION=$env:INVENTORY_VERSION";
```

> 常见错误：只更新了 `backend/pom.xml` 和 `frontend/package.json` 却漏掉 `version.txt`，或误删了 `version.txt`，都会导致第 4 步校验失败。三处版本必须一致。

### 2. 统一更新所有 Maven 模块版本

在 `backend/` 目录执行：

```powershell
cd backend;
.\mvnw versions:set --define "newVersion=$env:INVENTORY_VERSION" -DgenerateBackupPoms=false;
cd ..;
```

> 本项目使用系统 Maven（无 `mvnw`），改为：`mvn versions:set --define "newVersion=$env:INVENTORY_VERSION" -DgenerateBackupPoms=false`。

### 3. 统一更新前端 package.json 版本

```powershell
cd frontend;
if ([string]::IsNullOrWhiteSpace($env:INVENTORY_VERSION)) { throw "INVENTORY_VERSION 未设置" }
npm pkg set "version=$env:INVENTORY_VERSION";
cd ..;
```

### 4. 版本一致性校验

以 `release/version.txt` 为权威版本源，读取三处版本逐一比对。注意：`package.json` 含中文且无 BOM，Windows PowerShell 5.1 下必须加 `-Encoding UTF8`，否则 `Get-Content -Raw` 按 GBK 解码会乱码，导致 `ConvertFrom-Json` 失败、`$pkgVersion` 取到空值而误报"版本不一致"。

```powershell
$versionTxt = (Get-Content release\version.txt -Raw).Trim();
$pkgVersion = (Get-Content frontend\package.json -Raw -Encoding UTF8 | ConvertFrom-Json).version;
$pomVersion = ([xml](Get-Content backend\pom.xml -Raw -Encoding UTF8)).project.version;
Write-Host "version.txt : $versionTxt";
Write-Host "backend pom : $pomVersion";
Write-Host "frontend pkg: $pkgVersion";
if ($versionTxt -eq $pkgVersion -and $versionTxt -eq $pomVersion) {
    Write-Host "版本一致，可继续发布"
} else {
    throw "版本不一致！version.txt=$versionTxt, pom=$pomVersion, pkg=$pkgVersion"
}
```

> 不再依赖 `$env:INVENTORY_VERSION`：该变量由第一节的环境文件加载，若新开 PowerShell 会话或跳过加载会为空，直接拿它和版本号比较必然失败。改为从 `version.txt` 直接读取，校验更可靠。需要导出给后续发布命令时，可在校验通过后执行 `$env:INVENTORY_VERSION = $versionTxt`。

---

## 三、Git / GitHub 版本发布

### 1. 提交版本变更并拉取主线

```powershell
git add .;
git commit -m "release: 发布版本 $env:INVENTORY_VERSION";
git pull origin main --rebase;
$tag = "v$env:INVENTORY_VERSION";
git tag -a $tag -m "发布版本 $env:INVENTORY_VERSION";
```

### 2. 推送分支和 Tag

```powershell
git push origin dev_chixh;
git push origin $tag;
```

> 当前开发分支为 `dev_chixh`，代码推送到该分支；推送 `v*` 标签会触发 GitHub Actions 自动发布到 Maven Central 与 npm（见第八节），并生成 GitHub Release。

### 3. 创建 GitHub Release（可选，命令行）

```powershell
# 需安装 GitHub CLI 并已 gh auth login
gh release create $tag --title "v$env:INVENTORY_VERSION" --generate-notes;
```

---

## 四、Maven Central 发布

后端 4 个模块（inventory-common / inventory-eureka-server / inventory-gateway / inventory-service）通过 `central-publishing-maven-plugin` 发布到 Maven Central（Sonatype Central Portal），发布时自动附带 sources、javadoc 并用 GPG 签名。

### 1. 配置发布凭据

在本机 `~/.m2/settings.xml` 中配置 id 为 `central` 的 server（与 pom 中 `publishingServerId=central` 对应）：

```xml
<settings>
  <servers>
    <server>
      <id>central</id>
      <username>${env.MAVEN_CENTRAL_USERNAME}</username>
      <password>${env.MAVEN_CENTRAL_PASSWORD}</password>
    </server>
  </servers>
</settings>
```

> 模板见 `release/settings-central.xml.example`。Central Portal 的用户名/密码在 https://central.sonatype.com/account 生成「Generate User Token」。

### 2. 执行发布

在 `backend/` 目录执行（跳过 spring-boot repackage 以发布普通 jar 供依赖引用）：

```powershell
cd backend;
mvn clean deploy -Dspring-boot.repackage.skip=true;
cd ..;
```

发布任务在 https://central.sonatype.com/publishing 查看，校验通过后约 10~30 分钟同步至 https://repo1.maven.org/maven2/io/github/ricewines/ 。

### 3. 常规构建（不发布）

```powershell
cd backend;
mvn clean package;             # 触发 Flyway 迁移 → jOOQ 代码生成 → 打包
mvn test;                      # 后端全量测试（57 个）
cd ..;
```

---

## 五、npm 包发布

前端工程 `inventory-frontend` 发布到 npm registry。发布前确认 `package.json` 的 `name`、`version`、`files`、`publishConfig` 已按发布态配置。

### 1. 配置 npm 凭据

```powershell
# 交互式登录（写入 ~/.npmrc）
npm login

# 或使用 CI Token（不落盘到仓库）
npm config set //registry.npmjs.org/:_authToken "$env:NPM_TOKEN"
```

> 作用域包或私有仓库需在 `publishConfig.registry` 指定，`package.json` 已预留。

### 2. 构建与校验

```powershell
cd frontend;
npm ci;
npm test;
npm run build;
npm pack --dry-run;            # 预览将发布的文件清单
cd ..;
```

### 3. 发布当前包

```powershell
cd frontend;
npm publish --access public;
cd ..;
```

> 首次发布 public 包需带 `--access public`；后续同版本不可重复发布，需先执行第二节的版本管理递增版本号。

---

## 六、站点文档发布

Maven 站点文档（含 Javadoc、项目报告）发布到 `gh-pages` 分支，配合 GitHub Pages 使用。

在 `backend/` 目录依次执行：

```powershell
cd backend;

# 生成站点文档
mvn site:site;

# 在本地生成预览站点
mvn site:stage;

# 发布站点到配置的 SCM 仓库（gh-pages 分支）
mvn scm-publish:publish-scm -s "$RUNNER_TEMP/site-settings.xml";

cd ..;
```

本地手动执行时，先准备仅含 github server 的 settings（凭据为 GitHub PAT）：

```xml
<settings>
  <servers>
    <server>
      <id>github</id>
      <username>x-access-token</username>
      <password>${GITHUB_TOKEN}</password>
    </server>
  </servers>
</settings>
```

发布完成后可清理构建产物：

```powershell
Remove-Item -Recurse -Force backend\target;
```

---

## 七、GPG 签名配置

GPG 工具下载地址：[gpg4win](https://www.gpg4win.org/)

1. 安装后生成密钥（RSA 4096），设置与 `developer` 邮箱一致的身份：`chixuehui@hotmail.com`。
2. 导私钥用于 CI：`gpg --armor --export-secret-keys <KEY_ID>`，内容存入密钥管理与 GitHub Secrets `GPG_PRIVATE_KEY`。
3. 推送公钥至密钥服务器（Central 校验需要）：

```powershell
gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>;
gpg --keyserver keys.openpgp.org --send-keys <KEY_ID>;
```

4. Maven Central 签名校验、密钥导入等 CI 细节见 `.github/workflows/release.yml` 中的注释与步骤。

---

## 八、CI 自动发布

`.github/workflows/release.yml` 在推送 `v*` 标签时触发，完成：

1. checkout + 缓存 Maven 依赖；
2. 导入 GPG 私钥、配置 JDK 21 与 Central server-id；
3. `mvn clean deploy -Dspring-boot.repackage.skip=true` → Maven Central；
4. `mvn site:site` + `mvn site:stage` + `mvn scm-publish:publish-scm` → gh-pages；
5. `npm ci && npm run build && npm publish --access public` → npm。

需在 GitHub 仓库 **Settings → Secrets and variables → Actions** 配置：

| Secret | 用途 |
|---|---|
| `MAVEN_CENTRAL_USERNAME` | Central Portal User Token 用户名 |
| `MAVEN_CENTRAL_PASSWORD` | Central Portal User Token 密码 |
| `GPG_PRIVATE_KEY` | GPG 私钥（armor） |
| `GPG_PASSPHRASE` | GPG 密钥口令 |
| `NPM_TOKEN` | npm access token |
| `GITHUB_TOKEN` | 由 Actions 自动提供，需 `contents: write` 权限 |

> 工作流 `permissions.contents: write`，用于推送 `gh-pages` 站点分支与创建 Release。

---

## 九、发布检查清单

| # | 检查项 | 命令 / 位置 |
|---|---|---|
| 1 | 版本号三处一致 | `release/version.txt` = `backend/pom.xml` = `frontend/package.json` |
| 2 | 后端测试通过 | `cd backend && mvn test`（JDK 21） |
| 3 | 前端测试与构建通过 | `cd frontend && npm test && npm run build` |
| 4 | GPG 公钥已上传 | `gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>` |
| 5 | Central 凭据可用 | `~/.m2/settings.xml` 中 id=`central` |
| 6 | npm 已登录 | `npm whoami` |
| 7 | Tag 已推送 | `git push origin v$env:INVENTORY_VERSION` |
| 8 | CI 发布成功 | GitHub Actions 页面 + Central Portal + npm 包页面 |

---

池老师出品
