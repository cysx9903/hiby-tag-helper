package com.lztz0001.hibytag;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_TREE = 42;
    private static final String[] PROJ = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
    };

    private WebView web;
    private Uri treeUri;
    private File cacheDir;
    private final LinkedHashMap<String, JSONObject> tracks = new LinkedHashMap<>();
    private final Map<String, JSONObject> metaCache = new HashMap<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final ExecutorService writePool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        setupCrashHandler();
        cacheDir = getCacheDir();
        new File(cacheDir, "covers").mkdirs();
        new File(cacheDir, "lyrics").mkdirs();

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                for (UriPermission p : getContentResolver().getPersistedUriPermissions()) {
                    if (p.isReadPermission() && p.isWritePermission()) {
                        treeUri = p.getUri();
                        break;
                    }
                }
                if (treeUri != null) {
                    uiJs("window.__folderPicked(" + JSONObject.quote(displayName(treeUri)) + ")");
                }
                // 上次若崩溃过，把日志显示出来便于定位
                String log = crashLog();
                if (!log.isEmpty()) {
                    uiJs("alert(" + JSONObject.quote("上次运行出现异常，请把下面内容截图发给开发者：\n\n" + log) + ")");
                }
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req != REQ_TREE || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) {
            toast("授权失败：" + e.getMessage());
            return;
        }
        treeUri = uri;
        tracks.clear();
        metaCache.clear();
        uiJs("window.__folderPicked(" + JSONObject.quote(displayName(uri)) + ")");
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) {
        }
        return "已授权文件夹";
    }

    /** 任何线程未捕获的崩溃都写进崩溃日志，避免闪退后毫无线索。 */
    private void setupCrashHandler() {
        Thread.UncaughtExceptionHandler base = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, err) -> {
            try {
                File log = new File(getCacheDir(), "crash.log");
                StringWriter sw = new StringWriter();
                err.printStackTrace(new PrintWriter(sw));
                try (FileOutputStream out = new FileOutputStream(log, true)) {
                    out.write(("\n===== " + thread.getName() + " =====\n" + sw).getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
            if (base != null) base.uncaughtException(thread, err);
            else android.os.Process.killProcess(android.os.Process.myPid());
        });
    }

    /** 把崩溃日志显示出来，方便定位真机问题。 */
    @JavascriptInterface
    public String crashLog() {
        try {
            File log = new File(getCacheDir(), "crash.log");
            if (!log.exists()) return "";
            String text = new String(readBytes(log), StandardCharsets.UTF_8);
            log.delete();
            return text.length() > 6000 ? text.substring(text.length() - 6000) : text;
        } catch (Exception e) {
            return "";
        }
    }

    private void toast(String msg) {
        main.post(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
    }

    private void uiJs(String js) {
        web.post(() -> web.evaluateJavascript(js, null));
    }

    private void callback(String cb, JSONObject obj) {
        uiJs("window.__fire(" + JSONObject.quote(cb) + "," + JSONObject.quote(obj.toString()) + ")");
    }

    private static void putError(JSONObject obj, String message) {
        try {
            obj.put("error", message == null ? "未知错误" : message);
        } catch (Exception ignored) {
        }
    }

    private void ok(String cb) {
        try {
            callback(cb, new JSONObject().put("ok", true));
        } catch (Exception e) {
            toast(String.valueOf(e));
        }
    }

    private void err(String cb, String message) {
        try {
            callback(cb, new JSONObject().put("error", message == null ? "未知错误" : message));
        } catch (Exception ignored) {
        }
    }

    private void progress(String msg, int done, int total) {
        uiJs("window.__progress(" + JSONObject.quote(msg) + "," + done + "," + total + ")");
    }

    private JSONObject track(String id) {
        return tracks.get(id);
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** 临时文件必须保留原后缀，否则 jaudiotagger 无法识别音频格式。 */
    private static String extOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return ".mp3";
        String ext = name.substring(dot).toLowerCase(Locale.ROOT);
        return TagEngine.supported(name) ? ext : ".mp3";
    }

    // ------------------------------------------------------------------ 文件树
    private void walk(String parentId, String prefix, JSONArray out) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
        Cursor c;
        try {
            c = getContentResolver().query(children, PROJ, null, null, null);
        } catch (Exception e) {
            return;
        }
        if (c == null) return;
        try {
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    walk(id, prefix + name + "/", out);
                    continue;
                }
                if (!TagEngine.supported(name)) continue;
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                String key = UUID.nameUUIDFromBytes(docUri.toString().getBytes(StandardCharsets.UTF_8))
                        .toString().replace("-", "").substring(0, 12);
                JSONObject t = metaCache.get(key);
                if (t == null) {
                    t = new JSONObject();
                    try {
                        t.put("id", key);
                        t.put("uri", docUri.toString());
                        t.put("parentId", parentId);
                        t.put("name", name);
                        t.put("rel", prefix + name);
                        t.put("title", stripExt(name));
                        t.put("artist", "");
                        t.put("album", "");
                        t.put("duration", 0);
                        t.put("support", true);
                        t.put("cover", JSONObject.NULL);
                        t.put("lyrics", JSONObject.NULL);
                        t.put("error", "");
                        String stem = stripExt(name);
                        int dash = stem.indexOf(" - ");
                        if (dash > 0) {
                            t.put("artist", stem.substring(0, dash).trim());
                            t.put("title", stem.substring(dash + 3).trim());
                        }
                        File tmp = new File(cacheDir, "inspect_" + key + extOf(name));
                        if (copyUriToFile(docUri, tmp)) {
                            TagEngine.inspect(tmp, t);
                            tmp.delete();
                        }
                    } catch (Exception ignored) {
                    }
                    metaCache.put(key, t);
                }
                try {
                    File cov = new File(cacheDir, "covers/" + key + ".jpg");
                    t.put("cover", cov.exists());
                    File lrc = new File(cacheDir, "lyrics/" + key + ".lrc");
                    if (lrc.exists()) {
                        t.put("lyrics", new String(readBytes(lrc), StandardCharsets.UTF_8));
                    }
                } catch (Exception ignored) {
                }
                tracks.put(key, t);
                out.put(t);
            }
        } finally {
            c.close();
        }
    }

    private boolean copyUriToFile(Uri uri, File target) {
        try (InputStream in = getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean copyFileToUri(File src, Uri uri) {
        OutputStream out = null;
        try (InputStream in = new FileInputStream(src)) {
            try {
                out = getContentResolver().openOutputStream(uri, "wt");
            } catch (Exception e) {
                out = getContentResolver().openOutputStream(uri);
            }
            if (out == null) return false;
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) {}
        }
    }

    private static byte[] readBytes(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    // ------------------------------------------------------------------ JS 桥
    public class Bridge {
        @JavascriptInterface
        public void pickFolder(String cb) {
            main.post(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    startActivityForResult(intent, REQ_TREE);
                } catch (Exception e) {
                    toast("无法打开文件选择器");
                }
            });
            ok(cb);
        }

        @JavascriptInterface
        public void openOutput(String cb) {
            ok(cb);
        }

        @JavascriptInterface
        public void listTracks(String cb) {
            pool.execute(() -> callback(cb, scan()));
        }

        /** 重新扫描：丢弃标签缓存，重新读取每首歌文件里已有的封面/歌词。 */
        @JavascriptInterface
        public void rescan(String cb) {
            pool.execute(() -> {
                metaCache.clear();
                tracks.clear();
                callback(cb, scan());
            });
        }

        private JSONObject scan() {
            JSONObject res = new JSONObject();
            try {
                JSONArray arr = new JSONArray();
                if (treeUri != null) {
                    walk(DocumentsContract.getTreeDocumentId(treeUri), "", arr);
                }
                res.put("tracks", arr);
            } catch (Throwable e) {
                putError(res, e.getMessage());
            }
            return res;
        }

        @JavascriptInterface
        public void search(String cb, String keyword) {
            pool.execute(() -> {
                JSONObject res = new JSONObject();
                try {
                    res.put("candidates", MusicApi.search(keyword));
                } catch (Exception e) {
                    putError(res, e.getMessage());
                }
                callback(cb, res);
            });
        }

        @JavascriptInterface
        public void fetch(String cb, String idsJson, String candidateJson, String merge) {
            pool.execute(() -> {
                int total = 0, done = 0;
                try {
                    JSONArray ids = new JSONArray(idsJson);
                    JSONObject fixed = (candidateJson == null || candidateJson.equals("null") || candidateJson.isEmpty())
                            ? null : new JSONObject(candidateJson);
                    total = ids.length();
                    for (int i = 0; i < total; i++) {
                        JSONObject t = track(ids.getString(i));
                        if (t == null) { done++; continue; }
                        progress("匹配 " + t.optString("name"), done, total);
                        t.put("error", "");
                        JSONObject chosen = fixed;
                        try {
                            if (chosen == null) {
                                String a = t.optString("artist").trim();
                                String ti = t.optString("title").trim();
                                String q = (a + " " + ti).trim();
                                chosen = MusicApi.pickBest(MusicApi.search(q), t);
                                if (chosen == null && !a.isEmpty() && !ti.isEmpty()) {
                                    // 部分文件名是「歌名 - 歌手」顺序，换过来再搜一次
                                    chosen = MusicApi.pickBest(MusicApi.search(ti + " " + a), t);
                                }
                            }
                            if (chosen == null) {
                                t.put("error", "未找到可信匹配，请手动搜索");
                            } else {
                                String id = t.optString("id");
                                try {
                                    MusicApi.fetchCover(chosen, id, cacheDir);
                                    t.put("cover", true);
                                } catch (Exception e) {
                                    t.put("error", "封面获取失败：" + e.getMessage());
                                }
                                try {
                                    String lrc = MusicApi.fetchLyrics(chosen, "1".equals(merge));
                                    if (!lrc.isEmpty()) {
                                        File lf = new File(cacheDir, "lyrics/" + id + ".lrc");
                                        try (FileOutputStream out = new FileOutputStream(lf)) {
                                            out.write(lrc.getBytes(StandardCharsets.UTF_8));
                                        }
                                        t.put("lyrics", lrc);
                                    }
                                } catch (Exception e) {
                                    String old = t.optString("error");
                                    t.put("error", (old.isEmpty() ? "" : old + "；") + "歌词获取失败：" + e.getMessage());
                                }
                                t.put("matchSource", chosen.optString("source"));
                            }
                        } catch (Exception e) {
                            t.put("error", e.getMessage());
                        }
                        done++;
                    }
                    callback(cb, new JSONObject().put("message", "匹配完成"));
                } catch (Exception e) {
                    err(cb, e.getMessage());
                }
                progress("完成", total, total);
                uiJs("window.__hideProgress()");
            });
        }

        @JavascriptInterface
        public void setCover(String cb, String id, String base64) {
            pool.execute(() -> {
                try {
                    byte[] jpeg = MusicApi.compressCover(Base64.decode(base64, Base64.DEFAULT));
                    File f = new File(cacheDir, "covers/" + id + ".jpg");
                    try (FileOutputStream out = new FileOutputStream(f)) { out.write(jpeg); }
                    JSONObject t = track(id);
                    if (t != null) t.put("cover", true);
                    ok(cb);
                } catch (Exception e) {
                    err(cb, e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void getCover(String cb, String id) {
            pool.execute(() -> {
                try {
                    File f = new File(cacheDir, "covers/" + id + ".jpg");
                    JSONObject r = new JSONObject();
                    r.put("base64", f.exists() ? Base64.encodeToString(readBytes(f), Base64.NO_WRAP) : "");
                    callback(cb, r);
                } catch (Exception e) {
                    err(cb, e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void setLyrics(String cb, String id, String text) {
            pool.execute(() -> {
                try {
                    File f = new File(cacheDir, "lyrics/" + id + ".lrc");
                    try (FileOutputStream out = new FileOutputStream(f)) {
                        out.write(text.getBytes(StandardCharsets.UTF_8));
                    }
                    JSONObject t = track(id);
                    if (t != null) t.put("lyrics", text);
                    ok(cb);
                } catch (Exception e) {
                    err(cb, e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void clear(String cb, String idsJson, String only) {
            pool.execute(() -> {
                try {
                    JSONArray ids = new JSONArray(idsJson);
                    boolean doCover = !"lyrics".equals(only);
                    boolean doLyrics = !"cover".equals(only);
                    for (int i = 0; i < ids.length(); i++) {
                        String id = ids.getString(i);
                        JSONObject t = track(id);
                        if (doCover) {
                            new File(cacheDir, "covers/" + id + ".jpg").delete();
                            if (t != null) t.put("cover", false);
                        }
                        if (doLyrics) {
                            new File(cacheDir, "lyrics/" + id + ".lrc").delete();
                            if (t != null) t.put("lyrics", JSONObject.NULL);
                        }
                        if (t != null) t.put("error", "");
                    }
                    ok(cb);
                } catch (Exception e) {
                    err(cb, e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void apply(String cb, String idsJson, String sidecar, String deep) {
            writePool.execute(() -> {
                JSONArray results = new JSONArray();
                int total = 0, done = 0;
                try {
                    JSONArray ids = new JSONArray(idsJson);
                    total = ids.length();
                    for (int i = 0; i < total; i++) {
                        JSONObject t = track(ids.getString(i));
                        String name = t == null ? "未知文件" : t.optString("name");
                        progress("写入 " + name, done, total);
                        JSONObject r = new JSONObject();
                        r.put("name", name);
                        File tmp = null;
                        try {
                            if (t == null) throw new Exception("找不到歌曲记录");
                            String id = t.optString("id");
                            File cov = new File(cacheDir, "covers/" + id + ".jpg");
                            File lf = new File(cacheDir, "lyrics/" + id + ".lrc");
                            byte[] cover = cov.exists() ? readBytes(cov) : null;
                            String lyrics = lf.exists() ? new String(readBytes(lf), StandardCharsets.UTF_8) : null;
                            if (cover == null && lyrics == null) {
                                String hint = t.optString("error");
                                throw new Exception(hint.isEmpty() ? "未匹配到封面或歌词，请先点「自动匹配全部」或手动导入" : hint);
                            }

                            // WAV 在手机播放器（海贝）里对内嵌标签支持很弱：写入成功也常读不到，
                            // 因此强制生成同名 .lrc / .jpg（海贝优先读同名文件，LRC 可滚动）。
                            // 内嵌仍尝试，作为其他播放器的兜底；即使内嵌失败也不影响同名文件。
                            boolean isWav = extOf(name).equalsIgnoreCase(".wav");
                            boolean sidecarDone = false;
                            if (isWav || "1".equals(sidecar)) {
                                createSidecar(t, cover, lyrics, "1".equals(deep));
                                sidecarDone = true;
                            }

                            boolean embedded = false;
                            String embedErr = "";
                            try {
                                tmp = new File(cacheDir, "work_" + id + extOf(name));
                                if (!copyUriToFile(Uri.parse(t.optString("uri")), tmp)) throw new Exception("读取原文件失败");
                                TagEngine.write(tmp, cover, lyrics);
                                if (!copyFileToUri(tmp, Uri.parse(t.optString("uri")))) throw new Exception("写回文件失败，请检查存储权限");
                                tmp.delete();
                                embedded = true;
                            } catch (Throwable e2) {
                                embedErr = e2.getMessage() == null ? e2.getClass().getSimpleName() : e2.getMessage();
                            }

                            if (!embedded && !sidecarDone) throw new Exception(embedErr);
                            r.put("ok", true);
                            r.put("cover", cover != null);
                            r.put("lyrics", lyrics != null);
                            if (embedded) {
                                if (cover != null) t.put("originalCover", true);
                                if (lyrics != null) t.put("originalLyrics", true);
                            }
                            if (isWav) {
                                r.put("note", "已生成同名歌词/封面文件" + (embedded ? "" : "（内嵌跳过：" + embedErr + "）"));
                            } else if (!embedded) {
                                r.put("note", "内嵌跳过：" + embedErr);
                            }
                        } catch (Throwable e) {
                            String msg = e.getMessage();
                            if (e instanceof OutOfMemoryError) msg = "内存不足，请一次少写几首";
                            r.put("ok", false);
                            r.put("error", msg == null ? e.getClass().getSimpleName() : msg);
                        } finally {
                            if (tmp != null && tmp.exists()) tmp.delete();
                        }
                        results.put(r);
                        done++;
                    }
                    callback(cb, new JSONObject().put("results", results));
                } catch (Throwable e) {
                    err(cb, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                }
                progress("完成", total, total);
                uiJs("window.__hideProgress()");
            });
        }
    }

    /** 查找目录里是否已存在同名文件，存在则返回其 Uri（用于覆盖，避免生成 (1) 副本）。 */
    private Uri findChild(String parentId, String displayName) {
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
            Cursor c = getContentResolver().query(children, PROJ, null, null, null);
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        String n = c.getString(1);
                        if (displayName.equals(n)) {
                            String id = c.getString(0);
                            return DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                        }
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String displayNameOf(Uri doc) {
        Cursor c = null;
        try {
            c = getContentResolver().query(doc, PROJ, null, null, null);
            if (c != null && c.moveToNext()) return c.getString(1);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    private void deleteChild(String parentId, String displayName) {
        try {
            Uri doc = findChild(parentId, displayName);
            if (doc != null) DocumentsContract.deleteDocument(getContentResolver(), doc);
        } catch (Exception ignored) {
        }
    }

    private void writeNamedDoc(String parentId, Uri parent, String displayName, byte[] data) {
        try {
            Uri doc = findChild(parentId, displayName);
            if (doc == null) {
                // 用通用 mime 创建，避免部分文件管理器按 text/plain 自动补 .txt
                doc = DocumentsContract.createDocument(getContentResolver(), parent, "application/octet-stream", displayName);
            }
            if (doc == null) return;
            // 部分 provider 仍会按 mime 补后缀（如 xxx.lrc -> xxx.lrc.txt），强制改回正确名字
            try {
                String actual = displayNameOf(doc);
                if (actual != null && !displayName.equals(actual)) {
                    Uri renamed = DocumentsContract.renameDocument(getContentResolver(), doc, displayName);
                    if (renamed != null) doc = renamed;
                }
            } catch (Exception ignored) {
            }
            try (OutputStream out = getContentResolver().openOutputStream(doc, "wt")) {
                out.write(data);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 生成同名 .lrc 与同名 .jpg —— 海贝对 WAV 主要靠同名文件识别歌词和封面。
     * deep=true 时移除目录级 cover/folder/front 图片，避免它们（优先级高于内嵌）盖住新封面。
     */
    private void createSidecar(JSONObject t, byte[] cover, String lyrics, boolean deep) {
        try {
            String parentId = t.optString("parentId");
            if (parentId == null || parentId.isEmpty()) return;
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId);
            String base = stripExt(t.optString("name"));
            // 清理旧版本误生成的 .lrc.txt / .jpg.txt
            deleteChild(parentId, base + ".lrc.txt");
            deleteChild(parentId, base + ".jpg.txt");
            if (deep) removeFolderCovers(parentId, base);
            if (lyrics != null) {
                writeNamedDoc(parentId, parent, base + ".lrc", lyrics.getBytes(StandardCharsets.UTF_8));
            }
            if (cover != null) {
                writeNamedDoc(parentId, parent, base + ".jpg", cover);
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 删除目录下会盖住封面的 cover/folder/front 图片。
     * 海贝优先级：同名图片 > folder > cover > front > 内嵌。清掉后只留同名图片与内嵌。
     * 跳过与本首歌同名的图片（那正是我们要写的），且跳过音频文件。
     */
    private void removeFolderCovers(String parentId, String ownBase) {
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
            Cursor c = getContentResolver().query(children, PROJ, null, null, null);
            if (c == null) return;
            java.util.List<String> toDelete = new java.util.ArrayList<>();
            try {
                while (c.moveToNext()) {
                    String id = c.getString(0);
                    String name = c.getString(1);
                    if (name == null) continue;
                    String lower = name.toLowerCase(Locale.ROOT);
                    int dot = lower.lastIndexOf('.');
                    if (dot <= 0) continue;
                    String ext = lower.substring(dot);
                    if (!ext.equals(".jpg") && !ext.equals(".jpeg") && !ext.equals(".png") && !ext.equals(".bmp")) continue;
                    String stem = lower.substring(0, dot);
                    // 本首歌的同名图片保留（后面会写入新封面）
                    if (stem.equals(ownBase.toLowerCase(Locale.ROOT))) continue;
                    if (stem.startsWith("cover") || stem.startsWith("folder") || stem.startsWith("front")
                            || stem.startsWith("album") || stem.startsWith("专辑")) {
                        toDelete.add(id);
                    }
                }
            } finally {
                c.close();
            }
            for (String id : toDelete) {
                try {
                    DocumentsContract.deleteDocument(getContentResolver(),
                            DocumentsContract.buildDocumentUriUsingTree(treeUri, id));
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }
}
