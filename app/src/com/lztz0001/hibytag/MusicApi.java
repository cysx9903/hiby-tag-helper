package com.lztz0001.hibytag;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 在线检索：网易云为主，QQ 音乐补齐版权缺失的原唱版本。 */
public final class MusicApi {
    private static final String UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36";

    private MusicApi() {}

    static String get(String url, String referer) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", UA);
        if (referer != null) conn.setRequestProperty("Referer", referer);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while (in != null && (n = in.read(buf)) > 0) out.write(buf, 0, n);
        if (in != null) in.close();
        conn.disconnect();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static JSONObject jsonp(String text) throws Exception {
        String t = text.trim();
        int a = t.indexOf('{');
        int b = t.lastIndexOf('}');
        if (a >= 0 && b > a) t = t.substring(a, b + 1);
        return new JSONObject(t);
    }

    static JSONArray search(String keyword) throws Exception {
        JSONArray merged = new JSONArray();
        Set<String> seen = new HashSet<>();
        Exception last = null;
        try {
            addAll(merged, seen, neteaseSearch(keyword));
        } catch (Exception e) { last = e; }
        try {
            addAll(merged, seen, qqSearch(keyword));
        } catch (Exception e) { last = e; }
        if (merged.length() == 0 && last != null) throw last;
        return merged;
    }

