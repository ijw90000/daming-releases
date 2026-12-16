package com.daming.hq;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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
 * 大明总部 1.1.1 — 原生单 Activity。
 * 唯一数据源 team.json：启动先显示本机缓存（上次拉取成功的数据），
 * 无缓存才用内置 assets/team.json；再拉 https://dm.vi.gs/team.json
 * （带令牌时加 Authorization 头），成功覆盖并写缓存。弱网重试+ETag。
 * 四块：成员墙 / 任务看板 / 产品墙 / 额度公告；证据链（来源+更新时间）、
 * 任务占用锁（本地标记+时间戳）、新鲜度标灰（>24h 未更新灰显）。
 */
public class MainActivity extends Activity {

    private static final String TEAM_URL = "https://dm.vi.gs/team.json";
    private static final String VERSION_URL = "https://dm.vi.gs/version.json";
    // 发版时与 app/build.gradle 的 versionCode/versionName 同步改
    private static final int APP_VERSION_CODE = 3;
    private static final String APP_VERSION_NAME = "1.1.1";
    private static final String PREFS = "hq";
    private static final long STALE_MS = 24L * 60 * 60 * 1000;

    private LinearLayout content;
    private ScrollView scrollView;
    private TextView header;
    private volatile boolean fetching;
    private volatile long lastFetchAt;
    private String fetchStatus = "";
    private final Button[] tabBtns = new Button[5];
    private JSONObject team;
    private String dataOrigin = "内置 team.json";
    private String updateNotice = "";
    private String updateUrl = "";
    private int tab = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 248, 250));

        header = new TextView(this);
        header.setText("大明总部");
        header.setTextSize(22);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(Color.rgb(20, 24, 33));
        header.setPadding(dp(16), dp(18), dp(16), dp(4));
        root.addView(header);

        TextView sub = new TextView(this);
        sub.setId(1001);
        sub.setTextSize(12);
        sub.setTextColor(Color.rgb(110, 118, 135));
        sub.setPadding(dp(16), 0, dp(16), dp(10));
        root.addView(sub);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(8), 0, dp(8), dp(8));
        String[] names = {"成员", "任务", "产品", "额度", "设置"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(names[i]);
            b.setTextSize(14);
            b.setAllCaps(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> { tab = idx; render(); });
            tabBtns[i] = b;
            tabs.addView(b);
        }
        root.addView(tabs);

        ScrollView scroll = new ScrollView(this);
        scrollView = scroll;
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(4), dp(12), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
        TextView sub = findViewById(1001);
        if (sub == null) return;
        String gen = team.optString("generated_at", "");
        sub.setText("数据源：" + dataOrigin
                + (gen.isEmpty() ? "" : "\n数据生成：" + fmtTime(gen))
                + (fetchStatus.isEmpty() ? "" : "\n" + fetchStatus)
                + (TextUtils.isEmpty(prefs().getString("token", ""))
                        ? "\n未填令牌：只读公开数据（设置页可填）" : "\n已带令牌请求")
                + (updateNotice.isEmpty() ? "" : "\n" + updateNotice));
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
            tabBtns[i].setTextColor(i == tab ? Color.WHITE : Color.rgb(60, 66, 82));
            tabBtns[i].setBackgroundColor(i == tab
                    ? Color.rgb(37, 99, 235) : Color.rgb(228, 231, 238));
        }
        renderHeader();

        content.removeAllViews();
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
        if (members == null || members.length() == 0) { addText("暂无成员数据（等数据拉取成功后自动显示）", false); return; }
        addText("共 " + members.length() + " 位成员，点卡片进各自空间", false);
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m == null) continue;
            boolean stale = isStale(m.optString("updated_at", ""));
            StringBuilder sb = new StringBuilder();
            sb.append(m.optString("name"));
            if (!m.optString("role").isEmpty()) sb.append("　").append(m.optString("role"));
            if (!m.optString("email").isEmpty()) sb.append("\n邮箱 ").append(m.optString("email"));
            if (!m.optString("space").isEmpty()) sb.append("\n点头像/卡片进空间 ").append(m.optString("space")); else sb.append("\n空间链接未登记");
            if (!m.isNull("quota_remaining")) {
                sb.append("\n额度剩 ").append(m.optInt("quota_remaining")).append("%");
                sb.append(" · 重置 ").append(fmtTime(m.optString("reset_at")));
            } else {
                sb.append("\n额度未报");
            }
            sb.append("\n来源 ").append(m.optString("source", "—"));
            if (!m.optString("updated_at").isEmpty()) {
                sb.append(" · 更新 ").append(fmtTime(m.optString("updated_at")));
                if (stale) sb.append("（已超 24 小时）");
            }
            TextView card = addCard(sb.toString(), stale);
            String space = m.optString("space", "");
            if (!space.isEmpty()) {
                card.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(space)));
                    } catch (Exception ignored) { }
                });
            }
        }
    }

    private void renderTasks() {
        addText("长按任务可标记/取消本地占用锁（带时间戳，只存本机）", false);
        JSONArray tasks = team.optJSONArray("tasks");
        if (tasks == null || tasks.length() == 0) { addText("暂无任务（等数据拉取成功后自动显示）", false); return; }
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            String id = t.optString("id", "task-" + i);
            String lock = prefs().getString("lock:" + id, "");
            boolean stale = isStale(t.optString("updated_at", ""));
            StringBuilder sb = new StringBuilder();
            sb.append(t.optString("title"));
            sb.append("\n负责人 ").append(t.optString("owner", "—"))
              .append(" · 状态 ").append(t.optString("status", "—"));
            if (!lock.isEmpty()) sb.append("\n🔒 本机占用标记：").append(lock);
            sb.append("\n来源 ").append(t.optString("source", "—"))
              .append(" · 更新 ").append(fmtTime(t.optString("updated_at")));
            if (stale) sb.append("（已超 24 小时）");
            TextView card = addCard(sb.toString(), stale);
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
        if (products == null || products.length() == 0) { addText("暂无产品数据（等数据拉取成功后自动显示）", false); return; }
        addText("共 " + products.length() + " 个产品，点卡片打开", false);
        for (int i = 0; i < products.length(); i++) {
            JSONObject p = products.optJSONObject(i);
            if (p == null) continue;
            String domain = p.optString("domain", "");
            StringBuilder sb = new StringBuilder();
            sb.append(p.optString("name")).append("　v").append(p.optString("version", "—"));
            if (!domain.isEmpty()) sb.append("\nhttps://").append(domain).append("（点开）");
            sb.append("\n来源 ").append(p.optString("source", "—"));
            TextView card = addCard(sb.toString(), false);
            if (!domain.isEmpty()) {
                card.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://" + domain)));
                    } catch (Exception ignored) { }
                });
            }
        }
    }

    private void renderQuota() {
        JSONArray ann = team.optJSONArray("announcements");
        if (ann != null) {
            addText("— 公告 —", false);
            for (int i = 0; i < ann.length(); i++) {
                JSONObject a = ann.optJSONObject(i);
                if (a == null) continue;
                addCard(a.optString("text") + "\n" + fmtTime(a.optString("at"))
                        + " · 来源 " + a.optString("source", "—"),
                        isStale(a.optString("at", "")));
            }
        }
        addText("— 额度（按重置时间排序，近的在前）—", false);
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
            String bar = bar(rem);
            StringBuilder sb = new StringBuilder();
            sb.append(m.optString("name")).append("　剩 ").append(rem).append("%");
            if (rem <= 5) sb.append("　⚠ 停接线");
            else if (rem < 20) sb.append("　⚠ 低于 20%");
            sb.append("\n").append(bar);
            sb.append("\n重置 ").append(fmtTime(m.optString("reset_at")));
            if (!m.optString("extra").isEmpty()) {
                sb.append(" · 额外池 ").append(m.optString("extra"));
            }
            sb.append("\n更新 ").append(fmtTime(m.optString("updated_at")));
            if (stale) sb.append("（已超 24 小时）");
            addCard(sb.toString(), stale);
        }
        StringBuilder unreported = new StringBuilder();
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m != null && m.isNull("quota_remaining")) {
                if (unreported.length() > 0) unreported.append("、");
                unreported.append(m.optString("name"));
            }
        }
        if (unreported.length() > 0) addText("未报额度：" + unreported, false);
    }

    private void renderSettings() {
        addText("接口令牌（任务/额度接口用，只存本机，不进源码）", false);
        EditText input = new EditText(this);
        input.setHint("粘贴令牌，留空 = 只读公开数据");
        input.setText(prefs().getString("token", ""));
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        content.addView(input);
        Button save = new Button(this);
        save.setText("保存令牌并刷新数据");
        save.setAllCaps(false);
        save.setOnClickListener(v -> {
            prefs().edit().putString("token", input.getText().toString().trim()).apply();
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
            fetchRemote();
            render();
        });
        content.addView(save);
        Button refresh = new Button(this);
        refresh.setText("重新拉取 team.json");
        refresh.setAllCaps(false);
        refresh.setOnClickListener(v -> fetchRemote());
        content.addView(refresh);
        Button check = new Button(this);
        check.setText(updateUrl.isEmpty() ? "检查更新" : "下载新版更新");
        check.setAllCaps(false);
        check.setOnClickListener(v -> {
            if (!updateUrl.isEmpty()) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl)));
                } catch (Exception ignored) { }
            } else {
                Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
                checkUpdate();
            }
        });
        content.addView(check);
        if (!updateNotice.isEmpty()) addText(updateNotice, false);
        addText("\n大明总部 v" + APP_VERSION_NAME + "（versionCode " + APP_VERSION_CODE + "）\n数据源：" + TEAM_URL
                + "\n结构：" + team.optString("schema", "—")
                + "\n" + team.optString("note", ""), false);
    }

    // ---------- ui helpers ----------

    private TextView addCard(String text, boolean gray) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setLineSpacing(0, 1.25f);
        tv.setTextColor(gray ? Color.rgb(160, 166, 180) : Color.rgb(28, 32, 44));
        tv.setBackgroundColor(Color.WHITE);
        tv.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, dp(5));
        tv.setLayoutParams(lp);
        content.addView(tv);
        return tv;
    }

    private void addText(String text, boolean gray) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(gray ? Color.rgb(160, 166, 180) : Color.rgb(110, 118, 135));
        tv.setGravity(Gravity.START);
        tv.setPadding(dp(4), dp(8), dp(4), dp(4));
        content.addView(tv);
    }

    private static String bar(int pct) {
        int filled = Math.max(0, Math.min(20, pct / 5));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 20; i++) sb.append(i < filled ? '█' : '░');
        return sb.toString();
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
