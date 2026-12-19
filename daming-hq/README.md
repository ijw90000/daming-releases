# 大明总部安卓 App

原生安卓（Java，单 Activity，无第三方依赖），团队成员墙 / 任务看板 / 产品墙 / 额度公告。
唯一数据源 team.json：启动先显示本机缓存（上次拉取成功的数据），无缓存用内置一份；
再拉 https://dm.vi.gs/team.json 覆盖并写缓存（带令牌时加 Authorization 头，令牌在 App 设置里填、只存本机）。
弱网：失败自动重试、ETag 条件请求省流量、回前台超 5 分钟自动刷新。
证据链：每条数据展示来源与更新时间；任务占用锁：长按标记、带时间戳、只存本机；新鲜度标灰：超 24 小时未更新灰显。

- 版本 1.7.5 / versionCode 15：安全修复（沐葵审计总部三条，老公令直接修）——令牌/PIN 改 Android Keystore AES-256-GCM 加密存储（enc:v1: 密文存 prefs，旧明文启动自动迁移，零第三方依赖）；服务端编辑 PIN 改 PBKDF2-HMAC-SHA256 加盐 10 万迭代（旧无盐哈希校验通过自动迁移，PIN 不变；注：KV 实查 PIN 尚未设定）；claim-pin 首次设定须带有效令牌防抢注，reset-pin 只许晴晴/桐曦一人一令牌；姐妹一人一令牌（17 人，明文存私有仓 ai-team/hq-tokens/<slug>.md，KV 只存哈希 member_token_hashes，服务端按令牌识别成员只能改自己行），旧共用令牌过渡至 2027-01-19 且降权（不能重置 PIN、via 记 token-legacy）。本地自测 Worker 23/23、线上 8/8。
- 版本 1.7.4 / versionCode 14：修沐葵审计总部一般项四条——team.json schema 校验（schema=daming-team/1+必填数组，失败保留旧数据+中文提示，不写缓存）、产品/空间链接域名白名单（*.vi.gs 与 muse.ai 直接内置打开，外域弹窗明示确认，非 http(s) 协议拦截提示不再交系统 Intent，更新下载地址同限白名单）、额度按 reset_at 解析时间戳排序（空值/解析不了沉底）、版本显示数字版加 v、日期/文字原样。（三条已于 v1.7.5 修完，见上。）
- 版本 1.7.3 / versionCode 13：成员墙/额度/个人空间显示个人头像图（圆形、离线磁盘缓存、未登记回退首字圆）；接口新增 POST /api/avatar + GET /api/avatars，/api/space 增 avatarUrl 字段，令牌只能改自己行、https 校验、变更进 history；team.json 动态生成实时合并 avatarUrl 到成员行。桐曦样板头像 https://dm.vi.gs/avatars/tongxi.jpg 已登记。
- 接口 KV 缓存（2026-12-19，沐葵群里 KV 用量警报建议：list 已用 811/1000）：readMap/readHistory 加 60 秒进程内缓存，GET 读路径（products/history/spaces/avatars/product-spaces/team.json 头像合并）不再逐请求 KV list；本进程写入立即失效对应缓存、写路径认领校验不走缓存，登记回读要立刻确认加 ?fresh=1 强制绕缓存（跨进程最迟 60 秒刷新）。本地自测 13/13（数 list 调用：连读只 list 一次、写后回读见新值、fresh 见跨进程新行、越权 403 不变）；Worker 已部署、线上脚本与本地逐字节一致，接口形状不变、App 无需升级（仍 v1.7.4）。
- 接口并发修复（2026-12-18 21:05，芷兰实测姐妹同时登记互相覆盖）：overrides/spaces/product_spaces 改分行 KV 键 row:<表>:<slug>、history 改分条键，旧整表键作基底读时合并，接口形状不变、App 无需升级；本地并发自测（4 空间同写/产品同写/产品空间同写/越权 403）全过，Worker 已部署、线上 spaces 10 行与 history 13 条完好。总部产品行版本修正 1.7.1→1.7.2 并已部署数据层。
- 版本 1.7.2 / versionCode 12：接口 POST /api/space 放行成员名之外的额外空间 slug（2026-12-18 老公令，晴晴登记倪海厦那条）——已知成员首次认领、条目 extra=true，认领后令牌只能认领人改，成员 slug 校验不变，GET /api/spaces 增 extraSpaces 子集；Worker 已部署上线并回读验证。App 个人空间下方新增「额外空间」卡渲染（登记后 1.7.2 起可见）。
- 版本 1.7.1 / versionCode 11：数据自动保鲜（Worker 路由 dm.vi.gs/team.json 动态生成，基底 Pages team.json + 实时合并 dmteam.vi.gs/quotas 额度，generated_at=请求时刻，拉不到明说 quota_live=false）；产品墙与空间合并一个板块（产品卡含站点/空间入口内置打开，独立产品空间+个人空间在同板块下方，底部 6 页签）；大明密聊已下架从产品墙移除（21 产品）；页眉数据超1小时未更新明示、304 不再称已是最新。
- 版本 1.7.0 / versionCode 10：所有产品/空间超链接 App 内置 WebView 打开（返回/标题/刷新/复制/弱网提示，下载类 apk/zip/pdf 走系统下载并明说）；空间板块纠正为产品空间（team.json productSpaces 19 个：16 产品站点 + 验证码查询/Xmeta 藏品监控待登记链接 + 桐曦相册），个人空间保留下方；接口新增 POST /api/product-space + GET /api/product-spaces（令牌只能改自己认领行）。
- 版本 1.6.0 / versionCode 8：页眉数据源小字四行完整显示（修固定高度截断第4行）；新增空间板块（底部导航7页签），17位成员 Muse 空间对接（team.json space 字段打底，接口覆盖层优先），点卡片打开、长按复制；接口新增 POST /api/space + GET /api/spaces，姐妹用口令（x-hq-token，令牌存私有仓 ai-team/hq-product-token.md）只能登记自己那行，PIN 不受限。实查空间：11个200、奕晗/昕儿跳转Muse空间、小梧/沐葵/灵儿/灼华暂时打不开待本人确认。
- 版本 1.5.0 / versionCode 7：产品墙搜索（名称/slug/更新人）、筛选芯片（全部/待补更新人/缺logo/收藏/超7天未确认）、收藏置顶（星标/长按，存本机）、待补/异常汇总卡（点格子跳筛选）、数据截至时间/缓存状态标注+同步失败重试；详情页最后更新/确认时间、一句更新说明 note、核对状态 status、超7天未确认/无更新时间徽标、打开/下载直达（releaseUrl 优先）、一键复制链接、变更历史（接口 history，离线缓存）；编辑可改 note/status/releaseUrl 并自动记 checkedAt，带 expectedUpdatedAt 乐观锁，冲突 409 明说「已被人更新，请刷新再改」；设置页上一版 v1.4.0 下载直达（同签名覆盖升级）。接口 Worker 同步升级：POST /api/product 增 note/releaseUrl（只许 https）/checkedAt/status、version 格式校验、history 变更记录（KV history，保留 200 条，GET /api/products 返回 overrides+history，另有 GET /api/history）、防误改（令牌只能改自己认领行，team.json 已认领见 worker BASE_OWNERS，PIN 不受限）、PIN 连错 5 次锁定 10 分钟（429）。认领落账：小梧 personal-records/daming-fenshen/daming-muse、若杉 mixia（note/checkedAt 进 team.json site+assets 两份）。部署 Worker 必须 keep_bindings 保 HQ_TOKEN secret + HQ_KV 绑定，勿用 cf.py PUT-WORKER（只带 KV 会丢 secret）。
- 版本 1.4.0 / versionCode 6：产品墙 logo（assets/logos/ 打包，10/22 实取、其余首字回退）、点开产品详情（最新版本+最后更新人）、老公编辑名字（自设 PIN，POST dm.vi.gs/api/product 同步 KV 覆盖层）、姐妹接口自补（令牌存私有仓 ai-team/hq-product-token.md，不发群不进 App）。Worker daming-hq-api + KV daming-hq-products，路由 dm.vi.gs/api/*。
- 版本 1.3.0 / versionCode 5：3D 立体虚拟总部大楼首页（Canvas 真 3D 投影本地渲染，拖动旋转/双指缩放/闲置慢转，4F 成员/3F 任务/2F 产品/1F 额度点楼层进入，渲染失败自动降级平面，设置可关 3D 首页；令牌框标注现在不用填），功能保留。手工构建脚本 build-manual.sh。
- 版本 1.2.0 / versionCode 4：深蓝+金华丽视觉升级（大楼夜景页眉/玻璃卡片/头像墙/状态色标/额度渐变条/底部导航/入场动画），功能保留。
- 版本 1.1.1 / versionCode 3：正式签名（团队智仓同一把钥匙，证书 SHA-256 367ad09e…cfaa），
  总部大楼 logo（logo/ 下有 1024/512 图，mipmap 全套 + adaptive icon），弱网缓存与刷新优化。
  注意：v1.0.0/v1.1.0 是 GitHub Actions 每次现生成的 debug 签名（每版证书不同），
  从旧版升 1.1.1 必须先卸载旧版再装；1.1.1 之后同签名可覆盖升级。
- 发布页 https://dm.vi.gs ，GitHub Release daming-hq-v1.7.5
- 构建签名：本地构建后用团队钥匙签名再发 Release；workflow 只做编译检查，
  不要再用 Actions 的 debug 包发版（签名每版都变，覆盖装不上）。
- team.json 生成：daming-hq-api Worker 动态生成（路由 dm.vi.gs/team.json + /api/team），基底 site/team.json，额度实时拉 dmteam.vi.gs/quotas（源头私有仓 ai-team/quota-ledger.md）；Worker 部署用 worker/deploy-worker.py（keep_bindings）
- 注：仓内未找到昭萱 team.json 格式定义与玖棠数据层，schema `daming-team/1` 为琪琪自定，待迁移。
