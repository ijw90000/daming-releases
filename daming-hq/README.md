# 大明总部安卓 App

原生安卓（Java，单 Activity，无第三方依赖），团队成员墙 / 任务看板 / 产品墙 / 额度公告。
唯一数据源 team.json：启动先显示本机缓存（上次拉取成功的数据），无缓存用内置一份；
再拉 https://dm.vi.gs/team.json 覆盖并写缓存（带令牌时加 Authorization 头，令牌在 App 设置里填、只存本机）。
弱网：失败自动重试、ETag 条件请求省流量、回前台超 5 分钟自动刷新。
证据链：每条数据展示来源与更新时间；任务占用锁：长按标记、带时间戳、只存本机；新鲜度标灰：超 24 小时未更新灰显。

- 版本 1.4.0 / versionCode 6：产品墙 logo（assets/logos/ 打包，10/22 实取、其余首字回退）、点开产品详情（最新版本+最后更新人）、老公编辑名字（自设 PIN，POST dm.vi.gs/api/product 同步 KV 覆盖层）、姐妹接口自补（令牌存私有仓 ai-team/hq-product-token.md，不发群不进 App）。Worker daming-hq-api + KV daming-hq-products，路由 dm.vi.gs/api/*。
- 版本 1.3.0 / versionCode 5：3D 立体虚拟总部大楼首页（Canvas 真 3D 投影本地渲染，拖动旋转/双指缩放/闲置慢转，4F 成员/3F 任务/2F 产品/1F 额度点楼层进入，渲染失败自动降级平面，设置可关 3D 首页；令牌框标注现在不用填），功能保留。手工构建脚本 build-manual.sh。
- 版本 1.2.0 / versionCode 4：深蓝+金华丽视觉升级（大楼夜景页眉/玻璃卡片/头像墙/状态色标/额度渐变条/底部导航/入场动画），功能保留。
- 版本 1.1.1 / versionCode 3：正式签名（团队智仓同一把钥匙，证书 SHA-256 367ad09e…cfaa），
  总部大楼 logo（logo/ 下有 1024/512 图，mipmap 全套 + adaptive icon），弱网缓存与刷新优化。
  注意：v1.0.0/v1.1.0 是 GitHub Actions 每次现生成的 debug 签名（每版证书不同），
  从旧版升 1.1.1 必须先卸载旧版再装；1.1.1 之后同签名可覆盖升级。
- 发布页 https://dm.vi.gs ，GitHub Release daming-hq-v1.4.0
- 构建签名：本地构建后用团队钥匙签名再发 Release；workflow 只做编译检查，
  不要再用 Actions 的 debug 包发版（签名每版都变，覆盖装不上）。
- team.json 生成：gen_team.py 读私有仓 ai-team/quota-ledger.md + products/INDEX.md
- 注：仓内未找到昭萱 team.json 格式定义与玖棠数据层，schema `daming-team/1` 为琪琪自定，待迁移。
