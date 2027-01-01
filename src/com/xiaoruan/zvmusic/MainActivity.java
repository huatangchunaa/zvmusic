package com.xiaoruan.zvmusic;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.ClipboardManager;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final int REQUEST_FILE_CHOOSER = 1001;
    private static final int REQUEST_DB_PICK = 1002;

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private int insetTop = 0, insetBottom = 0;
    private SQLiteDatabase db;
    private int statusBarH = 0;
    private MediaPlayer mp;
    private final java.util.HashMap<String, String> audioMetaCache = new java.util.HashMap<String, String>();
    private boolean mpEnded = false;
    private boolean mpPrepared = false;
    private volatile boolean mpShouldPlay = false;
    private int pendingSeekMs = -1;
    private String cookieHeader = "";
    private String nowTitle = "";
    private String nowSub = "";
    private volatile int nowProg = -1;
    private int qualityPref = 1;
    private float speedPref = 1f;
    private View floatView = null;
    private LinearLayout floatRoot = null;
    private LinearLayout floatCtl = null;
    private TextView floatTv = null;
    private TextView floatPlayBtn = null;
    private WindowManager floatWm = null;
    private WindowManager.LayoutParams floatLp = null;
    private int floatSize = 16, floatColor = Color.WHITE, floatAlpha = 100, floatBgAlpha = 100;
    private GradientDrawable floatBgDrawable = null;
    private long flRawPos = -1, flRawTime = 0;
    private int flEstPos = 0;
    private boolean floatLocked = false, floatExpanded = false, floatPlaying = true;
    private String floatMode = "expand";
    private TextView floatLockBtn = null;
    private long floatExtPos = -1, floatExtTs = 0;
    private boolean floatExtPlaying = false;
    private long[] floatLineT = null;
    private long flSyncAt = 0;
    private long[] floatLineE = null;
    private String[] floatLineTxt = null;
    private int floatLineIdx = -2;
    private boolean pendingSettings = false;
    private long floatLastTap = 0;
    private Runnable floatPend = null;
    private final android.os.Handler floatHandler = new android.os.Handler();
    private volatile String dlName = "", dlState = "idle";
    private volatile long dlCur = 0, dlTotal = 0;
    private DbBridge bridge;
    private Equalizer eq = null;
    private BassBoost bassBoost = null;
    private boolean eqOn = false;
    private int eqPreset = 0;
    private short[] eqBands = null;
    private short eqBass = 0;
    private String nowCoverUrl = "";
    private Bitmap nowCoverBitmap = null;
    private String nowCoverBitmapUrl = "";
    private final java.util.concurrent.ExecutorService coverExec = java.util.concurrent.Executors.newFixedThreadPool(2);
    private final java.util.concurrent.ExecutorService lyricExec = java.util.concurrent.Executors.newFixedThreadPool(12);
    private String wbiFastMixin = "";
    private long wbiFastAt = 0L;
    private static class DlTask {
        String url = "", name = "", bvid = "", state = "queued";
        long cur = 0, total = 0;
        int attempts = 0;
    }
    private final java.util.List<DlTask> dlTasks = new java.util.ArrayList<DlTask>();
    private boolean dlRunning = false;
    private final Object dlLock = new Object();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        // 内容铺到状态栏/导航栏下面，黑框就没了
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#05080c"));
        setContentView(webView);

        statusBarH = getStatusBarHeight();
        webView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int t = insets.getSystemWindowInsetTop();
                int b = insets.getSystemWindowInsetBottom();
                if (t != insetTop || b != insetBottom) {
                    insetTop = t;
                    insetBottom = b;
                    pushInsets();
                }
                return insets;
            }
        });

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);

        try { if (getIntent() != null && getIntent().getBooleanExtra("openSettings", false)) pendingSettings = true; } catch (Exception e) {}
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pushInsets();
                if (pendingSettings) {
                    pendingSettings = false;
                    evalJs("(function(){try{window.openSettings&&openSettings();}catch(e){}})()");
                }
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(pick, "选择背景图片"),
                            REQUEST_FILE_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        webView.setWebContentsDebuggingEnabled(true);

        openDb();
        bridge = new DbBridge();
        webView.addJavascriptInterface(bridge, "usdb");
        try {
            IntentFilter mf = new IntentFilter();
            mf.addAction("zv.prev");
            mf.addAction("zv.toggle");
            mf.addAction("zv.next");
            registerReceiver(mediaReceiver, mf);
        } catch (Exception e) {}

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl("file:///android_asset/index.html");
        }
    }

    private int parseDur(String s) {
        try {
            String[] p = s.split(":");
            int sec = 0;
            for (int i = 0; i < p.length; i++) sec = sec * 60 + Integer.parseInt(p[i].trim());
            return sec;
        } catch (Exception e) { return 0; }
    }

    private boolean audioLyricCheck(String url, String linesJson) {
        File tmp = new File(getCacheDir(), "lyrchk.tmp");
        MediaExtractor ex = null;
        MediaCodec dec = null;
        try {
            if (url == null || url.length() == 0) return true;
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Safari/537.36");
            c.setRequestProperty("Referer", "https://www.bilibili.com/");
            c.setRequestProperty("Range", "bytes=0-1600000");
            if (cookieHeader != null && cookieHeader.length() > 0) c.setRequestProperty("Cookie", cookieHeader);
            InputStream in = c.getInputStream();
            FileOutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[1 << 15];
            long total = 0; int n;
            while ((n = in.read(buf)) > 0 && total < 1600000L) { out.write(buf, 0, n); total += n; }
            out.close(); in.close();
            if (total < 1000) return true;
            ex = new MediaExtractor();
            ex.setDataSource(tmp.getAbsolutePath());
            int at = -1; MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { at = i; fmt = f; break; }
            }
            if (at < 0 || fmt == null) return true;
            ex.selectTrack(at);
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            long[] bsum = new long[320];
            int[] bcnt = new int[320];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            long deadline = SystemClock.uptimeMillis() + 7000;
            while (!outDone && SystemClock.uptimeMillis() < deadline) {
                if (!inDone) {
                    int inI = dec.dequeueInputBuffer(15000);
                    if (inI >= 0) {
                        ByteBuffer ib = dec.getInputBuffer(inI);
                        int sz = ex.readSampleData(ib, 0);
                        if (sz < 0) { dec.queueInputBuffer(inI, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else {
                            long pts = ex.getSampleTime();
                            dec.queueInputBuffer(inI, 0, sz, pts, 0);
                            ex.advance();
                            if (pts > 24000000L) inDone = true;
                        }
                    }
                }
                int outI = dec.dequeueOutputBuffer(info, 15000);
                if (outI >= 0) {
                    if (info.size > 0) {
                        ByteBuffer ob = dec.getOutputBuffer(outI);
                        if (ob != null) {
                            int bucket = (int) (info.presentationTimeUs / 100000);
                            if (bucket >= 0 && bucket < 320) {
                                long sm = 0; int cnt = 0;
                                int end = Math.min(info.offset + info.size, ob.capacity() - 1);
                                for (int k = info.offset; k + 1 < end; k += 2) {
                                    short v = (short) ((ob.get(k) & 0xff) | (ob.get(k + 1) << 8));
                                    sm += Math.abs((int) v); cnt++;
                                }
                                bsum[bucket] += sm; bcnt[bucket] += cnt;
                            }
                        }
                    }
                    dec.releaseOutputBuffer(outI, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            double sum = 0; int nb = 0;
            for (int i = 0; i < 320; i++) if (bcnt[i] > 20) { sum += (double) bsum[i] / bcnt[i]; nb++; }
            if (nb < 5) return true;
            double avg = sum / nb;
            if (avg <= 20) return true;
            double thr = avg * 0.18;
            JSONArray lines = new JSONArray(linesJson == null ? "[]" : linesJson);
            int check = 0, miss = 0;
            for (int i = 0; i < lines.length(); i++) {
                JSONArray ln = lines.optJSONArray(i);
                if (ln == null) continue;
                long t0 = ln.optLong(0);
                if (t0 < 1500 || t0 > 21000) continue;
                check++;
                int b0 = (int) (t0 / 100000);
                int b1 = Math.min(319, b0 + 12);
                double mx = 0;
                for (int b = b0; b <= b1; b++) if (bcnt[b] > 20) mx = Math.max(mx, (double) bsum[b] / bcnt[b]);
                if (mx < thr) miss++;
            }
            if (check >= 3 && miss * 2 > check) return false;
            return true;
        } catch (Throwable t) {
            return true;
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable e) {}
            try { if (ex != null) ex.release(); } catch (Throwable e) {}
            try { tmp.delete(); } catch (Throwable e) {}
        }
    }

    private void applySpeedTo(MediaPlayer m) {
        if (m == null || speedPref == 1f) return;
        try {
            android.media.PlaybackParams pp = m.getPlaybackParams();
            pp.setSpeed(speedPref);
            m.setPlaybackParams(pp);
        } catch (Throwable e) {}
    }

    private void installApk(File f) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                boolean can = true;
                try {
                    Object pm = getPackageManager();
                    java.lang.reflect.Method m = pm.getClass().getMethod("canRequestPackageInstalls");
                    can = Boolean.TRUE.equals(m.invoke(pm));
                } catch (Throwable t) { can = true; }
                if (!can) {
                    try {
                        startActivity(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {}
                    toastOnUi("先允许「安装未知应用」，再回来点一次检查更新");
                    return;
                }
            }
            Intent it = new Intent(Intent.ACTION_VIEW);
            it.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(it);
        } catch (Exception e) { toastOnUi("安装失败"); }
    }

    private String audioCacheGet(String bvid) {
        try {
            String v = audioMetaCache.get(bvid);
            if (v == null) return null;
            int p = v.indexOf('|');
            long ts = Long.parseLong(v.substring(0, p));
            if (System.currentTimeMillis() - ts > 900000L) { audioMetaCache.remove(bvid); return null; }
            return v.substring(p + 1);
        } catch (Exception e) { return null; }
    }

    private void audioCachePut(String bvid, String json) {
        try {
            if (bvid != null && json != null && json.indexOf("\"url\"") > 0) {
                audioMetaCache.put(bvid, System.currentTimeMillis() + "|" + json);
            }
        } catch (Exception e) {}
    }

    private void copyDbAsset(File f) throws Exception {
        InputStream in = getAssets().open("zv_index.db");
        FileOutputStream out = new FileOutputStream(f);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
    }
    private boolean dbHasLib() {
        try {
            Cursor c = db.rawQuery("PRAGMA table_info(videos)", null);
            try { int ni = c.getColumnIndex("name"); while (c.moveToNext()) { if (ni >= 0 && "lib".equals(c.getString(ni))) return true; } } finally { c.close(); }
        } catch (Exception e) {}
        return false;
    }
    private void openDb() {
        try {
            File f = new File(getFilesDir(), "zv_index.db");
            if (!f.exists() || f.length() < 1000000) copyDbAsset(f);
            db = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
            if (!dbHasLib()) {
                // 老曲库没有 lib 列 → 用包内新库覆盖（用户数据都在 localStorage，不受影响）
                try { db.close(); } catch (Exception e) {}
                copyDbAsset(f);
                db = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
            }
            applyLibView();
        } catch (Exception e) {
            db = null;
        }
    }

    private int libMask = 1;

    private void applyLibView() {
        if (db == null) return;
        try {
            boolean has = false;
            Cursor c = db.rawQuery("PRAGMA table_info(videos)", null);
            try {
                int ni = c.getColumnIndex("name");
                while (c.moveToNext()) { if (ni >= 0 && "lib".equals(c.getString(ni))) { has = true; break; } }
            } finally { c.close(); }
            if (!has) return;
            try { db.execSQL("DROP VIEW IF EXISTS temp.videos"); } catch (Exception e) {}
            String cols = "bvid,title,up_name,up_mid,pubdate,duration,cover,play,singers,tags,status,lib,rowid AS rowid";
            StringBuilder sb = new StringBuilder();
            sb.append("CREATE TEMP VIEW videos AS SELECT ").append(cols).append(" FROM main.videos WHERE ");
            sb.append((libMask & 1) != 0 ? "lib=0" : "0");
            if ((libMask & 2) != 0) sb.append(" UNION ALL SELECT ").append(cols).append(" FROM main.videos WHERE lib=1");
            if ((libMask & 4) != 0) sb.append(" UNION ALL SELECT ").append(cols).append(" FROM main.videos WHERE lib=2");
            db.execSQL(sb.toString());
        } catch (Exception e) {}
    }

    private int prefixScore(String a, String b) {
        int n = Math.min(a.length(), b.length());
        if (n < 2) return 0;
        int k = 0;
        while (k < n && a.charAt(k) == b.charAt(k)) k++;
        if (k >= 2 && k >= n * 0.6) return 30;
        return 0;
    }

    private String normName(String s) {
        if (s == null) return "";
        String low = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).toLowerCase();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    // ===== 新版歌词匹配（赞助：AMLL TTML 逐字 + 新打分/校验） =====
    private String normTitleNew(String s) {
        if (s == null) return "";
        String t = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).toLowerCase();
        t = t.replaceAll("[【\\[（(][^】\\]）)]*[】\\]）)]", " ");
        t = t.replaceAll("(?i)翻唱|cover|mv|完整版|高音质|官方|双语|原创曲|中字|字幕|pv|full", " ");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    private double titleSimNew(String a, String b) {
        String x = normTitleNew(a), y = normTitleNew(b);
        if (x.length() == 0 || y.length() == 0) return 0;
        if (x.equals(y)) return 1.0;
        if (x.indexOf(y) >= 0 || y.indexOf(x) >= 0) {
            double sm = Math.min(x.length(), y.length());
            double lg = Math.max(x.length(), y.length());
            return 0.82 + 0.18 * (sm / lg);
        }
        HashMap<String, Integer> ca = new HashMap<String, Integer>();
        HashMap<String, Integer> cb = new HashMap<String, Integer>();
        if (x.length() < 2 || y.length() < 2) return 0;
        for (int i = 0; i < x.length() - 1; i++) { String g = x.substring(i, i + 2); Integer v = ca.get(g); ca.put(g, v == null ? 1 : v + 1); }
        for (int i = 0; i < y.length() - 1; i++) { String g = y.substring(i, i + 2); Integer v = cb.get(g); cb.put(g, v == null ? 1 : v + 1); }
        int common = 0;
        for (Map.Entry<String, Integer> e : ca.entrySet()) {
            Integer v = cb.get(e.getKey());
            if (v != null) common += Math.min(e.getValue(), v);
        }
        return 2.0 * common / (x.length() - 1 + y.length() - 1);
    }

    private String decodeXmlEntities(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'");
    }

    private long parseTtmlTimeMs(String t) {
        try {
            String[] parts = t.trim().split(":");
            double sec = 0;
            for (int i = 0; i < parts.length; i++) sec = sec * 60 + Double.parseDouble(parts[i]);
            return Math.round(sec * 1000);
        } catch (Exception e) { return 0; }
    }

    private JSONArray parseTtmlLines(String ttml) {
        JSONArray lines = new JSONArray();
        try {
            Pattern pPat = Pattern.compile("<p\\b([^>]*)>([\\s\\S]*?)</p>");
            Pattern spanPat = Pattern.compile("<span\\b([^>]*)>([\\s\\S]*?)</span>");
            Pattern beginPat = Pattern.compile("begin=\"([^\"]+)\"");
            Pattern endPat = Pattern.compile("end=\"([^\"]+)\"");
            Matcher pm = pPat.matcher(ttml);
            while (pm.find()) {
                String pAttrs = pm.group(1), inner = pm.group(2);
                Matcher bm = beginPat.matcher(pAttrs);
                if (!bm.find()) continue;
                long lineStart = parseTtmlTimeMs(bm.group(1));
                long lineEnd = lineStart;
                Matcher em = endPat.matcher(pAttrs);
                if (em.find()) lineEnd = parseTtmlTimeMs(em.group(1));
                JSONArray spans = new JSONArray();
                StringBuilder text = new StringBuilder();
                Matcher sm = spanPat.matcher(inner);
                while (sm.find()) {
                    String sAttrs = sm.group(1);
                    String body = sm.group(2).replaceAll("<[^>]+>", "");
                    Matcher sb = beginPat.matcher(sAttrs), se = endPat.matcher(sAttrs);
                    if (!sb.find() || !se.find()) continue;
                    String st = decodeXmlEntities(body);
                    if (st.length() == 0) continue;
                    long ss = parseTtmlTimeMs(sb.group(1)), ee = parseTtmlTimeMs(se.group(1));
                    JSONArray sp = new JSONArray();
                    sp.put(ss); sp.put(ee); sp.put(st);
                    spans.put(sp);
                    text.append(st);
                    lineEnd = Math.max(lineEnd, ee);
                }
                if (spans.length() == 0) {
                    text.append(decodeXmlEntities(inner.replaceAll("<[^>]+>", "")).trim());
                }
                String full = text.toString();
                if (full.trim().length() == 0) continue;
                JSONArray ln = new JSONArray();
                ln.put(lineStart); ln.put(lineEnd); ln.put(full);
                if (spans.length() > 0) ln.put(spans);
                lines.put(ln);
            }
        } catch (Exception e) {}
        return lines;
    }

    private JSONArray fetchAmllLines(long id) {
        if (id <= 0) return null;
        String[] urls = new String[]{
            "https://amlldb.bikonoo.com/ncm-lyrics/" + id + ".ttml",
            "https://amll-ttml-db.gbclstudio.cn/ncm-lyrics/" + id + ".ttml",
            "https://api.amllhub.bikonoo.com/api/v1/lyrics/ncm-lyrics/" + id + ".ttml"
        };
        for (int i = 0; i < urls.length; i++) {
            try {
                String t = httpGet(urls[i], "https://music.163.com/");
                if (t != null && t.indexOf("<p") >= 0) {
                    JSONArray ls = parseTtmlLines(t);
                    if (ls.length() > 0) return ls;
                }
            } catch (Exception e) {}
        }
        return null;
    }

    private boolean validateLyricLines(JSONArray lines, long durSec) {
        if (lines == null || lines.length() < 4) return false;
        long prevLine = -1, prevSpan = -1, first = -1, last = 0;
        for (int i = 0; i < lines.length(); i++) {
            JSONArray ln = lines.optJSONArray(i);
            if (ln == null) continue;
            long t = ln.optLong(0);
            String txt = ln.optString(2, "");
            if (t < 0) return false;
            if (prevLine >= 0 && t < prevLine - 10) return false;
            if (txt.trim().length() == 0) continue;
            if (first < 0) first = t;
            prevLine = t; last = t;
            JSONArray spans = ln.optJSONArray(3);
            if (spans != null && spans.length() > 0) {
                for (int j = 0; j < spans.length(); j++) {
                    JSONArray sp = spans.optJSONArray(j);
                    if (sp == null) continue;
                    long ss = sp.optLong(0), ee = sp.optLong(1);
                    String st = sp.optString(2, "");
                    if (st.length() == 0) continue;
                    if (ee < ss - 50) return false;
                    if (prevSpan >= 0 && ss < prevSpan - 150) return false;
                    if (ss < t - 500) return false;
                    prevSpan = ss;
                }
            }
        }
        if (first < 0) return false;
        long maxFirst = Math.max(30000L, (long)(durSec * 600L));
        if (first > maxFirst) return false;
        if (durSec > 0 && last > durSec * 1000L + 10000L) return false;
        return true;
    }

    private JSONArray fetchNeteaseLyricLines(long id) throws Exception {
        String lr = lyricHttpGet("https://music.163.com/api/song/lyric?id=" + id + "&lv=1&kv=1&tv=-1", "https://music.163.com/", 2200);
        JSONObject lo = new JSONObject(lr);
        JSONObject lro = lo.optJSONObject("lrc");
        String lrc = lro == null ? "" : lro.optString("lyric", "");
        if (lrc.length() == 0 || lrc.indexOf("纯音乐") >= 0) return null;
        JSONArray lines = new JSONArray();
        Pattern pat = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\](.*)");
        String[] arr = lrc.split("\n");
        for (String line : arr) {
            Matcher m = pat.matcher(line);
            if (m.find()) {
                String mm = m.group(1), ss = m.group(2), ms = m.group(3), tx = m.group(4);
                long t = Long.parseLong(mm) * 60000 + Long.parseLong(ss) * 1000;
                if (ms != null) t += Long.parseLong(ms.length() == 1 ? ms + "00" : (ms.length() == 2 ? ms + "0" : ms));
                JSONArray ln = new JSONArray();
                ln.put(t); ln.put(0); ln.put(tx.trim());
                lines.put(ln);
            }
        }
        for (int i = 0; i < lines.length(); i++) {
            if (i + 1 < lines.length()) lines.getJSONArray(i).put(1, lines.getJSONArray(i + 1).optLong(0));
        }
        return lines;
    }

    private String lyricHttpGet(String url, String referer, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Safari/537.36");
        if (referer != null) c.setRequestProperty("Referer", referer);
        // B站相关请求（view / wbi/v2 / 字幕 / wbi nav）必须带登录 Cookie，否则拿不到字幕
        if (cookieHeader != null && cookieHeader.length() > 0 && url != null &&
                (url.indexOf("bilibili.com") >= 0 || url.indexOf("hdslb.com") >= 0 || url.indexOf("bilivideo.com") >= 0)) {
            c.setRequestProperty("Cookie", cookieHeader);
        }
        int code = c.getResponseCode();
        if (code != 200 && code != 206) return "";
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private String wbiFastMixinGet() {
        long now = System.currentTimeMillis();
        if (wbiFastMixin.length() > 0 && now - wbiFastAt < 3600000L) return wbiFastMixin;
        try {
            String nav = lyricHttpGet("https://api.bilibili.com/x/web-interface/nav", "https://www.bilibili.com/", 1800);
            JSONObject nd = new JSONObject(nav).getJSONObject("data").getJSONObject("wbi_img");
            String img = nd.getString("img_url"), sub = nd.getString("sub_url");
            String imgKey = img.substring(img.lastIndexOf('/') + 1);
            imgKey = imgKey.substring(0, imgKey.indexOf('.'));
            String subKey = sub.substring(sub.lastIndexOf('/') + 1);
            subKey = subKey.substring(0, subKey.indexOf('.'));
            String orig = imgKey + subKey;
            int[] tab = {46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13,37,48,7,16,24,55,40,61,26,17,0,1,60,51,30,4,22,25,54,21,56,59,6,63,57,62,11,36,20,34,44,52};
            StringBuilder mk = new StringBuilder();
            for (int i = 0; i < 32; i++) mk.append(orig.charAt(tab[i]));
            wbiFastMixin = mk.toString();
            wbiFastAt = now;
        } catch (Exception e) {}
        return wbiFastMixin;
    }

    private String wbiFastQuery(TreeMap<String, String> params) {
        try {
            String mixin = wbiFastMixinGet();
            if (mixin == null || mixin.length() == 0) return "";
            params.put("wts", String.valueOf(System.currentTimeMillis() / 1000));
            StringBuilder q = new StringBuilder();
            for (Map.Entry<String, String> e : params.entrySet()) {
                if (q.length() > 0) q.append("&");
                q.append(URLEncoder.encode(e.getKey(), "UTF-8")).append("=").append(URLEncoder.encode(e.getValue(), "UTF-8"));
            }
            return q.toString() + "&w_rid=" + md5hex(q.toString() + mixin);
        } catch (Exception e) { return ""; }
    }

    private JSONArray fetchBiliLyricSourcesFast(String bvid) {
        JSONArray out = new JSONArray();
        if (cookieHeader == null || cookieHeader.length() == 0) return out;
        try {
            String vj = lyricHttpGet("https://api.bilibili.com/x/web-interface/view?bvid=" + bvid, "https://www.bilibili.com/", 1800);
            long cid = new JSONObject(vj).getJSONObject("data").getLong("cid");
            TreeMap<String, String> pm = new TreeMap<String, String>();
            pm.put("bvid", bvid); pm.put("cid", String.valueOf(cid));
            String q = wbiFastQuery(pm);
            if (q.length() == 0) return out;
            String pj = lyricHttpGet("https://api.bilibili.com/x/player/wbi/v2?" + q, "https://www.bilibili.com/video/" + bvid, 2200);
            JSONObject po = new JSONObject(pj);
            JSONObject pdata = po.optJSONObject("data");
            JSONObject subo = pdata == null ? null : pdata.optJSONObject("subtitle");
            JSONArray subs = subo == null ? null : subo.optJSONArray("subtitles");
            if (subs == null) return out;
            for (int i = 0; i < subs.length() && out.length() < 1; i++) {
                JSONObject sub = subs.getJSONObject(i);
                String slan = sub.optString("lan", "").toLowerCase();
                if (slan.length() > 0 && slan.indexOf("zh") < 0) continue;
                String surl = sub.optString("subtitle_url", "");
                if (surl.length() == 0) continue;
                if (surl.startsWith("//")) surl = "https:" + surl;
                String sj = lyricHttpGet(surl, "https://www.bilibili.com/", 1800);
                JSONArray body = new JSONObject(sj).optJSONArray("body");
                if (body == null || body.length() == 0) continue;
                JSONArray lines = new JSONArray();
                for (int k = 0; k < body.length(); k++) {
                    JSONObject b = body.getJSONObject(k);
                    JSONArray ln = new JSONArray();
                    ln.put(Math.round(b.optDouble("from", 0) * 1000));
                    ln.put(Math.round(b.optDouble("to", 0) * 1000));
                    ln.put(b.optString("content", ""));
                    lines.put(ln);
                }
                if (lines.length() > 0) {
                    JSONObject src = new JSONObject();
                    src.put("name", slan.startsWith("ai") ? "B站 AI 字幕" : "B站 字幕");
                    src.put("kind", "行级");
                    src.put("lines", lines);
                    out.put(src);
                }
            }
        } catch (Exception e) {}
        return out;
    }

    private JSONArray fetchLrclibFast(String title, String singers, long durSec) {
        JSONArray out = new JSONArray();
        try {
            String q = null;
            try {
                java.util.List<String> cands = kwCandidates(title, singers, "");
                if (cands.size() > 0) q = cands.get(0);
            } catch (Exception e) {}
            if (q == null || q.length() == 0) q = title;
            String url = "https://lrclib.net/api/search?track_name=" + URLEncoder.encode(q, "UTF-8");
            String lj = lyricHttpGet(url, "https://lrclib.net/", 2200);
            if (lj.length() == 0) return out;
            JSONArray arr = new JSONArray(lj);
            String best = "";
            for (int i = 0; i < arr.length(); i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null) continue;
                String sy = it.optString("syncedLyrics", "");
                if (sy == null || sy.length() < 10 || sy.indexOf("纯音乐") >= 0) continue;
                double sim = titleSimNew(title, it.optString("trackName", ""));
                if (sim < 0.15) continue;
                best = sy;
                if (sim >= 0.9) break;
            }
            if (best.length() == 0) return out;
            JSONArray lines = new JSONArray();
            Pattern pat = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\](.*)");
            for (String line : best.split("\\n")) {
                Matcher m = pat.matcher(line);
                if (!m.find()) continue;
                String mm = m.group(1), ss = m.group(2), ms = m.group(3), tx = m.group(4);
                long t = Long.parseLong(mm) * 60000 + Long.parseLong(ss) * 1000;
                if (ms != null) t += Long.parseLong(ms.length() == 1 ? ms + "00" : (ms.length() == 2 ? ms + "0" : ms));
                JSONArray ln = new JSONArray();
                ln.put(t); ln.put(0); ln.put(tx.trim());
                lines.put(ln);
            }
            for (int i = 0; i < lines.length(); i++) if (i + 1 < lines.length()) lines.getJSONArray(i).put(1, lines.getJSONArray(i + 1).optLong(0));
            if (lines.length() > 0 && validateLyricLines(lines, durSec)) {
                JSONObject src = new JSONObject();
                src.put("name", "LRCLIB 歌词"); src.put("kind", "行级"); src.put("lines", lines);
                out.put(src);
            }
        } catch (Exception e) {}
        return out;
    }

    private JSONArray fetchAmllFast(long id, int timeoutMs) {
        if (id <= 0) return null;
        String[] urls = new String[]{
            "https://amll-ttml-db.gbclstudio.cn/ncm-lyrics/" + id + ".ttml",
            "https://api.amllhub.bikonoo.com/api/v1/lyrics/ncm-lyrics/" + id + ".ttml"
        };
        int nUrls = timeoutMs >= 2000 ? 2 : 1;
        for (int i = 0; i < nUrls; i++) {
            try {
                String t = lyricHttpGet(urls[i], "https://music.163.com/", timeoutMs);
                if (t != null && t.indexOf("<p") >= 0) {
                    JSONArray ls = parseTtmlLines(t);
                    if (ls.length() > 0) return ls;
                }
            } catch (Exception e) {}
        }
        return null;
    }

    private java.util.List<Long> rankNeteaseIds(JSONArray songs, String title, String singers, long durSec) {
        java.util.List<Long> ids = new java.util.ArrayList<Long>();
        java.util.List<Double> scs = new java.util.ArrayList<Double>();
        java.util.List<String> sgs = new java.util.ArrayList<String>();
        if (singers != null) for (String x : singers.split(",")) { String y = x.trim(); if (y.length() > 0) sgs.add(y); }
        if (songs == null) return ids;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject s0 = songs.optJSONObject(i);
            if (s0 == null) continue;
            long id = s0.optLong("id", 0);
            if (id <= 0) continue;
            double sim = titleSimNew(title, s0.optString("name", ""));
            if (sim < 0.15) continue;
            int singerHit = 0;
            try {
                JSONArray ar = s0.optJSONArray("ar");
                if (ar == null) ar = s0.optJSONArray("artists");
                if (ar != null && sgs.size() > 0) {
                    StringBuilder an = new StringBuilder();
                    for (int a = 0; a < ar.length(); a++) an.append(' ').append(ar.getJSONObject(a).optString("name", ""));
                    String anLow = an.toString().toLowerCase();
                    for (int b = 0; b < sgs.size(); b++) if (anLow.indexOf(sgs.get(b).toLowerCase()) >= 0) { singerHit = 1; break; }
                }
            } catch (Exception e) {}
            int durScore = 0;
            long neDurMs = s0.optLong("dt", s0.optLong("duration", 0));
            if (neDurMs > 0 && durSec > 0) {
                double diff = Math.abs(neDurMs / 1000.0 - durSec);
                if (diff <= 3) durScore = 15; else if (diff <= 10) durScore = 5; else durScore = -25;
            }
            double score = sim * 60.0 + singerHit * 25.0 + durScore;
            if (score < 10) continue;
            int pos = ids.size();
            for (int k = 0; k < scs.size(); k++) { if (score > scs.get(k)) { pos = k; break; } }
            ids.add(pos, id); scs.add(pos, score);
            if (ids.size() > 5) { ids.remove(ids.size() - 1); scs.remove(scs.size() - 1); }
        }
        if (ids.size() > 3) return ids.subList(0, 3);
        return ids;
    }

    private double neDurForId(JSONArray songs, long id) {
        if (songs == null || id <= 0) return 0;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject o = songs.optJSONObject(i);
            if (o != null && o.optLong("id", 0) == id) {
                long ms = o.optLong("dt", o.optLong("duration", 0));
                return ms > 0 ? ms / 1000.0 : 0;
            }
        }
        return 0;
    }

    private JSONArray computeLyricSourcesFast(final String bvid, final String title, final String singers) {
        JSONArray out = new JSONArray();
        long durSec = 0;
        try {
            Cursor dc = db.rawQuery("SELECT duration FROM videos WHERE bvid=?", new String[]{bvid});
            if (dc != null) { if (dc.moveToFirst()) durSec = dc.getLong(0); dc.close(); }
        } catch (Exception e) {}
        final long fdur = durSec;
        // 1) 网易云搜索：多个查询并行，短超时
        java.util.List<String> qs = new java.util.ArrayList<String>();
        try {
            String tags = "";
            Cursor tc = db.rawQuery("SELECT tags FROM videos WHERE bvid=?", new String[]{bvid});
            if (tc != null) { if (tc.moveToFirst()) tags = tc.getString(0); tc.close(); }
            java.util.List<String> cands = kwCandidates(title, singers, tags);
            String s0 = "";
            if (singers != null) { String[] ps = singers.split(","); if (ps.length > 0) s0 = ps[0].trim(); }
            if (cands.size() > 0 && s0.length() > 0) qs.add(cands.get(0) + " " + s0);
            for (int i = 0; i < cands.size() && qs.size() < 3; i++) qs.add(cands.get(i));
        } catch (Exception e) {}
        if (qs.isEmpty() && title != null) qs.add(title.trim());
        final JSONArray mergedSongs = new JSONArray();
        try {
            java.util.List<java.util.concurrent.Future<JSONArray>> fs = new java.util.ArrayList<java.util.concurrent.Future<JSONArray>>();
            for (int i = 0; i < qs.size(); i++) {
                final String q = qs.get(i);
                fs.add(lyricExec.submit(new java.util.concurrent.Callable<JSONArray>() {
                    public JSONArray call() {
                        try {
                            String sr = lyricHttpGet("https://music.163.com/api/cloudsearch/pc?s=" + URLEncoder.encode(q, "UTF-8") + "&type=1&limit=10&offset=0", "https://music.163.com/", 2400);
                            if (sr.length() == 0) return new JSONArray();
                            JSONObject so = new JSONObject(sr);
                            JSONObject rso = so.optJSONObject("result");
                            JSONArray arr = rso == null ? null : rso.optJSONArray("songs");
                            return arr == null ? new JSONArray() : arr;
                        } catch (Exception e) { return new JSONArray(); }
                    }
                }));
            }
            long deadline = System.currentTimeMillis() + 2800;
            for (int i = 0; i < fs.size(); i++) {
                long rem = deadline - System.currentTimeMillis();
                if (rem <= 0) { fs.get(i).cancel(true); continue; }
                try {
                    JSONArray arr = fs.get(i).get(rem, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (arr != null) for (int k = 0; k < arr.length(); k++) mergedSongs.put(arr.get(k));
                } catch (Exception e) { fs.get(i).cancel(true); }
            }
        } catch (Exception e) {}
        final java.util.List<Long> topIds = rankNeteaseIds(mergedSongs, title, singers, fdur);
        // 2) 并行：AMLL(top1)、网易云 LRC(top3)、B站字幕、LRCLIB
        final long deadline = System.currentTimeMillis() + 4200;
        java.util.concurrent.Future<JSONArray> amll1 = null;
        java.util.concurrent.Future<JSONArray> amll2 = null;
        java.util.List<java.util.concurrent.Future<JSONArray>> neF = new java.util.ArrayList<java.util.concurrent.Future<JSONArray>>();
        if (topIds.size() > 0) {
            final long id1 = topIds.get(0);
            amll1 = lyricExec.submit(new java.util.concurrent.Callable<JSONArray>() {
                public JSONArray call() { return fetchAmllFast(id1, 2300); }
            });
        }
        for (int i = 0; i < topIds.size(); i++) {
            final long id = topIds.get(i);
            neF.add(lyricExec.submit(new java.util.concurrent.Callable<JSONArray>() {
                public JSONArray call() {
                    try { return fetchNeteaseLyricLines(id); } catch (Exception e) { return null; }
                }
            }));
        }
        java.util.concurrent.Future<JSONArray> biliF = lyricExec.submit(new java.util.concurrent.Callable<JSONArray>() {
            public JSONArray call() { return fetchBiliLyricSourcesFast(bvid); }
        });
        final String ftitle = title, fsingers = singers;
        java.util.concurrent.Future<JSONArray> lrcF = lyricExec.submit(new java.util.concurrent.Callable<JSONArray>() {
            public JSONArray call() { return fetchLrclibFast(ftitle, fsingers, fdur); }
        });
        // AMLL 只试 top1/top2，失败立刻 fallback 行级
        boolean gotAmll = false, gotNe = false;
        try {
            if (amll1 != null) {
                JSONArray al = null;
                try { al = amll1.get(Math.max(1, deadline - 1500 - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception e) { amll1.cancel(true); }
                if (al != null && al.length() > 0 && validateLyricLines(al, fdur)) {
                    JSONObject src = new JSONObject();
                    boolean hasSpans = false;
                    for (int k = 0; k < al.length(); k++) { JSONArray ln = al.optJSONArray(k); if (ln != null && ln.optJSONArray(3) != null && ln.optJSONArray(3).length() > 0) { hasSpans = true; break; } }
                    src.put("name", hasSpans ? "AMLL TTML 逐字库" : "AMLL TTML");
                    src.put("kind", hasSpans ? "逐字" : "行级");
                    src.put("neDur", neDurForId(mergedSongs, topIds.get(0)));
                    src.put("lines", al); out.put(src); gotAmll = true;
                }
            }
            if (!gotAmll && topIds.size() > 1) {
                final long id2 = topIds.get(1);
                amll2 = lyricExec.submit(new java.util.concurrent.Callable<JSONArray>() {
                    public JSONArray call() { return fetchAmllFast(id2, 1600); }
                });
                JSONArray al2 = null;
                long rem = deadline - System.currentTimeMillis();
                if (rem > 300) { try { al2 = amll2.get(rem, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception e) { amll2.cancel(true); } }
                if (al2 != null && al2.length() > 0 && validateLyricLines(al2, fdur)) {
                    JSONObject src = new JSONObject();
                    boolean hasSpans = false;
                    for (int k = 0; k < al2.length(); k++) { JSONArray ln = al2.optJSONArray(k); if (ln != null && ln.optJSONArray(3) != null && ln.optJSONArray(3).length() > 0) { hasSpans = true; break; } }
                    src.put("name", hasSpans ? "AMLL TTML 逐字库" : "AMLL TTML");
                    src.put("kind", hasSpans ? "逐字" : "行级");
                    src.put("neDur", neDurForId(mergedSongs, topIds.get(1)));
                    src.put("lines", al2); out.put(src); gotAmll = true;
                }
            }
        } catch (Exception e) {}
        // 网易云 LRC 按分数顺序取第一个通过校验的
        for (int i = 0; i < neF.size() && !gotNe; i++) {
            long rem = deadline - System.currentTimeMillis();
            if (rem <= 0) { neF.get(i).cancel(true); continue; }
            try {
                JSONArray nl = neF.get(i).get(rem, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (nl != null && nl.length() > 0 && validateLyricLines(nl, fdur)) {
                    JSONObject src = new JSONObject();
                    src.put("name", "网易云歌词"); src.put("kind", "行级");
                    src.put("neDur", neDurForId(mergedSongs, topIds.get(i)));
                    src.put("lines", nl);
                    out.put(src); gotNe = true;
                }
            } catch (Exception e) { neF.get(i).cancel(true); }
        }
        // B站字幕与 LRCLIB：只要在总截止前返回就并入
        try {
            long rem = deadline - System.currentTimeMillis();
            if (rem > 200) {
                JSONArray bs = biliF.get(rem, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (bs != null) for (int i = 0; i < bs.length(); i++) out.put(bs.get(i));
            } else biliF.cancel(true);
        } catch (Exception e) { biliF.cancel(true); }
        try {
            long rem = deadline - System.currentTimeMillis();
            if (rem > 200) {
                JSONArray ls = lrcF.get(rem, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (ls != null) for (int i = 0; i < ls.length(); i++) out.put(ls.get(i));
            } else lrcF.cancel(true);
        } catch (Exception e) { lrcF.cancel(true); }
        return out;
    }

    private JSONArray buildNeteaseAmllSources(String bvid, String title, String singers) {
        JSONArray out = new JSONArray();
        try {
            long durSec = 0;
            try {
                Cursor dc = db.rawQuery("SELECT duration FROM videos WHERE bvid=?", new String[]{bvid});
                if (dc != null) { if (dc.moveToFirst()) durSec = dc.getLong(0); dc.close(); }
            } catch (Exception e) {}
            java.util.List<String> sgs = new java.util.ArrayList<String>();
            if (singers != null) for (String x : singers.split(",")) { String y = x.trim(); if (y.length() > 0) sgs.add(y); }
            String _tags = "";
            try {
                Cursor tc = db.rawQuery("SELECT tags FROM videos WHERE bvid=?", new String[]{bvid});
                if (tc != null) { if (tc.moveToFirst()) _tags = tc.getString(0); tc.close(); }
            } catch (Exception e) {}
            java.util.List<String> qs = new java.util.ArrayList<String>();
            try {
                java.util.List<String> cands = kwCandidates(title, singers, _tags);
                if (cands.size() > 0 && sgs.size() > 0) qs.add(cands.get(0) + " " + sgs.get(0));
                for (int i = 0; i < cands.size() && qs.size() < 5; i++) qs.add(cands.get(i));
            } catch (Exception e) {}
            if (qs.isEmpty() && title != null) qs.add(title.trim());
            java.util.LinkedHashMap<Long, JSONObject> songs = new java.util.LinkedHashMap<Long, JSONObject>();
            for (int qi = 0; qi < qs.size(); qi++) {
                try {
                    String qt = URLEncoder.encode(qs.get(qi), "UTF-8");
                    String sr = httpGet("https://music.163.com/api/cloudsearch/pc?s=" + qt + "&type=1&limit=10&offset=0", "https://music.163.com/");
                    JSONObject so = new JSONObject(sr);
                    JSONObject rso = so.optJSONObject("result");
                    JSONArray arr = rso == null ? null : rso.optJSONArray("songs");
                    if (arr == null) continue;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject s0 = arr.getJSONObject(i);
                        long id = s0.optLong("id", 0);
                        if (id > 0 &&!songs.containsKey(id)) songs.put(id, s0);
                    }
                } catch (Exception e) {}
            }
            java.util.List<JSONObject> hits = new java.util.ArrayList<JSONObject>();
            java.util.List<Double> hitScores = new java.util.ArrayList<Double>();
            for (JSONObject s0 : songs.values()) {
                String nm = s0.optString("name", "");
                double sim = titleSimNew(title, nm);
                if (sim < 0.15) continue;
                int singerHit = 0;
                try {
                    JSONArray ar = s0.optJSONArray("ar");
                    if (ar == null) ar = s0.optJSONArray("artists");
                    if (ar != null && sgs.size() > 0) {
                        StringBuilder an = new StringBuilder();
                        for (int a = 0; a < ar.length(); a++) {
                            JSONObject ao = ar.getJSONObject(a);
                            an.append(' ').append(ao.optString("name", ""));
                            JSONArray al = ao.optJSONArray("alias");
                            if (al != null) for (int x = 0; x < al.length(); x++) an.append(' ').append(al.optString(x, ""));
                            JSONArray tn = ao.optJSONArray("tns");
                            if (tn != null) for (int x = 0; x < tn.length(); x++) an.append(' ').append(tn.optString(x, ""));
                        }
                        String anLow = an.toString().toLowerCase();
                        for (int b = 0; b < sgs.size(); b++) {
                            if (anLow.indexOf(sgs.get(b).toLowerCase()) >= 0) { singerHit = 1; break; }
                        }
                    }
                } catch (Exception e) {}
                int durScore = 0;
                long neDurMs = s0.optLong("dt", s0.optLong("duration", 0));
                if (neDurMs > 0 && durSec > 0) {
                    double diff = Math.abs(neDurMs / 1000.0 - durSec);
                    if (diff <= 3) durScore = 15; else if (diff <= 10) durScore = 5; else durScore = -25;
                }
                double score = sim * 60.0 + singerHit * 25.0 + durScore;
                if (score >= 10) { hits.add(s0); hitScores.add(score); }
            }
            for (int i = 0; i < hits.size(); i++) {
                for (int j = i + 1; j < hits.size(); j++) {
                    if (hitScores.get(j) > hitScores.get(i)) {
                        JSONObject ts = hits.get(i); hits.set(i, hits.get(j)); hits.set(j, ts);
                        Double tn = hitScores.get(i); hitScores.set(i, hitScores.get(j)); hitScores.set(j, tn);
                    }
                }
            }
            int topN = Math.min(3, hits.size());
            boolean gotAmll = false, gotNe = false;
            for (int i = 0; i < topN && (!gotAmll || !gotNe); i++) {
                long id = hits.get(i).optLong("id", 0);
                if (id <= 0) continue;
                if (!gotAmll) {
                    try {
                        JSONArray al = fetchAmllLines(id);
                        if (al != null && al.length() > 0 && validateLyricLines(al, durSec)) {
                            boolean hasSpans = false;
                            for (int k = 0; k < al.length(); k++) {
                                JSONArray ln = al.optJSONArray(k);
                                if (ln != null && ln.optJSONArray(3) != null && ln.optJSONArray(3).length() > 0) { hasSpans = true; break; }
                            }
                            JSONObject src = new JSONObject();
                            src.put("name", hasSpans ? "AMLL TTML 逐字库" : "AMLL TTML");
                            src.put("kind", hasSpans ? "逐字" : "行级");
                            src.put("lines", al);
                            out.put(src);
                            gotAmll = true;
                        }
                    } catch (Exception e) {}
                }
                if (!gotNe) {
                    try {
                        JSONArray nl = fetchNeteaseLyricLines(id);
                        if (nl != null && validateLyricLines(nl, durSec)) {
                            JSONObject src = new JSONObject();
                            src.put("name", "网易云歌词");
                            src.put("kind", "行级");
                            src.put("lines", nl);
                            out.put(src);
                            gotNe = true;
                        }
                    } catch (Exception e) {}
                }
            }
        } catch (Exception e) {}
        return out;
    }

    private String stripBrackets(String t) {
        if (t == null) return "";
        StringBuilder out = new StringBuilder();
        int dep = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '(' || c == '（' || c == '[' || c == '【' || c == '《' || c == '「' || c == '『' || c == '{' || c == '｛') { dep++; continue; }
            if (c == ')' || c == '）' || c == ']' || c == '】' || c == '》' || c == '」' || c == '』' || c == '}' || c == '｝') { if (dep > 0) dep--; continue; }
            if (dep == 0) out.append(c);
        }
        return out.toString();
    }

    private java.util.List<String> bracketContents(String t) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        if (t == null) return out;
        StringBuilder cur = new StringBuilder();
        int dep = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            boolean open = (c == '(' || c == '（' || c == '[' || c == '【' || c == '{' || c == '｛' || c == '《' || c == '「' || c == '『');
            boolean close = (c == ')' || c == '）' || c == ']' || c == '】' || c == '}' || c == '｝' || c == '》' || c == '」' || c == '』');
            if (open) { if (dep > 0) cur.append(' '); dep++; continue; }
            if (close) {
                if (dep > 0) {
                    dep--;
                    if (dep == 0) { String x = cur.toString().trim(); if (x.length() > 0) out.add(x); cur.setLength(0); }
                }
                continue;
            }
            if (dep > 0) cur.append(c);
        }
        return out;
    }

    private String tokensClean(String s) {
        java.util.List<String> parts = new java.util.ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) cur.append(c);
            else if (cur.length() > 0) { parts.add(cur.toString()); cur.setLength(0); }
        }
        if (cur.length() > 0) parts.add(cur.toString());
        java.util.List<String> noise = java.util.Arrays.asList("vocaloid","vsinger","xstudio","ace","cover","pv","mv","full","feat","ft","ver","version","字幕","翻唱","翻调","原创","混音","调校","投稿","完整版","中日字幕","双语字幕","本家","官方投稿","官方","ai","中文");
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            String p = parts.get(i);
            if (noise.contains(p.toLowerCase())) continue;
            if (r.length() > 0) r.append(" ");
            r.append(p);
        }
        return r.toString().trim();
    }

    private String dropSinger(String s) {
        if (s == null) return "";
        String[] names = { "初音未来","初音ミク","初音","重音テト","重音teto","洛天依","言和","乐正绫","星尘","心华","乐正龙牙","徵羽摩柯","墨清弦","海伊","诗岸","镜音リン","镜音レン","镜音","巡音ルカ","巡音流歌","巡音","赤羽","苍穹","牧心","永夜","结月缘","青溯","可不","hatsune miku","hatsune","miku" };
        String r = s;
        for (int i = 0; i < names.length; i++) {
            r = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(names[i]), java.util.regex.Pattern.CASE_INSENSITIVE).matcher(r).replaceAll(" ");
        }
        return r;
    }

    private static final String[] SNG_NAMES = {"初音未来","初音ミク","初音","重音テト","重音teto","洛天依","言和","乐正绫","星尘","心华","乐正龙牙","徵羽摩柯","墨清弦","海伊","诗岸","镜音リン","镜音レン","镜音","巡音ルカ","巡音流歌","巡音","赤羽","苍穹","牧心","永夜","结月缘","青溯","可不","hatsune miku","hatsune","miku","星尘infinity"};
    private static final String[] CAND_NOISE = {"PV付","PV附","PV","MV","原创曲","原创音乐","原创","自作曲","翻调","翻唱","COVER","VOCALOID","vsinger","SynthV","Synthesizer V","ACE","X-Studio","XStudio","中文","日文","日语","JPN","中日字幕","双语字幕","字幕","完整版","官方投稿","官方","本家","4K","60FPS","生肉","熟肉","音源","调教","混音","曲绘","DEMO","Ver","VERSION","full","填词","作曲","作词","编曲","专辑收录曲","收录曲","附","AI"};
    private java.util.regex.Pattern candSngPat = null, candNoisePat = null;

    private String joinAlt(String[] arr) {
        String[] a = arr.clone();
        java.util.Arrays.sort(a, new java.util.Comparator<String>() { public int compare(String x, String y) { return y.length() - x.length(); } });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) { if (i > 0) sb.append('|'); sb.append(java.util.regex.Pattern.quote(a[i])); }
        return sb.toString();
    }
    private void initCandPatterns() {
        if (candSngPat != null) return;
        candSngPat = java.util.regex.Pattern.compile(joinAlt(SNG_NAMES), java.util.regex.Pattern.CASE_INSENSITIVE);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < CAND_NOISE.length; i++) {
            String w = CAND_NOISE[i];
            if (sb.length() > 0) sb.append('|');
            boolean ascii = w.matches("[A-Za-z0-9 ]+");
            if (ascii) sb.append("(?<![A-Za-z0-9])").append(java.util.regex.Pattern.quote(w)).append("(?![A-Za-z0-9])");
            else sb.append(java.util.regex.Pattern.quote(w));
        }
        candNoisePat = java.util.regex.Pattern.compile(sb.toString(), java.util.regex.Pattern.CASE_INSENSITIVE);
    }
    private String cleanCand(String s) {
        if (s == null) return "";
        try {
            initCandPatterns();
            s = s.replaceAll("[\\(（\\[【\\{｛《「『][^\\)）\\]】\\}｝》」』]*[\\)）\\]】\\}｝》」』]", " ");
            s = s.replaceAll("(?i)\\b(feat|ft|featuring)\\.?.*$", " ");
            s = candSngPat.matcher(s).replaceAll(" ");
            s = candNoisePat.matcher(s).replaceAll(" ");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (Character.isLetterOrDigit(c)) sb.append(c); else sb.append(' '); }
            return sb.toString().replaceAll("\\s+", " ").trim();
        } catch (Exception e) { return s == null ? "" : s.trim(); }
    }
    private java.util.List<String> kwCandidates(String title, String singers, String tags) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        if (title == null) return out;
        try { initCandPatterns(); } catch (Exception e) {}
        java.util.Set<String> tagSet = new java.util.HashSet<String>();
        try {
            if (tags != null) {
                String[] tt = tags.split(",");
                for (int i = 0; i < tt.length; i++) {
                    String x = tt[i].trim();
                    if (x.length() == 0) continue;
                    if (candSngPat != null && candSngPat.matcher(x).find()) continue;
                    String z = normName(x);
                    if (z.length() > 0) tagSet.add(z);
                }
            }
        } catch (Exception e) {}
        java.util.List<String[]> raws = new java.util.ArrayList<String[]>();
        String outside = stripBrackets(title);
        if (outside.trim().length() > 0) raws.add(new String[]{"out", outside});
        java.util.List<String> bcs = bracketContents(title);
        for (int i = 0; i < bcs.size(); i++) raws.add(new String[]{"in", bcs.get(i)});
        java.util.regex.Pattern sep = java.util.regex.Pattern.compile("\\s*[|｜/／—–\\-·・~～]+\\s*|\\s{2,}");
        java.util.List<String[]> cands = new java.util.ArrayList<String[]>();
        for (int r = 0; r < raws.size(); r++) {
            String kind = raws.get(r)[0], text = raws.get(r)[1];
            String[] parts = sep.split(text);
            for (int i = 0; i < parts.length; i++) {
                String c = cleanCand(parts[i]);
                if (c.length() == 0 || c.length() > 30) continue;
                cands.add(new String[]{c, kind, String.valueOf(i)});
            }
        }
        java.util.Set<String> seen = new java.util.HashSet<String>();
        java.util.List<String[]> uniq = new java.util.ArrayList<String[]>();
        for (int i = 0; i < cands.size(); i++) {
            String c = cands.get(i)[0], z = normName(c);
            if (z.length() == 0 || seen.contains(z)) continue;
            seen.add(z); uniq.add(cands.get(i));
        }
        final int[] sc = new int[uniq.size()];
        for (int i = 0; i < uniq.size(); i++) {
            String c = uniq.get(i)[0], kind = uniq.get(i)[1];
            int pos = 0; try { pos = Integer.parseInt(uniq.get(i)[2]); } catch (Exception e) {}
            String z = normName(c);
            int L = c.length();
            boolean cjk = c.matches(".*[\\u4e00-\\u9fff\\u3040-\\u30ff].*");
            int s0 = 0;
            if ("out".equals(kind)) s0 += 4;
            if (pos == 0) s0 += 3; else if (pos == 1) s0 += 0; else s0 -= 1;
            if (tagSet.contains(z)) s0 += 3;
            if ((L >= 2 && L <= 20) || (L == 1 && cjk)) s0 += 2;
            if (L > 24) s0 -= 3;
            if (cjk) s0 += 1;
            if (!cjk && L <= 4) s0 -= 2;
            sc[i] = s0;
        }
        java.util.List<Integer> idx = new java.util.ArrayList<Integer>();
        for (int i = 0; i < uniq.size(); i++) idx.add(i);
        java.util.Collections.sort(idx, new java.util.Comparator<Integer>() {
            public int compare(Integer a, Integer b) { return sc[b] - sc[a]; }
        });
        for (int k = 0; k < idx.size() && out.size() < 8; k++) out.add(uniq.get(idx.get(k))[0]);
        if (out.size() == 0) out.add(title.trim());
        return out;
    }
    public class FloatLyricView extends TextView {
        public int baseColor = 0x66ffffff;
        public int fillColor = Color.WHITE;
        public float frac = 0f;
        public FloatLyricView() { super(MainActivity.this); }
        public void setColors(int fill) {
            fillColor = fill;
            baseColor = (fill & 0x00ffffff) | 0x66000000;
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            setTextColor(baseColor);
            super.onDraw(canvas);
            if (frac > 0f) {
                canvas.save();
                canvas.clipRect(0, 0, (int) (getWidth() * Math.min(1f, frac)), getHeight());
                setTextColor(fillColor);
                super.onDraw(canvas);
                canvas.restore();
            }
        }
    }

    private final Runnable floatTicker = new Runnable() {
        @Override public void run() {
            try {
                long _now = SystemClock.uptimeMillis();
                if (floatTv != null && _now - flSyncAt > 2000) {
                    flSyncAt = _now;
                    try { if (webView != null) webView.evaluateJavascript("(function(){try{if(window.pushFloatLines)pushFloatLines();}catch(e){}})()", null); } catch (Exception e) {}
                }
                if (floatTv != null) {
                    boolean hasLines = (mp != null && floatLineTxt != null && floatLineTxt.length > 0);
                    int idx = -1;
                    if (hasLines) {
                        int raw = 0; boolean isp = false;
                        try { raw = mp.getCurrentPosition(); isp = mp.isPlaying(); } catch (Exception e) {}
                        long now = SystemClock.uptimeMillis();
                        if (floatExtPos >= 0 && now - floatExtTs < 1500) {
                            flEstPos = (int) (floatExtPos + (floatExtPlaying ? (now - floatExtTs) : 0));
                        } else if (isp) {
                            if (raw != flRawPos) { flRawPos = raw; flEstPos = raw; flRawTime = now; }
                            else flEstPos = (int) (raw + (now - flRawTime));
                        } else { flRawPos = raw; flEstPos = raw; flRawTime = now; }
                        int pos = flEstPos;
                        for (int i = 0; i < floatLineT.length; i++) { if (pos >= floatLineT[i]) idx = i; else break; }
                    }
                    if (idx < 0) {
                        if (floatLineIdx != -1) {
                            floatLineIdx = -1;
                            floatTv.setText(nowTitle == null ? "" : nowTitle);
                            if (floatTv instanceof FloatLyricView) { ((FloatLyricView) floatTv).frac = 0f; floatTv.invalidate(); }
                        }
                    } else if (idx < floatLineTxt.length) {
                        long t0 = floatLineT[idx];
                        long tNext = (idx + 1 < floatLineT.length) ? floatLineT[idx + 1] : (t0 + 5000);
                        String tx = floatLineTxt[idx];
                        long te = (floatLineE != null && idx < floatLineE.length) ? floatLineE[idx] : 0;
                        long dur = 0;
                        if (te > t0) dur = te - t0;
                        if (dur > 0) {
                            if (tNext > t0 && dur > tNext - t0) dur = tNext - t0;
                        } else {
                            dur = tNext - t0;
                            long est = Math.max(1200L, (tx == null ? 4 : tx.length()) * 380L);
                            if (dur <= 0 || dur > est) dur = est;
                        }
                        dur = Math.max(600L, dur);
                        float frac = Math.max(0f, Math.min(1f, (flEstPos - t0) / (float) dur));
                        if (idx != floatLineIdx) {
                            floatLineIdx = idx;
                            floatTv.setText((tx == null || tx.length() == 0) ? "♪" : tx);
                        }
                        if (floatTv instanceof FloatLyricView) {
                            FloatLyricView fv = (FloatLyricView) floatTv;
                            if (Math.abs(fv.frac - frac) > 0.004f) { fv.frac = frac; floatTv.invalidate(); }
                        }
                    }
                }
            } catch (Exception e) {}
            floatHandler.removeCallbacks(this);
            if (floatTv != null) floatHandler.postDelayed(this, 50);
        }
    };

    private void setFloatLock(boolean locked) {
        floatLocked = locked;
        try {
            if (floatCtl != null) floatCtl.setVisibility((floatMode.equals("expand") && floatExpanded && !floatLocked) ? View.VISIBLE : View.GONE);
            if (floatLockBtn != null) floatLockBtn.setText(floatLocked ? "解锁" : "锁定");
        } catch (Exception e) {}
        evalJs("window.onFloatLock&&onFloatLock(" + (locked ? "true" : "false") + ")");
    }

    private void toggleFloatExpand() {
        try {
            if (floatLocked || !floatMode.equals("expand")) return;
            floatExpanded = !floatExpanded;
            if (floatCtl != null) floatCtl.setVisibility(floatExpanded ? View.VISIBLE : View.GONE);
            if (floatPlayBtn != null) floatPlayBtn.setText(floatPlaying ? "暂停" : "播放");
        } catch (Exception e) {}
    }

    private void openFloatSettings() {
        try {
            Intent it = new Intent(MainActivity.this, MainActivity.class);
            it.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            it.putExtra("openSettings", true);
            startActivity(it);
        } catch (Exception e) {}
    }

    private void showFloat(final String text) {
        try {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return;
            if (floatTv == null) {
                floatWm = (WindowManager) getSystemService(WINDOW_SERVICE);
                LinearLayout root = new LinearLayout(this);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setGravity(Gravity.CENTER_HORIZONTAL);
                root.setPadding(26, 12, 26, 12);
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(Color.argb(175, 8, 14, 22));
                gd.setCornerRadius(32);
                gd.setStroke(2, Color.argb(130, 102, 204, 255));
                root.setBackground(gd);
                floatBgDrawable = gd;
                floatRoot = root;

                FloatLyricView fv = new FloatLyricView();
                floatTv = fv;
                floatTv.setTextSize(floatSize);
                floatTv.setShadowLayer(2, 0, 1, Color.BLACK);
                floatTv.setGravity(Gravity.CENTER);
                fv.setColors(floatColor);
                floatTv.setAlpha(floatAlpha / 100f);
                root.addView(floatTv);

                LinearLayout ctl = new LinearLayout(this);
                ctl.setOrientation(LinearLayout.HORIZONTAL);
                ctl.setGravity(Gravity.CENTER);
                ctl.setVisibility((floatMode.equals("expand") && floatExpanded && !floatLocked) ? View.VISIBLE : View.GONE);
                String[] labels = new String[]{ "上一首", "暂停", "下一首", "设置", "锁定", "✕" };
                for (int i = 0; i < labels.length; i++) {
                    TextView b = new TextView(this);
                    b.setText(labels[i]);
                    b.setTextSize(12);
                    b.setTextColor(0xff9fdcff);
                    b.setPadding(18, 10, 18, 10);
                    final int idx = i;
                    b.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (idx == 0) evalJs("(function(){try{window.prevSong&&prevSong();}catch(e){}})()");
                            else if (idx == 1) evalJs("(function(){try{window.togglePlay&&togglePlay();}catch(e){}})()");
                            else if (idx == 2) evalJs("(function(){try{window.nextSong&&nextSong();}catch(e){}})()");
                            else if (idx == 3) openFloatSettings();
                            else if (idx == 4) setFloatLock(!floatLocked);
                            else evalJs("(function(){try{window.closeFloatFromNative&&closeFloatFromNative();}catch(e){}})()");
                        }
                    });
                    if (i == 1) floatPlayBtn = b;
                    if (i == 4) floatLockBtn = b;
                    ctl.addView(b);
                }
                floatCtl = ctl;
                root.addView(ctl);

                int typ = Build.VERSION.SDK_INT >= 26 ? 2038 : WindowManager.LayoutParams.TYPE_PHONE;
                final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                        typ, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = 220;
                root.setOnTouchListener(new View.OnTouchListener() {
                    float downX, downY; int startX, startY; long downT; boolean moved;
                    @Override public boolean onTouch(View v, MotionEvent ev) {
                        try {
                            int a = ev.getAction();
                            if (a == MotionEvent.ACTION_DOWN) {
                                downX = ev.getRawX(); downY = ev.getRawY();
                                startX = lp.x; startY = lp.y;
                                downT = System.currentTimeMillis(); moved = false;
                            } else if (a == MotionEvent.ACTION_MOVE) {
                                if (!floatLocked) {
                                    int dx = (int) (ev.getRawX() - downX), dy = (int) (ev.getRawY() - downY);
                                    if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved = true;
                                    lp.x = startX + dx; lp.y = startY + dy;
                                    try { floatWm.updateViewLayout(v, lp); } catch (Exception e) {}
                                }
                            } else if (a == MotionEvent.ACTION_UP) {
                                if (!moved) {
                                    long dt = System.currentTimeMillis() - downT;
                                    long now = System.currentTimeMillis();
                                    if (floatLocked) {
                                        if (dt >= 600) setFloatLock(false);
                                    } else if ("simple".equals(floatMode)) {
                                        if (dt >= 600) setFloatLock(true);
                                        else if (now - floatLastTap < 380) {
                                            if (floatPend != null) { floatHandler.removeCallbacks(floatPend); floatPend = null; }
                                            floatLastTap = 0;
                                            evalJs("(function(){try{window.nextSong&&nextSong();}catch(e){}})()");
                                        } else {
                                            floatLastTap = now;
                                            floatPend = new Runnable() { @Override public void run() {
                                                floatPend = null;
                                                evalJs("(function(){try{window.togglePlay&&togglePlay();}catch(e){}})()");
                                            } };
                                            floatHandler.postDelayed(floatPend, 380);
                                        }
                                    } else {
                                        if (dt >= 600) {
                                            setFloatLock(true);
                                        } else {
                                            toggleFloatExpand();
                                        }
                                    }
                                }
                            }
                        } catch (Exception e) {}
                        return true;
                    }
                });
                floatWm.addView(root, lp);
                floatLp = lp;
                floatView = root;
            }
            floatTv.setText(text == null ? "" : text);
            floatHandler.removeCallbacks(floatTicker);
            floatHandler.post(floatTicker);
        } catch (Exception e) {}
    }

    private void applyFloatConfig() {
        try {
            if (floatTv != null) {
                floatTv.setTextSize(floatSize);
                if (floatTv instanceof FloatLyricView) ((FloatLyricView) floatTv).setColors(floatColor);
                floatTv.setAlpha(floatAlpha / 100f);
            }
            if (floatRoot != null) floatRoot.setAlpha(1f);
            if (floatBgDrawable != null) {
                int ba = Math.max(0, Math.min(100, floatBgAlpha));
                int fillA = (int) (175 * ba / 100f);
                int strokeA = (int) (130 * ba / 100f);
                floatBgDrawable.setColor(Color.argb(fillA, 8, 14, 22));
                floatBgDrawable.setStroke(ba <= 0 ? 0 : 2, Color.argb(strokeA, 102, 204, 255));
            }
            if (floatCtl != null) {
                floatCtl.setAlpha(floatAlpha / 100f);
                for (int i = 0; i < floatCtl.getChildCount(); i++) {
                    try { ((TextView) floatCtl.getChildAt(i)).setTextColor(floatColor); } catch (Exception e) {}
                }
                floatCtl.setVisibility((floatMode.equals("expand") && floatExpanded && !floatLocked) ? View.VISIBLE : View.GONE);
            }
            if (floatLockBtn != null) floatLockBtn.setText(floatLocked ? "解锁" : "锁定");
            if (floatLp != null && floatWm != null && floatView != null) {
                int base = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
                floatLp.flags = base;
                try { floatWm.updateViewLayout(floatView, floatLp); } catch (Exception e) {}
            }
        } catch (Exception e) {}
    }

    private void hideFloat() {
        try {
            if (floatPend != null) { floatHandler.removeCallbacks(floatPend); floatPend = null; }
            floatHandler.removeCallbacks(floatTicker);
            if (floatWm != null && floatView != null) floatWm.removeView(floatView);
        } catch (Exception e) {}
        floatTv = null; floatRoot = null; floatCtl = null; floatPlayBtn = null; floatLockBtn = null; floatView = null;
        floatExpanded = false; floatLineIdx = -2;
    }

    private void toastOnUi(final String msg) {
        runOnUiThread(new Runnable() { @Override public void run() {
            try { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show(); } catch (Exception e) {}
        }});
    }

    private boolean isSqliteDb(File f) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] b = new byte[16];
            int n = in.read(b);
            in.close();
            if (n < 16) return false;
            byte[] h = new byte[]{ 'S','Q','L','i','t','e',' ','f','o','r','m','a','t',' ','3', 0 };
            for (int i = 0; i < 16; i++) if (b[i] != h[i]) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void installDbFile(final File tmp, long total) {
        try {
            if (total < 1000000 || !isSqliteDb(tmp)) { tmp.delete(); toastOnUi("不是有效的曲库文件"); return; }
            File cur = new File(getFilesDir(), "zv_index.db");
            File bak = new File(getFilesDir(), "zv_index.bak");
            if (bak.exists()) bak.delete();
            if (cur.exists()) cur.renameTo(bak);
            if (!tmp.renameTo(cur)) { tmp.delete(); toastOnUi("覆盖失败"); return; }
            try { if (db != null) db.close(); } catch (Exception e) {}
            openDb();
            int cnt = 0;
            try { Cursor c = db.rawQuery("SELECT COUNT(*) FROM videos", null); if (c.moveToFirst()) cnt = c.getInt(0); c.close(); } catch (Exception e) { cnt = 0; }
            if (cnt < 100) {
                try { if (db != null) db.close(); } catch (Exception e) {}
                cur.delete(); bak.renameTo(cur); openDb();
                toastOnUi("曲库里没有数据，已还原");
                return;
            }
            toastOnUi("曲库已更新：" + cnt + " 首");
            runOnUiThread(new Runnable() { @Override public void run() {
                try { if (webView != null) webView.reload(); } catch (Exception e) {}
            }});
        } catch (Exception e) {
            toastOnUi("更新失败");
        }
    }

    private void importDbFromUri(final Uri uri) {
        toastOnUi("正在读取曲库文件…");
        new Thread(new Runnable() { @Override public void run() {
            try {
                File tmp = new File(getFilesDir(), "zv_index_new.db");
                InputStream in = getContentResolver().openInputStream(uri);
                FileOutputStream out = new FileOutputStream(tmp);
                byte[] buf = new byte[1 << 16];
                int n; long total = 0;
                while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); total += n; }
                out.close(); in.close();
                installDbFile(tmp, total);
            } catch (Exception e) {
                toastOnUi("导入失败");
            }
        }}).start();
    }

    public class DbBridge {
        @JavascriptInterface
        public String query(String sql) {
            if (db == null) return "[]";
            JSONArray arr = new JSONArray();
            Cursor c = null;
            try {
                c = db.rawQuery(sql, null);
                String[] cols = c.getColumnNames();
                while (c.moveToNext()) {
                    JSONObject o = new JSONObject();
                    for (int i = 0; i < cols.length; i++) {
                        if (c.isNull(i)) o.put(cols[i], JSONObject.NULL);
                        else o.put(cols[i], c.getString(i));
                    }
                    arr.put(o);
                }
            } catch (Exception e) {
                // ignore
            } finally {
                if (c != null) c.close();
            }
            return arr.toString();
        }

        @JavascriptInterface
        public void setFloatPos(long ms, boolean playing) {
            if (ms < 0) { floatExtPos = -1; return; }
            floatExtPos = ms; floatExtPlaying = playing; floatExtTs = SystemClock.uptimeMillis();
        }

        @JavascriptInterface
        public void clearAudioCache(String bvid) {
            try { if (bvid != null) audioMetaCache.remove(bvid); } catch (Exception e) {}
        }

        @JavascriptInterface
        public void setLibs(int mask) {
            libMask = mask;
            applyLibView();
        }

        @JavascriptInterface
        public void getAudioAsync(final String bvid, final String reqId) {
            new Thread(new Runnable() { @Override public void run() {
                String res;
                try {
                    String cached = MainActivity.this.audioCacheGet(bvid);
                    if (cached != null) res = cached;
                    else {
                        res = fetchAudioMeta(bvid);
                        if (res == null) res = "{\"error\":\"fetch\"}";
                        else MainActivity.this.audioCachePut(bvid, res);
                    }
                } catch (Exception e) { res = "{\"error\":\"fetch\"}"; }
                try {
                    evalJs("window.onAudioMeta&&window.onAudioMeta(" + JSONObject.quote(reqId) + "," + JSONObject.quote(res) + ")");
                } catch (Exception e) {}
            }}).start();
        }

        @JavascriptInterface
        public String getAudio(String bvid) {
            String cached = MainActivity.this.audioCacheGet(bvid);
            if (cached != null) return cached;
            String j = fetchAudioMeta(bvid);
            if (j == null) return "{\"error\":\"fetch\"}";
            return j;
        }

        @JavascriptInterface
        public void preloadAudio(final String bvid) {
            if (bvid == null || bvid.length() == 0) return;
            if (MainActivity.this.audioCacheGet(bvid) != null) return;
            new Thread(new Runnable() { @Override public void run() {
                try { fetchAudioMeta(bvid); } catch (Exception e) {}
            }}).start();
        }

        private String fetchAudioMeta(String bvid) {
            try {
                String vj = httpGet("https://api.bilibili.com/x/web-interface/view?bvid=" + bvid, "https://www.bilibili.com/");
                JSONObject vo = new JSONObject(vj);
                JSONObject data = vo.getJSONObject("data");
                long cid = data.getLong("cid");
                String pj = httpGet("https://api.bilibili.com/x/player/playurl?bvid=" + bvid + "&cid=" + cid + "&fnval=16&fourk=1", "https://www.bilibili.com/video/" + bvid);
                JSONObject po = new JSONObject(pj);
                JSONObject pd = po.getJSONObject("data");
                JSONObject dash = pd.getJSONObject("dash");
                JSONArray audios = dash.getJSONArray("audio");
                String pick = null;
                if (qualityPref >= 2) {
                    try {
                        JSONObject flac = dash.optJSONObject("flac");
                        if (flac != null) pick = flac.optString("baseUrl", null);
                    } catch (Exception e) {}
                }
                if (pick == null) {
                    JSONObject best = null;
                    long bestBw = -1;
                    int wantId = (qualityPref == 0) ? 30232 : 30280;
                    for (int i = 0; i < audios.length(); i++) {
                        JSONObject a = audios.getJSONObject(i);
                        if (a.optInt("id") == wantId) { best = a; break; }
                        long bw = a.optLong("bandwidth");
                        if (bw > bestBw) { bestBw = bw; best = a; }
                    }
                    if (best != null) pick = best.getString("baseUrl");
                }
                if (pick == null || pick.length() == 0) return "{\"error\":\"fetch\"}";
                JSONObject out = new JSONObject();
                out.put("url", pick);
                out.put("duration", pd.optLong("timelength") / 1000);
                String res = out.toString();
                MainActivity.this.audioCachePut(bvid, res);
                return res;
            } catch (Exception e) {
                return null;
            }
        }

        @JavascriptInterface
        public void playAudio(final String url) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (mp != null) { try { mp.release(); } catch (Exception e) {} mp = null; }
                        mpEnded = false;
                        mpShouldPlay = true;
                        releaseAudioFx();
                        mp = new MediaPlayer();
                        mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
                        attachAudioFx();
                        Map<String, String> h = new HashMap<String, String>();
                        h.put("Referer", "https://www.bilibili.com/");
                        h.put("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36");
                        mp.setDataSource(MainActivity.this, Uri.parse(url), h);
                        mpPrepared = false;
                        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                            @Override public void onPrepared(final MediaPlayer m) {
                                if (pendingSeekMs > 0) { try { m.seekTo(pendingSeekMs); } catch (Exception e) {} pendingSeekMs = -1; }
                                applySpeedTo(m);
                                mpPrepared = true;
                                // 等缓冲到一定进度再开始播；最多等 2.5s 兜底
                                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                                    @Override public void run() {
                                        try { if (mp == m && mpShouldPlay && !m.isPlaying()) { m.start(); applySpeedTo(m); mpPrepared = false; } } catch (Exception e) {}
                                    }
                                }, 2500);
                            }
                        });
                        mp.setOnBufferingUpdateListener(new MediaPlayer.OnBufferingUpdateListener() {
                            @Override public void onBufferingUpdate(MediaPlayer m, int percent) {
                                try {
                                    if (percent >= 25 && mpPrepared && mpShouldPlay && m == mp && !m.isPlaying()) {
                                        m.start(); applySpeedTo(m); mpPrepared = false;
                                    }
                                } catch (Exception e) {}
                            }
                        });
                        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                            @Override public boolean onError(MediaPlayer m, int what, int extra) {
                                evalJs("(function(){try{window.onNativeAudioError&&onNativeAudioError(" + what + "," + extra + ");}catch(e){}})()");
                                return true;
                            }
                        });
                        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                            @Override public void onCompletion(MediaPlayer m) {
                                mpEnded = true;
                                evalJs("(function(){try{window.onNativeAudioEnded&&onNativeAudioEnded();}catch(e){}})()");
                            }
                        });
                        mp.prepareAsync();
                    } catch (Exception e) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void pauseAudio() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    mpShouldPlay = false;
                    try { if (mp != null && mp.isPlaying()) mp.pause(); } catch (Exception e) {}
                }
            });
        }

        @JavascriptInterface
        public void resumeAudio() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    mpShouldPlay = true;
                    try { if (mp != null && !mp.isPlaying()) mp.start(); } catch (Exception e) {}
                }
            });
        }

        @JavascriptInterface
        public void seekAudio(final int ms) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        if (mp == null) return;
                        int d = 0;
                        try { d = mp.getDuration(); } catch (Exception e) {}
                        if (d > 0) { mp.seekTo(ms); } else { pendingSeekMs = ms; }
                    } catch (Exception e) {}
                }
            });
        }

        @JavascriptInterface
        public String audioInfo() {
            try {
                if (mp == null) return "{\"playing\":false,\"pos\":0,\"dur\":0}";
                boolean pl = false;
                int pos = 0, dur = 0;
                try { pl = mp.isPlaying(); } catch (Exception e) {}
                try { pos = mp.getCurrentPosition(); } catch (Exception e) {}
                try { dur = mp.getDuration(); } catch (Exception e) {}
                JSONObject o = new JSONObject();
                o.put("playing", pl);
                o.put("pos", pos);
                o.put("dur", dur > 0 ? dur : 0);
                o.put("ended", mpEnded);
                return o.toString();
            } catch (Exception e) {
                return "{\"playing\":false,\"pos\":0,\"dur\":0}";
            }
        }

        @JavascriptInterface
        public void setCookie(String c) { cookieHeader = c == null ? "" : c; }

        @JavascriptInterface
        private String videoUrlProbe(String url, int timeoutMs) {
            if (url == null || url.length() == 0) return "EMPTY";
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(timeoutMs);
                c.setReadTimeout(timeoutMs);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36");
                c.setRequestProperty("Referer", "https://www.bilibili.com/");
                c.setRequestProperty("Range", "bytes=0-0");
                if (cookieHeader != null && cookieHeader.length() > 0 && url.indexOf("bilibili.com") >= 0) c.setRequestProperty("Cookie", cookieHeader);
                int code = c.getResponseCode();
                if (code == 200 || code == 206) {
                    InputStream in = c.getInputStream();
                    byte[] b = new byte[1];
                    int n = in.read(b);
                    in.close();
                    return n >= 0 ? String.valueOf(code) : "EMPTY";
                }
                return String.valueOf(code);
            } catch (Exception e) {
                String m = e.getClass().getSimpleName();
                return "ERR:" + (m == null ? "?" : m);
            } finally {
                try { if (c != null) c.disconnect(); } catch (Exception ignore) {}
            }
        }

        private boolean videoUrlPlayable(String url, int timeoutMs) {
            String st = videoUrlProbe(url, timeoutMs);
            return "200".equals(st) || "206".equals(st);
        }

        private void collectVideoCandidates(JSONObject o, java.util.List<String> cands) {
            if (o == null) return;
            String u = o.optString("baseUrl", o.optString("base_url", o.optString("url", "")));
            if (u.length() > 0) cands.add(u);
            JSONArray bk = o.optJSONArray("backup_url");
            if (bk == null) bk = o.optJSONArray("backupUrl");
            if (bk != null) for (int i = 0; i < bk.length(); i++) { String bu = bk.optString(i, ""); if (bu.length() > 0) cands.add(bu); }
        }

        @JavascriptInterface
        public String getVideo(String bvid) {
            StringBuilder tried = new StringBuilder();
            try {
                String vj = httpGet("https://api.bilibili.com/x/web-interface/view?bvid=" + bvid, "https://www.bilibili.com/");
                long cid = new JSONObject(vj).getJSONObject("data").getLong("cid");
                String referer = "https://www.bilibili.com/video/" + bvid;
                // 1) html5 durl 按 qn 从高到低降级重试：80 -> 64 -> 32 -> 16
                int[] qns = new int[]{80, 64, 32, 16};
                for (int qi = 0; qi < qns.length; qi++) {
                    int qn = qns[qi];
                    try {
                        String pj = httpGet("https://api.bilibili.com/x/player/playurl?bvid=" + bvid + "&cid=" + cid + "&fnval=0&qn=" + qn + "&platform=html5", referer);
                        JSONObject d = new JSONObject(pj).optJSONObject("data");
                        JSONArray du = d == null ? null : d.optJSONArray("durl");
                        if (du == null || du.length() == 0) {
                            tried.append("qn").append(qn).append(":no_durl;");
                            continue;
                        }
                        JSONObject first = du.optJSONObject(0);
                        java.util.List<String> cands = new java.util.ArrayList<String>();
                        if (first != null) {
                            String u0 = first.optString("url", "");
                            if (u0.length() > 0) cands.add(u0);
                            JSONArray bk = first.optJSONArray("backup_url");
                            if (bk != null) for (int i = 0; i < bk.length(); i++) { String bu = bk.optString(i, ""); if (bu.length() > 0) cands.add(bu); }
                        }
                        for (int i = 0; i < cands.size(); i++) {
                            String u = cands.get(i);
                            String st = videoUrlProbe(u, 2400);
                            if ("200".equals(st) || "206".equals(st)) {
                                JSONObject out = new JSONObject();
                                out.put("url", u);
                                out.put("duration", d.optLong("timelength") / 1000);
                                out.put("quality", d.optInt("quality", qn));
                                out.put("qn", qn);
                                out.put("dash", false);
                                out.put("tried", tried.toString() + "qn" + qn + ":" + st);
                                return out.toString();
                            }
                            tried.append("qn").append(qn).append(i == 0 ? "" : "b").append(":").append(st).append(";");
                        }
                    } catch (Exception e) {
                        tried.append("qn").append(qn).append(":ERR;");
                    }
                }
                // 2) durl 全部失败：最后才试 DASH 视频流（fMP4，WebView 可能不支持；仅兜底）
                try {
                    String pj2 = httpGet("https://api.bilibili.com/x/player/playurl?bvid=" + bvid + "&cid=" + cid + "&fnval=16&fourk=1&qn=80", referer);
                    JSONObject d2 = new JSONObject(pj2).getJSONObject("data");
                    JSONObject dash = d2.optJSONObject("dash");
                    JSONArray vids = dash == null ? null : dash.optJSONArray("video");
                    if (vids != null && vids.length() > 0) {
                        java.util.List<JSONObject> list = new java.util.ArrayList<JSONObject>();
                        for (int i = 0; i < vids.length(); i++) { JSONObject o = vids.optJSONObject(i); if (o != null) list.add(o); }
                        java.util.Collections.sort(list, new java.util.Comparator<JSONObject>() {
                            public int compare(JSONObject a, JSONObject b) {
                                int ca = a.optInt("codecid", 0) == 7 ? 1 : 0;
                                int cb = b.optInt("codecid", 0) == 7 ? 1 : 0;
                                if (ca != cb) return cb - ca;
                                return Long.compare(b.optLong("bandwidth", 0), a.optLong("bandwidth", 0));
                            }
                        });
                        for (int i = 0; i < list.size() && i < 4; i++) {
                            JSONObject v = list.get(i);
                            java.util.List<String> cands = new java.util.ArrayList<String>();
                            collectVideoCandidates(v, cands);
                            for (int k = 0; k < cands.size(); k++) {
                                String st = videoUrlProbe(cands.get(k), 2800);
                                if ("200".equals(st) || "206".equals(st)) {
                                    JSONObject out = new JSONObject();
                                    out.put("url", cands.get(k));
                                    out.put("duration", d2.optLong("timelength") / 1000);
                                    out.put("quality", v.optInt("id", d2.optInt("quality", 0)));
                                    out.put("dash", true);
                                    out.put("tried", tried.toString() + "dash:" + st);
                                    return out.toString();
                                }
                                tried.append("dash").append(i).append(":").append(st).append(";");
                            }
                        }
                    } else {
                        tried.append("dash:no_video;");
                    }
                } catch (Exception e) {
                    tried.append("dash:ERR;");
                }
                JSONObject err = new JSONObject();
                err.put("error", "这个视频取不到流");
                err.put("tried", tried.toString());
                return err.toString();
            } catch (Exception e) {
                try {
                    JSONObject err = new JSONObject();
                    err.put("error", "这个视频取不到流");
                    err.put("tried", tried.toString() + "view:ERR");
                    return err.toString();
                } catch (Exception ignore) { return ""; }
            }
        }

        @JavascriptInterface
        public void setQuality(int q) { qualityPref = q; }

        @JavascriptInterface
        public void setSpeed(final float sp) {
            speedPref = sp <= 0 ? 1f : sp;
            runOnUiThread(new Runnable() { @Override public void run() {
                try { applySpeedTo(mp); } catch (Exception e) {}
            }});
        }

        @JavascriptInterface
        public String qrGenerate() {
            try {
                String r = httpGet("https://passport.bilibili.com/x/passport-login/web/qrcode/generate", "https://passport.bilibili.com/");
                JSONObject d = new JSONObject(r).getJSONObject("data");
                JSONObject o = new JSONObject();
                o.put("url", d.optString("url", ""));
                o.put("key", d.optString("qrcode_key", ""));
                return o.toString();
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public String qrPoll(String key) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=" + URLEncoder.encode(key, "UTF-8")).openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(12000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36");
                c.setRequestProperty("Referer", "https://passport.bilibili.com/");
                int status = c.getResponseCode();
                StringBuilder body = new StringBuilder();
                try {
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), "UTF-8"));
                    String ln;
                    while ((ln = br.readLine()) != null) body.append(ln);
                    br.close();
                } catch (Exception e) {}
                JSONObject res = new JSONObject();
                int code = -1;
                try {
                    code = new JSONObject(body.toString()).optJSONObject("data").optInt("code", -1);
                } catch (Exception e) {}
                res.put("code", code);
                if (code == 0) {
                    StringBuilder all = new StringBuilder();
                    java.util.Map<String, java.util.List<String>> hdr = c.getHeaderFields();
                    for (java.util.Map.Entry<String, java.util.List<String>> en : hdr.entrySet()) {
                        if (en.getKey() != null && en.getKey().equalsIgnoreCase("Set-Cookie") && en.getValue() != null) {
                            for (String v : en.getValue()) all.append(v).append("; ");
                        }
                    }
                    java.util.regex.Matcher cm = Pattern.compile("(SESSDATA|bili_jct|DedeUserID|DedeUserID__ckMd5|sid)=([^;,\\s]+)").matcher(all.toString());
                    StringBuilder ck = new StringBuilder();
                    java.util.HashSet<String> seen = new java.util.HashSet<String>();
                    while (cm.find()) {
                        if (seen.contains(cm.group(1))) continue;
                        seen.add(cm.group(1));
                        if (ck.length() > 0) ck.append("; ");
                        ck.append(cm.group(1)).append("=").append(cm.group(2));
                    }
                    res.put("cookie", ck.toString());
                }
                return res.toString();
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public String searchNetease(String kw) {
            try {
                String qt = URLEncoder.encode(kw == null ? "" : kw, "UTF-8");
                String sr = httpGet("https://music.163.com/api/cloudsearch/pc?s=" + qt + "&type=1&limit=6&offset=0", "https://music.163.com/");
                JSONObject so = new JSONObject(sr);
                JSONArray songs = so.optJSONObject("result").optJSONArray("songs");
                JSONArray out = new JSONArray();
                if (songs != null) {
                    for (int i = 0; i < songs.length(); i++) {
                        JSONObject s = songs.getJSONObject(i);
                        JSONObject o = new JSONObject();
                        o.put("id", s.optLong("id"));
                        o.put("name", s.optString("name", ""));
                        String art = "";
                        try {
                            JSONArray arr = s.optJSONArray("ar");
                            if (arr == null) arr = s.optJSONArray("artists");
                            if (arr != null && arr.length() > 0) art = arr.getJSONObject(0).optString("name", "");
                        } catch (Exception e) {}
                        o.put("artist", art);
                        out.put(o);
                    }
                }
                return out.toString();
            } catch (Exception e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public String neteaseLyric(long id) {
            try {
                String lr = lyricHttpGet("https://music.163.com/api/song/lyric?id=" + id + "&lv=1&kv=1&tv=-1", "https://music.163.com/", 2200);
                JSONObject lo = new JSONObject(lr);
                String lrc = lo.optJSONObject("lrc").optString("lyric", "");
                if (lrc.length() == 0) return "[]";
                JSONArray lines = new JSONArray();
                Pattern pat = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\](.*)");
                String[] arr = lrc.split("\n");
                for (String line : arr) {
                    Matcher m = pat.matcher(line);
                    if (m.find()) {
                        String mm = m.group(1), ss = m.group(2), ms = m.group(3), tx = m.group(4);
                        long t = Long.parseLong(mm) * 60000 + Long.parseLong(ss) * 1000;
                        if (ms != null) t += Long.parseLong(ms.length() == 1 ? ms + "00" : (ms.length() == 2 ? ms + "0" : ms));
                        JSONArray ln = new JSONArray();
                        ln.put(t); ln.put(0); ln.put(tx.trim());
                        lines.put(ln);
                    }
                }
                for (int i = 0; i < lines.length(); i++) {
                    if (i + 1 < lines.length()) lines.getJSONArray(i).put(1, lines.getJSONArray(i + 1).optLong(0));
                }
                return lines.toString();
            } catch (Exception e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public void setLandscape(final boolean land) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    } catch (Exception e) {}
                    // 横竖屏切换后 WebView 尺寸会变，通知前端重算 PV/圆盘布局
                    android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
                    int[] delays = new int[]{120, 350, 700, 1100};
                    for (int i = 0; i < delays.length; i++) {
                        final int dd = delays[i];
                        h.postDelayed(new Runnable() {
                            public void run() { evalJs("window.onViewportChanged&&onViewportChanged()"); }
                        }, dd);
                    }
                }
            });
        }

        @JavascriptInterface
        public void setNowTitle(String t) {
            nowTitle = t == null ? "" : t;
            nowProg = -1;
            floatLineIdx = -2;
            try { showNowPlaying(nowTitle); } catch (Exception e) {}
        }

        @JavascriptInterface
        public void setNowSub(String s) {
            nowSub = s == null ? "" : s;
            try { showNowPlaying(nowTitle); } catch (Exception e) {}
        }

        @JavascriptInterface
        public void setNowProgress(int permille) {
            int p = permille < 0 ? 0 : (permille > 1000 ? 1000 : permille);
            if (p == nowProg) return;
            nowProg = p;
            try { showNowPlaying(nowTitle); } catch (Exception e) {}
        }

        @JavascriptInterface
        public String getLyric(String bvid, String title, String singers) {
            JSONArray out = new JSONArray();
            try {
                String vj = httpGet("https://api.bilibili.com/x/web-interface/view?bvid=" + bvid, "https://www.bilibili.com/");
                long cid = new JSONObject(vj).getJSONObject("data").getLong("cid");
                TreeMap<String, String> pm = new TreeMap<String, String>();
                pm.put("bvid", bvid);
                pm.put("cid", String.valueOf(cid));
                String q = wbiQuery(pm);
                String pj = httpGet("https://api.bilibili.com/x/player/wbi/v2?" + q, "https://www.bilibili.com/video/" + bvid);
                JSONObject po = new JSONObject(pj);
                JSONArray subs = po.optJSONObject("data").optJSONObject("subtitle").optJSONArray("subtitles");
                if (subs != null) {
                    for (int i = 0; i < subs.length(); i++) {
                        JSONObject sub = subs.getJSONObject(i);
                        String slan = sub.optString("lan", "").toLowerCase();
                        if (slan.length() > 0 && slan.indexOf("zh") < 0) continue;   // 只要中文/中文AI字幕
                        String surl = sub.optString("subtitle_url", "");
                        if (surl == null || surl.length() == 0) continue;
                        if (surl.startsWith("//")) surl = "https:" + surl;
                        String sj = httpGet(surl, "https://www.bilibili.com/");
                        JSONArray body = new JSONObject(sj).optJSONArray("body");
                        if (body == null || body.length() == 0) continue;
                        JSONArray lines = new JSONArray();
                        boolean badScript = false;
                        for (int k = 0; k < body.length(); k++) {
                            JSONObject b = body.getJSONObject(k);
                            String content = b.optString("content", "");
                            for (int ci = 0; ci < content.length() && ci < 80; ci++) {
                                char ch = content.charAt(ci);
                                if ((ch >= 0x0F00 && ch <= 0x0FFF) || (ch >= 0x0900 && ch <= 0x097F)) { badScript = true; break; }
                            }
                            if (badScript) break;
                            JSONArray ln = new JSONArray();
                            ln.put(Math.round(b.optDouble("from", 0) * 1000));
                            ln.put(Math.round(b.optDouble("to", 0) * 1000));
                            ln.put(content);
                            lines.put(ln);
                        }
                        if (badScript || lines.length() == 0) continue;
                        JSONObject src = new JSONObject();
                        String lan = sub.optString("lan", "");
                        src.put("name", lan.startsWith("ai") ? "B站 AI 字幕" : "B站 字幕");
                        src.put("kind", "行级");
                        src.put("lines", lines);
                        out.put(src);
                    }
                }
            } catch (Exception e) {
            }
            try {
                JSONArray neSrc = buildNeteaseAmllSources(bvid, title, singers);
                for (int i = 0; i < neSrc.length(); i++) out.put(neSrc.get(i));
            } catch (Exception e) {
            }
            try {
                String _tags2 = "";
                try {
                    Cursor tc2 = db.rawQuery("SELECT tags FROM videos WHERE bvid=?", new String[]{bvid});
                    if (tc2 != null) { if (tc2.moveToFirst()) _tags2 = tc2.getString(0); tc2.close(); }
                } catch (Exception e) {}
                java.util.List<String> cands2 = kwCandidates(title, singers, _tags2);
                java.util.List<String> sgs2 = new java.util.ArrayList<String>();
                if (singers != null) for (String x : singers.split(",")) { String y = x.trim(); if (y.length() > 0) sgs2.add(y); }
                java.util.ArrayList<String> nts2 = new java.util.ArrayList<String>();
                for (int i = 0; i < cands2.size(); i++) { String z = normName(cands2.get(i)); if (z.length() > 0) nts2.add(z); }
                String bestLrc = "";
                int bestSc = -1;
                for (int q = 0; q < cands2.size() && q < 2; q++) {
                    String url = "https://lrclib.net/api/search?track_name=" + URLEncoder.encode(cands2.get(q), "UTF-8");
                    String lj = httpGetUA(url, "https://lrclib.net/");
                    JSONArray arr = new JSONArray(lj);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject it = arr.optJSONObject(i);
                        if (it == null) continue;
                        String sy = it.optString("syncedLyrics", "");
                        if (sy == null || sy.length() < 10) continue;
                        String nn = normName(it.optString("trackName", ""));
                        int sc = 0;
                        for (int c = 0; c < nts2.size(); c++) {
                            String nt = nts2.get(c);
                            int v = 0;
                            if (nn.equals(nt)) v = 120;
                            else if (nt.length() >= 2 && nn.length() >= 2 && (nn.contains(nt) || nt.contains(nn))) v = 70;
                            else v = prefixScore(nn, nt);
                            if (v > sc) sc = v;
                        }
                        if (sc <= 0) continue;
                        String an = it.optString("artistName", "") + " " + it.optString("albumName", "");
                        for (int b = 0; b < sgs2.size(); b++) {
                            String sn = sgs2.get(b);
                            if (sn.length() > 0 && an.contains(sn)) { sc += 50; break; }
                        }
                        if (sc > bestSc) { bestSc = sc; bestLrc = sy; }
                    }
                }
                if (bestSc >= 60 && bestLrc.length() > 0 && bestLrc.indexOf("纯音乐") < 0) {
                    JSONArray lines = new JSONArray();
                    Pattern pat = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\](.*)");
                    String[] arr = bestLrc.split("\\n");
                    for (String line : arr) {
                        Matcher m = pat.matcher(line);
                        if (m.find()) {
                            String mm = m.group(1), ss = m.group(2), ms = m.group(3), tx = m.group(4);
                            long t = Long.parseLong(mm) * 60000 + Long.parseLong(ss) * 1000;
                            if (ms != null) t += Long.parseLong(ms.length() == 1 ? ms + "00" : (ms.length() == 2 ? ms + "0" : ms));
                            JSONArray ln = new JSONArray();
                            ln.put(t);
                            ln.put(0);
                            ln.put(tx.trim());
                            lines.put(ln);
                        }
                    }
                    for (int i = 0; i < lines.length(); i++) {
                        if (i + 1 < lines.length()) lines.getJSONArray(i).put(1, lines.getJSONArray(i + 1).optLong(0));
                    }
                    if (lines.length() > 0) {
                        JSONObject src = new JSONObject();
                        src.put("name", "LRCLIB 歌词");
                        src.put("kind", "行级");
                        src.put("lines", lines);
                        out.put(src);
                    }
                }
            } catch (Exception e) {
            }
            return out.toString();
        }

        @JavascriptInterface
        public void playLocal(final String name) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        if (mp != null) { try { mp.release(); } catch (Exception e) {} mp = null; }
                        mpEnded = false;
                        releaseAudioFx();
                        mp = new MediaPlayer();
                        mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
                        attachAudioFx();
                        File f = new File(new File(getExternalFilesDir(null), "music"), name);
                        mp.setDataSource(f.getAbsolutePath());
                        mpShouldPlay = true;
                        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                            @Override public void onCompletion(MediaPlayer m) {
                                mpEnded = true;
                                evalJs("(function(){try{window.onNativeAudioEnded&&onNativeAudioEnded();}catch(e){}})()");
                            }
                        });
                        mp.prepare();
                        mp.start();
                    } catch (Exception e) {
                    }
                }
            });
        }

        @JavascriptInterface
        public String getLatestWeekly() {
            try {
                JSONObject d = new JSONObject(httpGet("https://www.evocalrank.com/data/info/latest.json", "https://www.evocalrank.com/"));
                JSONArray items = new JSONArray();
                addWeekly(items, d.optJSONArray("main_rank"));
                addWeekly(items, d.optJSONArray("second_rank"));
                JSONObject out = new JSONObject();
                out.put("i", d.optInt("ranknum"));
                out.put("d", d.optString("pubdate"));
                out.put("s", items);
                return out.toString();
            } catch (Exception e) {
                return "";
            }
        }

        private void addWeekly(JSONArray out, JSONArray arr) {
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                try {
                    JSONObject it = arr.getJSONObject(i);
                    String av = it.optString("avid", "");
                    long aid = Long.parseLong(av.replace("av", "").trim());
                    JSONArray row = new JSONArray();
                    row.put(it.optInt("rank"));
                    row.put(it.optString("title", ""));
                    row.put(av2bv(aid));
                    row.put(it.optLong("point"));
                    row.put(it.optLong("play"));
                    out.put(row);
                } catch (Exception e) {}
            }
        }

        private String av2bv(long aid) {
            long x = ( (1L << 51) | aid) ^ 23442827791579L;
            String alpha = "FcwAPNKTMug3GV5Lj7EJnHpWsx4tb8haYeviqBz6rkCy12mUSDQX9RdoZf";
            int[] enc = {8, 7, 0, 5, 1, 3, 2, 4, 6};
            char[] b = new char[9];
            for (int i = 0; i < 9; i++) { b[enc[i]] = alpha.charAt((int)(x % 58)); x /= 58; }
            return "BV1" + new String(b);
        }

        @JavascriptInterface
        public String listDownloads() {
            JSONArray arr = new JSONArray();
            try {
                File dir = new File(getExternalFilesDir(null), "music");
                if (dir.exists()) {
                    File[] fs = dir.listFiles();
                    if (fs != null) {
                        for (File f : fs) {
                            if (f.isFile()) {
                                JSONObject o = new JSONObject();
                                o.put("name", f.getName());
                                o.put("size", f.length());
                                arr.put(o);
                            }
                        }
                    }
                }
            } catch (Exception e) {}
            return arr.toString();
        }

        @JavascriptInterface
        public String downloadState() {
            try {
                JSONObject o = new JSONObject();
                o.put("name", dlName);
                o.put("state", dlState);
                o.put("cur", dlCur);
                o.put("total", dlTotal);
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public boolean deleteDownload(String name) {
            try {
                File f = new File(new File(getExternalFilesDir(null), "music"), name);
                return f.exists() && f.delete();
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void downloadAudio(final String url, final String name) {
            try {
                JSONArray arr = new JSONArray();
                JSONObject o = new JSONObject();
                o.put("url", url); o.put("name", name);
                arr.put(o);
                enqueueTasks(arr, true);
                dlState = "downloading";
            } catch (Exception e) {}
        }

        @JavascriptInterface
        public void requestLyric(final String bvid, final String title, final String singers, final String reqId) {
            lyricExec.execute(new Runnable() {
                @Override public void run() {
                    JSONArray out = null;
                    try { out = computeLyricSourcesFast(bvid, title, singers); } catch (Exception e) { out = new JSONArray(); }
                    final String js = "window.onLyricResult&&window.onLyricResult(" + JSONObject.quote(reqId) + "," +
                            JSONObject.quote(bvid) + "," + JSONObject.quote(out.toString()) + ")";
                    evalJs(js);
                }
            });
        }

        @JavascriptInterface
        public void setNowCover(String url) { setNowCoverInternal(url); }

        @JavascriptInterface
        public String cacheCover(String url) { return cacheCoverSync(url); }

        @JavascriptInterface
        public String eqState() { return eqStateJson(); }

        @JavascriptInterface
        public String setEqEnabled(boolean on) {
            eqOn = on;
            getSharedPreferences("zvfx", 0).edit().putBoolean("eqOn", on).apply();
            try { if (eq != null) eq.setEnabled(on); } catch (Throwable ignore) {}
            try { if (bassBoost != null) bassBoost.setEnabled(on && eqBass > 0); } catch (Throwable ignore) {}
            return eqStateJson();
        }

        @JavascriptInterface
        public String setEqPreset(int preset) {
            eqPreset = preset < 0 ? 0 : preset;
            getSharedPreferences("zvfx", 0).edit().putInt("eqPreset", eqPreset).apply();
            try { if (eq != null && eqPreset > 0) eq.usePreset((short) (eqPreset - 1)); } catch (Throwable ignore) {}
            return eqStateJson();
        }

        @JavascriptInterface
        public String setEqBand(int idx, int gainMb) {
            try {
                if (eq != null) {
                    short[] r = eq.getBandLevelRange();
                    if (gainMb < r[0]) gainMb = r[0];
                    if (gainMb > r[1]) gainMb = r[1];
                    eq.setBandLevel((short) idx, (short) gainMb);
                }
                if (eqBands != null && idx >= 0 && idx < eqBands.length) eqBands[idx] = (short) gainMb;
                StringBuilder sb = new StringBuilder();
                if (eqBands != null) for (int i = 0; i < eqBands.length; i++) { if (i > 0) sb.append(','); sb.append(eqBands[i]); }
                getSharedPreferences("zvfx", 0).edit().putString("eqBands", sb.toString()).putInt("eqPreset", 0).apply();
                eqPreset = 0;
            } catch (Throwable ignore) {}
            return eqStateJson();
        }

        @JavascriptInterface
        public String setEqBass(int strength) {
            if (strength < 0) strength = 0; if (strength > 1000) strength = 1000;
            eqBass = (short) strength;
            getSharedPreferences("zvfx", 0).edit().putInt("eqBass", strength).apply();
            try { if (bassBoost != null) { bassBoost.setStrength(eqBass); bassBoost.setEnabled(eqOn && eqBass > 0); } } catch (Throwable ignore) {}
            return eqStateJson();
        }

        @JavascriptInterface
        public String downloadBatch(String json) {
            try { enqueueTasks(new JSONArray(json), true); } catch (Exception e) {}
            return dlBatchStateJson();
        }

        @JavascriptInterface
        public String downloadBatchState() { return dlBatchStateJson(); }

        @JavascriptInterface
        public void downloadBatchRetry() {
            synchronized (dlLock) {
                for (int i = 0; i < dlTasks.size(); i++) {
                    DlTask t = dlTasks.get(i);
                    if ("error".equals(t.state)) { t.state = "queued"; t.attempts = 0; }
                }
                if (!dlRunning) {
                    boolean any = false;
                    for (int i = 0; i < dlTasks.size(); i++) if ("queued".equals(dlTasks.get(i).state)) any = true;
                    if (any) {
                        dlRunning = true;
                        new Thread(new Runnable() { @Override public void run() { dlWorker(); } }).start();
                    }
                }
            }
        }

        @JavascriptInterface
        public void shareText(final String text) {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    Intent it = new Intent(Intent.ACTION_SEND);
                    it.setType("text/plain");
                    it.putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(it, "分享"));
                } catch (Exception e) {
                }
            }});
        }

        @JavascriptInterface
        public void copyText(final String text) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("zvmusic", text == null ? "" : text));
            } catch (Exception e) {
            }
        }

        private String biliUid() {
            try {
                for (String p : (cookieHeader == null ? "" : cookieHeader).split(";")) {
                    String t = p.trim();
                    if (t.startsWith("DedeUserID=")) return t.substring(11).trim();
                }
            } catch (Exception e) {}
            return "";
        }

        @JavascriptInterface
        public String biliNav() {
            try {
                String j = httpGet("https://api.bilibili.com/x/web-interface/nav", "https://www.bilibili.com/");
                JSONObject o = new JSONObject(j);
                JSONObject d = o.optJSONObject("data");
                JSONObject r = new JSONObject();
                if (d != null && d.optInt("isLogin") == 1) {
                    r.put("uname", d.optString("uname"));
                    r.put("mid", d.optLong("mid"));
                }
                return r.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public void clearCache() {
            runOnUiThread(new Runnable() { @Override public void run() {
                try { if (webView != null) webView.clearCache(true); } catch (Exception e) {}
                toastOnUi("缓存已清除");
            }});
        }

        @JavascriptInterface
        public String biliFavFolders() {
            try {
                String mid = biliUid();
                if (mid.length() == 0) return "[]";
                String j = httpGet("https://api.bilibili.com/x/v3/fav/folder/created/list-all?up_mid=" + mid, "https://www.bilibili.com/");
                JSONObject o = new JSONObject(j);
                JSONArray out = new JSONArray();
                JSONObject data = o.optJSONObject("data");
                if (data != null) {
                    JSONArray list = data.optJSONArray("list");
                    if (list != null) for (int i = 0; i < list.length(); i++) {
                        JSONObject f = list.getJSONObject(i);
                        JSONObject r = new JSONObject();
                        r.put("id", f.optLong("id"));
                        r.put("title", f.optString("title"));
                        r.put("count", f.optInt("media_count"));
                        out.put(r);
                    }
                }
                return out.toString();
            } catch (Exception e) { return "[]"; }
        }

        @JavascriptInterface
        public String biliFavItems(String mid, int pn) {
            JSONObject res = new JSONObject();
            try {
                String j = httpGet("https://api.bilibili.com/x/v3/fav/resource/list?media_id=" + mid + "&pn=" + pn + "&ps=20&platform=web", "https://www.bilibili.com/");
                JSONObject o = new JSONObject(j);
                JSONObject data = o.optJSONObject("data");
                JSONArray arr = new JSONArray();
                boolean more = false;
                if (data != null) {
                    more = data.optBoolean("has_more", false) || data.optInt("has_more", 0) == 1;
                    JSONArray medias = data.optJSONArray("medias");
                    if (medias != null) for (int i = 0; i < medias.length(); i++) {
                        JSONObject m = medias.getJSONObject(i);
                        if (m.optInt("type") != 2) continue;
                        String bv = m.optString("bvid");
                        if (bv.length() == 0) continue;
                        JSONObject r = new JSONObject();
                        r.put("bvid", bv);
                        r.put("title", m.optString("title"));
                        r.put("cover", m.optString("cover"));
                        r.put("duration", m.optInt("duration"));
                        JSONObject up = m.optJSONObject("upper");
                        r.put("up_name", up == null ? "" : up.optString("name"));
                        r.put("up_mid", up == null ? 0 : up.optLong("mid"));
                        JSONObject ci = m.optJSONObject("cnt_info");
                        r.put("play", ci == null ? 0 : ci.optInt("play"));
                        arr.put(r);
                    }
                }
                res.put("has_more", more);
                res.put("items", arr);
            } catch (Exception e) {
                return "{\"has_more\":false,\"items\":[]}";
            }
            return res.toString();
        }

        @JavascriptInterface
        public String biliSearch(String kw) {
            try {
                String q = URLEncoder.encode(kw == null ? "" : kw, "UTF-8");
                String j = httpGet("https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword=" + q + "&page=1", "https://search.bilibili.com/");
                JSONObject o = new JSONObject(j);
                JSONObject data = o.optJSONObject("data");
                JSONArray out = new JSONArray();
                if (data != null) {
                    JSONArray res = data.optJSONArray("result");
                    if (res != null) for (int i = 0; i < res.length() && i < 15; i++) {
                        JSONObject r0 = res.getJSONObject(i);
                        String bv = r0.optString("bvid");
                        if (bv.length() == 0) continue;
                        JSONObject r = new JSONObject();
                        r.put("bvid", bv);
                        String t = r0.optString("title");
                        t = t.replaceAll("<[^>]+>", "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
                        r.put("title", t);
                        r.put("up_name", r0.optString("author"));
                        r.put("typename", r0.optString("typename"));
                        r.put("play", r0.optInt("play"));
                        String pic = r0.optString("pic");
                        if (pic.startsWith("//")) pic = "https:" + pic;
                        r.put("cover", pic);
                        r.put("duration", parseDur(r0.optString("duration")));
                        out.put(r);
                    }
                }
                return out.toString();
            } catch (Exception e) { return "[]"; }
        }

        @JavascriptInterface
        public String biliSearchPage(String kw, int page, String order) {
            try {
                TreeMap<String,String> pm = new TreeMap<String,String>();
                pm.put("search_type", "video");
                pm.put("keyword", kw == null ? "" : kw);
                pm.put("page", String.valueOf(Math.max(1, page)));
                pm.put("page_size", "30");
                pm.put("order", (order == null || order.length() == 0) ? "pubdate" : order);
                String q = wbiFastQuery(pm);
                String url = "https://api.bilibili.com/x/web-interface/search/type?" + (q.length() > 0 ? q :
                        ("search_type=video&keyword=" + URLEncoder.encode(kw == null ? "" : kw, "UTF-8") + "&page=" + page + "&order=pubdate"));
                String j = lyricHttpGet(url, "https://search.bilibili.com/", 5000);
                if (j == null || j.length() == 0) return "[]";
                JSONObject o = new JSONObject(j);
                JSONObject data = o.optJSONObject("data");
                JSONArray res = data == null ? null : data.optJSONArray("result");
                JSONArray out = new JSONArray();
                if (res != null) for (int i = 0; i < res.length(); i++) {
                    JSONObject r0 = res.getJSONObject(i);
                    String bv = r0.optString("bvid", "");
                    if (bv.length() == 0) continue;
                    JSONObject r = new JSONObject();
                    r.put("bvid", bv);
                    String t = r0.optString("title", "").replaceAll("<[^>]+>", "");
                    t = t.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
                    r.put("title", t);
                    r.put("up_name", r0.optString("author", ""));
                    r.put("up_mid", r0.optLong("mid", 0));
                    r.put("play", r0.optLong("play", 0));
                    r.put("pubdate", r0.optLong("pubdate", 0));
                    r.put("duration", parseDur(r0.optString("duration", "")));
                    String pic = r0.optString("pic", "");
                    if (pic.startsWith("//")) pic = "https:" + pic;
                    r.put("cover", pic);
                    r.put("tag", r0.optString("tag", ""));
                    out.put(r);
                }
                return out.toString();
            } catch (Exception e) { return "[]"; }
        }

        @JavascriptInterface
        public String fetchJson(String url, String referer) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Safari/537.36");
                if (referer != null && referer.length() > 0) c.setRequestProperty("Referer", referer);
                InputStream in = c.getInputStream();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                return bo.toString("UTF-8");
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public String fetchText(String url) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "zvmusic");
                InputStream in = c.getInputStream();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                return bo.toString("UTF-8");
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void pickDbFile() {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                    pick.addCategory(Intent.CATEGORY_OPENABLE);
                    pick.setType("*/*");
                    startActivityForResult(Intent.createChooser(pick, "选择曲库文件 zv_index.db"), REQUEST_DB_PICK);
                } catch (Exception e) {
                    toastOnUi("打不开文件选择器");
                }
            }});
        }

        @JavascriptInterface
        public boolean applyDelta(String json) {
            try {
                JSONObject o = new JSONObject(json);
                JSONArray arr = o.optJSONArray("rows");
                if (arr == null || arr.length() == 0) return false;
                if (db == null) return false;
                db.beginTransaction();
                try {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject r = arr.getJSONObject(i);
                        String bv = r.optString("bvid", "");
                        if (bv.length() == 0) continue;
                        ContentValues cv = new ContentValues();
                        cv.put("bvid", bv);
                        cv.put("title", r.optString("title", ""));
                        cv.put("up_name", r.optString("up_name", ""));
                        cv.put("up_mid", r.optLong("up_mid"));
                        cv.put("pubdate", r.optLong("pubdate"));
                        cv.put("duration", r.optInt("duration"));
                        cv.put("cover", r.optString("cover", ""));
                        cv.put("play", r.optLong("play"));
                        cv.put("singers", r.optString("singers", ""));
                        cv.put("tags", r.optString("tags", ""));
                        cv.put("status", r.optInt("status", 0));
                        cv.put("lib", r.optInt("lib", 0));
                        db.insertWithOnConflict("videos", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
                applyLibView();
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void updateDbFromUrl(final String url) {
            if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) { toastOnUi("网址不对"); return; }
            toastOnUi("开始下载曲库…");
            new Thread(new Runnable() { @Override public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "zvmusic");
                    InputStream in = c.getInputStream();
                    File tmp = new File(getFilesDir(), "zv_index_new.db");
                    FileOutputStream out = new FileOutputStream(tmp);
                    byte[] buf = new byte[1 << 16];
                    int n; long total = 0;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); total += n; }
                    out.close(); in.close();
                    installDbFile(tmp, total);
                } catch (Exception e) {
                    toastOnUi("下载失败");
                }
            }}).start();
        }

        @JavascriptInterface
        public void setKeepAlive(boolean on) {
            try {
                Intent it = new Intent(MainActivity.this, ZvKeepService.class);
                if (on) startService(it); else stopService(it);
            } catch (Exception e) {}
        }

        @JavascriptInterface
        public boolean hasOverlay() {
            try { if (Build.VERSION.SDK_INT >= 23) return Settings.canDrawOverlays(MainActivity.this); } catch (Exception e) {}
            return true;
        }

        @JavascriptInterface
        public void requestOverlay() {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= 23) {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    }
                } catch (Exception e) {}
            }});
        }

        @JavascriptInterface
        public void setFloatLyric(final String text) {
            runOnUiThread(new Runnable() { @Override public void run() { showFloat(text); } });
        }

        @JavascriptInterface
        public void configFloat(String json) {
            try {
                JSONObject o = new JSONObject(json == null ? "{}" : json);
                floatSize = o.optInt("size", 16);
                floatColor = o.optInt("color", Color.WHITE);
                floatAlpha = Math.max(20, Math.min(100, o.optInt("alpha", 100)));
                floatBgAlpha = Math.max(0, Math.min(100, o.optInt("bg", 100)));
                floatLocked = o.optBoolean("locked", false);
                String md = o.optString("mode", "expand");
                floatMode = "simple".equals(md) ? "simple" : "expand";
                runOnUiThread(new Runnable() { @Override public void run() { applyFloatConfig(); } });
            } catch (Exception e) {}
        }

        @JavascriptInterface
        public void downloadApk(final String url) {
            toastOnUi("开始下载新版…");
            new Thread(new Runnable() { @Override public void run() {
                try {
                    File f = new File(getExternalFilesDir(null), "zvmusic_update.apk");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "zvmusic");
                    InputStream in = c.getInputStream();
                    FileOutputStream out = new FileOutputStream(f);
                    byte[] buf = new byte[1 << 16];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.close(); in.close();
                    final File ff = f;
                    runOnUiThread(new Runnable() { @Override public void run() {
                        try { toastOnUi("下载完成，开始安装"); installApk(ff); } catch (Exception e) { toastOnUi("安装失败"); }
                    }});
                } catch (Exception e) { toastOnUi("下载更新失败"); }
            }}).start();
        }

        @JavascriptInterface
        public void checkLyricAudio(final String bvid, final String linesJson, final String cb) {
            new Thread(new Runnable() { @Override public void run() {
                boolean ok = true;
                try {
                    String url = "";
                    try { url = new JSONObject(getAudio(bvid)).optString("url", ""); } catch (Exception e) {}
                    ok = audioLyricCheck(url, linesJson);
                } catch (Throwable t) { ok = true; }
                final boolean fok = ok;
                runOnUiThread(new Runnable() { @Override public void run() {
                    try {
                        if (webView != null) webView.evaluateJavascript("window.onLyricCheck&&onLyricCheck('" + cb + "'," + (fok ? "true" : "false") + ")", null);
                    } catch (Exception e) {}
                }});
            }}).start();
        }

        @JavascriptInterface
        public void setFloatLyrics(String json) {
            try {
                JSONArray arr = new JSONArray(json == null ? "[]" : json);
                long[] ts = new long[arr.length()];
                long[] es = new long[arr.length()];
                String[] tx = new String[arr.length()];
                for (int i = 0; i < arr.length(); i++) {
                    JSONArray a = arr.getJSONArray(i);
                    if (a.length() >= 3) { ts[i] = a.optLong(0); es[i] = a.optLong(1); tx[i] = a.optString(2, ""); }
                    else { ts[i] = a.optLong(0); es[i] = 0; tx[i] = a.optString(1, ""); }
                }
                boolean _same = (floatLineTxt != null && java.util.Arrays.equals(floatLineTxt, tx) && java.util.Arrays.equals(floatLineT, ts));
                if (!_same) {
                    floatLineT = ts; floatLineE = es; floatLineTxt = tx; floatLineIdx = -2;
                    if (floatTv != null) { floatTv.setText(nowTitle == null ? "" : nowTitle); }
                } else {
                    floatLineE = es;
                }
            } catch (Exception e) { floatLineT = null; floatLineTxt = null; floatLineE = null; }
        }

        @JavascriptInterface
        public void setFloatPlaying(final boolean on) {
            floatPlaying = on;
            runOnUiThread(new Runnable() { @Override public void run() {
                try { if (floatPlayBtn != null) floatPlayBtn.setText(on ? "暂停" : "播放"); } catch (Exception e) {}
            }});
        }

        @JavascriptInterface
        public void closeFloatLyric() {
            runOnUiThread(new Runnable() { @Override public void run() { hideFloat(); } });
        }

        @JavascriptInterface
        public String appVersion() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void openUrl(String url) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e) {
            }
        }
    }

    private String httpGetUA(String url, String referer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "zvmusic/0.71 (Android; +https://lrclib.net)");
        if (referer != null) c.setRequestProperty("Referer", referer);
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    private String httpGet(String url, String referer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Safari/537.36");
        if (referer != null) c.setRequestProperty("Referer", referer);
        if (cookieHeader != null && cookieHeader.length() > 0) c.setRequestProperty("Cookie", cookieHeader);
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private int getStatusBarHeight() {
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return getResources().getDimensionPixelSize(id);
        } catch (Exception e) {}
        return 0;
    }

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            String a = intent == null ? "" : String.valueOf(intent.getAction());
            if ("zv.toggle".equals(a)) evalJs("(function(){try{window.togglePlay&&togglePlay();}catch(e){}})()");
            else if ("zv.next".equals(a)) evalJs("(function(){try{window.nextSong&&nextSong();}catch(e){}})()");
            else if ("zv.prev".equals(a)) evalJs("(function(){try{window.prevSong&&prevSong();}catch(e){}})()");
        }
    };

    private void evalJs(final String code) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try { if (webView != null) webView.evaluateJavascript(code, null); } catch (Exception e) {}
            }
        });
    }

    private void showNowPlaying(String t) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            String ch = "zvmusic_player";
            try {
                Class<?> nc = Class.forName("android.app.NotificationChannel");
                Object chObj = nc.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(ch, "播放", 2);
                nm.getClass().getMethod("createNotificationChannel", nc).invoke(nm, chObj);
            } catch (Throwable ignore) {}
            Notification.Builder b = new Notification.Builder(this);
            String sub = nowSub == null ? "" : nowSub;
            b.setContentTitle(t == null || t.length() == 0 ? "中V音乐" : t)
             .setContentText(sub.length() > 0 ? sub + " · 正在播放" : "中V音乐 · 正在播放")
             .setSmallIcon(android.R.drawable.ic_media_play)
             .setOngoing(true);
            if (nowCoverBitmap != null) { try { b.setLargeIcon(nowCoverBitmap); } catch (Throwable ignore) {} }
            if (nowProg >= 0) { try { b.setProgress(1000, nowProg, false); } catch (Throwable ignore) {} }
            try { b.getClass().getMethod("setChannelId", String.class).invoke(b, ch); } catch (Throwable ignore) {}
            PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
            b.setContentIntent(pi);
            PendingIntent pPrev = PendingIntent.getBroadcast(this, 11, new Intent("zv.prev"), PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent pToggle = PendingIntent.getBroadcast(this, 12, new Intent("zv.toggle"), PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent pNext = PendingIntent.getBroadcast(this, 13, new Intent("zv.next"), PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(android.R.drawable.ic_media_previous, "上一首", pPrev);
            b.addAction(android.R.drawable.ic_media_pause, "播放/暂停", pToggle);
            b.addAction(android.R.drawable.ic_media_next, "下一首", pNext);
            try { b.setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2)); } catch (Throwable ignore) {}
            nm.notify(1001, b.build());
        } catch (Throwable e) {}
    }

    private String coverCachePath(String url) {
        try {
            File dir = new File(getCacheDir(), "covers");
            if (!dir.exists()) dir.mkdirs();
            return new File(dir, md5hex(url) + ".img").getAbsolutePath();
        } catch (Exception e) { return ""; }
    }

    private String cacheCoverSync(String url) {
        if (url == null || url.length() == 0) return "";
        try {
            String p = coverCachePath(url);
            File f = new File(p);
            if (f.exists() && f.length() > 100) return "file://" + p;
            coverExec.execute(new Runnable() { @Override public void run() {
                try {
                    String p2 = coverCachePath(url);
                    File f2 = new File(p2);
                    if (f2.exists() && f2.length() > 100) return;
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(10000); c.setReadTimeout(12000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Safari/537.36");
                    c.setRequestProperty("Referer", "https://www.bilibili.com/");
                    InputStream in = c.getInputStream();
                    File tmp = new File(p2 + ".tmp");
                    FileOutputStream out = new FileOutputStream(tmp);
                    byte[] b = new byte[8192]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    in.close(); out.close();
                    if (tmp.length() > 100) tmp.renameTo(f2); else tmp.delete();
                } catch (Exception e) {}
            }});
            return url;
        } catch (Exception e) { return url; }
    }

    private Bitmap loadCoverBitmap(String url) {
        if (url == null || url.length() == 0) return null;
        try {
            if (url.startsWith("file://")) return BitmapFactory.decodeFile(url.substring(7));
            String p = coverCachePath(url);
            File f = new File(p);
            if (!f.exists() || f.length() <= 100) {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(12000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Safari/537.36");
                c.setRequestProperty("Referer", "https://www.bilibili.com/");
                InputStream in = c.getInputStream();
                FileOutputStream out = new FileOutputStream(f);
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                in.close(); out.close();
            }
            return BitmapFactory.decodeFile(p);
        } catch (Exception e) { return null; }
    }

    private void setNowCoverInternal(final String url) {
        final String u = url == null ? "" : url;
        if (u.equals(nowCoverUrl)) return;
        nowCoverUrl = u;
        nowCoverBitmap = null;
        if (u.length() == 0) { showNowPlaying(nowTitle); return; }
        coverExec.execute(new Runnable() { @Override public void run() {
            final Bitmap bm = loadCoverBitmap(u);
            runOnUiThread(new Runnable() { @Override public void run() {
                if (u.equals(nowCoverUrl)) {
                    nowCoverBitmap = bm;
                    nowCoverBitmapUrl = u;
                    showNowPlaying(nowTitle);
                }
            }});
        }});
    }

    private void releaseAudioFx() {
        try { if (eq != null) { eq.setEnabled(false); eq.release(); } } catch (Throwable ignore) {}
        try { if (bassBoost != null) { bassBoost.setEnabled(false); bassBoost.release(); } } catch (Throwable ignore) {}
        eq = null; bassBoost = null;
    }

    private void attachAudioFx() {
        try {
            android.content.SharedPreferences sp = getSharedPreferences("zvfx", 0);
            eqOn = sp.getBoolean("eqOn", false);
            eqPreset = sp.getInt("eqPreset", 0);
            eqBass = (short) sp.getInt("eqBass", 0);
            if (mp == null) return;
            int session = mp.getAudioSessionId();
            eq = new Equalizer(0, session);
            int nb = eq.getNumberOfBands();
            if (eqBands == null || eqBands.length != nb) eqBands = new short[nb];
            String saved = sp.getString("eqBands", "");
            if (saved != null && saved.length() > 0) {
                String[] ps = saved.split(",");
                for (int i = 0; i < nb && i < ps.length; i++) {
                    try { eqBands[i] = (short) Integer.parseInt(ps[i].trim()); } catch (Exception ignore) {}
                }
            }
            for (int i = 0; i < nb; i++) {
                try { eq.setBandLevel((short) i, eqBands[i]); } catch (Exception ignore) {}
            }
            if (eqPreset > 0) { try { eq.usePreset((short) (eqPreset - 1)); } catch (Exception ignore) {} }
            eq.setEnabled(eqOn);
            bassBoost = new BassBoost(0, session);
            bassBoost.setStrength(eqBass);
            bassBoost.setEnabled(eqOn && eqBass > 0);
        } catch (Throwable e) { eq = null; bassBoost = null; }
    }

    private String eqStateJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("enabled", eqOn);
            o.put("preset", eqPreset);
            o.put("bass", (int) eqBass);
            JSONArray presets = new JSONArray();
            presets.put("自定义");
            if (eq != null) {
                short np = eq.getNumberOfPresets();
                for (short i = 0; i < np; i++) { try { presets.put(eq.getPresetName(i)); } catch (Exception e) { presets.put("预设" + i); } }
            }
            o.put("presets", presets);
            JSONArray bands = new JSONArray();
            if (eq != null) {
                short nb = eq.getNumberOfBands();
                for (short i = 0; i < nb; i++) {
                    JSONObject b = new JSONObject();
                    b.put("i", i);
                    try { b.put("freq", eq.getCenterFreq(i) / 1000); } catch (Exception e) { b.put("freq", 0); }
                    try { b.put("gain", eq.getBandLevel(i)); } catch (Exception e) { b.put("gain", 0); }
                    short[] r = eq.getBandLevelRange();
                    b.put("min", r[0]); b.put("max", r[1]);
                    bands.put(b);
                }
            }
            o.put("bands", bands);
        } catch (Exception e) {}
        return o.toString();
    }

    private File startDownloadTask(DlTask task) throws Exception {
        File dir = new File(getExternalFilesDir(null), "music");
        dir.mkdirs();
        File target = new File(dir, task.name + ".m4a");
        if (target.exists() && target.length() > 1000) { task.cur = target.length(); task.total = target.length(); return target; }
        if (task.url == null || task.url.length() == 0) {
            if (bridge == null) throw new Exception("no bridge");
            String aj = bridge.fetchAudioMeta(task.bvid);
            if (aj == null) throw new Exception("no audio");
            JSONObject ao = new JSONObject(aj);
            task.url = ao.optString("url", "");
            if (task.url.length() == 0) throw new Exception("no url");
        }
        File part = new File(dir, task.name + ".part");
        long existing = part.exists() ? part.length() : 0;
        HttpURLConnection c = (HttpURLConnection) new URL(task.url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("Referer", "https://www.bilibili.com/");
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36");
        if (existing > 0) c.setRequestProperty("Range", "bytes=" + existing + "-");
        int code = c.getResponseCode();
        boolean append = (code == 206 && existing > 0);
        if (!append) existing = 0;
        if (code != 200 && code != 206) throw new Exception("http " + code);
        long clen = c.getContentLength();
        long base = existing;
        synchronized (dlLock) { task.cur = base; task.total = (clen > 0 ? base + clen : 0); dlName = task.name; dlState = "downloading"; dlCur = task.cur; dlTotal = task.total; }
        InputStream in = c.getInputStream();
        FileOutputStream out = new FileOutputStream(part, append);
        byte[] b = new byte[1 << 16]; int n;
        while ((n = in.read(b)) > 0) {
            out.write(b, 0, n);
            base += n;
            synchronized (dlLock) { task.cur = base; dlCur = base; }
        }
        in.close(); out.close();
        if (target.exists()) target.delete();
        if (!part.renameTo(target)) throw new Exception("rename failed");
        synchronized (dlLock) { task.cur = target.length(); task.total = target.length(); dlCur = task.cur; dlTotal = task.total; }
        return target;
    }

    private void dlWorker() {
        while (true) {
            DlTask task = null;
            synchronized (dlLock) {
                for (int i = 0; i < dlTasks.size(); i++) {
                    DlTask t = dlTasks.get(i);
                    if ("queued".equals(t.state)) { task = t; break; }
                }
                if (task == null) {
                    boolean anyErr = false;
                    for (int i = 0; i < dlTasks.size(); i++) if ("error".equals(dlTasks.get(i).state)) anyErr = true;
                    dlState = anyErr ? "error" : "done";
                    dlRunning = false;
                    return;
                }
                task.state = "downloading";
            }
            boolean ok = false;
            try { startDownloadTask(task); ok = true; }
            catch (Exception e) { ok = false; }
            synchronized (dlLock) {
                if (ok) {
                    task.state = "done";
                } else {
                    task.attempts++;
                    if (task.attempts < 3) { task.state = "queued"; try { Thread.sleep(600L * task.attempts); } catch (InterruptedException ignore) {} }
                    else { task.state = "error"; dlState = "error"; }
                }
            }
        }
    }

    private void enqueueTasks(JSONArray arr, boolean clearDone) {
        synchronized (dlLock) {
            if (!dlRunning && clearDone) dlTasks.clear();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                DlTask t = new DlTask();
                t.url = o.optString("url", "");
                t.name = o.optString("name", "song");
                t.bvid = o.optString("bvid", "");
                if (t.name.length() == 0) t.name = t.bvid.length() > 0 ? t.bvid : ("song" + System.currentTimeMillis());
                t.state = "queued";
                dlTasks.add(t);
            }
            if (!dlRunning && dlTasks.size() > 0) {
                dlRunning = true;
                new Thread(new Runnable() { @Override public void run() { dlWorker(); } }).start();
            }
        }
    }

    private String dlBatchStateJson() {
        JSONObject o = new JSONObject();
        try {
            synchronized (dlLock) {
                int total = 0, done = 0, err = 0, queued = 0;
                DlTask curT = null;
                JSONArray list = new JSONArray();
                for (int i = 0; i < dlTasks.size(); i++) {
                    DlTask t = dlTasks.get(i);
                    total++;
                    if ("done".equals(t.state)) done++;
                    else if ("error".equals(t.state)) err++;
                    else if ("queued".equals(t.state)) queued++;
                    else if ("downloading".equals(t.state)) curT = t;
                    JSONObject jo = new JSONObject();
                    jo.put("name", t.name); jo.put("state", t.state); jo.put("cur", t.cur); jo.put("total", t.total); jo.put("attempts", t.attempts);
                    list.put(jo);
                }
                o.put("running", dlRunning);
                o.put("total", total); o.put("done", done); o.put("failed", err); o.put("queued", queued);
                if (curT != null) {
                    JSONObject c = new JSONObject(); c.put("name", curT.name); c.put("cur", curT.cur); c.put("total", curT.total); o.put("current", c);
                }
                o.put("list", list);
            }
        } catch (Exception e) {}
        return o.toString();
    }

    private String md5hex(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private String wbiQuery(TreeMap<String, String> params) throws Exception {
        String nav = httpGet("https://api.bilibili.com/x/web-interface/nav", "https://www.bilibili.com/");
        JSONObject nd = new JSONObject(nav).getJSONObject("data").getJSONObject("wbi_img");
        String img = nd.getString("img_url");
        String sub = nd.getString("sub_url");
        String imgKey = img.substring(img.lastIndexOf('/') + 1);
        imgKey = imgKey.substring(0, imgKey.indexOf('.'));
        String subKey = sub.substring(sub.lastIndexOf('/') + 1);
        subKey = subKey.substring(0, subKey.indexOf('.'));
        String orig = imgKey + subKey;
        int[] tab = {46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13,37,48,7,16,24,55,40,61,26,17,0,1,60,51,30,4,22,25,54,21,56,59,6,63,57,62,11,36,20,34,44,52};
        StringBuilder mk = new StringBuilder();
        for (int i = 0; i < 32; i++) mk.append(orig.charAt(tab[i]));
        String mixin = mk.toString();
        params.put("wts", String.valueOf(System.currentTimeMillis() / 1000));
        StringBuilder q = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (q.length() > 0) q.append("&");
            q.append(URLEncoder.encode(e.getKey(), "UTF-8")).append("=").append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        String wrid = md5hex(q.toString() + mixin);
        return q.toString() + "&w_rid=" + wrid;
    }

    private void pushInsets() {
        if (webView == null) return;
        float d = getResources().getDisplayMetrics().density;
        int top = (int) ((insetTop > 0 ? insetTop : statusBarH) / d + 0.5f);
        int bot = (int) (insetBottom / d + 0.5f);
        String js = (top > 0 ? "document.documentElement.style.setProperty('--sat','" + top + "px');" : "")
                + (bot > 0 ? "document.documentElement.style.setProperty('--sab','" + bot + "px');" : "");
        webView.evaluateJavascript(js, null);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_FILE_CHOOSER) {
            if (filePathCallback == null) return;
            Uri[] results = null;
            if (resultCode == Activity.RESULT_OK && data != null) {
                Uri uri = data.getData();
                if (uri != null) {
                    results = new Uri[]{ uri };
                }
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
            return;
        }
        if (requestCode == REQUEST_DB_PICK) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                importDbFromUri(data.getData());
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        // 播放页开着就先收起，否则按历史回退，没历史就退出
        if (webView != null) {
            webView.evaluateJavascript(
                    "(function(){try{if(window.handleBack&&handleBack())return '1';}catch(e){}" +
                    "var s=document.getElementById('sheet');" +
                    "if(s&&s.classList.contains('on')){s.classList.remove('on');return '1';}" +
                    "return '0';})()",
                    new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            if ("\"1\"".equals(value)) return;
                            if (webView.canGoBack()) {
                                webView.goBack();
                            } else {
                                finish();
                            }
                        }
                    });
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        try {
            setIntent(intent);
            if (intent != null && intent.getBooleanExtra("openSettings", false)) {
                evalJs("(function(){try{window.openSettings&&openSettings();}catch(e){}})()");
            }
        } catch (Exception e) {}
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { evalJs("(function(){try{window.onAppHidden&&onAppHidden();}catch(e){}})()"); } catch (Exception e) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        try { evalJs("(function(){try{window.onAppShown&&onAppShown();}catch(e){}})()"); } catch (Exception e) {}
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        if (db != null) {
            db.close();
            db = null;
        }
        try { unregisterReceiver(mediaReceiver); } catch (Exception e) {}
        try { hideFloat(); } catch (Exception e) {}
        try { stopService(new Intent(this, ZvKeepService.class)); } catch (Exception e) {}
        super.onDestroy();
    }
}
