package com.daming.hq;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 大明总部 1.2.0 — 原生单 Activity，深蓝+金总部大楼主题视觉升级。
 * 唯一数据源 team.json：启动先显示本机缓存（上次拉取成功的数据），
 * 无缓存才用内置 assets/team.json；再拉 https://dm.vi.gs/team.json
 * （带令牌时加 Authorization 头），成功覆盖并写缓存。弱网重试+ETag。
 * 四块：成员墙 / 任务看板 / 产品墙 / 额度公告；证据链（来源+更新时间）、
 * 任务占用锁（本地标记+时间戳）、新鲜度标灰（>24h 未更新灰显）。
 * 视觉：渐变夜空+大楼剪影页眉、玻璃拟态卡片、头像墙、状态色标、
 * 产品图标墙、额度渐变进度条、底部图标导航、轻量入场动画。无第三方库。
 */
public class MainActivity extends Activity {

    private static final String TEAM_URL = "https://dm.vi.gs/team.json";
    private static final String VERSION_URL = "https://dm.vi.gs/version.json";
    // 发版时与 app/build.gradle 的 versionCode/versionName 同步改
    private static final int APP_VERSION_CODE = 4;
    private static final String APP_VERSION_NAME = "1.2.0";
    private static final String PREFS = "hq";
    private static final long STALE_MS = 24L * 60 * 60 * 1000;

    // ---- palette: 深蓝 + 金 ----
    private static final int NAVY_DEEP = 0xFF060D22;
    private static final int NAVY_MID = 0xFF0E1E4A;
    private static final int NAVY_LIFT = 0xFF1B3573;
    private static final int GOLD = 0xFFD4AF37;
    private static final int GOLD_LIGHT = 0xFFF6DC8A;
    private static final int GOLD_DEEP = 0xFF9A7B24;
    private static final int INK = 0xFFF4F6FC;
    private static final int MUTED = 0xFFA9B6D3;
    private static final int FAINT = 0xFF6E7CA3;
    private static final int GLASS = 0x1EFFFFFF;
    private static final int GLASS_STROKE = 0x38D4AF37;

