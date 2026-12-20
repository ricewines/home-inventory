# inventory-frontend

家庭全屋库存管理系统前端，基于 Vue 3 + Vant + TypeScript + Vite。

> 池老师出品

## 使用

```bash
npm install inventory-frontend
```

本包发布的是前端构建产物（`dist/`）与源码（`src/`）。完整工程与后端服务见
[home-inventory](https://github.com/ricewines/home-inventory)。

## 本地开发

```bash
npm install
npm run dev        # http://localhost:5173，/api 默认代理到 Docker 网关 6081
npm test           # Vitest 单元测试
npm run build      # vue-tsc + vite 构建
```

> 代理目标可用环境变量覆盖：在 `.env.local` 中设置 `VITE_PROXY_TARGET=http://localhost:5100`
> 即可指向本地 `mvn spring-boot:run` 启动的网关（本地端口范围 5100~5199）；接口返回 503 表示代理目标未启动。
