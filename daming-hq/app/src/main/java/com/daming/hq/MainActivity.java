package com.daming.hq;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewOutlineProvider;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ProgressBar;
import android.widget.Toast;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 大明总部 1.7.5 — 安全修复（沐葵审计总部三条）：令牌/PIN 改 Android Keystore AES-GCM 加密存储（旧明文自动迁移）、服务端 PIN 改 PBKDF2 加盐强哈希（旧哈希登录自动迁移，PIN 不变）、claim-pin 首次设定须带令牌防抢注、姐妹一人一令牌（旧共用令牌过渡至 2027-01-19 且降权）；1.7.4 — 修沐葵审计一般项：team.json schema 校验（失败保留旧数据+中文提示）、产品/空间链接域名白名单（*.vi.gs/muse.ai，外域明示确认、非 http(s) 拦截）、额度按 reset_at 时间戳排序（空值沉底）、版本显示数字版加 v/日期文字原样；1.7.3 — 成员/额度/个人空间显示个人头像（姐妹口令 POST /api/avatar 登记自己 Muse 头像，离线缓存、未登记回退首字圆）；1.6.0 — 页眉小字完整显示、新增空间板块（姐妹口令自登记对接）；1.5.0 — 产品墙搜索/筛选/收藏/待补汇总、详情更新说明/核对状态/变更历史/复制链接、
 * 编辑带乐观锁防覆盖；1.4.0 产品墙 logo + 点开详情（最新版本/最后更新人）+ 老公编辑名字同步数据层； 原生单 Activity，3D 立体虚拟总部大楼首页（Canvas 真 3D 投影，
 * 可拖动旋转/双指缩放，楼层对应成员/任务/产品/额度，点楼层进入；失败自动降级平面），
 * 深蓝+金主题。无第三方库，本地渲染不依赖外网，弱网/低端机可用。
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
    private static final String API_URL = "https://dm.vi.gs/api/products";
    private static final String API_POST_URL = "https://dm.vi.gs/api/product";
    private static final String API_CLAIM_URL = "https://dm.vi.gs/api/claim-pin";
    private static final String API_SPACES_URL = "https://dm.vi.gs/api/spaces";
    private static final String API_PSPACES_URL = "https://dm.vi.gs/api/product-spaces";
    // 发版时与 app/build.gradle 的 versionCode/versionName 同步改
    private static final int APP_VERSION_CODE = 15;
    private static final String APP_VERSION_NAME = "1.7.5";
    private static final String PREV_APK_URL = "https://dm.vi.gs/DamingHQ-1.7.4.apk";
    private static final String PREFS = "hq";
    private static final long STALE_MS = 24L * 60 * 60 * 1000;
    private static final long UNCONFIRMED_MS = 7L * 24 * 60 * 60 * 1000; // 超 7 天未确认提示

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
    private final LinearLayout[] tabBtns = new LinearLayout[6];
    private JSONObject team;
    private String dataOrigin = "内置 team.json";
    private String updateNotice = "";
    private String updateUrl = "";
    private int tab = 0;
    private int animIndex = 0;
    private float towerAngle = 0.6f; // 3D 大楼角度跨重绘保留
    private JSONObject overrides = new JSONObject(); // 产品版本/更新人覆盖层（接口数据）
    private JSONArray history = new JSONArray(); // 产品变更记录（接口数据，离线用缓存）
    private String overridesOrigin = "未拉取"; // 接口数据来源标注（在线/缓存/失败）
    private boolean overridesFailed = false;
    private JSONObject spaces = new JSONObject(); // 个人空间登记覆盖层（接口数据）
    private String spacesOrigin = "未拉取";
    private boolean spacesFailed = false;
    private JSONObject pspaces = new JSONObject(); // 产品空间登记覆盖层（接口数据）
    private String pspacesOrigin = "未拉取";
    private boolean pspacesFailed = false;
    private FrameLayout rootLayout;
    private View webOverlay; // App 内置打开页（WebView 覆盖层）
    private WebView webView;
    private boolean fetchFailed = false; // team.json 同步失败（产品页给重试按钮）
    private String detailSlug = ""; // 非空=产品详情页
    private String detailExpectedUpdatedAt = ""; // 打开详情时看到的 override updatedAt（乐观锁）
    private boolean editConflict = false; // 保存遇 409：已被人更新，需刷新再改
    private String editStatus = "";
    private String productQuery = ""; // 产品墙搜索词
    private String productFilter = "all"; // all/todo/nologo/fav/stale
    private LinearLayout productListBox; // 产品列表容器（搜索/筛选只重绘这里，不丢输入焦点）
    private final List<TextView> chipViews = new ArrayList<>();
    private final List<String> chipKeys = new ArrayList<>();
    private final Set<String> logoCache = new HashSet<>(); // 已确认有打包 logo 的 slug
    private final java.util.Map<String, Bitmap> avatarMemCache = new java.util.HashMap<>(); // 头像内存缓存 url->图
    private final Set<String> avatarLoading = new HashSet<>(); // 正在下载的头像 url，防重复请求

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(NAVY_DEEP);
        getWindow().setNavigationBarColor(NAVY_DEEP);

        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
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

        if (savedInstanceState != null) tab = Math.min(5, Math.max(0, savedInstanceState.getInt("tab", 0)));
        else if (!prefs().getBoolean("home3d", true)) tab = 1; // 关闭 3D 首页时直达成员页
        team = loadCached();
        if (team == null) {
            team = loadBundled();
            dataOrigin = "内置 team.json";
        }
        try { overrides = new JSONObject(prefs().getString("overrides_cache", "{}")); } catch (Exception ignored) { }
        try { history = new JSONArray(prefs().getString("history_cache", "[]")); } catch (Exception ignored) { }
        if (overrides.length() > 0 || history.length() > 0) overridesOrigin = "本机缓存（上次接口拉取）";
        try { spaces = new JSONObject(prefs().getString("spaces_cache", "{}")); } catch (Exception ignored) { }
        if (spaces.length() > 0) spacesOrigin = "本机缓存（上次接口拉取）";
        try { pspaces = new JSONObject(prefs().getString("pspaces_cache", "{}")); } catch (Exception ignored) { }
        if (pspaces.length() > 0) pspacesOrigin = "本机缓存（上次接口拉取）";
        // v1.7.5：旧版明文令牌/PIN 启动即迁移为 Keystore 加密存储
        getSecret("token");
        getSecret("edit_pin");
        render();
        fetchRemote();
        fetchOverrides();
        fetchSpaces();
        fetchProductSpaces();
        checkUpdate();
    }

    @Override
    public void onBackPressed() {
        if (webOverlay != null) {
            if (webView != null && webView.canGoBack()) { webView.goBack(); return; }
            closeWebOverlay(); return;
        }
        if (!detailSlug.isEmpty()) { detailSlug = ""; editStatus = ""; editConflict = false; render(); return; }
        super.onBackPressed();
    }

    /** 页眉：夜空渐变 + 大楼剪影 + logo + 金字标题 + 数据状态。 */
    private View buildHeader() {
        FrameLayout head = new FrameLayout(this);
        // 页眉高度自适应：数据源小字四行完整显示，不再固定高度截断（v1.6.0 修）
        head.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        head.setMinimumHeight(dp(168));
        head.addView(new SkylineView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(18), dp(20), dp(18), dp(14));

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
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        String[] icons = {"🏢", "👥", "📋", "📦", "🔋", "⚙️"};
        String[] names = {"大楼", "成员", "任务", "产品", "额度", "设置"};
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

    /**
     * team.json 结构校验（v1.7.4，沐葵审计一般项）：schema 必须为 daming-team/1，
     * members/products/tasks/announcements 必须为数组且成员/产品非空；
     * productSpaces 若出现也必须为数组。返回 null=合格，否则为中文原因。
     * 不合格的远程数据不覆盖现有数据、不写缓存，保留旧数据并提示。
     */
    static String validateTeam(JSONObject d) {
        if (d == null) return "数据为空";
        if (!"daming-team/1".equals(d.optString("schema", ""))) {
            return "schema 不是 daming-team/1（实际："
                    + (d.optString("schema", "").isEmpty() ? "缺失" : d.optString("schema")) + "）";
        }
        String[] required = {"members", "products", "tasks", "announcements"};
        for (String key : required) {
            if (d.optJSONArray(key) == null) return "缺必填数组 " + key;
        }
        if (d.optJSONArray("members").length() == 0) return "members 为空";
        if (d.optJSONArray("products").length() == 0) return "products 为空";
        if (d.has("productSpaces") && d.optJSONArray("productSpaces") == null) {
            return "productSpaces 不是数组";
        }
        return null;
    }

    /** 上次在线拉取成功的数据缓存：弱网/无网时先看旧数据，不退回内置旧版。 */
    private JSONObject loadCached() {
        try {
            String raw = prefs().getString("team_cache", "");
            if (raw.isEmpty()) return null;
            JSONObject cached = new JSONObject(raw);
            if (validateTeam(cached) != null) return null;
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
                    String token = getSecret("token");
                    if (!TextUtils.isEmpty(token)) {
                        conn.setRequestProperty("Authorization", "Bearer " + token);
                    }
                    String etag = prefs().getString("team_etag", "");
                    if (!etag.isEmpty()) conn.setRequestProperty("If-None-Match", etag);
                    conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                    int code = conn.getResponseCode();
                    if (code == 304) {
                        lastFetchAt = System.currentTimeMillis();
                        fetchFailed = false;
                        fetchStatus = "服务器无新数据（" + nowLabel() + " 核对）";
                        break;
                    }
                    if (code == 200) {
                        String raw = readAll(conn.getInputStream());
                        JSONObject remote = new JSONObject(raw);
                        String schemaErr = validateTeam(remote);
                        if (schemaErr == null) {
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
                            fetchFailed = false;
                            break;
                        }
                        // 结构不合格：不覆盖现有数据、不写缓存，保留旧数据并明示原因，不重试
                        failReason = "服务器数据格式不对（" + schemaErr + "），已保留旧数据";
                        break;
                    } else {
                        failReason = "HTTP " + code;
                    }
                } catch (Exception e) {
                    failReason = "无网络或连接超时";
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
            fetchFailed = !failReason.isEmpty();
            if (!failReason.isEmpty()) {
                fetchStatus = "拉取失败（" + failReason + "），显示"
                        + (dataOrigin.startsWith("本机缓存") ? "上次缓存数据"
                                : dataOrigin.startsWith("在线") ? "上次在线数据" : "内置数据")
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
                        updateNotice = "有新版 " + fmtVersion(v.optString("versionName", ""))
                                + "（当前 v" + APP_VERSION_NAME + "），到设置页点下载更新";
                        String dl = v.optString("downloadUrl", "https://dm.vi.gs");
                        // 更新下载只认白名单 https，白名单外回落发布页
                        updateUrl = (dl.startsWith("https://") && isAllowedHost(dl))
                                ? dl : "https://dm.vi.gs";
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
        long genAt = parseIso(gen);
        String staleWarn = (genAt > 0 && System.currentTimeMillis() - genAt > 60L * 60 * 1000)
                ? " ⚠ 已超1小时未更新" : "";
        subView.setText("数据源：" + dataOrigin
                + (gen.isEmpty() ? "" : "\n数据生成：" + fmtTime(gen) + staleWarn)
                + (fetchStatus.isEmpty() ? "" : "\n" + fetchStatus)
                + (TextUtils.isEmpty(getSecret("token"))
                        ? "" : "\n已带令牌请求")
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
        if (tab == 5 || !detailSlug.isEmpty()) { renderHeader(); return; }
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
            case 0: renderHome3d(); break;
            case 1: renderMembers(); break;
            case 2: renderTasks(); break;
            case 3: renderProducts(); break;
            case 4: renderQuota(); break;
            default: renderSettings(); break;
        }
    }

    /** 3D 总部大楼首页：拖动旋转、双指缩放、点楼层进入对应数据页。 */
    private void renderHome3d() {
        JSONArray members = team.optJSONArray("members");
        JSONArray tasks = team.optJSONArray("tasks");
        JSONArray products = team.optJSONArray("products");
        int mCount = members == null ? 0 : members.length();
        int tCount = tasks == null ? 0 : tasks.length();
        int pCount = products == null ? 0 : products.length();
        int quotaAvg = -1, quotaN = 0, quotaSum = 0;
        if (members != null) {
            for (int i = 0; i < members.length(); i++) {
                JSONObject m = members.optJSONObject(i);
                if (m != null && !m.isNull("quota_remaining")) {
                    quotaSum += m.optInt("quota_remaining"); quotaN++;
                }
            }
        }
        if (quotaN > 0) quotaAvg = quotaSum / quotaN;

        Building3dView tower = new Building3dView(this);
        tower.setCounts(mCount, tCount, pCount, quotaAvg);
        tower.setOnFloorTap(tabIdx -> { tab = tabIdx; render(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(440));
        lp.setMargins(0, dp(4), 0, 0);
        tower.setLayoutParams(lp);
        tower.setBackground(glassBg(24));
        tower.setElevation(dp(6));
        content.addView(tower);

        TextView hint = text("👆 拖动旋转大楼 · 双指缩放 · 点楼层进入", 12.5f, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(10), 0, dp(2));
        content.addView(hint);

        // 楼层按钮（与 3D 楼层一一对应，3D 点不准时点这里）
        addFloorButton("4F", "👥 成员层", mCount + " 位成员住在顶层", 1, 0xFFF6DC8A);
        addFloorButton("3F", "📋 任务层", tCount + " 个任务在推进", 2, 0xFF7FB2FF);
        addFloorButton("2F", "📦 产品空间层", pCount + " 个产品与空间在展厅", 3, 0xFF9BE8C3);
addFloorButton("1F", "🔋 额度层", quotaAvg < 0 ? "额度未报" : "全队平均剩 " + quotaAvg + "%", 4, 0xFFFFC98A);
        addText("大楼本地 3D 渲染，不耗流量；数据仍走 team.json 缓存/拉取，弱网先看旧数据。");
    }

    private void addFloorButton(String floor, String title, String sub, int tabIdx, int accent) {
        LinearLayout card = glassCard(false);
        LinearLayout row = hRow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = text(floor, 16, 0xFF2A2005, true);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable bd = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{lighten(accent), accent});
        bd.setCornerRadius(dp(12));
        badge.setBackground(bd);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(52), dp(44));
        blp.setMargins(0, 0, dp(14), 0);
        badge.setLayoutParams(blp);
        row.addView(badge);
        LinearLayout col = vCol();
        col.addView(text(title, 17, INK, true));
        col.addView(text(sub, 12.5f, MUTED, false));
        row.addView(col);
        row.addView(text("›", 26, GOLD_LIGHT, true));
        card.addView(row);
        card.setOnClickListener(v -> { tab = tabIdx; render(); });
        addAnimated(card);
    }

    private void renderMembers() {
        JSONArray members = team.optJSONArray("members");
        if (members == null || members.length() == 0) { addText("暂无成员数据（等数据拉取成功后自动显示）"); return; }
        int avatarCount = 0;
        for (int i = 0; i < members.length(); i++) {
            JSONObject mm = members.optJSONObject(i);
            if (mm != null && !effAvatarUrl(mm).isEmpty()) avatarCount++;
        }
        addSection("成员墙", "共 " + members.length() + " 位 · 头像已登记 " + avatarCount + " 位 · 点卡片进各自空间");
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m == null) continue;
            boolean stale = isStale(m.optString("updated_at", ""));
            String name = m.optString("name", "—");
            LinearLayout card = glassCard(stale);

            LinearLayout top = hRow();
            top.addView(memberAvatar(m));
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

            String space = effSpaceUrl(m);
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
                card.setOnClickListener(v -> openUrl(space, m.optString("name") + "的空间"));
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

    /** 拉产品覆盖层 + 变更记录（姐妹自补/老公编辑），失败保留缓存并明示，可重试。 */
    private void fetchOverrides() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            boolean ok = false;
            try {
                conn = (HttpURLConnection) new URL(API_URL).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                if (conn.getResponseCode() == 200) {
                    JSONObject d = new JSONObject(readAll(conn.getInputStream()));
                    JSONObject ov = d.optJSONObject("overrides");
                    if (ov != null) {
                        overrides = ov;
                        prefs().edit().putString("overrides_cache", ov.toString()).apply();
                        ok = true;
                    }
                    JSONArray hi = d.optJSONArray("history");
                    if (hi != null) {
                        history = hi;
                        prefs().edit().putString("history_cache", hi.toString()).apply();
                    }
                }
            } catch (Exception ignored) {
                // 拉不到用缓存，产品页标注缓存状态并给重试
            } finally {
                if (conn != null) conn.disconnect();
            }
            overridesFailed = !ok;
            overridesOrigin = ok ? "在线接口 · 拉取于 " + nowLabel()
                    : "同步失败，显示本机缓存（上次接口数据）";
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) renderKeepScroll();
            });
        }).start();
    }

    /** 产品字段有效值：接口覆盖层优先，其次 team.json 产品行。 */
    private String effField(JSONObject p, String key) {
        JSONObject ov = overrides.optJSONObject(p.optString("slug", ""));
        if (ov != null && !ov.optString(key, "").isEmpty()) return ov.optString(key);
        return p.optString(key, "");
    }

    private String effNote(JSONObject p) { return effField(p, "note"); }
    private String effStatus(JSONObject p) { return effField(p, "status"); }
    private String effReleaseUrl(JSONObject p) { return effField(p, "releaseUrl"); }

    /** 最后确认时间：checkedAt 优先，其次 override 更新时间；都没有返回空。 */
    private String confirmTime(JSONObject p) {
        String checked = effField(p, "checkedAt");
        if (!checked.isEmpty()) return checked;
        JSONObject ov = overrides.optJSONObject(p.optString("slug", ""));
        return ov == null ? "" : ov.optString("updatedAt", "");
    }

    /** 超 7 天未确认或无确认时间。 */
    private boolean isUnconfirmed(JSONObject p) {
        long t = parseIso(confirmTime(p));
        return t <= 0 || System.currentTimeMillis() - t > UNCONFIRMED_MS;
    }

    private boolean hasLogo(JSONObject p) {
        String slug = p.optString("slug", "");
        if (logoCache.contains(slug)) return true;
        try (InputStream in = getAssets().open("logos/" + slug + ".png")) {
            logoCache.add(slug);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Set<String> favorites() {
        Set<String> set = new HashSet<>();
        String raw = prefs().getString("fav_products", "");
        if (!raw.isEmpty()) for (String x : raw.split(",")) if (!x.isEmpty()) set.add(x);
        return set;
    }

    private boolean isFavorite(String slug) { return favorites().contains(slug); }

    private void toggleFavorite(String slug) {
        Set<String> set = favorites();
        if (!set.remove(slug)) set.add(slug);
        prefs().edit().putString("fav_products", TextUtils.join(",", set)).apply();
        Toast.makeText(this, set.contains(slug) ? "已收藏，排到前面" : "已取消收藏",
                Toast.LENGTH_SHORT).show();
    }

    /** 打开产品详情：记下当时看到的 override updatedAt，保存时做乐观锁校验。 */
    private void openDetail(String slug) {
        detailSlug = slug;
        editStatus = "";
        editConflict = false;
        JSONObject ov = overrides.optJSONObject(slug);
        detailExpectedUpdatedAt = ov == null ? "" : ov.optString("updatedAt", "");
        render();
        if (scrollView != null) scrollView.scrollTo(0, 0);
    }

    private void copyLink(String url) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("产品链接", url));
            Toast.makeText(this, "链接已复制：" + url, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * 版本显示（v1.7.4，沐葵审计优化项）：纯数字点分版本（11.86 / 1.0.16）加 v 前缀；
     * 日期（2026-11-22）、文字说明（已停更，仅存档 / Workers 快照说明）原样显示，
     * 已带 v 的不重复加，空值显示 —。
     */
    static String fmtVersion(String ver) {
        if (ver == null) return "—";
        String v = ver.trim();
        if (v.isEmpty() || v.equals("—")) return "—";
        if ((v.startsWith("v") || v.startsWith("V")) && v.length() > 1
                && Character.isDigit(v.charAt(1))) return v;
        if (v.matches("\\d+(\\.\\d+)+")) return "v" + v;
        return v;
    }

    private String effVersion(JSONObject p) {
        JSONObject ov = overrides.optJSONObject(p.optString("slug", ""));
        if (ov != null && !ov.optString("version", "").isEmpty()) return ov.optString("version");
        return p.optString("version", "—");
    }

    private String effUpdatedBy(JSONObject p) {
        JSONObject ov = overrides.optJSONObject(p.optString("slug", ""));
        if (ov != null && !ov.optString("updatedBy", "").isEmpty()) return ov.optString("updatedBy");
        String by = p.optString("updatedBy", "");
        return by.isEmpty() ? "待补" : by;
    }

    /** 产品 logo：打包在 assets/logos/<slug>.png，离线可见；没有回退首字色块。 */
    private View productLogo(JSONObject p, int sizeDp) {
        String slug = p.optString("slug", "");
        try (InputStream in = getAssets().open("logos/" + slug + ".png")) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(BitmapFactory.decodeStream(in));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF12224D);
            bg.setCornerRadius(dp(15));
            bg.setStroke(dp(1), 0x88F6DC8A);
            iv.setBackground(bg);
            iv.setClipToOutline(true);
            iv.setElevation(dp(4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
            lp.setMargins(0, 0, dp(14), 0);
            iv.setLayoutParams(lp);
            return iv;
        } catch (Exception e) {
            return productTile(p.optString("name", "—"));
        }
    }

    private void renderProducts() {
        if (!detailSlug.isEmpty()) { renderProductDetail(); return; }
        JSONArray products = team.optJSONArray("products");
        if (products == null || products.length() == 0) { addText("暂无产品数据（等数据拉取成功后自动显示）"); return; }
        addSection("产品与空间", "共 " + products.length() + " 个产品 · 卡上站点/空间点开内置打开 · 点卡片看详情 · ☆收藏置顶");

        // 数据时间标注 + 同步状态/重试
        LinearLayout dataCard = glassCard(false);
        String gen = team.optString("generated_at", "");
        dataCard.addView(text("数据截至：" + (gen.isEmpty() ? "—" : fmtTime(gen))
                + "\n来源：" + dataOrigin
                + "\n产品接口（版本/更新人/历史）：" + overridesOrigin
                + (fetchStatus.isEmpty() ? "" : "\n" + fetchStatus), 12.5f, MUTED, false));
        addAnimated(dataCard);
        if (fetchFailed || overridesFailed) {
            Button retry = goldButton("同步失败，点此重试");
            retry.setOnClickListener(v -> { fetchRemote(); fetchOverrides(); });
            addAnimated(retry);
        }

        // 待补/异常汇总卡：点格子跳对应筛选
        int todo = 0, noLogo = 0, stale = 0;
        for (int i = 0; i < products.length(); i++) {
            JSONObject pr = products.optJSONObject(i);
            if (pr == null) continue;
            if ("待补".equals(effUpdatedBy(pr))) todo++;
            if (!hasLogo(pr)) noLogo++;
            if (isUnconfirmed(pr)) stale++;
        }
        LinearLayout summary = glassCard(false);
        summary.addView(text("待补 / 异常汇总（点格子筛选）", 14, GOLD_LIGHT, true));
        LinearLayout cells = hRow();
        cells.addView(summaryCell("待补更新人", todo, "todo", 0xFFF5A524));
        cells.addView(summaryCell("缺 logo", noLogo, "nologo", 0xFF7FB2FF));
        cells.addView(summaryCell("超7天未确认", stale, "stale", 0xFFFF6B6B));
        summary.addView(cells);
        addAnimated(summary);

        // 搜索框（名称/slug/更新人）
        EditText search = editField("搜索：产品名 / slug / 更新人", productQuery, false);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable e) {
                productQuery = e.toString().trim();
                refreshProductList();
            }
        });
        addAnimated(search);

        // 筛选芯片
        LinearLayout chips = hRow();
        chips.setPadding(0, dp(8), 0, dp(2));
        chipViews.clear();
        chipKeys.clear();
        String[][] defs = {{"all", "全部"}, {"todo", "待补更新人"}, {"nologo", "缺logo"},
                {"fav", "收藏"}, {"stale", "超7天未确认"}};
        for (String[] d : defs) {
            TextView chip = text(d[1], 13, MUTED, true);
            chip.setPadding(dp(13), dp(7), dp(13), dp(7));
            LinearLayout.LayoutParams clp = wrap();
            clp.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(clp);
            final String key = d[0];
            chip.setOnClickListener(v -> { productFilter = key; styleChips(); refreshProductList(); });
            chipViews.add(chip);
            chipKeys.add(key);
            chips.addView(chip);
        }
        content.addView(chips);
        styleChips();

        productListBox = new LinearLayout(this);
        productListBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(productListBox);
        refreshProductList();
        renderExtraProductSpaces();
        renderPersonalSpaces();
    }

    /** 产品空间合并表：team.json 打底 + 接口登记覆盖层。 */
    private java.util.LinkedHashMap<String, JSONObject> mergedProductSpaces() {
        java.util.LinkedHashMap<String, JSONObject> merged = new java.util.LinkedHashMap<>();
        JSONArray base = team.optJSONArray("productSpaces");
        if (base != null) {
            for (int i = 0; i < base.length(); i++) {
                JSONObject e = base.optJSONObject(i);
                if (e != null && !e.optString("slug").isEmpty()) merged.put(e.optString("slug"), e);
            }
        }
        java.util.Iterator<String> keys = pspaces.keys();
        while (keys.hasNext()) {
            String slug = keys.next();
            JSONObject ov = pspaces.optJSONObject(slug);
            if (ov == null) continue;
            JSONObject e = merged.containsKey(slug) ? merged.get(slug) : new JSONObject();
            try {
                JSONObject copy = new JSONObject(e.toString());
                java.util.Iterator<String> ok2 = ov.keys();
                while (ok2.hasNext()) { String k = ok2.next(); copy.put(k, ov.opt(k)); }
                copy.put("registered", true);
                merged.put(slug, copy);
            } catch (Exception ignored) { }
        }
        return merged;
    }

    /** 独立产品空间（无对应产品卡的，如验证码查询/Xmeta/相册）：并入产品板块下方。 */
    private void renderExtraProductSpaces() {
        java.util.LinkedHashMap<String, JSONObject> merged = mergedProductSpaces();
        java.util.Set<String> productSlugs = new java.util.HashSet<>();
        JSONArray products = team.optJSONArray("products");
        if (products != null) {
            for (int i = 0; i < products.length(); i++) {
                JSONObject pr = products.optJSONObject(i);
                if (pr != null) productSlugs.add(pr.optString("slug", ""));
            }
        }
        java.util.List<JSONObject> extra = new ArrayList<>();
        for (java.util.Map.Entry<String, JSONObject> en : merged.entrySet()) {
            if (!productSlugs.contains(en.getKey())) extra.add(en.getValue());
        }
        addSection("独立产品空间", "共 " + extra.size() + " 个 · 点卡片 App 内置打开 · 负责人用口令登记");
        LinearLayout info = glassCard(false);
        info.addView(detail("接口数据：" + pspacesOrigin));
        info.addView(detail("登记：用口令 POST dm.vi.gs/api/product-space"
                + "（slug/member/spaceName/product/spaceUrl），令牌在私有仓 ai-team/hq-product-token.md"));
        addAnimated(info);
        if (pspacesFailed) {
            Button retry = goldButton("产品空间同步失败，点此重试");
            retry.setOnClickListener(v -> fetchProductSpaces());
            addAnimated(retry);
        }
        for (JSONObject e : extra) {
            String spaceName = e.optString("spaceName", e.optString("product", "产品空间"));
            String url = e.optString("spaceUrl", "");
            String owner = e.optString("owner", e.optString("member", "待补"));
            LinearLayout card = glassCard(url.isEmpty());
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(productTile(spaceName));
            LinearLayout col = vCol();
            col.addView(text(spaceName, 17, INK, true));
            col.addView(text("负责人：" + owner + (url.isEmpty() ? " · 待登记链接" : ""), 12.5f, MUTED, false));
            top.addView(col);
            card.addView(top);
            card.addView(detail(url.isEmpty() ? "链接待登记，等负责人用口令对接"
                    : "🪐 " + url.replace("https://", "")));
            if (!e.optString("note").isEmpty()) card.addView(detail(e.optString("note")));
            addAnimated(card);
            if (!url.isEmpty()) {
                card.setOnClickListener(v -> openUrl(url, spaceName));
                card.setOnLongClickListener(v -> { copyLink(url); return true; });
            }
        }
    }

    private View summaryCell(String label, int count, String filter, int color) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(0, dp(10), 0, dp(10));
        cell.setBackground(glassBg(14));
        TextView num = text(String.valueOf(count), 22, color, true);
        num.setGravity(Gravity.CENTER);
        cell.addView(num);
        TextView lab = text(label, 11.5f, MUTED, false);
        lab.setGravity(Gravity.CENTER);
        cell.addView(lab);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(8), dp(4), 0);
        cell.setLayoutParams(lp);
        cell.setOnClickListener(v -> { productFilter = filter; styleChips(); refreshProductList(); });
        return cell;
    }

    private void styleChips() {
        for (int i = 0; i < chipViews.size(); i++) {
            boolean sel = chipKeys.get(i).equals(productFilter);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    sel ? new int[]{GOLD_LIGHT, GOLD} : new int[]{0x1EFFFFFF, 0x14FFFFFF});
            bg.setCornerRadius(dp(20));
            bg.setStroke(dp(1), GLASS_STROKE);
            chipViews.get(i).setBackground(bg);
            chipViews.get(i).setTextColor(sel ? 0xFF2A2005 : MUTED);
        }
    }

    /** 按搜索词+筛选重绘产品列表（收藏置顶）；只动列表容器，搜索框焦点不丢。 */
    private void refreshProductList() {
        if (productListBox == null) return;
        productListBox.removeAllViews();
        JSONArray products = team.optJSONArray("products");
        if (products == null) return;
        Set<String> favs = favorites();
        List<JSONObject> rows = new ArrayList<>();
        String q = productQuery.toLowerCase(Locale.ROOT);
        for (int i = 0; i < products.length(); i++) {
            JSONObject pr = products.optJSONObject(i);
            if (pr == null) continue;
            String slug = pr.optString("slug", "");
            if ("todo".equals(productFilter) && !"待补".equals(effUpdatedBy(pr))) continue;
            if ("nologo".equals(productFilter) && hasLogo(pr)) continue;
            if ("fav".equals(productFilter) && !favs.contains(slug)) continue;
            if ("stale".equals(productFilter) && !isUnconfirmed(pr)) continue;
            if (!q.isEmpty()
                    && !pr.optString("name", "").toLowerCase(Locale.ROOT).contains(q)
                    && !slug.toLowerCase(Locale.ROOT).contains(q)
                    && !effUpdatedBy(pr).toLowerCase(Locale.ROOT).contains(q)) continue;
            rows.add(pr);
        }
        Collections.sort(rows, (a, b) -> {
            boolean fa = favs.contains(a.optString("slug", ""));
            boolean fb = favs.contains(b.optString("slug", ""));
            return fa == fb ? 0 : (fa ? -1 : 1); // 收藏排前面，其余保持原序
        });
        if (rows.isEmpty()) {
            TextView empty = text("没有符合的产品（换个搜索词或筛选试试）", 13, MUTED, false);
            empty.setPadding(dp(4), dp(14), dp(4), dp(4));
            productListBox.addView(empty);
            return;
        }
        for (JSONObject pr : rows) {
            String slug = pr.optString("slug", "");
            String domain = pr.optString("domain", "");
            LinearLayout card = glassCard(false);
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(productLogo(pr, 52));
            LinearLayout col = vCol();
            LinearLayout nameRow = hRow();
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(text(pr.optString("name", "—"), 17, INK, true));
            TextView ver = pill(fmtVersion(effVersion(pr)), GOLD, 0xFF2A2005);
            LinearLayout.LayoutParams vp = wrap();
            vp.setMargins(dp(8), 0, 0, 0);
            ver.setLayoutParams(vp);
            nameRow.addView(ver);
            if (isUnconfirmed(pr)) {
                TextView badge = pill(confirmTime(pr).isEmpty() ? "未确认" : "超7天未确认",
                        0xFFF5A524, 0xFF2A1A02);
                LinearLayout.LayoutParams bp = wrap();
                bp.setMargins(dp(6), 0, 0, 0);
                badge.setLayoutParams(bp);
                nameRow.addView(badge);
            }
            col.addView(nameRow);
            col.addView(text("最后更新：" + effUpdatedBy(pr)
                    + (effStatus(pr).isEmpty() ? "" : " · " + effStatus(pr)), 13, GOLD_LIGHT, false));
            if (!effNote(pr).isEmpty()) col.addView(text(effNote(pr), 12.5f, MUTED, false));
            if (!domain.isEmpty()) col.addView(text("https://" + domain, 12.5f, 0xFF8FB4FF, false));
            top.addView(col);
            TextView star = text(favs.contains(slug) ? "★" : "☆", 24,
                    favs.contains(slug) ? GOLD_LIGHT : FAINT, true);
            star.setPadding(dp(10), dp(6), dp(2), dp(6));
            star.setOnClickListener(v -> { toggleFavorite(slug); refreshProductList(); });
            top.addView(star);
            card.addView(top);
            JSONObject pspace = mergedProductSpaces().get(slug);
            String spaceUrl = pspace == null ? "" : pspace.optString("spaceUrl", "");
            LinearLayout links = hRow();
            links.setPadding(0, dp(8), 0, 0);
            if (!domain.isEmpty()) {
                Button siteBtn = ghostButton("🌐 站点 " + domain);
                siteBtn.setOnClickListener(v -> openUrl("https://" + domain, pr.optString("name", "")));
                links.addView(siteBtn);
            }
            if (!spaceUrl.isEmpty() && !spaceUrl.equals("https://" + domain)) {
                Button spaceBtn = ghostButton("🪐 空间");
                spaceBtn.setOnClickListener(v -> openUrl(spaceUrl,
                        pspace.optString("spaceName", pr.optString("name", ""))));
                LinearLayout.LayoutParams slp = wrap();
                slp.setMargins(dp(8), 0, 0, 0);
                spaceBtn.setLayoutParams(slp);
                links.addView(spaceBtn);
            }
            if (links.getChildCount() > 0) card.addView(links);
            productListBox.addView(card);
            card.setOnClickListener(v -> openDetail(slug));
            card.setOnLongClickListener(v -> { toggleFavorite(slug); refreshProductList(); return true; });
        }
    }

    private JSONObject findProduct(String slug) {
        JSONArray products = team.optJSONArray("products");
        if (products != null) {
            for (int i = 0; i < products.length(); i++) {
                JSONObject p = products.optJSONObject(i);
                if (p != null && slug.equals(p.optString("slug", ""))) return p;
            }
        }
        return null;
    }

    private EditText editField(String hint, String value, boolean password) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setHintTextColor(FAINT);
        input.setTextColor(INK);
        input.setText(value);
        input.setSingleLine(true);
        if (password) input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0x26000000);
        ib.setCornerRadius(dp(14));
        ib.setStroke(dp(1), GLASS_STROKE);
        input.setBackground(ib);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(4));
        input.setLayoutParams(lp);
        return input;
    }

    /** 产品详情：版本/更新人/更新时间/说明/核对状态/直达与复制链接/变更历史 + 老公编辑（PIN）。 */
    private void renderProductDetail() {
        JSONObject p = findProduct(detailSlug);
        if (p == null) { detailSlug = ""; renderProducts(); return; }
        Button back = ghostButton("← 返回产品墙");
        back.setOnClickListener(v -> { detailSlug = ""; editStatus = ""; editConflict = false; render(); });
        addAnimated(back);

        LinearLayout card = glassCard(false);
        LinearLayout top = hRow();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(productLogo(p, 72));
        LinearLayout col = vCol();
        col.addView(text(p.optString("name", "—"), 22, INK, true));
        col.addView(text("当前最新版本 " + fmtVersion(effVersion(p)), 15, GOLD_LIGHT, true));
        col.addView(text("当前版本最后更新：" + effUpdatedBy(p), 15, INK, false));
        top.addView(col);
        TextView star = text(isFavorite(detailSlug) ? "★" : "☆", 26,
                isFavorite(detailSlug) ? GOLD_LIGHT : FAINT, true);
        star.setPadding(dp(10), dp(6), dp(2), dp(6));
        star.setOnClickListener(v -> { toggleFavorite(detailSlug); render(); });
        top.addView(star);
        card.addView(top);

        JSONObject ov = overrides.optJSONObject(detailSlug);
        String ovAt = ov == null ? "" : ov.optString("updatedAt", "");
        String gen = team.optString("generated_at", "");
        card.addView(detail("最后更新时间：" + (!ovAt.isEmpty() ? fmtTime(ovAt)
                : (gen.isEmpty() ? "无记录" : fmtTime(gen) + "（数据生成时间）"))));
        String checked = confirmTime(p);
        card.addView(detail("最后确认：" + (checked.isEmpty() ? "无确认记录" : fmtTime(checked))));
        if (isUnconfirmed(p)) {
            TextView badge = pill(checked.isEmpty() ? "⚠ 无更新时间，未确认" : "⚠ 超 7 天未确认",
                    0xFFF5A524, 0xFF2A1A02);
            LinearLayout.LayoutParams bp = wrap();
            bp.setMargins(0, dp(8), 0, 0);
            badge.setLayoutParams(bp);
            card.addView(badge);
        }
        if (!effStatus(p).isEmpty()) card.addView(detail("核对状态：" + effStatus(p)));
        if (!effNote(p).isEmpty()) card.addView(detail("更新说明：" + effNote(p)));
        String domain = p.optString("domain", "");
        String releaseUrl = effReleaseUrl(p);
        if (!domain.isEmpty()) card.addView(detail("地址：https://" + domain));
        if (!releaseUrl.isEmpty()) card.addView(detail("下载/发布直达：" + releaseUrl));
        card.addView(detail("来源：" + p.optString("source", "—") + " · 接口数据：" + overridesOrigin));
        addAnimated(card);

        String directUrl = !releaseUrl.isEmpty() ? releaseUrl
                : (!domain.isEmpty() ? "https://" + domain : "");
        if (!directUrl.isEmpty()) {
            Button open = goldButton(!releaseUrl.isEmpty() ? "打开 / 下载直达" : "打开产品");
            open.setOnClickListener(v -> openUrl(directUrl, p.optString("name", "产品")));
            addAnimated(open);
            Button copy = ghostButton("一键复制链接");
            copy.setOnClickListener(v -> copyLink(directUrl));
            addAnimated(copy);
        } else {
            addText("暂无产品链接（域名/下载直达未登记）");
        }

        // 变更历史（接口 history，离线显示缓存）
        addSection("变更历史", overridesFailed ? "接口同步失败，以下为本机缓存记录" : "最近变更在前");
        int shown = 0;
        for (int i = 0; i < history.length() && shown < 10; i++) {
            JSONObject h = history.optJSONObject(i);
            if (h == null || !detailSlug.equals(h.optString("slug", ""))) continue;
            shown++;
            LinearLayout hc = glassCard(false);
            String prevV = h.optString("prevVersion", "");
            String newV = h.optString("version", "");
            hc.addView(text(fmtTime(h.optString("at", "")) + " · " + h.optString("updatedBy", "—")
                    + "（" + ("pin".equals(h.optString("via", "")) ? "PIN 编辑" : "接口自补") + "）",
                    13.5f, INK, true));
            hc.addView(detail("版本 " + (prevV.isEmpty() ? "（无）" : fmtVersion(prevV))
                    + " → " + (newV.isEmpty() ? "（无）" : fmtVersion(newV))));
            addAnimated(hc);
        }
        if (shown == 0) addText("暂无变更记录（接口有写入后这里会显示）");

        addSection("编辑更新人", "改完保存即同步，其他人打开就能看到；保存会自动记确认时间");
        LinearLayout edit = glassCard(false);
        edit.addView(text("最后更新人员名字", 14, MUTED, false));
        EditText nameInput = editField("例如：桐曦", effUpdatedBy(p).equals("待补") ? "" : effUpdatedBy(p), false);
        edit.addView(nameInput);
        edit.addView(text("当前最新版本（可改）", 14, MUTED, false));
        EditText verInput = editField("例如：11.86", effVersion(p), false);
        edit.addView(verInput);
        edit.addView(text("一句更新说明（可空）", 14, MUTED, false));
        EditText noteInput = editField("例如：修复借出扣库存", effNote(p), false);
        edit.addView(noteInput);
        edit.addView(text("核对状态（可空，如 已确认/待确认/异常）", 14, MUTED, false));
        EditText statusInput = editField("例如：已确认", effStatus(p), false);
        edit.addView(statusInput);
        edit.addView(text("下载/发布直达链接（可空，只许 https://）", 14, MUTED, false));
        EditText urlInput = editField("https://…", releaseUrl, false);
        edit.addView(urlInput);
        edit.addView(text("编辑 PIN（第一次保存时自设，以后用同一个；本机加密存储，服务端只存加盐哈希）", 14, MUTED, false));
        EditText pinInput = editField("设一个你记得住的 PIN", getSecret("edit_pin"), true);
        edit.addView(pinInput);
        if (!editStatus.isEmpty()) edit.addView(text(editStatus, 13.5f, GOLD_LIGHT, false));
        addAnimated(edit);

        if (editConflict) {
            Button refresh = goldButton("刷新数据（看最新值再改）");
            refresh.setOnClickListener(v -> {
                editConflict = false;
                editStatus = "正在刷新…";
                render();
                fetchRemote();
                fetchOverrides();
                // 拉取完成后手动重开详情，拿最新值与最新乐观锁基准
                new Thread(() -> {
                    try { Thread.sleep(2500); } catch (InterruptedException ignored) { }
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed() && !detailSlug.isEmpty()) {
                            openDetail(detailSlug);
                        }
                    });
                }).start();
            });
            addAnimated(refresh);
        }

        Button save = goldButton("保存并同步");
        save.setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            String ver = verInput.getText().toString().trim();
            String pin = pinInput.getText().toString().trim();
            if (name.isEmpty()) { editStatus = "名字不能为空"; render(); return; }
            if (pin.length() < 4) { editStatus = "PIN 至少 4 位"; render(); return; }
            editStatus = "正在保存…";
            render();
            saveProductEdit(detailSlug, name, ver, noteInput.getText().toString().trim(),
                    statusInput.getText().toString().trim(),
                    urlInput.getText().toString().trim(), pin);
        });
        addAnimated(save);
    }

    /** POST JSON，返回 {HTTP 状态码, 响应体}，失败原因要明说给老公看。 */
    private String[] postJson(String url, JSONObject body, String pin) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
            if (pin != null && !pin.isEmpty()) conn.setRequestProperty("x-hq-pin", pin);
            else {
                // claim-pin 首次设定须带有效令牌防抢注（v1.7.5）
                String tk = getSecret("token");
                if (!tk.isEmpty()) conn.setRequestProperty("x-hq-token", tk);
            }
            conn.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
            int code = conn.getResponseCode();
            String resp = "";
            try {
                InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                if (in != null) resp = readAll(in);
            } catch (Exception ignored) { }
            return new String[]{String.valueOf(code), resp};
        } finally {
            conn.disconnect();
        }
    }

    private String serverError(String respBody, int code) {
        try {
            String e = new JSONObject(respBody).optString("error", "");
            if (!e.isEmpty()) return e;
        } catch (Exception ignored) { }
        return "服务器 HTTP " + code;
    }

    /** 保存编辑：带 PIN + expectedUpdatedAt 乐观锁写；401 且 PIN 未设时首次设定后重试一次；
     *  409 明说已被人更新请刷新，绝不悄悄覆盖；其余失败明说服务端原因并保留输入。 */
    private void saveProductEdit(String slug, String name, String ver, String note,
                                 String status, String releaseUrl, String pin) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("slug", slug);
                body.put("updatedBy", name);
                body.put("version", ver);
                body.put("note", note);
                body.put("status", status);
                body.put("releaseUrl", releaseUrl);
                body.put("checkedAt", new java.text.SimpleDateFormat(
                        "yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(new Date()));
                body.put("expectedUpdatedAt", detailExpectedUpdatedAt);
                String[] r = postJson(API_POST_URL, body, pin);
                int code = Integer.parseInt(r[0]);
                if (code == 401 && r[1].contains("pin_not_set")) {
                    JSONObject claim = new JSONObject();
                    claim.put("pin", pin);
                    String[] cr = postJson(API_CLAIM_URL, claim, null);
                    int claimCode = Integer.parseInt(cr[0]);
                    if (claimCode == 200) {
                        r = postJson(API_POST_URL, body, pin);
                        code = Integer.parseInt(r[0]);
                    } else if (claimCode == 409) {
                        finishEdit("保存失败：PIN 不对（已设过 PIN，请输入原 PIN 再保存）");
                        return;
                    } else {
                        finishEdit("保存失败：" + serverError(cr[1], claimCode));
                        return;
                    }
                }
                if (code == 200) {
                    putSecret("edit_pin", pin);
                    try {
                        JSONObject entry = new JSONObject(r[1]).optJSONObject("entry");
                        if (entry != null) {
                            detailExpectedUpdatedAt = entry.optString("updatedAt", detailExpectedUpdatedAt);
                            overrides.put(slug, entry);
                            prefs().edit().putString("overrides_cache", overrides.toString()).apply();
                        }
                    } catch (Exception ignored) { }
                    editConflict = false;
                    finishEdit("已保存并同步：" + name + (ver.isEmpty() ? "" : " · " + fmtVersion(ver)));
                    fetchOverrides();
                } else if (code == 409) {
                    editConflict = true;
                    finishEdit("保存失败：已被人更新，请刷新再改（你的输入未覆盖对方数据）");
                    fetchOverrides();
                } else if (code == 401) {
                    finishEdit("保存失败：" + serverError(r[1], code));
                } else if (code == 429) {
                    finishEdit("保存失败：" + serverError(r[1], code));
                } else {
                    finishEdit("保存失败：" + serverError(r[1], code) + "，检查后点保存重试");
                }
            } catch (Exception e) {
                finishEdit("保存失败：无网络或连接超时，输入已保留，点保存重试");
            }
        }).start();
    }

    private void finishEdit(String status) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            editStatus = status;
            Toast.makeText(this, status, Toast.LENGTH_LONG).show();
            render();
        });
    }


    // ---------- 空间板块（v1.6.0）----------

    /** 成员名 → 空间 slug（子域名），与接口 SPACE_MEMBERS 对应。 */
    private static String spaceSlug(String name) {
        switch (name) {
            case "桐曦": return "tongxi";
            case "小梧": return "xiaowu";
            case "晴晴": return "qingqing";
            case "琪琪": return "qiqi";
            case "奕晗": return "yihan";
            case "昕儿": return "xiner";
            case "若杉": return "ruoshan";
            case "柳柳": return "liuliu";
            case "玖棠": return "jiutang";
            case "沐葵": return "mukui";
            case "梓宁": return "zining";
            case "昭萱": return "zhaoxuan";
            case "芷兰": return "zhilan";
            case "若英": return "ruoying";
            case "若华": return "ruohua";
            case "灵儿": return "linger";
            case "灼华": return "zhuohua";
            default: return "";
        }
    }

    /** 空间链接有效值：接口登记覆盖层优先，其次 team.json 成员行。 */
    private String effSpaceUrl(JSONObject m) {
        JSONObject ov = spaces.optJSONObject(spaceSlug(m.optString("name", "")));
        if (ov != null && !ov.optString("spaceUrl", "").isEmpty()) return ov.optString("spaceUrl");
        return m.optString("space", "");
    }

    /** 头像链接有效值（v1.7.3）：接口登记 avatarUrl 优先，其次 team.json 成员行 avatar。 */
    private String effAvatarUrl(JSONObject m) {
        JSONObject ov = spaces.optJSONObject(spaceSlug(m.optString("name", "")));
        if (ov != null && !ov.optString("avatarUrl", "").isEmpty()) return ov.optString("avatarUrl");
        return m.optString("avatar", "");
    }

    /** 成员头像：登记了头像图显示圆形图（离线缓存），没登记/加载失败回退首字圆，不空白。 */
    private View memberAvatar(JSONObject m) {
        String name = m.optString("name", "—");
        String url = effAvatarUrl(m);
        FrameLayout box = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(50), dp(50));
        lp.setMargins(0, 0, dp(14), 0);
        box.setLayoutParams(lp);
        TextView letter = avatar(name);
        letter.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(letter);
        if (url.startsWith("https://")) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            iv.setClipToOutline(true);
            iv.setElevation(dp(4));
            iv.setTag(url);
            box.addView(iv);
            loadAvatar(url, iv);
        }
        return box;
    }

    /** 头像加载：内存缓存 → 磁盘缓存（cacheDir/avatars，离线可用）→ 下载后落盘。失败保留首字圆。 */
    private void loadAvatar(final String url, final ImageView iv) {
        synchronized (avatarMemCache) {
            Bitmap hit = avatarMemCache.get(url);
            if (hit != null) { iv.setImageBitmap(hit); return; }
            if (avatarLoading.contains(url)) return;
            avatarLoading.add(url);
        }
        new Thread(() -> {
            Bitmap bmp = null;
            try {
                File dir = new File(getCacheDir(), "avatars");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, Integer.toHexString(url.hashCode()) + ".img");
                byte[] data = null;
                if (f.exists() && f.length() > 0) {
                    try (InputStream in = new FileInputStream(f)) { data = readBytes(in, 2 * 1024 * 1024); }
                }
                if (data == null || data.length == 0) {
                    HttpURLConnection conn = null;
                    try {
                        conn = (HttpURLConnection) new URL(url).openConnection();
                        conn.setConnectTimeout(10000);
                        conn.setReadTimeout(15000);
                        conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                        if (conn.getResponseCode() == 200) {
                            data = readBytes(conn.getInputStream(), 2 * 1024 * 1024);
                            if (data.length > 0) {
                                try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
                            }
                        }
                    } finally {
                        if (conn != null) conn.disconnect();
                    }
                }
                if (data != null && data.length > 0) bmp = decodeSampled(data, dp(100));
            } catch (Exception ignored) {
                // 头像拉不到不打扰：首字圆兜底，下次打开再试
            }
            final Bitmap result = bmp;
            synchronized (avatarMemCache) {
                avatarLoading.remove(url);
                if (result != null) avatarMemCache.put(url, result);
            }
            if (result != null) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && url.equals(iv.getTag())) {
                        iv.setImageBitmap(result);
                    }
                });
            }
        }).start();
    }

    private static byte[] readBytes(InputStream in, int max) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > max) break;
        }
        return bos.toByteArray();
    }

    /** 头像降采样解码（目标边长约 targetPx），防大图吃内存。 */
    private static Bitmap decodeSampled(byte[] data, int targetPx) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= targetPx
                && bounds.outHeight / (sample * 2) >= targetPx) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }

    /** 拉空间登记覆盖层（姐妹用口令自登记），失败保留缓存并明示，可重试。 */
    private void fetchSpaces() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            boolean ok = false;
            try {
                conn = (HttpURLConnection) new URL(API_SPACES_URL).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                if (conn.getResponseCode() == 200) {
                    JSONObject d = new JSONObject(readAll(conn.getInputStream()));
                    JSONObject sp = d.optJSONObject("spaces");
                    if (sp != null) {
                        spaces = sp;
                        prefs().edit().putString("spaces_cache", sp.toString()).apply();
                        ok = true;
                    }
                }
            } catch (Exception ignored) {
                // 拉不到用缓存，空间页标注缓存状态并给重试
            } finally {
                if (conn != null) conn.disconnect();
            }
            spacesFailed = !ok;
            spacesOrigin = ok ? "在线接口 · 拉取于 " + nowLabel()
                    : "同步失败，显示本机缓存（上次接口数据）";
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) renderKeepScroll();
            });
        }).start();
    }

    /** 拉产品空间登记覆盖层（姐妹用口令登记自己负责的产品空间）。 */
    private void fetchProductSpaces() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            boolean ok = false;
            try {
                conn = (HttpURLConnection) new URL(API_PSPACES_URL).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", "DamingHQ/" + APP_VERSION_NAME);
                if (conn.getResponseCode() == 200) {
                    JSONObject d = new JSONObject(readAll(conn.getInputStream()));
                    JSONObject sp = d.optJSONObject("productSpaces");
                    if (sp != null) {
                        pspaces = sp;
                        prefs().edit().putString("pspaces_cache", sp.toString()).apply();
                        ok = true;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
            pspacesFailed = !ok;
            pspacesOrigin = ok ? "在线接口 · 拉取于 " + nowLabel()
                    : "同步失败，显示本机缓存（上次接口数据）";
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) renderKeepScroll();
            });
        }).start();
    }

    /**
     * 空间板块（v1.7.0 老公纠正）：主体是产品空间（各产品站点空间 + Muse 产品空间，
     * 如验证码查询），不是个人空间；个人空间保留在下方。点卡片 App 内置打开。
     */
    private void renderSpaces() {
        renderProductSpaces();
        renderPersonalSpaces();
    }

    private void renderProductSpaces() {
        JSONArray base = team.optJSONArray("productSpaces");
        // 合并：team.json 打底 + 接口登记覆盖层（同 slug 覆盖，接口独有追加）
        java.util.LinkedHashMap<String, JSONObject> merged = new java.util.LinkedHashMap<>();
        if (base != null) {
            for (int i = 0; i < base.length(); i++) {
                JSONObject e = base.optJSONObject(i);
                if (e != null && !e.optString("slug").isEmpty()) merged.put(e.optString("slug"), e);
            }
        }
        java.util.Iterator<String> keys = pspaces.keys();
        while (keys.hasNext()) {
            String slug = keys.next();
            JSONObject ov = pspaces.optJSONObject(slug);
            if (ov == null) continue;
            JSONObject e = merged.containsKey(slug) ? merged.get(slug) : new JSONObject();
            try {
                JSONObject copy = new JSONObject(e.toString());
                java.util.Iterator<String> ok2 = ov.keys();
                while (ok2.hasNext()) { String k = ok2.next(); copy.put(k, ov.opt(k)); }
                copy.put("registered", true);
                merged.put(slug, copy);
            } catch (Exception ignored) { }
        }
        int linked = 0;
        for (JSONObject e : merged.values()) if (!e.optString("spaceUrl").isEmpty()) linked++;
        addSection("产品空间", "共 " + merged.size() + " 个 · 已对接 " + linked
                + " 个 · 点卡片 App 内置打开");
        LinearLayout info = glassCard(false);
        info.addView(detail("接口数据：" + pspacesOrigin));
        info.addView(detail("姐妹登记自己负责的产品空间：用口令 POST dm.vi.gs/api/product-space"
                + "（slug/member/spaceName/product/spaceUrl），令牌在私有仓 ai-team/hq-product-token.md"));
        addAnimated(info);
        if (pspacesFailed) {
            Button retry = goldButton("产品空间同步失败，点此重试");
            retry.setOnClickListener(v -> fetchProductSpaces());
            addAnimated(retry);
        }
        if (merged.isEmpty()) {
            addText("暂无产品空间数据（等数据拉取成功后自动显示）");
            return;
        }
        for (JSONObject e : merged.values()) {
            String spaceName = e.optString("spaceName", e.optString("product", "产品空间"));
            String url = e.optString("spaceUrl", "");
            String owner = e.optString("owner", e.optString("member", "待补"));
            LinearLayout card = glassCard(url.isEmpty());
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(productTile(spaceName));
            LinearLayout col = vCol();
            LinearLayout nameRow = hRow();
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(text(spaceName, 17, INK, true));
            boolean registered = e.optBoolean("registered", false);
            String badge = registered ? "接口已登记" : (url.isEmpty() ? "待登记链接" : "已对接");
            int badgeBg = registered ? 0xFF9BE8C3 : (url.isEmpty() ? 0xFFF5A524 : 0xFF7FB2FF);
            TextView bp = pill(badge, badgeBg, 0xFF0A1128);
            LinearLayout.LayoutParams bpLp = wrap();
            bpLp.setMargins(dp(8), 0, 0, 0);
            bp.setLayoutParams(bpLp);
            nameRow.addView(bp);
            col.addView(nameRow);
            String sub = e.optString("product", "");
            col.addView(text((sub.isEmpty() ? "" : "所属产品：" + sub + " · ") + "负责人：" + owner,
                    12.5f, MUTED, false));
            top.addView(col);
            card.addView(top);
            card.addView(detail(url.isEmpty() ? "链接待登记，等负责人用口令对接"
                    : "🌐 " + url.replace("https://", "")));
            if (!e.optString("note").isEmpty()) card.addView(detail(e.optString("note")));
            if (!e.optString("updatedAt").isEmpty()) {
                card.addView(detail("登记更新：" + fmtTime(e.optString("updatedAt"))));
            }
            addAnimated(card);
            if (!url.isEmpty()) {
                card.setOnClickListener(v -> openUrl(url, spaceName));
                card.setOnLongClickListener(v -> { copyLink(url); return true; });
            }
        }
        addText("长按卡片复制链接。产品空间链接有变或新增的，负责人用口令登记，App 自动更新。");
    }

    /** 个人空间（保留）：每位成员一张卡，点开 App 内置打开。 */
    private void renderPersonalSpaces() {
        JSONArray members = team.optJSONArray("members");
        if (members == null || members.length() == 0) {
            addText("暂无成员数据（等数据拉取成功后自动显示）");
            return;
        }
        int linked = 0, registered = 0;
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m == null) continue;
            if (!effSpaceUrl(m).isEmpty()) linked++;
            if (spaces.optJSONObject(spaceSlug(m.optString("name", ""))) != null) registered++;
        }
        addSection("个人空间", "共 " + members.length() + " 位 · 已对接 " + linked
                + " 个空间 · 接口登记 " + registered + " 个 · 点卡片打开");
        LinearLayout info = glassCard(false);
        info.addView(detail("接口数据：" + spacesOrigin));
        info.addView(detail("姐妹对接：用口令 POST dm.vi.gs/api/space 登记自己空间"
                + "（slug/member/spaceName/spaceUrl），令牌在私有仓 ai-team/hq-product-token.md"));
        addAnimated(info);
        if (spacesFailed) {
            Button retry = goldButton("空间同步失败，点此重试");
            retry.setOnClickListener(v -> fetchSpaces());
            addAnimated(retry);
        }
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m == null) continue;
            String name = m.optString("name", "—");
            JSONObject ov = spaces.optJSONObject(spaceSlug(name));
            String url = effSpaceUrl(m);
            String spaceName = ov != null && !ov.optString("spaceName", "").isEmpty()
                    ? ov.optString("spaceName") : name + "的空间";
            LinearLayout card = glassCard(url.isEmpty());
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(memberAvatar(m));
            LinearLayout col = vCol();
            LinearLayout nameRow = hRow();
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(text(spaceName, 17, INK, true));
            String badge = ov != null ? "接口已登记" : (url.isEmpty() ? "待登记" : "已对接");
            int badgeBg = ov != null ? 0xFF9BE8C3 : (url.isEmpty() ? 0xFFF5A524 : 0xFF7FB2FF);
            TextView bp = pill(badge, badgeBg, 0xFF0A1128);
            LinearLayout.LayoutParams bpLp = wrap();
            bpLp.setMargins(dp(8), 0, 0, 0);
            bp.setLayoutParams(bpLp);
            nameRow.addView(bp);
            col.addView(nameRow);
            col.addView(text(name + (m.optString("role").isEmpty() ? "" : " · " + m.optString("role")),
                    12.5f, MUTED, false));
            top.addView(col);
            card.addView(top);
            card.addView(detail(url.isEmpty() ? "空间链接未登记，等本人用口令对接"
                    : "🌐 " + url.replace("https://", "")));
            if (ov != null && !ov.optString("note", "").isEmpty()) {
                card.addView(detail(ov.optString("note")));
            }
            if (ov != null && !ov.optString("updatedAt", "").isEmpty()) {
                card.addView(detail("登记更新：" + fmtTime(ov.optString("updatedAt"))));
            }
            addAnimated(card);
            if (!url.isEmpty()) {
                card.setOnClickListener(v -> openUrl(url, spaceName));
                card.setOnLongClickListener(v -> { copyLink(url); return true; });
            }
        }
        // 额外空间（成员名之外的 slug，如倪海厦，2026-12-18 老公令接口放行）：
        // 接口 spaces 里不在成员 slug 名单内的条目，认领人 member 显示在卡上。
        java.util.Set<String> memberSlugs = new java.util.HashSet<>();
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m != null) memberSlugs.add(spaceSlug(m.optString("name", "")));
        }
        java.util.List<JSONObject> extras = new ArrayList<>();
        java.util.Iterator<String> skeys = spaces.keys();
        while (skeys.hasNext()) {
            String slug = skeys.next();
            if (memberSlugs.contains(slug)) continue;
            JSONObject e = spaces.optJSONObject(slug);
            if (e != null) extras.add(e);
        }
        if (!extras.isEmpty()) {
            addSection("额外空间", "共 " + extras.size() + " 个 · 成员名之外的空间 · 点卡片打开");
            for (JSONObject e : extras) {
                String spaceName = e.optString("spaceName", e.optString("slug", "额外空间"));
                String url = e.optString("spaceUrl", "");
                String owner = e.optString("member", "待补");
                LinearLayout card = glassCard(url.isEmpty());
                LinearLayout top = hRow();
                top.setGravity(Gravity.CENTER_VERTICAL);
                top.addView(productTile(spaceName));
                LinearLayout col = vCol();
                LinearLayout nameRow = hRow();
                nameRow.setGravity(Gravity.CENTER_VERTICAL);
                nameRow.addView(text(spaceName, 17, INK, true));
                TextView bp = pill("接口已登记", 0xFF9BE8C3, 0xFF0A1128);
                LinearLayout.LayoutParams bpLp = wrap();
                bpLp.setMargins(dp(8), 0, 0, 0);
                bp.setLayoutParams(bpLp);
                nameRow.addView(bp);
                col.addView(nameRow);
                col.addView(text("认领人：" + owner + " · slug：" + e.optString("slug", ""),
                        12.5f, MUTED, false));
                top.addView(col);
                card.addView(top);
                card.addView(detail(url.isEmpty() ? "空间链接未登记，等认领人用口令对接"
                        : "🌐 " + url.replace("https://", "")));
                if (!e.optString("note").isEmpty()) card.addView(detail(e.optString("note")));
                if (!e.optString("updatedAt").isEmpty()) {
                    card.addView(detail("登记更新：" + fmtTime(e.optString("updatedAt"))));
                }
                addAnimated(card);
                if (!url.isEmpty()) {
                    card.setOnClickListener(v -> openUrl(url, spaceName));
                    card.setOnLongClickListener(v -> { copyLink(url); return true; });
                }
            }
        }
        addText("长按卡片复制空间链接。链接打不开或已更换的，请本人用口令重新登记，App 自动更新。"
                + "成员名之外的额外空间也用同一接口登记（slug 自取、member 填认领人），登记后显示在上方额外空间。");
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
        addSection("额度", "按重置时间排序，近的在前 · 头像姐妹用口令 POST /api/avatar 自登记");
        JSONArray members = team.optJSONArray("members");
        if (members == null) return;
        List<JSONObject> rows = new ArrayList<>();
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m != null && !m.isNull("quota_remaining")) rows.add(m);
        }
        // 按 reset_at 解析出的时间戳排序（v1.7.4）；空值/解析不了沉底，同刻按名字
        Collections.sort(rows, (a, b) -> {
            long ta = parseIso(a.optString("reset_at"));
            long tb = parseIso(b.optString("reset_at"));
            if (ta <= 0 && tb <= 0) return a.optString("name").compareTo(b.optString("name"));
            if (ta <= 0) return 1;
            if (tb <= 0) return -1;
            int c = Long.compare(ta, tb);
            return c != 0 ? c : a.optString("name").compareTo(b.optString("name"));
        });
        for (JSONObject m : rows) {
            int rem = m.optInt("quota_remaining");
            boolean stale = isStale(m.optString("updated_at", ""));
            LinearLayout card = glassCard(stale);
            LinearLayout top = hRow();
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(memberAvatar(m));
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
        addSection("设置", "接口令牌本机加密存储（Keystore），不进源码");
        LinearLayout card = glassCard(false);
        card.addView(text("接口令牌（老公不用填：编辑产品名字在产品详情里用自设 PIN；姐妹填自己的一人一令牌，私有仓 ai-team/hq-tokens/ 取，旧共用令牌过渡至 2027-01-19）", 14, MUTED, false));
        EditText input = new EditText(this);
        input.setHint("粘贴令牌，留空 = 只读公开数据");
        input.setHintTextColor(FAINT);
        input.setTextColor(INK);
        input.setText(getSecret("token"));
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
            boolean okSave = putSecret("token", input.getText().toString().trim());
            Toast.makeText(this, okSave ? "已保存（加密存储）" : "保存失败：本机加密不可用，令牌未保存",
                    Toast.LENGTH_LONG).show();
            fetchRemote();
            render();
        });
        addAnimated(save);
        boolean home3d = prefs().getBoolean("home3d", true);
        Button homeToggle = ghostButton(home3d ? "🏢 3D 大楼首页：开（点此关闭）" : "🏢 3D 大楼首页：关（点此开启）");
        homeToggle.setOnClickListener(v -> {
            prefs().edit().putBoolean("home3d", !home3d).apply();
            Toast.makeText(this, home3d ? "已关闭，下次打开直达成员页" : "已开启，下次打开先看 3D 大楼",
                    Toast.LENGTH_SHORT).show();
            render();
        });
        addAnimated(homeToggle);
        Button refresh = ghostButton("重新拉取 team.json");
        refresh.setOnClickListener(v -> { fetchRemote(); fetchOverrides(); fetchSpaces(); fetchProductSpaces(); });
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
        Button prev = ghostButton("下载上一版 v1.7.4（同签名可覆盖升级）");
        prev.setOnClickListener(v -> openUrl(PREV_APK_URL));
        addAnimated(prev);
        addText("上一版直达：" + PREV_APK_URL
                + "\n当前 v" + APP_VERSION_NAME + " 与上一版同签名（正式钥匙），可直接覆盖升级，不用卸载。");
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

    private void openUrl(String url) { openUrl(url, ""); }

    /**
     * 域名白名单（v1.7.4，沐葵审计一般项）：只有 *.vi.gs 与明确登记的 Muse
     * 空间域名 muse.ai（含子域）可直接进内置 WebView / 系统下载；
     * 外域 http(s) 先弹窗明示域名、确认后才打开；非 http(s) 协议一律拦截提示，
     * 不再直接交系统 Intent（防 team.json/登记数据被篡改跳钓鱼站、拉起外部应用）。
     */
    static boolean isAllowedHost(String url) {
        try {
            Uri u = Uri.parse(url == null ? "" : url.trim());
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) return false;
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            return host.equals("vi.gs") || host.endsWith(".vi.gs")
                    || host.equals("muse.ai") || host.endsWith(".muse.ai");
        } catch (Exception e) {
            return false;
        }
    }

    private static String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? url : h;
        } catch (Exception e) {
            return url;
        }
    }

    private static String schemeOf(String url) {
        try {
            String s = Uri.parse(url).getScheme();
            return s == null ? "无" : s;
        } catch (Exception e) {
            return "无";
        }
    }

    /** 外域链接明示确认：写清域名与完整地址，确认后才执行打开动作。 */
    private void confirmExternal(String url, Runnable open) {
        new AlertDialog.Builder(this)
                .setTitle("外域链接，请确认")
                .setMessage("这个链接不在大明域名白名单（*.vi.gs / muse.ai）内：\n\n"
                        + "域名：" + hostOf(url) + "\n地址：" + url
                        + "\n\n确认是可信地址再打开。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认打开", (d, w) -> open.run())
                .show();
    }

    private void openDownload(String url) {
        Toast.makeText(this, "下载链接，走系统下载", Toast.LENGTH_SHORT).show();
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { Toast.makeText(this, "打不开下载链接", Toast.LENGTH_SHORT).show(); }
    }

    /**
     * 所有产品/空间超链接 App 内置打开（v1.7.0 老公纠正：不跳系统浏览器）。
     * 下载类链接（apk/zip/pdf 等）走系统下载并明说；非 http(s) 协议拦截提示；
     * 外域 http(s) 先弹窗明示确认（v1.7.4 白名单）。
     */
    private void openUrl(String url, String title) {
        if (url == null || url.trim().isEmpty()) return;
        url = url.trim();
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            Toast.makeText(this, "已拦截：非 http(s) 链接不打开（协议 " + schemeOf(url) + "）",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!isAllowedHost(url)) {
            String u = url;
            confirmExternal(u, () -> openUrlAllowed(u, title));
            return;
        }
        openUrlAllowed(url, title);
    }

    private void openUrlAllowed(String url, String title) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (isDownloadUrl(lower)) {
            openDownload(url);
            return;
        }
        closeWebOverlay();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(NAVY_DEEP);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(10), dp(8), dp(10));
        bar.setBackgroundColor(NAVY_MID);
        Button back = ghostButton("← 返回");
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(92), dp(46)));
        back.setOnClickListener(v -> {
            if (webView != null && webView.canGoBack()) webView.goBack();
            else closeWebOverlay();
        });
        bar.addView(back);
        TextView titleView = text(title == null || title.isEmpty() ? "内置打开" : title, 16, INK, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setPadding(dp(10), 0, dp(6), 0);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(titleView);
        Button reload = ghostButton("⟳");
        reload.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(46)));
        reload.setOnClickListener(v -> { if (webView != null) webView.reload(); });
        bar.addView(reload);
        Button copy = ghostButton("复制");
        copy.setLayoutParams(new LinearLayout.LayoutParams(dp(68), dp(46)));
        copy.setOnClickListener(v -> copyLink(webView != null && webView.getUrl() != null
                ? webView.getUrl() : url));
        bar.addView(copy);
        page.addView(bar);

        TextView status = text("加载中…（弱网可能要等一会儿）", 12.5f, MUTED, false);
        status.setPadding(dp(14), dp(6), dp(14), dp(6));
        page.addView(status);
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        page.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));

        WebView wv = new WebView(this);
        webView = wv;
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        wv.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int p) {
                progress.setProgress(p);
                progress.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                if (p >= 100) status.setText(view.getUrl() == null ? "" : view.getUrl());
            }
            @Override public void onReceivedTitle(WebView view, String t) {
                if (t != null && !t.isEmpty()
                        && (title == null || title.isEmpty())) titleView.setText(t);
            }
        });
        wv.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String u = req.getUrl() == null ? "" : req.getUrl().toString();
                String l = u.toLowerCase(Locale.ROOT);
                if (!l.startsWith("http://") && !l.startsWith("https://")) {
                    // 非 http(s) 一律拦截，不交系统 Intent 拉起外部应用
                    Toast.makeText(MainActivity.this,
                            "已拦截：非 http(s) 链接不打开（协议 " + schemeOf(u) + "）",
                            Toast.LENGTH_LONG).show();
                    return true;
                }
                if (isDownloadUrl(l)) {
                    if (isAllowedHost(u)) openDownload(u);
                    else confirmExternal(u, () -> openDownload(u));
                    return true;
                }
                if (isAllowedHost(u)) return false; // 白名单内留在 App 内
                // 外域跳转先明示确认，确认后仍在内置 WebView 打开
                confirmExternal(u, () -> view.loadUrl(u));
                return true;
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req,
                                                  WebResourceError err) {
                if (req.isForMainFrame()) {
                    status.setText("加载失败（弱网或站点打不开），点右上 ⟳ 重试");
                    progress.setVisibility(View.GONE);
                }
            }
        });
        page.addView(wv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        webOverlay = page;
        rootLayout.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wv.loadUrl(url);
    }

    private static boolean isDownloadUrl(String lowerUrl) {
        String path = lowerUrl.split("[?#]")[0];
        return path.endsWith(".apk") || path.endsWith(".zip") || path.endsWith(".pdf")
                || path.endsWith(".xlsx") || path.endsWith(".xls") || path.endsWith(".docx")
                || path.endsWith(".doc") || path.endsWith(".pptx") || path.endsWith(".mp4");
    }

    private void closeWebOverlay() {
        if (webOverlay != null && rootLayout != null) rootLayout.removeView(webOverlay);
        if (webView != null) { webView.stopLoading(); webView.destroy(); webView = null; }
        webOverlay = null;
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

    /**
     * 3D 立体虚拟总部大楼：Canvas 真 3D 投影（透视+画家算法），无第三方库、本地渲染。
     * 主楼四层：4F 成员 / 3F 任务 / 2F 产品 / 1F 额度，点楼层进对应数据页；
     * 拖动旋转、双指缩放、闲置慢转。渲染异常自动降级平面剪影，楼层按钮照常可用。
     */
    private class Building3dView extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private java.util.function.IntConsumer listener;
        private int mCount, tCount, pCount, quotaAvg = -1;
        private float angle = towerAngle;
        private float velocity = 0f;
        private float zoom = 1f;
        private float lastX, lastY, downX, downY, pinchDist;
        private long downAt, lastTouchAt;
        private boolean degraded = false;
        // 上一帧楼层命中多边形：{tab, depth, x1,y1,x2,y2,...}
        private final List<float[]> hitPolys = new ArrayList<>();

        private static final float HW = 1.55f, HD = 1.55f, FLOOR_H = 1.22f;
        private static final float TILT = 0.40f;
        // 楼层自下而上：额度/产品/任务/成员
        private final int[] FLOOR_TABS = {4, 3, 2, 1};
        private final String[] FLOOR_LABELS = {"1F 额度", "2F 产品", "3F 任务", "4F 成员"};
        private final int[] FLOOR_ACCENTS = {0xFFFFC98A, 0xFF9BE8C3, 0xFF7FB2FF, 0xFFF6DC8A};

        Building3dView(Context c) { super(c); }

        void setCounts(int m, int t, int p, int q) { mCount = m; tCount = t; pCount = p; quotaAvg = q; }
        void setOnFloorTap(java.util.function.IntConsumer l) { listener = l; }

        private float[] project(float x, float y, float z, float cx, float cy, float scale) {
            float cosA = (float) Math.cos(angle), sinA = (float) Math.sin(angle);
            float x1 = x * cosA + z * sinA;
            float z1 = -x * sinA + z * cosA;
            float sx = cx + x1 * scale;
            float sy = cy + (-y * (float) Math.cos(TILT) + z1 * (float) Math.sin(TILT)) * scale;
            return new float[]{sx, sy, z1};
        }

        private class Face {
            float[][] pts; // 3D corners BL,BR,TR,TL
            int color; int tab = -1; int winCols, winRows; int winColor;
            float depth;
        }

        private void addBox(List<Face> faces, float cx, float cz, float hw, float hd,
                            float y0, float y1, int tab, int accent, boolean windows) {
            float[][][] defs = {
                {{cx-hw,y0,cz+hd},{cx+hw,y0,cz+hd},{cx+hw,y1,cz+hd},{cx-hw,y1,cz+hd}}, // front
                {{cx+hw,y0,cz-hd},{cx-hw,y0,cz-hd},{cx-hw,y1,cz-hd},{cx+hw,y1,cz-hd}}, // back
                {{cx+hw,y0,cz+hd},{cx+hw,y0,cz-hd},{cx+hw,y1,cz-hd},{cx+hw,y1,cz+hd}}, // right
                {{cx-hw,y0,cz-hd},{cx-hw,y0,cz+hd},{cx-hw,y1,cz+hd},{cx-hw,y1,cz-hd}}, // left
                {{cx-hw,y1,cz+hd},{cx+hw,y1,cz+hd},{cx+hw,y1,cz-hd},{cx-hw,y1,cz-hd}}, // top
            };
            float[][] normals = {{0,0,1},{0,0,-1},{1,0,0},{-1,0,0},{0,1,0}};
            int[] shades = {0xFF16295C, 0xFF0B173A, 0xFF10224E, 0xFF0D1C42, 0xFF1E3A7D};
            float sinA = (float) Math.sin(angle), cosA = (float) Math.cos(angle);
            for (int i = 0; i < defs.length; i++) {
                float nz = -normals[i][0] * sinA + normals[i][2] * cosA;
                if (i < 4 && nz <= 0.03f) continue; // 背面剔除
                Face f = new Face();
                f.pts = defs[i];
                f.color = shades[i];
                f.tab = tab;
                f.winColor = accent;
                if (windows && i < 4) { f.winCols = 5; f.winRows = 2; }
                faces.add(f);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            try {
                if (degraded) { drawFlat(canvas); return; }
                draw3d(canvas);
            } catch (Exception e) {
                degraded = true;
                try { drawFlat(canvas); } catch (Exception ignored) { }
                return;
            }
            if (tab == 0 && isAttachedToWindow()) {
                long now = System.currentTimeMillis();
                if (Math.abs(velocity) > 0.0004f) {
                    angle += velocity;
                    velocity *= 0.94f;
                } else if (now - lastTouchAt > 2500) {
                    angle += 0.0028f; // 闲置慢转
                }
                towerAngle = angle;
                postInvalidateDelayed(33);
            }
        }

        private void draw3d(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            // 夜空
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0xFF1E3A7D, NAVY_MID, NAVY_DEEP}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            paint.setColor(0xCCFFFFFF);
            long seed = 7;
            for (int i = 0; i < 60; i++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                float x = (seed >>> 33) % Math.max(1, w);
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                float y = (seed >>> 33) % Math.max(1, h * 2 / 5);
                paint.setAlpha(50 + (int) ((seed >>> 40) % 150));
                canvas.drawCircle(x, y, dp(1), paint);
            }
            paint.setAlpha(255);
            float mx = w - dp(46), my = dp(42);
            paint.setColor(0x33F6DC8A); canvas.drawCircle(mx, my, dp(28), paint);
            paint.setColor(0xFFF6DC8A); canvas.drawCircle(mx, my, dp(14), paint);
            paint.setColor(0xFF1E3A7D); canvas.drawCircle(mx - dp(6), my - dp(4), dp(12), paint);

            float cx = w / 2f, cy = h * 0.86f;
            float scale = Math.min(w / 8.6f, h / 7.8f) * zoom;

            // 广场地面
            android.graphics.Path ground = new android.graphics.Path();
            for (int i = 0; i <= 44; i++) {
                double a = i * Math.PI * 2 / 44;
                float[] p = project((float) (Math.cos(a) * 5.3), 0, (float) (Math.sin(a) * 5.3), cx, cy, scale);
                if (i == 0) ground.moveTo(p[0], p[1]); else ground.lineTo(p[0], p[1]);
            }
            paint.setColor(0xFF0A1735);
            canvas.drawPath(ground, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            for (float r : new float[]{5.3f, 4.1f, 2.9f}) {
                android.graphics.Path ring = new android.graphics.Path();
                for (int i = 0; i <= 44; i++) {
                    double a = i * Math.PI * 2 / 44;
                    float[] p = project((float) (Math.cos(a) * r), 0, (float) (Math.sin(a) * r), cx, cy, scale);
                    if (i == 0) ring.moveTo(p[0], p[1]); else ring.lineTo(p[0], p[1]);
                }
                paint.setColor(0x55D4AF37);
                canvas.drawPath(ring, paint);
            }
            paint.setStyle(Paint.Style.FILL);

            // 建筑群
            List<Face> faces = new ArrayList<>();
            addBox(faces, -2.95f, 0.55f, 0.78f, 0.78f, 0, 2.0f, -1, GOLD, true);
            addBox(faces, 2.95f, -0.35f, 0.85f, 0.85f, 0, 2.75f, -1, GOLD, true);
            for (int i = 0; i < 4; i++) {
                addBox(faces, 0, 0, HW, HD, i * FLOOR_H, (i + 1) * FLOOR_H,
                        FLOOR_TABS[i], FLOOR_ACCENTS[i], true);
            }
            float topY = 4 * FLOOR_H;
            // 金顶金字塔（4 个三角面）
            float[][] base = {{-HW, topY, HD}, {HW, topY, HD}, {HW, topY, -HD}, {-HW, topY, -HD}};
            int[] roofShades = {0xFFB8860B, 0xFF9A7B24, 0xFF7A5F18, 0xFF8F6E1E};
            for (int i = 0; i < 4; i++) {
                Face f = new Face();
                float[] a = base[i], b = base[(i + 1) % 4];
                f.pts = new float[][]{a, b, {0, topY + 0.95f, 0}, {0, topY + 0.95f, 0}};
                f.color = roofShades[i];
                faces.add(f);
            }
            for (Face f : faces) {
                float d = 0;
                for (float[] p : f.pts) d += project(p[0], p[1], p[2], cx, cy, scale)[2];
                f.depth = d / f.pts.length;
            }
            Collections.sort(faces, (a, b) -> Float.compare(a.depth, b.depth));

            hitPolys.clear();
            float[][] labelAnchor = new float[4][];
            for (Face f : faces) {
                float[][] sp = new float[f.pts.length][];
                android.graphics.Path path = new android.graphics.Path();
                float maxX = -1e9f, midY = 0;
                for (int i = 0; i < f.pts.length; i++) {
                    sp[i] = project(f.pts[i][0], f.pts[i][1], f.pts[i][2], cx, cy, scale);
                    if (i == 0) path.moveTo(sp[i][0], sp[i][1]); else path.lineTo(sp[i][0], sp[i][1]);
                    maxX = Math.max(maxX, sp[i][0]);
                    midY += sp[i][1];
                }
                path.close();
                paint.setColor(f.color);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(f.tab >= 0 ? 0x88D4AF37 : 0x44D4AF37);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                if (f.winCols > 0) drawWindows(canvas, f, cx, cy, scale);
                if (f.tab >= 0) {
                    float[] hp = new float[2 + sp.length * 2];
                    hp[0] = f.tab; hp[1] = f.depth;
                    for (int i = 0; i < sp.length; i++) { hp[2 + i * 2] = sp[i][0]; hp[3 + i * 2] = sp[i][1]; }
                    hitPolys.add(hp);
                    int fi = floorIndex(f.tab);
                    float[] c = project(0, (fi + 0.5f) * FLOOR_H, 0, cx, cy, scale);
                    if (labelAnchor[fi] == null || maxX > labelAnchor[fi][0]) {
                        labelAnchor[fi] = new float[]{maxX, c[1]};
                    }
                }
            }

            // 旗杆 + 红旗（飘动）
            float[] apex = project(0, topY + 0.95f, 0, cx, cy, scale);
            paint.setColor(GOLD_LIGHT);
            paint.setStrokeWidth(dp(2));
            canvas.drawLine(apex[0], apex[1], apex[0], apex[1] - dp(30), paint);
            float wave = (float) Math.sin(System.currentTimeMillis() / 280.0) * dp(3);
            android.graphics.Path flag = new android.graphics.Path();
            flag.moveTo(apex[0], apex[1] - dp(30));
            flag.lineTo(apex[0] + dp(26), apex[1] - dp(25) + wave);
            flag.lineTo(apex[0], apex[1] - dp(19));
            flag.close();
            paint.setColor(0xFFE5484D);
            canvas.drawPath(flag, paint);

            // 楼顶招牌
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(dp(19));
            paint.setColor(GOLD_LIGHT);
            paint.setShadowLayer(dp(6), 0, 0, 0xFFD4AF37);
            canvas.drawText("大 明 总 部", cx, Math.max(dp(30), apex[1] - dp(44)), paint);
            paint.setShadowLayer(0, 0, 0, 0);

            // 楼层标签（右侧引线药丸）
            paint.setTextSize(dp(12));
            for (int i = 0; i < 4; i++) {
                if (labelAnchor[i] == null) continue;
                String label = FLOOR_LABELS[i] + " " + floorCount(i);
                float tw = paint.measureText(label) + dp(16);
                float lx = Math.min(labelAnchor[i][0] + dp(14), w - tw - dp(6));
                float ly = labelAnchor[i][1];
                paint.setColor(0xAA0A1735);
                canvas.drawRoundRect(lx, ly - dp(13), lx + tw, ly + dp(13), dp(13), dp(13), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(FLOOR_ACCENTS[i]);
                canvas.drawRoundRect(lx, ly - dp(13), lx + tw, ly + dp(13), dp(13), dp(13), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x66D4AF37);
                canvas.drawLine(labelAnchor[i][0], ly, lx, ly, paint);
                paint.setColor(INK);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(label, lx + tw / 2f, ly + dp(4), paint);
            }
            paint.setTextAlign(Paint.Align.LEFT);

            // 金色浮尘（克制，低端机无压力）
            long t = System.currentTimeMillis();
            paint.setColor(GOLD_LIGHT);
            for (int i = 0; i < 22; i++) {
                float px = (i * 137 % Math.max(1, w));
                float py = h - ((t / 40 + i * 89) % Math.max(1, h));
                paint.setAlpha(40 + (i * 37) % 90);
                canvas.drawCircle(px, py, dp(1), paint);
            }
            paint.setAlpha(255);
        }

        private int floorIndex(int tabIdx) {
            for (int i = 0; i < FLOOR_TABS.length; i++) if (FLOOR_TABS[i] == tabIdx) return i;
            return 0;
        }

        private String floorCount(int i) {
            switch (i) {
                case 0: return quotaAvg < 0 ? "" : quotaAvg + "%";
                case 1: return pCount + "个";
                case 2: return tCount + "个";
                default: return mCount + "位";
            }
        }

        private void drawWindows(Canvas canvas, Face f, float cx, float cy, float scale) {
            float[] bl = f.pts[0], br = f.pts[1], tr = f.pts[2], tl = f.pts[3];
            long seed = (long) (bl[0] * 100 + bl[1] * 10 + bl[2] * 1000);
            for (int c = 0; c < f.winCols; c++) {
                for (int r = 0; r < f.winRows; r++) {
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    boolean lit = ((seed >>> 40) % 100) >= 30;
                    float u0 = (c + 0.22f) / f.winCols, u1 = (c + 0.78f) / f.winCols;
                    float v0 = (r + 0.25f) / f.winRows, v1 = (r + 0.75f) / f.winRows;
                    android.graphics.Path win = new android.graphics.Path();
                    float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
                    for (int k = 0; k < 4; k++) {
                        float u = uv[k][0], v = uv[k][1];
                        float x = lerp(lerp(bl[0], br[0], u), lerp(tl[0], tr[0], u), v);
                        float y = lerp(lerp(bl[1], br[1], u), lerp(tl[1], tr[1], u), v);
                        float z = lerp(lerp(bl[2], br[2], u), lerp(tl[2], tr[2], u), v);
                        float[] p = project(x, y, z, cx, cy, scale);
                        if (k == 0) win.moveTo(p[0], p[1]); else win.lineTo(p[0], p[1]);
                    }
                    win.close();
                    if (lit) {
                        paint.setColor(f.winColor);
                        paint.setAlpha(170 + (int) ((seed >>> 48) % 85));
                    } else {
                        paint.setColor(0xFF0A1735);
                        paint.setAlpha(200);
                    }
                    canvas.drawPath(win, paint);
                }
            }
            paint.setAlpha(255);
        }

        private float lerp(float a, float b, float t) { return a + (b - a) * t; }

        /** 降级平面剪影：3D 渲染失败时仍能看、楼层按钮照常进数据页。 */
        private void drawFlat(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0xFF1E3A7D, NAVY_DEEP}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            float bw = w * 0.42f, bx = (w - bw) / 2f, base = h * 0.88f;
            for (int i = 0; i < 4; i++) {
                float y1 = base - i * h * 0.17f, y0 = y1 - h * 0.17f;
                paint.setColor(0xFF16295C);
                canvas.drawRect(bx, y0, bx + bw, y1, paint);
                paint.setColor(FLOOR_ACCENTS[i]);
                paint.setTextSize(dp(14));
                paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(FLOOR_LABELS[i], w / 2f, (y0 + y1) / 2f + dp(5), paint);
            }
            paint.setColor(GOLD);
            canvas.drawRect(bx - dp(4), base - h * 0.68f - dp(6), bx + bw + dp(4), base - h * 0.68f, paint);
            paint.setColor(MUTED);
            paint.setTextSize(dp(12));
            canvas.drawText("3D 渲染降级为平面显示，点下方楼层按钮进入", w / 2f, h - dp(14), paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            lastTouchAt = System.currentTimeMillis();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = lastX = e.getX(); downY = lastY = e.getY();
                    downAt = System.currentTimeMillis();
                    velocity = 0f;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (e.getPointerCount() == 2) pinchDist = pointerDist(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() == 2 && pinchDist > 0) {
                        float d = pointerDist(e);
                        zoom = Math.max(0.75f, Math.min(1.7f, zoom * d / pinchDist));
                        pinchDist = d;
                        invalidate();
                    } else if (e.getPointerCount() == 1) {
                        float dx = e.getX() - lastX;
                        angle += dx * 0.008f;
                        velocity = dx * 0.008f;
                        towerAngle = angle;
                        lastX = e.getX(); lastY = e.getY();
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    float moved = Math.abs(e.getX() - downX) + Math.abs(e.getY() - downY);
                    if (moved < dp(14) && System.currentTimeMillis() - downAt < 450 && listener != null) {
                        int hit = hitFloor(e.getX(), e.getY());
                        if (hit >= 0) listener.accept(hit);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
            }
            return super.onTouchEvent(e);
        }

        private float pointerDist(MotionEvent e) {
            float dx = e.getX(0) - e.getX(1), dy = e.getY(0) - e.getY(1);
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private int hitFloor(float x, float y) {
            int bestTab = -1;
            float bestDepth = -1e9f;
            for (float[] hp : hitPolys) {
                if (hp[1] > bestDepth && pointInPoly(x, y, hp)) {
                    bestDepth = hp[1];
                    bestTab = (int) hp[0];
                }
            }
            return bestTab;
        }

        private boolean pointInPoly(float x, float y, float[] hp) {
            boolean inside = false;
            int n = (hp.length - 2) / 2;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                float xi = hp[2 + i * 2], yi = hp[3 + i * 2];
                float xj = hp[2 + j * 2], yj = hp[3 + j * 2];
                if ((yi > y) != (yj > y)
                        && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
                    inside = !inside;
                }
            }
            return inside;
        }
    }

    /** 页眉背景：夜空、星点、月亮、总部大楼群剪影与金色亮窗。 */
    private class SkylineView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SkylineView(Context c) { super(c); }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            // 背景层不参与撑高：页眉 WRAP_CONTENT 时默认 View 测量会按 AT_MOST 上限
            // 把高度撑满整屏（v1.6.0 真机 bug：统计卡/内容/导航被顶出屏幕）。
            // 高度只跟随父容器 EXACTLY 规格，其余报 0，由 inner 内容决定页眉高度。
            int w = getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec);
            int h = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(heightMeasureSpec) : 0;
            setMeasuredDimension(w, h);
        }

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

    static long parseIso(String iso) {
        if (iso == null || iso.trim().isEmpty()) return -1;
        iso = iso.trim();
        if (iso.endsWith("Z")) iso = iso.substring(0, iso.length() - 1) + "+00:00";
        // 带时区偏移的按偏移解析；无时区的按巴新时间（与 fmtTime 显示口径一致）
        String[] withTz = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mmXXX"};
        String[] noTz = {"yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm",
                "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"};
        for (String p : withTz) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setLenient(false);
                java.text.ParsePosition pos = new java.text.ParsePosition(0);
                Date d = f.parse(iso, pos);
                if (d != null && pos.getIndex() == iso.length()) return d.getTime();
            } catch (Exception ignored) { }
        }
        for (String p : noTz) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setLenient(false);
                f.setTimeZone(TimeZone.getTimeZone("Pacific/Port_Moresby"));
                java.text.ParsePosition pos = new java.text.ParsePosition(0);
                Date d = f.parse(iso, pos);
                if (d != null && pos.getIndex() == iso.length()) return d.getTime();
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

    // ---------- 令牌/PIN 加密存储（v1.7.5，沐葵审计：明文存 SharedPreferences）----------
    // Android Keystore 生成 AES-256 密钥（不出安全硬件/系统密钥库），AES-GCM 加密后
    // 以 enc:v1:Base64(IV+密文) 存 prefs；旧版明文读到即自动迁移加密。零第三方依赖。
    private static final String SECRET_KEY_ALIAS = "daming_hq_secret_key";
    private static final String ENC_PREFIX = "enc:v1:";

    private SecretKey secretKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(SECRET_KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(SECRET_KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator kg = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(SECRET_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    /** 读加密值；旧明文自动迁移；解密失败返回空（不回退明文）。 */
    private String getSecret(String key) {
        String raw = prefs().getString(key, "");
        if (raw.isEmpty()) return "";
        if (!raw.startsWith(ENC_PREFIX)) {
            putSecret(key, raw); // 旧版明文迁移
            return raw;
        }
        try {
            byte[] all = Base64.decode(raw.substring(ENC_PREFIX.length()), Base64.NO_WRAP);
            byte[] iv = new byte[12];
            System.arraycopy(all, 0, iv, 0, 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, iv));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /** 加密保存；空值清除；加密不可用时不落明文，返回 false 明说。 */
    private boolean putSecret(String key, String value) {
        if (value == null || value.isEmpty()) {
            prefs().edit().remove(key).apply();
            return true;
        }
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, secretKey());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            prefs().edit().putString(key,
                    ENC_PREFIX + Base64.encodeToString(all, Base64.NO_WRAP)).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
