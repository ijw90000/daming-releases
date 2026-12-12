# Muse Windows 客户端

Electron 壳加载 https://muse.ai，官方没有 Windows 版时自用。

功能：托盘（关闭窗口收进托盘）、开机自启（托盘菜单可开关）、单实例、窗口位置/大小记忆。
登录走网页正常流程，壳不存密码、不加任何采集。

构建：GitHub Actions（.github/workflows/muse-windows.yml，手动触发）在 windows-latest 上用 electron-builder 出 NSIS 安装包，发布到本仓 Release（tag muse-windows-v<版本>）。

本地开发：`npm install && npm start`；打包：`npm run dist`。
