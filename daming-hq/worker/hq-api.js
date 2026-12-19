// 大明总部产品数据接口：姐妹自补 / 老公编辑「产品版本 + 最后更新人」。
// GET  /api/products          公开只读，返回 overrides + history（最近 200 条变更）
// GET  /api/history           公开只读，只返回 history
// POST /api/product           写一条 {slug, updatedBy, version?, note?, releaseUrl?,
//                               checkedAt?, status?, expectedUpdatedAt?}
//                             鉴权：头 x-hq-token（一人一令牌，存私有仓 ai-team/hq-tokens/<slug>.md；
//                               旧共用令牌过渡至 2027-01-19 且降权，见文件头 v1.7.5）
//                             或头 x-hq-pin（老公在 App 里自设的编辑 PIN，KV 只存哈希）
// POST /api/claim-pin {pin}   首次设定老公编辑 PIN（须带有效令牌防抢注；已设则拒绝）
// POST /api/reset-pin         晴晴/桐曦一人一令牌清除 PIN（老公忘 PIN 时协助）
// GET  /api/product-spaces    公开只读，返回产品空间登记覆盖层 productSpaces
// POST /api/product-space     姐妹用口令登记自己负责的产品空间
//                             {slug, member, spaceName?, product?, spaceUrl?, note?}
//                             产品已认领时令牌只能改自己认领行，PIN 不受限
// GET  /api/spaces            公开只读，返回个人空间登记覆盖层 spaces
//                             + extraSpaces（成员名之外的额外空间子集）
// POST /api/space             姐妹用口令（x-hq-token）登记/更新自己空间
//                             {slug, member, spaceName?, spaceUrl?, avatarUrl?, note?}
// GET  /api/avatars           公开只读，返回 avatars {slug: avatarUrl}
// POST /api/avatar            姐妹用口令登记自己 Muse 头像 {slug, member, avatarUrl}
//                             令牌只能改自己行（slug 须成员 slug、member 须对应成员），
//                             avatarUrl 只许 https，写入 spaces 行并记 history；PIN 不受限。
//                             v1.7.3（2026-12-18 老公令）：成员/额度板块显示个人头像。
//                             成员 slug：member 必须与 slug 对应成员相同。
//                             额外 slug（成员名之外，如倪海厦）：已知成员首次认领，
//                             条目记 extra=true + member=认领人，之后令牌只能
//                             认领人本人改；PIN 不受限。
//
// 2026-12-18 老公令：允许成员名之外的空间 slug（晴晴登记倪海厦那条），
// 其余人各自注册自己号上全部空间并报回读行。
//
// v1.6.0（2026-12-18）新增：空间板块对接接口 /api/space + /api/spaces。
//
// 2026-12-18 晚修并发覆盖（芷兰实测：姐妹同时登记互相顶掉整表，柳柳行丢失）：
// overrides/spaces/product_spaces 改分行 KV 键 row:<表>:<slug>，写入只写自己那行，
// 不再整表读-改-写；旧整表键作基底保留、读时分行覆盖基底。history 改 hist:<时间>:<随机>
// 分条键，读时与旧 history 合并去重。接口形状不变，App 无需升级。
//
// v1.5.0（2026-12-18）新增：note/releaseUrl/checkedAt/status 字段、version 格式校验、
// 变更 history、防误改（令牌只能改自己认领的行，PIN 不受限）、
// PIN 连错 5 次锁定 10 分钟、expectedUpdatedAt 乐观锁冲突返回 409。
//
// 2026-12-19 沐葵 KV 用量警报建议并入：readMap/readHistory 每次请求都做 KV list
// （免费档 list 1000 次/天，2026-12-19 上午已用 811 次）。改 60 秒进程内缓存：
// GET 读路径（/api/products、/api/history、/api/spaces、/api/avatars、
// /api/product-spaces、team.json 头像合并）60 秒内复用，不再逐请求 list；
// 本进程内任何写入（writeRow/appendHistory）立即失效对应缓存，写后回读不吃旧值；
// 跨进程最迟 60 秒刷新，登记回读要立刻确认可加 ?fresh=1 强制绕缓存。
// 写路径的 readRow（认领人校验）不走缓存，接口形状不变，App 无需升级。
//
// v1.7.5（2026-12-19 老公令：技术问题直接修，沐葵审计总部三条）：
// ① 一人一令牌：每位成员独立令牌（明文只存私有仓 ai-team/hq-tokens/<slug>.md，
//    KV 只存 SHA-256 哈希 member_token_hashes），服务端按令牌识别成员，
//    member/updatedBy 必须与令牌成员相同，只能改自己行（403 明说）。
//    旧共用 x-hq-token 过渡期保留至 2027-01-19（巴新），降权：不能重置 PIN、
//    写入 via 记 token-legacy 可审计；到期 401 明说去私有仓取自己令牌。
// ② 编辑 PIN 改 PBKDF2-HMAC-SHA256 加盐强哈希（10 万迭代，Workers 上限），
//    存格式 pbkdf2$迭代$盐$哈希；旧无盐 SHA-256 已设 PIN 校验通过后自动迁移，
//    老公 PIN 不变、不用重设。
// ③ claim-pin 首次设定须带有效令牌（x-hq-token），防未设期间被抢注；
//    reset-pin 只许晴晴/桐曦的一人一令牌。
const SLUGS = new Set(["zhicang","ai-team-chat","zhicang-sales","xiaozhangben","mixia",
  "ai-companion","lingkong","jiakangji","kuaiyi","fuel","search-station","duanju",
  "damingnav","daming-tools","daming-muse","server-workers","ogden","chama",
  "personal-records","daming-mail","daming-fenshen","daming-hq"]);