    private LinearLayout content;
    private ScrollView scrollView;
    private TextView subView;
    private TextView[] statNums = new TextView[3];
    private volatile boolean fetching;
    private volatile long lastFetchAt;
    private String fetchStatus = "";
    private final LinearLayout[] tabBtns = new LinearLayout[5];
    private JSONObject team;
    private String dataOrigin = "内置 team.json";
    private String updateNotice = "";
    private String updateUrl = "";
    private int tab = 0;
    private int animIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(NAVY_DEEP);
        getWindow().setNavigationBarColor(NAVY_DEEP);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{NAVY_LIFT, NAVY_MID, NAVY_DEEP}));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        col.addView(buildHeader());
        col.addView(buildStatsStrip());

        ScrollView scroll = new ScrollView(this);
        scrollView = scroll;
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(6), dp(14), dp(28));
        scroll.addView(content);
        col.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        col.addView(buildBottomNav());
        setContentView(root);

        if (savedInstanceState != null) tab = savedInstanceState.getInt("tab", 0);
        team = loadCached();
        if (team == null) {
            team = loadBundled();
            dataOrigin = "内置 team.json";
        }
        render();
        fetchRemote();
        checkUpdate();
    }

    /** 页眉：夜空渐变 + 大楼剪影 + logo + 金字标题 + 数据状态。 */
    private View buildHeader() {
        FrameLayout head = new FrameLayout(this);
        head.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(168)));
        head.addView(new SkylineView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(18), dp(20), dp(18), dp(10));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(this);
        int logoId = getResources().getIdentifier("ic_launcher", "mipmap", getPackageName());
        if (logoId != 0) logo.setImageResource(logoId);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        logoLp.setMargins(0, 0, dp(14), 0);
        logo.setLayoutParams(logoLp);
        logo.setElevation(dp(6));
        row.addView(logo);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("大明总部");
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.12f);
        title.setTextColor(GOLD_LIGHT);
        title.post(() -> {
            float w = title.getPaint().measureText(title.getText().toString());
            title.getPaint().setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{GOLD_LIGHT, GOLD, 0xFFFFF3C4, GOLD_DEEP},
                    null, Shader.TileMode.CLAMP));
            title.invalidate();
        });
        titles.addView(title);
        TextView en = new TextView(this);
        en.setText("DAMING HEADQUARTERS");
        en.setTextSize(10);
        en.setLetterSpacing(0.32f);
        en.setTextColor(MUTED);
        titles.addView(en);
        row.addView(titles);
        inner.addView(row);

        subView = new TextView(this);
        subView.setTextSize(11.5f);
        subView.setLineSpacing(0, 1.3f);
        subView.setTextColor(0xFFC9D4EE);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.setMargins(0, dp(12), 0, 0);
        subView.setLayoutParams(subLp);
        subView.setPadding(dp(12), dp(8), dp(12), dp(8));
        subView.setBackground(glassBg(14));
        inner.addView(subView);

        head.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return head;
    }

    /** 页眉下三格概览：成员 / 产品 / 任务。 */
    private View buildStatsStrip() {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(14), dp(10), dp(14), dp(2));
        String[] labels = {"成员", "产品", "任务"};
        for (int i = 0; i < 3; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, dp(10), 0, dp(10));
            cell.setBackground(glassBg(16));
            cell.setElevation(dp(3));
            TextView num = new TextView(this);
            num.setText("—");
            num.setTextSize(22);
            num.setTypeface(Typeface.DEFAULT_BOLD);
            num.setTextColor(GOLD_LIGHT);
            num.setGravity(Gravity.CENTER);
            statNums[i] = num;
            cell.addView(num);
            TextView lab = new TextView(this);
            lab.setText(labels[i]);
            lab.setTextSize(11);
            lab.setLetterSpacing(0.2f);
            lab.setTextColor(MUTED);
            lab.setGravity(Gravity.CENTER);
            cell.addView(lab);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : dp(6), 0, i == 2 ? 0 : dp(6), 0);
            cell.setLayoutParams(lp);
            strip.addView(cell);
        }
        return strip;
    }

    /** 底部图标导航：玻璃深蓝条，选中金色胶囊。 */
    private View buildBottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(dp(10), dp(8), dp(10), dp(12));
        nav.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xE6122148, 0xF2060D22}));
        String[] icons = {"👥", "📋", "📦", "🔋", "⚙️"};
        String[] names = {"成员", "任务", "产品", "额度", "设置"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(6), 0, dp(6));
            TextView icon = new TextView(this);
            icon.setText(icons[i]);
            icon.setTextSize(19);
            icon.setGravity(Gravity.CENTER);
            item.addView(icon);
            TextView lab = new TextView(this);
            lab.setText(names[i]);
            lab.setTextSize(11);
            lab.setGravity(Gravity.CENTER);
            item.addView(lab);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            item.setLayoutParams(lp);
            item.setOnClickListener(v -> { if (tab != idx) { tab = idx; render(); } });
            tabBtns[i] = item;
            nav.addView(item);
        }
        return nav;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 回前台且距上次拉取超过 5 分钟，自动刷新（弱网下不频繁打扰）
        if (lastFetchAt > 0 && System.currentTimeMillis() - lastFetchAt > 5 * 60 * 1000L) {
            fetchRemote();
        }
    }

    // ---------- data ----------

    /** 上次在线拉取成功的数据缓存：弱网/无网时先看旧数据，不退回内置旧版。 */
    private JSONObject loadCached() {
        try {
            String raw = prefs().getString("team_cache", "");
            if (raw.isEmpty()) return null;
            JSONObject cached = new JSONObject(raw);
            if (!cached.has("members")) return null;
            dataOrigin = "本机缓存（上次拉取 " + prefs().getString("team_cache_at", "—") + "）";
            return cached;
        } catch (Exception e) {
            return null;
        }
    }

    private JSONObject loadBundled() {
        try (InputStream in = getAssets().open("team.json")) {
            return new JSONObject(readAll(in));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private void fetchRemote() {
        if (fetching) return; // 防重复请求
        fetching = true;
        fetchStatus = "正在拉取最新数据…";
        renderHeaderOnly();
        new Thread(() -> {
            String failReason = "";
            for (int attempt = 0; attempt < 3; attempt++) {
                if (attempt > 0) {
                    try { Thread.sleep(attempt * 2000L); } catch (InterruptedException ignored) { }
                }
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(TEAM_URL).openConnection();
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(15000);
                    String token = prefs().getString("token", "");
                    if (!TextUtils.isEmpty(token)) {
                        conn.setRequestProperty("Authorization", "Bearer " + token);
                    }
                    String etag = prefs().getString("team_etag", "");
                    if (!etag.isEmpty()) conn.setRequestProperty("If-None-Match", etag);
                    conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                    int code = conn.getResponseCode();
                    if (code == 304) {
                        lastFetchAt = System.currentTimeMillis();
                        fetchStatus = "数据已是最新（" + nowLabel() + " 核对）";
                        break;
                    }
                    if (code == 200) {
                        String raw = readAll(conn.getInputStream());
                        JSONObject remote = new JSONObject(raw);
                        if (remote.has("members")) {
                            team = remote;
                            lastFetchAt = System.currentTimeMillis();
                            String newEtag = conn.getHeaderField("ETag");
                            prefs().edit()
                                    .putString("team_cache", raw)
                                    .putString("team_cache_at", nowLabel())
                                    .putString("team_etag", newEtag == null ? "" : newEtag)
                                    .apply();
                            dataOrigin = "在线 " + TEAM_URL + " · 拉取于 " + nowLabel();
                            fetchStatus = "";
                            break;
                        }
                        failReason = "数据格式不对";
                    } else {
                        failReason = "HTTP " + code;
                    }
                } catch (Exception e) {
                    failReason = "无网络或连接超时";
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
            if (!failReason.isEmpty()) {
                fetchStatus = "拉取失败（" + failReason + "），显示"
                        + (dataOrigin.startsWith("本机缓存") ? "上次缓存数据" : "内置数据")
                        + "，下拉到设置页可手动重试";
            }
            fetching = false;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) renderKeepScroll();
            });
        }).start();
    }

    /** 在线检查 App 新版：拉 dm.vi.gs/version.json，比 versionCode，大则页眉提示+设置页下载。 */
    private void checkUpdate() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(VERSION_URL).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                if (conn.getResponseCode() == 200) {
                    JSONObject v = new JSONObject(readAll(conn.getInputStream()));
                    int latest = v.optInt("versionCode", APP_VERSION_CODE);
                    if (latest > APP_VERSION_CODE) {
                        updateNotice = "有新版 v" + v.optString("versionName", "")
                                + "（当前 v" + APP_VERSION_NAME + "），到设置页点下载更新";
                        String dl = v.optString("downloadUrl", "https://dm.vi.gs");
                        updateUrl = dl.startsWith("https://") ? dl : "https://dm.vi.gs";
                    } else {
                        updateNotice = "已是最新版 v" + APP_VERSION_NAME;
                        updateUrl = "";
                    }
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) renderKeepScroll();
                    });
                }
            } catch (Exception ignored) {
                // 查不到不打扰：保持无提示，数据更新不受影响
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private static String readAll(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    // ---------- render ----------

    /** 只更新页眉（拉取状态变化时用，不打断正在看的内容/输入）。 */
    private void renderHeaderOnly() {
        if (isFinishing() || isDestroyed()) return;
        runOnUiThread(this::renderHeader);
    }

    private void renderHeader() {
        if (subView == null) return;
        String gen = team.optString("generated_at", "");
        subView.setText("数据源：" + dataOrigin
                + (gen.isEmpty() ? "" : "\n数据生成：" + fmtTime(gen))
                + (fetchStatus.isEmpty() ? "" : "\n" + fetchStatus)
                + (TextUtils.isEmpty(prefs().getString("token", ""))
                        ? "\n未填令牌：只读公开数据（设置页可填）" : "\n已带令牌请求")
                + (updateNotice.isEmpty() ? "" : "\n" + updateNotice));
        JSONArray m = team.optJSONArray("members");
        JSONArray p = team.optJSONArray("products");
        JSONArray t = team.optJSONArray("tasks");
        if (statNums[0] != null) statNums[0].setText(m == null ? "—" : String.valueOf(m.length()));
        if (statNums[1] != null) statNums[1].setText(p == null ? "—" : String.valueOf(p.length()));
        if (statNums[2] != null) statNums[2].setText(t == null ? "—" : String.valueOf(t.length()));
    }

    /** 数据刷新后重绘但保留滚动位置；设置页不重绘内容，免得清空正在输入的令牌。 */
    private void renderKeepScroll() {
        if (tab == 4) { renderHeader(); return; }
        int y = scrollView == null ? 0 : scrollView.getScrollY();
        render();
        if (scrollView != null) scrollView.post(() -> scrollView.scrollTo(0, y));
    }

    private void render() {
        for (int i = 0; i < tabBtns.length; i++) {
            boolean sel = i == tab;
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    sel ? new int[]{0xFF3A2E10, 0xFF57430F} : new int[]{0x00000000, 0x00000000});
            bg.setCornerRadius(dp(16));
            if (sel) bg.setStroke(dp(1), GOLD);
            tabBtns[i].setBackground(bg);
            TextView lab = (TextView) tabBtns[i].getChildAt(1);
            lab.setTextColor(sel ? GOLD_LIGHT : MUTED);
            lab.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabBtns[i].setAlpha(sel ? 1f : 0.75f);
        }
        renderHeader();

        content.removeAllViews();
        animIndex = 0;
        switch (tab) {
            case 0: renderMembers(); break;
            case 1: renderTasks(); break;
            case 2: renderProducts(); break;
            case 3: renderQuota(); break;
            default: renderSettings(); break;
        }
    }

    private void renderMembers() {
        JSONArray members = team.optJSONArray("members");
        if (members == null || members.length() == 0) { addText("暂无成员数据（等数据拉取成功后自动显示）"); return; }
        addSection("成员墙", "共 " + members.length() + " 位 · 点卡片进各自空间");
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m == null) continue;
            boolean stale = isStale(m.optString("updated_at", ""));
            String name = m.optString("name", "—");
            LinearLayout card = glassCard(stale);

            LinearLayout top = hRow();
            top.addView(avatar(name));
            LinearLayout nameCol = vCol();
            LinearLayout nameRow = hRow();
            nameRow.addView(text(name, 18, INK, true));
            if (!m.optString("role").isEmpty()) {
                TextView pill = pill(m.optString("role"), GOLD, 0xFF2A2005);
                LinearLayout.LayoutParams pp = wrap();
                pp.setMargins(dp(8), 0, 0, 0);
                pill.setLayoutParams(pp);
                nameRow.addView(pill);
            }
            nameCol.addView(nameRow);
            if (!m.optString("email").isEmpty()) {
                nameCol.addView(text(m.optString("email"), 12.5f, MUTED, false));
            }
            top.addView(nameCol);
            card.addView(top);

            String space = m.optString("space", "");
            card.addView(detail(space.isEmpty() ? "空间链接未登记" : "🌐 " + space.replace("https://", "")));
            if (!m.isNull("quota_remaining")) {
                int rem = m.optInt("quota_remaining");
                LinearLayout qRow = hRow();
                qRow.setGravity(Gravity.CENTER_VERTICAL);
                qRow.addView(text("额度剩 " + rem + "%", 13, quotaColor(rem), true));
                qRow.addView(text("　· 重置 " + fmtTime(m.optString("reset_at")), 12.5f, MUTED, false));
                card.addView(qRow);
                card.addView(quotaBar(rem));
            } else {
                card.addView(detail("额度未报"));
            }
            card.addView(sourceLine(m.optString("source", "—"), m.optString("updated_at", ""), stale));
            addAnimated(card);
            if (!space.isEmpty()) {
                card.setOnClickListener(v -> openUrl(space));
            }
        }
    }

    private void renderTasks() {
        addSection("任务看板", "长按任务标记/取消本地占用锁（带时间戳，只存本机）");
        JSONArray tasks = team.optJSONArray("tasks");
        if (tasks == null || tasks.length() == 0) { addText("暂无任务（等数据拉取成功后自动显示）"); return; }
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            String id = t.optString("id", "task-" + i);
            String lock = prefs().getString("lock:" + id, "");
            boolean stale = isStale(t.optString("updated_at", ""));
            String status = t.optString("status", "—");

            LinearLayout card = glassCard(stale);
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            View accent = new View(this);
            GradientDrawable ad = new GradientDrawable();
            ad.setColor(statusColor(status));
            ad.setCornerRadius(dp(3));
            accent.setBackground(ad);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(5), dp(38));
            alp.setMargins(0, 0, dp(12), 0);
            accent.setLayoutParams(alp);
            top.addView(accent);
            LinearLayout col = vCol();
            col.addView(text(t.optString("title", "—"), 16.5f, INK, true));
            LinearLayout meta = hRow();
            meta.setGravity(Gravity.CENTER_VERTICAL);
            meta.addView(text("负责人 " + t.optString("owner", "—") + "　", 12.5f, MUTED, false));
            meta.addView(pill(status, statusColor(status), 0xFF0A1128));
            col.addView(meta);
            top.addView(col);
            card.addView(top);
            if (!lock.isEmpty()) card.addView(detail("🔒 本机占用标记：" + lock));
            card.addView(sourceLine(t.optString("source", "—"), t.optString("updated_at", ""), stale));
            addAnimated(card);
            card.setOnLongClickListener(v -> {
                SharedPreferences p = prefs();
                if (p.getString("lock:" + id, "").isEmpty()) {
                    p.edit().putString("lock:" + id, nowLabel()).apply();
                    Toast.makeText(this, "已标记占用", Toast.LENGTH_SHORT).show();
                } else {
                    p.edit().remove("lock:" + id).apply();
                    Toast.makeText(this, "已取消占用", Toast.LENGTH_SHORT).show();
                }
                render();
                return true;
            });
        }
    }

    private void renderProducts() {
        JSONArray products = team.optJSONArray("products");
        if (products == null || products.length() == 0) { addText("暂无产品数据（等数据拉取成功后自动显示）"); return; }
        addSection("产品墙", "共 " + products.length() + " 个产品 · 点卡片打开");
        for (int i = 0; i < products.length(); i++) {
            JSONObject p = products.optJSONObject(i);
            if (p == null) continue;
            String domain = p.optString("domain", "");
            String name = p.optString("name", "—");
            LinearLayout card = glassCard(false);
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(productTile(name));
            LinearLayout col = vCol();
            LinearLayout nameRow = hRow();
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(text(name, 17, INK, true));
            TextView ver = pill("v" + p.optString("version", "—"), GOLD, 0xFF2A2005);
            LinearLayout.LayoutParams vp = wrap();
            vp.setMargins(dp(8), 0, 0, 0);
            ver.setLayoutParams(vp);
            nameRow.addView(ver);
            col.addView(nameRow);
            if (!domain.isEmpty()) col.addView(text("https://" + domain, 12.5f, 0xFF8FB4FF, false));
            col.addView(text("来源 " + p.optString("source", "—"), 11.5f, FAINT, false));
            top.addView(col);
            card.addView(top);
            addAnimated(card);
            if (!domain.isEmpty()) {
                card.setOnClickListener(v -> openUrl("https://" + domain));
            }
        }
    }

    private void renderQuota() {
        JSONArray ann = team.optJSONArray("announcements");
        if (ann != null && ann.length() > 0) {
            addSection("公告", "");
            for (int i = 0; i < ann.length(); i++) {
                JSONObject a = ann.optJSONObject(i);
                if (a == null) continue;
                boolean stale = isStale(a.optString("at", ""));
                LinearLayout card = glassCard(stale);
                card.addView(text("📣 " + a.optString("text"), 15, INK, false));
                card.addView(sourceLine(a.optString("source", "—"), a.optString("at", ""), stale));
                addAnimated(card);
            }
        }
        addSection("额度", "按重置时间排序，近的在前");
        JSONArray members = team.optJSONArray("members");
        if (members == null) return;
        List<JSONObject> rows = new ArrayList<>();
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m != null && !m.isNull("quota_remaining")) rows.add(m);
        }
        Collections.sort(rows, (a, b) ->
                a.optString("reset_at").compareTo(b.optString("reset_at")));
        for (JSONObject m : rows) {
            int rem = m.optInt("quota_remaining");
            boolean stale = isStale(m.optString("updated_at", ""));
            LinearLayout card = glassCard(stale);
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(avatar(m.optString("name", "—")));
            LinearLayout col = vCol();
            LinearLayout nameRow = hRow();
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(text(m.optString("name"), 16.5f, INK, true));
            if (rem <= 5) {
                TextView w = pill("⚠ 停接线", 0xFFE5484D, Color.WHITE);
                LinearLayout.LayoutParams wp = wrap(); wp.setMargins(dp(8), 0, 0, 0);
                w.setLayoutParams(wp); nameRow.addView(w);
            } else if (rem < 20) {
                TextView w = pill("⚠ 低于 20%", 0xFFF5A524, 0xFF2A1A02);
                LinearLayout.LayoutParams wp = wrap(); wp.setMargins(dp(8), 0, 0, 0);
                w.setLayoutParams(wp); nameRow.addView(w);
            }
            col.addView(nameRow);
            col.addView(text("重置 " + fmtTime(m.optString("reset_at"))
                    + (m.optString("extra").isEmpty() ? "" : " · 额外池 " + m.optString("extra")),
                    12.5f, MUTED, false));
            top.addView(col);
            TextView pct = text(rem + "%", 24, quotaColor(rem), true);
            pct.setGravity(Gravity.END);
            top.addView(pct);
            card.addView(top);
            card.addView(quotaBar(rem));
            card.addView(sourceLine("", m.optString("updated_at", ""), stale));
            addAnimated(card);
        }
        StringBuilder unreported = new StringBuilder();
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m != null && m.isNull("quota_remaining")) {
                if (unreported.length() > 0) unreported.append("、");
                unreported.append(m.optString("name"));
            }
        }
        if (unreported.length() > 0) addText("未报额度：" + unreported);
    }

    private void renderSettings() {
        addSection("设置", "接口令牌只存本机，不进源码");
        LinearLayout card = glassCard(false);
        card.addView(text("接口令牌（任务/额度接口用）", 14, MUTED, false));
        EditText input = new EditText(this);
        input.setHint("粘贴令牌，留空 = 只读公开数据");
        input.setHintTextColor(FAINT);
        input.setTextColor(INK);
        input.setText(prefs().getString("token", ""));
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0x26000000);
        ib.setCornerRadius(dp(14));
        ib.setStroke(dp(1), GLASS_STROKE);
        input.setBackground(ib);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.setMargins(0, dp(8), 0, dp(4));
        input.setLayoutParams(ilp);
        card.addView(input);
        addAnimated(card);

        Button save = goldButton("保存令牌并刷新数据");
        save.setOnClickListener(v -> {
            prefs().edit().putString("token", input.getText().toString().trim()).apply();
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
            fetchRemote();
            render();
        });
        addAnimated(save);
        Button refresh = ghostButton("重新拉取 team.json");
        refresh.setOnClickListener(v -> fetchRemote());
        addAnimated(refresh);
        Button check = ghostButton(updateUrl.isEmpty() ? "检查更新" : "下载新版更新");
        check.setOnClickListener(v -> {
            if (!updateUrl.isEmpty()) {
                openUrl(updateUrl);
            } else {
                Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
                checkUpdate();
            }
        });
        addAnimated(check);
        if (!updateNotice.isEmpty()) addText(updateNotice);
        addText("\n大明总部 v" + APP_VERSION_NAME + "（versionCode " + APP_VERSION_CODE + "）\n数据源：" + TEAM_URL
                + "\n结构：" + team.optString("schema", "—")
                + "\n" + team.optString("note", ""));
    }

    // ---------- ui helpers ----------

    private GradientDrawable glassBg(int radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x2AFFFFFF, 0x14FFFFFF});
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(1), GLASS_STROKE);
        return d;
    }

    private LinearLayout glassCard(boolean stale) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(glassBg(20));
        card.setElevation(dp(5));
        if (stale) { card.setAlpha(0.55f); card.setTag("stale"); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        card.setLayoutParams(lp);
        return card;
    }

    private void addAnimated(View v) {
        content.addView(v);
        int i = animIndex++;
        float target = isStaleCard(v) ? 0.55f : 1f;
        v.setAlpha(0f);
        v.setTranslationY(dp(22));
        v.animate().alpha(target)
                .translationY(0)
                .setStartDelay(Math.min(i * 45L, 360L))
                .setDuration(300)
                .start();
    }

    private boolean isStaleCard(View v) {
        // glassCard(stale) 预设 alpha 0.55，入场动画回到该透明度
        return v.getTag() != null && "stale".equals(v.getTag());
    }

    private void addSection(String title, String sub) {
        LinearLayout row = hRow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        View bar = new View(this);
        GradientDrawable bd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{GOLD_LIGHT, GOLD_DEEP});
        bd.setCornerRadius(dp(2));
        bar.setBackground(bd);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(4), dp(20));
        blp.setMargins(0, 0, dp(10), 0);
        bar.setLayoutParams(blp);
        row.addView(bar);
        row.addView(text(title, 19, INK, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(14), 0, dp(2));
        row.setLayoutParams(lp);
        content.addView(row);
        if (!sub.isEmpty()) {
            TextView s = text(sub, 12, FAINT, false);
            s.setPadding(dp(16), 0, 0, dp(4));
            content.addView(s);
        }
    }

    private void addText(String s) {
        TextView tv = text(s, 13, MUTED, false);
        tv.setPadding(dp(4), dp(8), dp(4), dp(4));
        tv.setLineSpacing(0, 1.3f);
        content.addView(tv);
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLineSpacing(0, 1.25f);
        return tv;
    }

    private TextView detail(String s) {
        TextView tv = text(s, 13, MUTED, false);
        LinearLayout.LayoutParams lp = wrap();
        lp.setMargins(0, dp(7), 0, 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView sourceLine(String source, String updatedAt, boolean stale) {
        StringBuilder sb = new StringBuilder();
        if (!source.isEmpty()) sb.append("来源 ").append(source);
        if (!updatedAt.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("更新 ").append(fmtTime(updatedAt));
            if (stale) sb.append("（已超 24 小时）");
        }
        TextView tv = text(sb.toString(), 11, FAINT, false);
        LinearLayout.LayoutParams lp = wrap();
        lp.setMargins(0, dp(8), 0, 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView pill(String s, int bgColor, int fgColor) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(11);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(fgColor);
        tv.setPadding(dp(9), dp(3), dp(9), dp(3));
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{lighten(bgColor), bgColor});
        d.setCornerRadius(dp(20));
        tv.setBackground(d);
        tv.setLayoutParams(wrap());
        return tv;
    }

    private static final int[][] AVATAR_GRADIENTS = {
            {0xFFF6DC8A, 0xFFB8860B}, {0xFF7FB2FF, 0xFF2456C8},
            {0xFFFFB3C7, 0xFFC2437E}, {0xFF9BE8C3, 0xFF1E8A5A},
            {0xFFD3B3FF, 0xFF6D3BC2}, {0xFFFFC98A, 0xFFC25E10},
            {0xFF8AE6E0, 0xFF127A7A}, {0xFFFF9D8A, 0xFFB23A2A},
    };

    private TextView avatar(String name) {
        TextView tv = new TextView(this);
        tv.setText(name.isEmpty() ? "?" : name.substring(0, 1));
        tv.setTextSize(20);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        int[] g = AVATAR_GRADIENTS[Math.abs(name.hashCode()) % AVATAR_GRADIENTS.length];
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, g);
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(dp(2), 0x66F6DC8A);
        tv.setBackground(d);
        tv.setElevation(dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(50), dp(50));
        lp.setMargins(0, 0, dp(14), 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView productTile(String name) {
        TextView tv = new TextView(this);
        tv.setText(name.isEmpty() ? "?" : name.substring(0, 1));
        tv.setTextSize(21);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(0xFF2A2005);
        tv.setGravity(Gravity.CENTER);
        int[] g = AVATAR_GRADIENTS[Math.abs(name.hashCode()) % AVATAR_GRADIENTS.length];
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{GOLD_LIGHT, GOLD, g[1]});
        d.setCornerRadius(dp(15));
        d.setStroke(dp(1), 0x88FFF3C4);
        tv.setBackground(d);
        tv.setElevation(dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(52), dp(52));
        lp.setMargins(0, 0, dp(14), 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    private QuotaBar quotaBar(int pct) {
        QuotaBar bar = new QuotaBar(this, pct);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        lp.setMargins(0, dp(9), 0, dp(2));
        bar.setLayoutParams(lp);
        return bar;
    }

    private Button goldButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(0xFF2A2005);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{GOLD_LIGHT, GOLD, GOLD_DEEP});
        d.setCornerRadius(dp(16));
        b.setBackground(d);
        b.setElevation(dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.setMargins(0, dp(10), 0, dp(2));
        b.setLayoutParams(lp);
        return b;
    }

    private Button ghostButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(GOLD_LIGHT);
        b.setBackground(glassBg(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.setMargins(0, dp(10), 0, dp(2));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout hRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout vCol() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return c;
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) { }
    }

    private static int quotaColor(int rem) {
        if (rem <= 5) return 0xFFFF6B6B;
        if (rem < 20) return 0xFFF5A524;
        if (rem < 50) return GOLD_LIGHT;
        return 0xFF4ADE80;
    }

    private static int statusColor(String status) {
        if (status.contains("完成") || status.contains("交付") || status.contains("上线")) return 0xFF4ADE80;
        if (status.contains("进行") || status.contains("主修") || status.contains("赶")) return 0xFF7FB2FF;
        if (status.contains("阻塞") || status.contains("卡") || status.contains("超期")) return 0xFFFF6B6B;
        if (status.contains("待") || status.contains("等")) return 0xFFF5A524;
        return GOLD;
    }

    private static int lighten(int color) {
        return Color.rgb(
                Math.min(255, Color.red(color) + 45),
                Math.min(255, Color.green(color) + 45),
                Math.min(255, Color.blue(color) + 45));
    }

    // ---------- custom views ----------

    /** 页眉背景：夜空、星点、月亮、总部大楼群剪影与金色亮窗。 */
    private class SkylineView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SkylineView(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0xFF1E3A7D, NAVY_MID, NAVY_DEEP}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);

            // 星点（确定性伪随机，弱网/低端机零成本）
            paint.setColor(0xCCFFFFFF);
            long seed = 42;
            for (int i = 0; i < 70; i++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                float x = (seed >>> 33) % Math.max(1, w);
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                float y = (seed >>> 33) % Math.max(1, h / 2);
                paint.setAlpha(60 + (int) ((seed >>> 40) % 160));
                canvas.drawCircle(x, y, dp(1), paint);
            }
            paint.setAlpha(255);

            // 月亮 + 光晕
            float mx = w - dp(52), my = dp(40);
            paint.setColor(0x33F6DC8A);
            canvas.drawCircle(mx, my, dp(30), paint);
            paint.setColor(0xFFF6DC8A);
            canvas.drawCircle(mx, my, dp(15), paint);
            paint.setColor(0xFF1E3A7D);
            canvas.drawCircle(mx - dp(7), my - dp(4), dp(13), paint);

            // 大楼群剪影：主楼居右高耸，两侧裙楼
            float base = h;
            drawBuilding(canvas, w * 0.58f, base, w * 0.16f, h * 0.78f, true);
            drawBuilding(canvas, w * 0.38f, base, w * 0.15f, h * 0.52f, false);
            drawBuilding(canvas, w * 0.78f, base, w * 0.17f, h * 0.60f, false);
            drawBuilding(canvas, w * 0.16f, base, w * 0.17f, h * 0.40f, false);
            drawBuilding(canvas, -w * 0.04f, base, w * 0.16f, h * 0.30f, false);

            // 底部金线
            paint.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0x00D4AF37, GOLD, 0x00D4AF37}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, h - dp(2), w, h, paint);
            paint.setShader(null);
        }

        private void drawBuilding(Canvas canvas, float x, float base, float bw, float bh, boolean main) {
            float top = base - bh;
            paint.setColor(main ? 0xFF0A1838 : 0xFF08122C);
            canvas.drawRect(x, top, x + bw, base, paint);
            if (main) {
                // 金顶 + 红旗
                paint.setColor(GOLD);
                canvas.drawRect(x - dp(2), top, x + bw + dp(2), top + dp(4), paint);
                float fx = x + bw / 2f;
                paint.setStrokeWidth(dp(2));
                canvas.drawLine(fx, top, fx, top - dp(16), paint);
                paint.setColor(0xFFE5484D);
                android.graphics.Path flag = new android.graphics.Path();
                flag.moveTo(fx, top - dp(16));
                flag.lineTo(fx + dp(14), top - dp(12));
                flag.lineTo(fx, top - dp(8));
                flag.close();
                canvas.drawPath(flag, paint);
            }
            // 亮窗
            int cols = Math.max(2, (int) (bw / dp(13)));
            int rows = Math.max(2, (int) (bh / dp(15)));
            long seed = (long) (x * 31 + bh);
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    if (((seed >>> 40) % 100) < 42) continue;
                    paint.setColor(((seed >>> 48) % 3 == 0) ? 0xFFF6DC8A : 0xFFD4AF37);
                    paint.setAlpha(150 + (int) ((seed >>> 52) % 105));
                    float wx = x + dp(5) + c * (bw - dp(10)) / cols;
                    float wy = top + dp(9) + r * (bh - dp(14)) / rows;
                    canvas.drawRect(wx, wy, wx + dp(4), wy + dp(5), paint);
                }
            }
            paint.setAlpha(255);
        }
    }

    /** 额度渐变进度条：轨道玻璃底，填充按余量变色，端点光点。 */
    private class QuotaBar extends View {
        private final int pct;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        QuotaBar(Context c, int pct) {
            super(c);
            this.pct = Math.max(0, Math.min(100, pct));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = h / 2f;
            paint.setColor(0x33FFFFFF);
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);
            float fw = Math.max(h, w * pct / 100f);
            int c = quotaColor(pct);
            paint.setShader(new LinearGradient(0, 0, fw, 0,
                    new int[]{lighten(c), c}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0, 0, fw, h, r, r, paint);
            paint.setShader(null);
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(210);
            canvas.drawCircle(fw - r, r, r * 0.42f, paint);
            paint.setAlpha(255);
        }
    }

    // ---------- time helpers ----------

    private boolean isStale(String iso) {
        long t = parseIso(iso);
        return t > 0 && System.currentTimeMillis() - t > STALE_MS;
    }

    private static long parseIso(String iso) {
        if (iso == null || iso.isEmpty()) return -1;
        if (iso.endsWith("Z")) iso = iso.substring(0, iso.length() - 1) + "+00:00";
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mmXXX", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"};
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                Date d = f.parse(iso);
                if (d != null) return d.getTime();
            } catch (Exception ignored) { }
        }
        return -1;
    }

    private static String fmtTime(String iso) {
        long t = parseIso(iso);
        if (t <= 0) return iso == null || iso.isEmpty() ? "—" : iso;
        SimpleDateFormat f = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        f.setTimeZone(TimeZone.getTimeZone("Pacific/Port_Moresby"));
        return f.format(new Date(t)) + " 巴新";
    }

    private static String nowLabel() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
        f.setTimeZone(TimeZone.getTimeZone("Pacific/Port_Moresby"));
        return f.format(new Date()) + " 巴新";
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