    private static void addAll(JSONArray merged, Set<String> seen, JSONArray list) throws Exception {
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.getJSONObject(i);
            String key = normalize(o.optString("title")) + "|" + normalize(o.optString("artist"));
            if (seen.add(key)) merged.put(o);
        }
    }

    private static JSONArray neteaseSearch(String keyword) throws Exception {
        String url = "https://music.163.com/api/search/get/web?s=" + enc(keyword)
                + "&type=1&offset=0&limit=8";
        JSONObject root = new JSONObject(get(url, "https://music.163.com/"));
        JSONObject result = root.optJSONObject("result");
        JSONArray songs = result == null ? new JSONArray() : result.optJSONArray("songs");
        JSONArray out = new JSONArray();
        if (songs == null) return out;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject s = songs.getJSONObject(i);
            JSONObject album = s.optJSONObject("album");
            StringBuilder artist = new StringBuilder();
            JSONArray artists = s.optJSONArray("artists");
            if (artists != null) {
                for (int j = 0; j < artists.length(); j++) {
                    if (j > 0) artist.append(", ");
                    artist.append(artists.getJSONObject(j).optString("name"));
                }
            }
            JSONObject o = new JSONObject();
            o.put("source", "netease");
            o.put("id", String.valueOf(s.optLong("id")));
            o.put("title", s.optString("name"));
            o.put("artist", artist.toString());
            o.put("album", album == null ? "" : album.optString("name"));
            o.put("duration", Math.round(s.optLong("duration") / 1000.0));
            o.put("picUrl", "");
            out.put(o);
        }
        return out;
    }

    private static JSONArray qqSearch(String keyword) throws Exception {
        String url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=8&w="
                + enc(keyword) + "&format=json&cr=1";
        JSONObject root = jsonp(get(url, "https://y.qq.com/"));
        JSONObject data = root.optJSONObject("data");
        JSONObject songBox = data == null ? null : data.optJSONObject("song");
        JSONArray list = songBox == null ? new JSONArray() : songBox.optJSONArray("list");
        JSONArray out = new JSONArray();
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject s = list.getJSONObject(i);
            String mid = s.optString("albummid");
            StringBuilder artist = new StringBuilder();
            JSONArray singers = s.optJSONArray("singer");
            if (singers != null) {
                for (int j = 0; j < singers.length(); j++) {
                    if (j > 0) artist.append(", ");
                    artist.append(singers.getJSONObject(j).optString("name"));
                }
            }
            JSONObject o = new JSONObject();
            o.put("source", "qq");
            o.put("id", s.optString("songmid"));
            o.put("title", s.optString("songname"));
            o.put("artist", artist.toString());
            o.put("album", s.optString("albumname"));
            o.put("duration", s.optInt("interval"));
            o.put("picUrl", mid.isEmpty() ? "" : "https://y.gtimg.cn/music/photo_new/T002R500x500M000" + mid + ".jpg");
            out.put(o);
        }
        return out;
    }

    static String normalize(String s) {
        if (s == null) return "";
        s = s.replaceAll("[（(][^)）]*[)）]", " ");
        s = s.replaceAll("[\\[【][^\\]】]*[\\]】]", " ");
        return s.replaceAll("[\\s_\\-—+&·.,!！?？:：;；\"'“”‘’/\\\\]", "").toLowerCase();
    }

    static int distance(String a, String b) {
        int m = a.length(), n = b.length();
        int[] prev = new int[n + 1], cur = new int[n + 1];
        for (int j = 0; j <= n; j++) prev[j] = j;
        for (int i = 1; i <= m; i++) {
            cur[0] = i;
            for (int j = 1; j <= n; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = cur; cur = tmp;
        }
        return prev[n];
    }

    static double ratio(String a, String b) {
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 1.0 : 1.0 - (double) distance(a, b) / max;
    }

    static JSONObject pickBest(JSONArray candidates, JSONObject track) throws Exception {
        String title = normalize(track.optString("title"));
        String artist = normalize(track.optString("artist"));
        int duration = track.optInt("duration");
        JSONObject best = null;
        double bestScore = 0;
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject c = candidates.getJSONObject(i);
            String ct = normalize(c.optString("title"));
            String ca = normalize(c.optString("artist"));
            double ts = ratio(title, ct);
            if (!artist.isEmpty() && !ca.isEmpty() && (artist.contains(ca) || ca.contains(artist))) ts = Math.max(ts, 0.95);
            double ar = (!artist.isEmpty() && !ca.isEmpty()) ? ratio(artist, ca) : 0.45;
            double penalty = 0;
            if (duration >= 15 && c.optInt("duration") >= 15) {
                penalty = Math.min(0.15, Math.abs(duration - c.optInt("duration")) / (double) duration * 0.4);
            }
            double score = ts * 0.65 + ar * 0.3 - penalty;
            if (score > bestScore) { bestScore = score; best = c; }
        }
        return bestScore >= 0.55 ? best : null;
    }

    static boolean fetchCover(JSONObject cand, String id, File cacheDir) throws Exception {
        String url = cand.optString("picUrl");
        if (url.isEmpty() && "netease".equals(cand.optString("source"))) {
            String detail = get("https://music.163.com/api/song/detail?ids=%5B" + cand.optString("id") + "%5D",
                    "https://music.163.com/");
            JSONArray songs = new JSONObject(detail).optJSONArray("songs");
            if (songs != null && songs.length() > 0) {
                JSONObject album = songs.getJSONObject(0).optJSONObject("album");
                if (album != null) url = album.optString("picUrl");
            }
        }
        if (url.isEmpty()) throw new Exception("没有封面地址");
        url = url.replace("http://", "https://");
        String ref = "netease".equals(cand.optString("source")) ? "https://music.163.com/" : "https://y.qq.com/";
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Referer", ref);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        InputStream in = conn.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close(); conn.disconnect();
        byte[] jpeg = compressCover(bos.toByteArray());
        File dir = new File(cacheDir, "covers");
        if (!dir.exists()) dir.mkdirs();
        File target = new File(dir, id + ".jpg");
        FileOutputStream fos = new FileOutputStream(target);
        fos.write(jpeg);
        fos.close();
        return true;
    }

    /** 本地导入的图片也走同一套缩放 / JPEG 编码，保证写入体积可控。 */
    static byte[] compressCover(byte[] raw) throws Exception {
        Bitmap bm = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        if (bm == null) throw new Exception("封面图片无法解析");
        int w = bm.getWidth(), h = bm.getHeight();
        if (Math.max(w, h) > 1000) {
            float scale = 1000f / Math.max(w, h);
            bm = Bitmap.createScaledBitmap(bm, Math.round(w * scale), Math.round(h * scale), true);
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.JPEG, 88, bos);
        return bos.toByteArray();
    }

    static String fetchLyrics(JSONObject cand, boolean merge) throws Exception {
        String raw, trans = "";
        if ("qq".equals(cand.optString("source"))) {
            String text = get("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid="
                    + enc(cand.optString("id")) + "&format=json&nobase64=1", "https://y.qq.com/");
            JSONObject root = jsonp(text);
            raw = root.optString("lyric");
            trans = root.optString("trans");
            if (!raw.trim().startsWith("[")) {
                try {
                    raw = new String(Base64.decode(raw, Base64.DEFAULT), StandardCharsets.UTF_8);
                    if (!trans.isEmpty()) trans = new String(Base64.decode(trans, Base64.DEFAULT), StandardCharsets.UTF_8);
                } catch (Exception ignored) {}
            }
        } else {
            String text = get("https://music.163.com/api/song/lyric?id=" + cand.optString("id")
                    + "&lv=1&kv=1&tv=-1", "https://music.163.com/");
            JSONObject root = new JSONObject(text);
            JSONObject lrc = root.optJSONObject("lrc");
            JSONObject tlrc = root.optJSONObject("tlyric");
            raw = lrc == null ? "" : lrc.optString("lyric");
            trans = tlrc == null ? "" : tlrc.optString("lyric");
        }
        if (!hasTimedLine(raw)) return "";
        return merge ? mergeTranslation(raw, trans) : raw;
    }

    private static final Pattern STAMP = Pattern.compile("^\\[(\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?)\\]");

    private static boolean hasTimedLine(String lrc) {
        for (String line : lrc.split("\\r?\\n")) if (STAMP.matcher(line.trim()).find()) return true;
        return false;
    }

    private static java.util.Map<String, String> lrcMap(String lrc) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        for (String line : lrc.split("\\r?\\n")) {
            Matcher m = STAMP.matcher(line.trim());
            if (m.find()) map.put(m.group(1), line.trim().substring(m.end()).trim());
        }
        return map;
    }

    private static String mergeTranslation(String raw, String trans) {
        java.util.Map<String, String> tm = lrcMap(trans);
        if (tm.isEmpty()) return raw;
        StringBuilder sb = new StringBuilder();
        for (String line : raw.split("\\r?\\n")) {
            Matcher m = STAMP.matcher(line.trim());
            String extra = null;
            if (m.find()) {
                Matcher all = Pattern.compile("\\[(\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?)\\]").matcher(line);
                while (all.find()) {
                    String v = tm.get(all.group(1));
                    if (v != null && !v.isEmpty()) { extra = v; break; }
                }
            }
            sb.append(extra == null ? line : line + " / " + extra).append('\n');
        }
        return sb.toString();
    }
}