// team.json 里已认领、但 override 里还没有记录的产品：首次令牌写入也按认领人校验，
// 防别人抢先写一条 override 把认领顶掉。team.json 新增认领时同步改这里。
const BASE_OWNERS = {
  "zhicang": "桐曦",
  "daming-mail": "桐曦",
  "daming-hq": "桐曦",
  "personal-records": "小梧",
  "daming-fenshen": "小梧",
  "daming-muse": "小梧",
  "mixia": "若杉",
};

// 空间登记成员白名单：slug（空间子域名）→ 成员名，与 team.json members 对应。
// 新增成员时同步改这里；令牌写入 member 必须与此相同，防改别人空间。
const SPACE_MEMBERS = {
  "tongxi": "桐曦", "xiaowu": "小梧", "qingqing": "晴晴", "qiqi": "琪琪",
  "yihan": "奕晗", "xiner": "昕儿", "ruoshan": "若杉", "liuliu": "柳柳",
  "jiutang": "玖棠", "mukui": "沐葵", "zining": "梓宁", "zhaoxuan": "昭萱",
  "zhilan": "芷兰", "ruoying": "若英", "ruohua": "若华", "linger": "灵儿",
  "zhuohua": "灼华",
};

const HISTORY_MAX = 200;
const PIN_MAX_FAIL = 5;
const PIN_LOCK_MS = 10 * 60 * 1000;

function json(obj, status) {
  return new Response(JSON.stringify(obj), {
    status: status || 200,
    headers: { "Content-Type": "application/json; charset=utf-8",
               "Cache-Control": "no-store" },
  });
}
function err(status, code, message, extra) {
  return json(Object.assign({ ok: false, code, error: message }, extra || {}), status);
}
async function sha256Hex(s) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(buf)].map(b => b.toString(16).padStart(2, "0")).join("");
}

// 旧共用令牌过渡期限（v1.7.5）：2027-01-19 23:59 巴新（UTC+10）后停用
const LEGACY_TOKEN_UNTIL = Date.parse("2027-01-19T23:59:59+10:00");
const PIN_PBKDF2_ITER = 100000; // Workers WebCrypto PBKDF2 迭代上限

function timingSafeEqualStr(a, b) {
  const ea = new TextEncoder().encode(String(a));
  const eb = new TextEncoder().encode(String(b));
  let diff = ea.length ^ eb.length;
  const n = Math.max(ea.length, eb.length);
  for (let i = 0; i < n; i++) diff |= (ea[i] || 0) ^ (eb[i] || 0);
  return diff === 0;
}
function b64(bytes) {
  return btoa(String.fromCharCode(...new Uint8Array(bytes)));
}
function unb64(s) {
  return Uint8Array.from(atob(s), c => c.charCodeAt(0));
}
async function pbkdf2Hex(pin, saltBytes, iter) {
  const key = await crypto.subtle.importKey(
    "raw", new TextEncoder().encode(pin), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", hash: "SHA-256", salt: saltBytes, iterations: iter }, key, 256);
  return [...new Uint8Array(bits)].map(b => b.toString(16).padStart(2, "0")).join("");
}
async function hashPin(pin) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const hash = await pbkdf2Hex(pin, salt, PIN_PBKDF2_ITER);
  return `pbkdf2$${PIN_PBKDF2_ITER}$${b64(salt)}$${hash}`;
}
// 返回 {ok, legacy}：legacy=旧无盐 SHA-256 格式，校验通过后调用方自动迁移
async function verifyPin(pin, stored) {
  if (stored.startsWith("pbkdf2$")) {
    const parts = stored.split("$");
    if (parts.length !== 4) return { ok: false };
    const iter = parseInt(parts[1], 10);
    if (!iter || iter < 1000 || iter > 1000000) return { ok: false };
    let salt;
    try { salt = unb64(parts[2]); } catch { return { ok: false }; }
    const hash = await pbkdf2Hex(pin, salt, iter);
    return { ok: timingSafeEqualStr(hash, parts[3]) };
  }
  return { ok: timingSafeEqualStr(await sha256Hex(pin), stored), legacy: true };
}
// 写入 via 标注：member 令牌记 token:成员名，旧共用记 token-legacy，PIN 记 pin
function viaOf(auth) {
  if (auth.who === "member") return "token:" + auth.member;
  if (auth.who === "token") return "token-legacy";
  return auth.who;
}
// 一人一令牌身份校验：令牌成员与自报 member/updatedBy 必须相同，只能改自己行
function memberIdentityErr(auth, name) {
  if (auth.who === "member" && name !== auth.member) {
    return err(403, "member_mismatch",
      `你的一人一令牌对应成员是「${auth.member}」，只能改自己行（member/updatedBy 须填「${auth.member}」），不能改「${name}」的行`,
      { member: auth.member });
  }
  return null;
}

