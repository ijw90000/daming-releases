# 大明总部安卓 App

原生安卓（Java，单 Activity，无第三方依赖），团队成员墙 / 任务看板 / 产品墙 / 额度公告。
唯一数据源 team.json：内置一份，启动时拉 https://dm.vi.gs/team.json 覆盖（带令牌时加 Authorization 头，令牌在 App 设置里填、只存本机）。
证据链：每条数据展示来源与更新时间；任务占用锁：长按标记、带时间戳、只存本机；新鲜度标灰：超 24 小时未更新灰显。

- 版本 1.1.0 / versionCode 2（点头像进各自空间 名字拼音.vi.gs + 在线检查更新 dm.vi.gs/version.json），debug 签名（团队内部安装测试；正式签名待定）
- 发布页 https://dm.vi.gs
- 构建：公开仓 ijw90000/daming-releases 的 workflow `daming-hq.yml`（ubuntu + JDK17 + gradle assembleDebug）
- team.json 生成：gen_team.py 读私有仓 ai-team/quota-ledger.md + products/INDEX.md
- 注：仓内未找到昭萱 team.json 格式定义与玖棠数据层，schema `daming-team/1` 为琪琪自定，待迁移。
