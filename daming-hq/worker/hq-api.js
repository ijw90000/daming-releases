// 大明总部产品数据接口：姐妹自补 / 老公编辑「产品版本 + 最后更新人」。
// GET  /api/products          公开只读，返回 overrides
// POST /api/product           写一条 {slug, updatedBy, version?}
//                             鉴权：头 x-hq-token（姐妹令牌，存私有仓 ai-team/hq-product-token.md）
//                             或头 x-hq-pin（老公在 App 里自设的编辑 PIN，KV 只存哈希）
// POST /api/claim-pin {pin}   首次设定老公编辑 PIN（已设则拒绝，防抢注后改需令牌重置）
// POST /api/reset-pin         带 x-hq-token 清除 PIN（老公忘 PIN 时由姐妹协助）
const SLUGS = new Set(["zhicang","ai-team-chat","zhicang-sales","xiaozhangben","mixia",
  "ai-companion","lingkong","jiakangji","kuaiyi","fuel","search-station","duanju",
  "damingnav","daming-tools","daming-muse","server-workers","ogden","chama",
  "personal-records","daming-mail","daming-fenshen","daming-hq"]);

function json(obj, status) {
  return new Response(JSON.stringify(obj), {
    status: status || 200,
    headers: { "Content-Type": "application/json; charset=utf-8",
               "Cache-Control": "no-store" },
  });
}
async function sha256Hex(s) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(buf)].map(b => b.toString(16).padStart(2, "0")).join("");
}
async function authed(req, env) {
  const token = req.headers.get("x-hq-token") || "";
  if (env.HQ_TOKEN && token && token === env.HQ_TOKEN) return "token";
  const pin = req.headers.get("x-hq-pin") || "";
  if (pin) {
    const stored = await env.HQ_KV.get("admin_pin_hash");
    if (stored && (await sha256Hex(pin)) === stored) return "pin";
  }
  return null;
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (url.pathname === "/api/products" && req.method === "GET") {
      const raw = await env.HQ_KV.get("overrides");
      return json({ ok: true, overrides: raw ? JSON.parse(raw) : {} });
    }
    if (url.pathname === "/api/claim-pin" && req.method === "POST") {
      const existing = await env.HQ_KV.get("admin_pin_hash");
      if (existing) return json({ ok: false, error: "PIN 已设定" }, 409);
      let body; try { body = await req.json(); } catch { return json({ ok: false, error: "bad json" }, 400); }
      const pin = String(body.pin || "");
      if (pin.length < 4 || pin.length > 32) return json({ ok: false, error: "PIN 需 4-32 位" }, 400);
      await env.HQ_KV.put("admin_pin_hash", await sha256Hex(pin));
      return json({ ok: true });
    }
    if (url.pathname === "/api/reset-pin" && req.method === "POST") {
      const token = req.headers.get("x-hq-token") || "";
      if (!env.HQ_TOKEN || token !== env.HQ_TOKEN) return json({ ok: false, error: "unauthorized" }, 401);
      await env.HQ_KV.delete("admin_pin_hash");
      return json({ ok: true });
    }
    if (url.pathname === "/api/product" && req.method === "POST") {
      const who = await authed(req, env);
      if (!who) return json({ ok: false, error: "unauthorized" }, 401);
      let body; try { body = await req.json(); } catch { return json({ ok: false, error: "bad json" }, 400); }
      const slug = String(body.slug || "");
      const updatedBy = String(body.updatedBy || "").trim();
      const version = body.version == null ? null : String(body.version).trim();
      if (!SLUGS.has(slug)) return json({ ok: false, error: "unknown slug" }, 400);
      if (!updatedBy || updatedBy.length > 20) return json({ ok: false, error: "updatedBy 需 1-20 字" }, 400);
      if (version !== null && (version.length > 30)) return json({ ok: false, error: "version 太长" }, 400);
      const raw = await env.HQ_KV.get("overrides");
      const overrides = raw ? JSON.parse(raw) : {};
      const entry = { updatedBy, updatedAt: new Date().toISOString(), via: who };
      if (version) entry.version = version;
      overrides[slug] = entry;
      await env.HQ_KV.put("overrides", JSON.stringify(overrides));
      return json({ ok: true, slug, entry });
    }
    return json({ ok: false, error: "not found" }, 404);
  },
};