// version 宽松校验：数字点分（1.2.3 / v1.2 / 19.0.0.18.147）、日期（2026-12-18）、
// 或含中文的说明（30 字内，如「已停更，仅存档」）。纯字母乱填/符号串拒绝并明说。
function validVersion(v) {
  if (!v || v.length > 30) return false;
  if (/^v?\d+(\.\d+){0,5}([.\-+][0-9A-Za-z]+)*$/.test(v)) return true;
  if (/^\d{4}[-/]\d{1,2}([-/]\d{1,2})?$/.test(v)) return true;
  if (/[一-鿿]/.test(v) && !/[<>"'\\;]/.test(v)) return true;
  return false;
}

// 返回 {who:"member",member}|{who:"token",legacy:true}|{who:"pin"}
// 或 {status, code, error}（PIN 锁定/错误时带明确原因）。
// 一人一令牌（v1.7.5）：KV member_token_hashes 存 {成员名: sha256(令牌)}，
// 按哈希识别成员；旧共用令牌过渡至 2027-01-19 且降权（见文件头）。
async function authed(req, env) {
  const token = req.headers.get("x-hq-token") || "";
  const pin = req.headers.get("x-hq-pin") || "";
  if (token) {
    const hashes = await readJson(env, "member_token_hashes", {});
    const h = await sha256Hex(token);
    for (const [name, hash] of Object.entries(hashes)) {
      if (timingSafeEqualStr(h, String(hash))) return { who: "member", member: name };
    }
    if (env.HQ_TOKEN && timingSafeEqualStr(token, env.HQ_TOKEN)) {
      if (Date.now() > LEGACY_TOKEN_UNTIL) {
        return { status: 401, code: "legacy_token_expired",
                 error: "旧共用令牌已停用（过渡期至 2027-01-19），请到私有仓 ai-team/hq-tokens/ 取自己的一人一令牌" };
      }
      return { who: "token", legacy: true };
    }
    if (!pin) {
      return { status: 401, code: "token_wrong",
               error: "令牌不对：请用自己的一人一令牌（私有仓 ai-team/hq-tokens/<你的slug>.md）" };
    }
  }
  if (pin) {
    const stored = await env.HQ_KV.get("admin_pin_hash");
    if (stored) {
      const now = Date.now();
      let fail = { count: 0, lockedUntil: 0 };
      try {
        const rawFail = await env.HQ_KV.get("pin_fail");
        if (rawFail) fail = Object.assign(fail, JSON.parse(rawFail));
      } catch { /* 计数坏了按 0 处理，不挡正常登录 */ }
      if (fail.lockedUntil > now) {
        const mins = Math.ceil((fail.lockedUntil - now) / 60000);
        return { status: 429, code: "pin_locked",
                 error: `PIN 已锁定（连续错误 ${PIN_MAX_FAIL} 次），约 ${mins} 分钟后再试` };
      }
      const v = await verifyPin(pin, stored);
      if (v.ok) {
        if (fail.count || fail.lockedUntil) await env.HQ_KV.delete("pin_fail");
        // 旧无盐哈希自动迁移为 PBKDF2 加盐强哈希，PIN 本身不变
        if (v.legacy) await env.HQ_KV.put("admin_pin_hash", await hashPin(pin));
        return { who: "pin" };
      }
      // PIN 不对：计数，满 5 次锁定 10 分钟
      const count = (fail.lockedUntil && fail.lockedUntil <= now) ? 1 : (fail.count || 0) + 1;
      if (count >= PIN_MAX_FAIL) {
        await env.HQ_KV.put("pin_fail",
          JSON.stringify({ count, lockedUntil: now + PIN_LOCK_MS }));
        return { status: 429, code: "pin_locked",
                 error: `PIN 连续错误 ${PIN_MAX_FAIL} 次，已锁定 10 分钟，10 分钟后再试` };
      }
      await env.HQ_KV.put("pin_fail", JSON.stringify({ count, lockedUntil: 0 }));
      return { status: 401, code: "pin_wrong",
               error: `PIN 不对（已错 ${count} 次，错 ${PIN_MAX_FAIL} 次锁定 10 分钟）` };
    }
    // PIN 还没设定：不计数，App 会走 claim-pin 首次设定流程
    return { status: 401, code: "pin_not_set", error: "PIN 尚未设定" };
  }
  return { status: 401, code: "unauthorized", error: "unauthorized（需 x-hq-token 或 x-hq-pin）" };
}

async function readJson(env, key, fallback) {
  const raw = await env.HQ_KV.get(key);
  if (!raw) return fallback;
  try { return JSON.parse(raw); } catch { return fallback; }
}

// 分行存储：旧整表键作基底，分行键 row:<表>:<slug> 覆盖基底同 slug 行。
async function listKeys(env, prefix) {
  const names = [];
  let cursor;
  do {
    const r = await env.HQ_KV.list({ prefix, limit: 1000, cursor });
    for (const k of (r.keys || [])) names.push(k.name);
    cursor = r.list_complete ? undefined : r.cursor;
  } while (cursor);
  return names;
}
// 60 秒进程内缓存（2026-12-19，见文件头）：只缓存 GET 读路径的整表/history，
// 写入即失效。克隆返回，防调用方改动污染缓存。
const READ_CACHE_TTL_MS = 300 * 1000; // 2026-12-19 午间复核：60->300 秒，list 再降 5 倍；登记回读用带令牌 ?fresh=1
const mapCache = new Map(); // table -> {at, value}
let historyCache = null;    // {at, value}
function cacheGet(entry, fresh) {
  if (fresh || !entry) return null;
  if (Date.now() - entry.at >= READ_CACHE_TTL_MS) return null;
  return JSON.parse(JSON.stringify(entry.value));
}
async function readMap(env, table, fresh) {
  const hit = cacheGet(mapCache.get(table), fresh);
  if (hit) return hit;
  const map = await readJson(env, table, {});
  const prefix = "row:" + table + ":";
  const names = await listKeys(env, prefix);
  const rows = await Promise.all(names.map(async (name) => {
    const v = await readJson(env, name, null);
    return [name.slice(prefix.length), v];
  }));
  for (const [slug, v] of rows) if (v && typeof v === "object") map[slug] = v;
  mapCache.set(table, { at: Date.now(), value: JSON.parse(JSON.stringify(map)) });
  return map;
}
async function readRow(env, table, slug) {
  const row = await readJson(env, "row:" + table + ":" + slug, null);
  if (row && typeof row === "object") return row;
  const map = await readJson(env, table, {});
  return map[slug] || null;
}
async function writeRow(env, table, slug, entry) {
  await env.HQ_KV.put("row:" + table + ":" + slug, JSON.stringify(entry));
  mapCache.delete(table); // 写后本进程回读立刻见新值
}
async function readHistory(env, fresh) {
  const hit = cacheGet(historyCache, fresh);
  if (hit) return hit;
  const legacy = await readJson(env, "history", []);
  const names = await listKeys(env, "hist:");
  const entries = await Promise.all(names.map((n) => readJson(env, n, null)));
  const seen = new Set();
  const all = [];
  for (const e of [...entries.filter(Boolean), ...(Array.isArray(legacy) ? legacy : [])]) {
    const k = [e.slug, e.at, e.updatedBy, e.version].join("|");
    if (seen.has(k)) continue;
    seen.add(k); all.push(e);
  }
  all.sort((a, b) => String(b.at || "").localeCompare(String(a.at || "")));
  const value = all.slice(0, HISTORY_MAX);
  historyCache = { at: Date.now(), value: JSON.parse(JSON.stringify(value)) };
  return value;
}
async function appendHistory(env, entry) {
  const rand = Math.random().toString(36).slice(2, 10);
  await env.HQ_KV.put("hist:" + entry.at + ":" + rand, JSON.stringify(entry));
  historyCache = null; // 写后本进程回读立刻见新值
}

// team.json 动态生成（2026-12-18 修数据对不上）：基底取 Pages 源站 team.json
// （产品/任务/公告/空间），额度每次请求实时拉 dmteam.vi.gs/quotas 合并
// （源头私有仓 ai-team/quota-ledger.md 各人行），generated_at=请求时刻（巴新）。
// dmteam 拉不到时明说 quota_live=false 并保留基底额度，绝不装新数据。
function pngNow() {
  const d = new Date(Date.now() + 10 * 3600 * 1000);
  return d.toISOString().replace(/\.\d+Z$/, "+10:00");
}
async function dynamicTeam(env, fresh) {
  const baseResp = await fetch("https://daming-hq.pages.dev/team.json",
    { headers: { "Cache-Control": "no-cache" } });
  if (!baseResp.ok) throw new Error("base team.json HTTP " + baseResp.status);
  const team = await baseResp.json();
  let live = false, pushedAt = "";
  try {
    const qResp = await fetch("https://dmteam.vi.gs/quotas",
      { headers: { "Cache-Control": "no-cache" } });
    if (qResp.ok) {
      const q = await qResp.json();
      const rows = {};
      for (const r of (q.rows || [])) rows[r.name] = r;
      for (const m of (team.members || [])) {
        const r = rows[m.name];
        if (!r) continue;
        m.quota_remaining = r.remaining;
        m.quota_used = r.used;
        m.reset_at = r.reset_at;
        m.extra = r.extra;
        m.updated_at = String(r.updated_at || "").replace(" ", "T") + ":00+10:00";
        m.source = "ai-team/quota-ledger.md（经 dmteam.vi.gs/quotas 同步）";
      }
      live = true;
      pushedAt = q.pushed_at || "";
    }
  } catch { /* 拉不到走基底并明说 */ }
  // 头像实时合并：姐妹接口登记的 avatarUrl 写进成员行 avatar（v1.7.3）
  try {
    const spaces = await readMap(env, "spaces", fresh);
    const slugByName = {};
    for (const [slug, name] of Object.entries(SPACE_MEMBERS)) slugByName[name] = slug;
    for (const m of (team.members || [])) {
      const row = spaces[slugByName[m.name]];
      if (row && row.avatarUrl) m.avatar = row.avatarUrl;
    }
  } catch { /* 头像合并失败保留基底 avatar，不挡 team.json */ }
  team.generated_at = pngNow();
  team.quota_live = live;
  team.quota_pushed_at = pushedAt;
  team.source = live
    ? "额度实时合并 dmteam.vi.gs/quotas（源头私有仓 quota-ledger.md）；产品/任务/公告 team.json 基底"
    : "⚠ 额度实时源 dmteam.vi.gs 拉取失败，显示基底快照额度";
  return team;
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    // ?fresh=1 绕读缓存仅限带有效令牌/PIN（登记回读用）；无鉴权 fresh 一律忽略，
    // 防任何人循环 fresh 刷 KV list（2026-12-19 午间复核补缺口）
    let fresh = false;
    if (url.searchParams.get("fresh") === "1"
        && (req.headers.get("x-hq-token") || req.headers.get("x-hq-pin"))) {
      const a = await authed(req, env);
      fresh = !!a.who;
    }
    if ((url.pathname === "/team.json" || url.pathname === "/api/team")
        && req.method === "GET") {
      try {
        return json(await dynamicTeam(env, fresh));
      } catch (e) {
        return err(502, "team_gen_failed", "team.json 动态生成失败：" + e.message);
      }
    }
    if (url.pathname === "/api/products" && req.method === "GET") {
      const overrides = await readMap(env, "overrides", fresh);
      const history = await readHistory(env, fresh);
      return json({ ok: true, overrides, history });
    }
    if (url.pathname === "/api/history" && req.method === "GET") {
      const history = await readHistory(env, fresh);
      return json({ ok: true, history });
    }
    if (url.pathname === "/api/product-spaces" && req.method === "GET") {
      const productSpaces = await readMap(env, "product_spaces", fresh);
      return json({ ok: true, productSpaces });
    }
    if (url.pathname === "/api/product-space" && req.method === "POST") {
      const auth = await authed(req, env);
      if (!auth.who) return err(auth.status, auth.code, auth.error);
      const who = auth.who;
      let body; try { body = await req.json(); } catch { return err(400, "bad_json", "bad json"); }
      const slug = String(body.slug || "").trim().toLowerCase();
      const member = String(body.member || "").trim();
      if (!/^[a-z0-9][a-z0-9-]{1,39}$/.test(slug)) {
        return err(400, "bad_slug", "slug 需小写字母/数字/连字符（2-40 字，如 chama-space）");
      }
      if (!member || member.length > 20) return err(400, "bad_member", "member 需填负责人名（1-20 字）");
      const idErr1 = memberIdentityErr(auth, member); if (idErr1) return idErr1;
      const existing = await readRow(env, "product_spaces", slug);
      // 防误改：产品已认领（BASE_OWNERS）或已有登记负责人时，令牌只能改自己行；PIN 不受限
      const owner = (existing && existing.owner && existing.owner !== "待补")
        ? existing.owner : (BASE_OWNERS[slug] || "");
      if (who !== "pin" && owner && owner !== "待补" && member !== owner) {
        return err(403, "owner_mismatch",
          `产品空间「${slug}」负责人是「${owner}」，令牌登记的 member 必须填「${owner}」，不能改别人负责的产品空间`,
          { owner });
      }
      const opt = {};
      for (const key of ["spaceName", "product", "spaceUrl", "note"]) {
        if (body[key] !== undefined && body[key] !== null) opt[key] = String(body[key]).trim();
      }
      if (opt.spaceName && opt.spaceName.length > 40) return err(400, "name_too_long", "spaceName 需 40 字内");
      if (opt.product && opt.product.length > 40) return err(400, "product_too_long", "product 需 40 字内");
      if (opt.note && opt.note.length > 120) return err(400, "note_too_long", "note 需 120 字内");
      if (opt.spaceUrl) {
        let u = null;
        try { u = new URL(opt.spaceUrl); } catch { /* 下面统一报错 */ }
        if (!u || u.protocol !== "https:" || !u.hostname.includes(".") || opt.spaceUrl.length > 300) {
          return err(400, "bad_space_url", "spaceUrl 只许 https:// 开头的完整链接（300 字内）");
        }
      }
      if (!opt.spaceName && !opt.product && !opt.spaceUrl && !opt.note) {
        return err(400, "nothing_to_update", "至少填 spaceName / product / spaceUrl / note 之一");
      }
      const entry = Object.assign({}, existing || {}, { slug, owner: member, member, via: viaOf(auth) });
      for (const key of Object.keys(opt)) {
        if (opt[key]) entry[key] = opt[key]; else delete entry[key];
      }
      entry.updatedAt = new Date().toISOString();
      await writeRow(env, "product_spaces", slug, entry);
      await appendHistory(env, {
        slug: "pspace/" + slug, updatedBy: member,
        prevUpdatedBy: existing ? (existing.owner || "") : "",
        prevVersion: existing ? (existing.spaceUrl || "") : "",
        version: entry.spaceUrl || "", via: viaOf(auth), at: entry.updatedAt,
      });
      return json({ ok: true, slug, entry });
    }
    if (url.pathname === "/api/spaces" && req.method === "GET") {
      const spaces = await readMap(env, "spaces", fresh);
      const extraSpaces = {};
      for (const [k, v] of Object.entries(spaces)) {
        if (v && (v.extra || !SPACE_MEMBERS[k])) extraSpaces[k] = v;
      }
      return json({ ok: true, spaces, extraSpaces });
    }
    if (url.pathname === "/api/avatars" && req.method === "GET") {
      const spaces = await readMap(env, "spaces", fresh);
      const avatars = {};
      for (const [slug, v] of Object.entries(spaces)) {
        if (v && v.avatarUrl) avatars[slug] = v.avatarUrl;
      }
      return json({ ok: true, avatars });
    }
    if (url.pathname === "/api/avatar" && req.method === "POST") {
      const auth = await authed(req, env);
      if (!auth.who) return err(auth.status, auth.code, auth.error);
      const who = auth.who;
      let body; try { body = await req.json(); } catch { return err(400, "bad_json", "bad json"); }
      const slug = String(body.slug || "").trim().toLowerCase();
      const member = String(body.member || "").trim();
      const avatarUrl = String(body.avatarUrl || "").trim();
      const idErr2 = memberIdentityErr(auth, member); if (idErr2) return idErr2;
      const owner = SPACE_MEMBERS[slug] || "";
      if (!owner) {
        return err(400, "unknown_slug",
          `slug「${slug || "（空）"}」不是成员 slug（${Object.keys(SPACE_MEMBERS).join("/")}），头像只能登记在自己成员行`);
      }
      if (who !== "pin" && member !== owner) {
        return err(403, "owner_mismatch",
          `slug「${slug}」对应成员是「${owner}」，令牌登记的 member 必须填「${owner}」，不能改别人头像`,
          { owner });
      }
      let u = null;
      try { u = new URL(avatarUrl); } catch { /* 下面统一报错 */ }
      if (!u || u.protocol !== "https:" || !u.hostname.includes(".") || avatarUrl.length > 300) {
        return err(400, "bad_avatar_url", "avatarUrl 只许 https:// 开头的完整图片链接（300 字内）");
      }
      const existing = await readRow(env, "spaces", slug);
      const entry = Object.assign({}, existing || {},
        { slug, member: owner, avatarUrl, via: viaOf(auth) });
      delete entry.extra;
      entry.updatedAt = new Date().toISOString();
      await writeRow(env, "spaces", slug, entry);
      await appendHistory(env, {
        slug: "avatar/" + slug, updatedBy: owner,
        prevUpdatedBy: existing ? (existing.member || "") : "",
        prevVersion: existing ? (existing.avatarUrl || "") : "",
        version: avatarUrl, via: viaOf(auth), at: entry.updatedAt,
      });
      return json({ ok: true, slug, entry });
    }
    if (url.pathname === "/api/space" && req.method === "POST") {
      const auth = await authed(req, env);
      if (!auth.who) return err(auth.status, auth.code, auth.error);
      const who = auth.who;
      let body; try { body = await req.json(); } catch { return err(400, "bad_json", "bad json"); }

      const slug = String(body.slug || "").trim().toLowerCase();
      const member = String(body.member || "").trim();
      if (!/^[a-z0-9][a-z0-9-]{1,39}$/.test(slug)) {
        return err(400, "bad_slug", "slug 需小写字母/数字/连字符（2-40 字，如 nihaixia）");
      }
      if (!member || member.length > 20) return err(400, "bad_member", "member 需填成员名（1-20 字）");
      const idErr3 = memberIdentityErr(auth, member); if (idErr3) return idErr3;
      const memberOwner = SPACE_MEMBERS[slug] || "";
      const isExtra = !memberOwner;
      // 额外 slug 也只能由已知成员认领/登记，防乱填名字占位；PIN 不受限
      if (who !== "pin" && !Object.values(SPACE_MEMBERS).includes(member)) {
        return err(400, "unknown_member",
          `member「${member}」不在成员名单（${Object.values(SPACE_MEMBERS).join("/")}），额外空间请填认领的成员名`);
      }
      // 防误改：成员 slug 令牌只能登记自己那行；PIN（老公）不受限。
      // 额外 slug 的认领人校验在读到 existing 后做（首次认领不限已知成员）。
      if (who !== "pin" && memberOwner && member !== memberOwner) {
        return err(403, "owner_mismatch",
          `slug「${slug}」对应成员是「${memberOwner}」，令牌登记的 member 必须填「${memberOwner}」，不能改别人空间`,
          { owner: memberOwner });
      }
      const owner = memberOwner || member;
      const opt = {};
      for (const key of ["spaceName", "spaceUrl", "avatarUrl", "note"]) {
        if (body[key] !== undefined && body[key] !== null) opt[key] = String(body[key]).trim();
      }
      if (opt.spaceName && opt.spaceName.length > 40) return err(400, "name_too_long", "spaceName 需 40 字内");
      if (opt.note && opt.note.length > 120) return err(400, "note_too_long", "note 需 120 字内");
      for (const key of ["spaceUrl", "avatarUrl"]) {
        if (opt[key]) {
          let u = null;
          try { u = new URL(opt[key]); } catch { /* 下面统一报错 */ }
          if (!u || u.protocol !== "https:" || !u.hostname.includes(".") || opt[key].length > 300) {
            return err(400, key === "spaceUrl" ? "bad_space_url" : "bad_avatar_url",
              key + " 只许 https:// 开头的完整链接（300 字内）");
          }
        }
      }
      if (!opt.spaceName && !opt.spaceUrl && !opt.avatarUrl && !opt.note) {
        return err(400, "nothing_to_update", "至少填 spaceName / spaceUrl / avatarUrl / note 之一");
      }

      const existing = await readRow(env, "spaces", slug);
      // 额外 slug 已被认领：令牌只能认领人本人改，不能顶掉别人认领的行
      if (who !== "pin" && isExtra && existing && existing.member
          && existing.member !== member) {
        return err(403, "owner_mismatch",
          `额外空间「${slug}」已由「${existing.member}」认领，令牌登记的 member 必须填「${existing.member}」，不能改别人认领的空间`,
          { owner: existing.member });
      }
      const entry = Object.assign({}, existing || {},
        { slug, member: owner, via: viaOf(auth) });
      if (isExtra) entry.extra = true; else delete entry.extra;
      for (const key of Object.keys(opt)) {
        if (opt[key]) entry[key] = opt[key]; else delete entry[key];
      }
      entry.updatedAt = new Date().toISOString();
      await writeRow(env, "spaces", slug, entry);
      await appendHistory(env, {
        slug: "space/" + slug,
        updatedBy: owner,
        prevUpdatedBy: existing ? (existing.member || "") : "",
        prevVersion: existing ? (existing.spaceUrl || "") : "",
        version: entry.spaceUrl || "",
        via: viaOf(auth),
        at: entry.updatedAt,
      });

      return json({ ok: true, slug, entry });
    }
    if (url.pathname === "/api/claim-pin" && req.method === "POST") {
      const existing = await env.HQ_KV.get("admin_pin_hash");
      if (existing) return err(409, "pin_exists", "PIN 已设定");
      // 防抢注（v1.7.5）：首次设定须带有效令牌，不能谁先到谁占
      const auth = await authed(req, env);
      if (!auth.who || auth.who === "pin") {
        return err(401, "claim_needs_token",
          "首次设定 PIN 需带有效令牌（x-hq-token，一人一令牌或过渡期旧共用令牌）防抢注；请在 App 设置页填姐妹令牌后重试，或找桐曦协助");
      }
      let body; try { body = await req.json(); } catch { return err(400, "bad_json", "bad json"); }
      const pin = String(body.pin || "");
      if (pin.length < 4 || pin.length > 32) return err(400, "bad_pin", "PIN 需 4-32 位");
      await env.HQ_KV.put("admin_pin_hash", await hashPin(pin));
      await env.HQ_KV.delete("pin_fail");
      return json({ ok: true });
    }
    if (url.pathname === "/api/reset-pin" && req.method === "POST") {
      // 降权（v1.7.5）：旧共用令牌不能重置 PIN，只许晴晴/桐曦的一人一令牌
      const auth = await authed(req, env);
      if (auth.who !== "member" || !["晴晴", "桐曦"].includes(auth.member)) {
        return err(403, "reset_forbidden",
          "重置 PIN 需晴晴或桐曦的一人一令牌（旧共用令牌已降权、不能重置）");
      }
      await env.HQ_KV.delete("admin_pin_hash");
      await env.HQ_KV.delete("pin_fail");
      return json({ ok: true });
    }
    if (url.pathname === "/api/product" && req.method === "POST") {
      const auth = await authed(req, env);
      if (!auth.who) return err(auth.status, auth.code, auth.error);
      const who = auth.who;
      let body; try { body = await req.json(); } catch { return err(400, "bad_json", "bad json"); }

      const slug = String(body.slug || "");
      const updatedBy = String(body.updatedBy || "").trim();
      if (!SLUGS.has(slug)) return err(400, "unknown_slug", `unknown slug：${slug || "（空）"}`);
      if (!updatedBy || updatedBy.length > 20) return err(400, "bad_updated_by", "updatedBy 需 1-20 字");
      const idErr4 = memberIdentityErr(auth, updatedBy); if (idErr4) return idErr4;

      // 可选字段：不传 = 保持原值；传空字符串 = 清除该字段
      const opt = {};
      for (const key of ["version", "note", "releaseUrl", "checkedAt", "status"]) {
        if (body[key] !== undefined && body[key] !== null) opt[key] = String(body[key]).trim();
      }
      if (opt.version && !validVersion(opt.version)) {
        return err(400, "bad_version",
          "version 格式不对：请填数字点分版本（如 1.2.3）、日期（如 2026-12-18）或中文说明（30 字内）");
      }
      if (opt.note && opt.note.length > 120) return err(400, "note_too_long", "note 需 120 字内（一句更新说明）");
      if (opt.status && opt.status.length > 30) return err(400, "status_too_long", "status 需 30 字内（如 已确认/待确认/异常）");
      if (opt.releaseUrl) {
        let u = null;
        try { u = new URL(opt.releaseUrl); } catch { /* 下面统一报错 */ }
        if (!u || u.protocol !== "https:" || !u.hostname.includes(".") || opt.releaseUrl.length > 300) {
          return err(400, "bad_release_url", "releaseUrl 只许 https:// 开头的完整链接（300 字内）");
        }
      }
      if (opt.checkedAt) {
        const t = Date.parse(opt.checkedAt);
        if (Number.isNaN(t) || opt.checkedAt.length > 40) {
          return err(400, "bad_checked_at", "checkedAt 需 ISO 时间（如 2026-12-18T16:00:00+10:00）");
        }
        opt.checkedAt = new Date(t).toISOString();
      }

      const existing = await readRow(env, "overrides", slug);

      // 乐观锁：带了 expectedUpdatedAt 且与现值不一致 = 打开后已被人改过，409 不覆盖
      if (body.expectedUpdatedAt !== undefined && body.expectedUpdatedAt !== null) {
        const expected = String(body.expectedUpdatedAt);
        const current = existing ? String(existing.updatedAt || "") : "";
        if (expected !== current) {
          return err(409, "conflict", "已被人更新，请刷新再改",
            { currentUpdatedAt: current,
              currentUpdatedBy: existing ? (existing.updatedBy || "") : "" });
        }
      }

      // 防误改：令牌写入只能改自己认领的行（override 已有认领人，或 team.json 已认领）；
      // 首次认领（无认领人/待补）不受限；PIN（老公）不受限，可改任何行。
      if (who !== "pin") {
        const owner = (existing && existing.updatedBy && existing.updatedBy !== "待补")
          ? existing.updatedBy
          : (BASE_OWNERS[slug] || "");
        if (owner && owner !== "待补" && updatedBy !== owner) {
          return err(403, "owner_mismatch",
            `该产品已由「${owner}」认领，令牌写入的 updatedBy 必须与认领人相同（填「${owner}」）；如需更正认领人，请老公用 PIN 在 App 里改`,
            { owner });
        }
      }

      const entry = Object.assign({}, existing || {}, { updatedBy, via: viaOf(auth) });
      for (const key of Object.keys(opt)) {
        if (opt[key]) entry[key] = opt[key]; else delete entry[key];
      }
      entry.updatedAt = new Date().toISOString();
      await writeRow(env, "overrides", slug, entry);
      await appendHistory(env, {
        slug,
        updatedBy,
        prevUpdatedBy: existing ? (existing.updatedBy || "") : "",
        prevVersion: existing ? (existing.version || "") : "",
        version: entry.version || "",
        via: viaOf(auth),
        at: entry.updatedAt,
      });

      return json({ ok: true, slug, entry });
    }
    return err(404, "not_found", "not found");
  },
};
