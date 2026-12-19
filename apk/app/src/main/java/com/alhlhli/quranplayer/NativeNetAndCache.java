package com.alhlhli.quranplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NativeNetAndCache {

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final android.util.LruCache<String, Typeface> TYPEFACE_MEM_CACHE = new android.util.LruCache<>(10);

    public interface Callback<T> {
        void onResult(T result);
    }

    public static void runBg(Runnable r) {
        EXECUTOR.execute(r);
    }

    public static void runUi(Runnable r) {
        MAIN_HANDLER.post(r);
    }

    public static File getCacheSubDir(Context ctx, String sub) {
        File dir = new File(ctx.getFilesDir(), "quran_offline/" + sub);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static long getOfflineStorageBytes(Context ctx) {
        File root = new File(ctx.getFilesDir(), "quran_offline");
        return dirSize(root);
    }

    private static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) total += dirSize(c);
        }
        return total;
    }

    public static void clearOfflineStorage(Context ctx) {
        TYPEFACE_MEM_CACHE.evictAll();
        deleteRecursive(new File(ctx.getFilesDir(), "quran_offline"));
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        f.delete();
    }

    private static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] b = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    public static byte[] fetchBytes(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "QuranPlayer-Android-Native/3.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                return bos.toByteArray();
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static String fetchStringCached(Context ctx, String subDir, String cacheKey, String urlStr, boolean networkFirst) {
        File f = new File(getCacheSubDir(ctx, subDir), cacheKey);
        if (!networkFirst && f.exists() && f.length() > 0) {
            try {
                return readFileString(f);
            } catch (Exception ignored) {}
        }
        try {
            byte[] data = fetchBytes(urlStr, 10000);
            writeFileBytes(f, data);
            return new String(data, StandardCharsets.UTF_8);
        } catch (Exception e) {
            if (f.exists() && f.length() > 0) {
                try { return readFileString(f); } catch (Exception ignored) {}
            }
            return null;
        }
    }

    public static void writeFileBytes(File f, byte[] data) throws Exception {
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(data);
        }
        if (f.exists()) f.delete();
        tmp.renameTo(f);
    }

    public static byte[] readFileBytes(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream((int) f.length())) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    public static String readFileString(File f) throws Exception {
        return new String(readFileBytes(f), StandardCharsets.UTF_8);
    }

    private static final String API = "https://api.mp3quran.net/v4/";

    public static void loadReciters(Context ctx, boolean ar, Callback<List<QuranData.ReciterItem>> cb) {
        runBg(() -> {
            Map<String,QuranData.ReciterItem> groups=new java.util.LinkedHashMap<>();
            String locale=ar?"ar":"en";
            String url=API+"recitations?limit=200&locale="+locale;
            java.util.Set<String> visited=new java.util.HashSet<>();
            try {
                while (url.startsWith(API+"recitations?") && visited.add(url)) {
                    String body=fetchStringCached(ctx,"catalogue","v4_"+sha1(url)+".json",url,true);
                    if (body==null) break;
                    JSONObject response=new JSONObject(body);
                    JSONArray records=response.getJSONArray("data");
                    for(int i=0;i<records.length();i++) {
                        JSONObject item=records.getJSONObject(i), rec=item.getJSONObject("reciter");
                        JSONObject audio=item.optJSONObject("audio");
                        if(audio==null || audio.optJSONObject("files")==null) continue;
                        String file=audio.getJSONObject("files").optString("original","");
                        if(!file.contains("{surah:03d}")) continue;
                        String template=new URL(new URL(audio.getString("base")),file).toString();
                        JSONArray covered=item.getJSONObject("coverage").getJSONArray("surahs");
                        if(!template.startsWith("https://") || covered.length()==0) continue;
                        String code=rec.getString("code"), id=item.getString("code");
                        JSONArray readings=item.getJSONArray("riwayahs");
                        boolean hafs=readings.length()==1 && "hafs_an_asim".equals(readings.getJSONObject(0).optString("code"));
                        String label=readings.length()>0?readings.getJSONObject(0).optString("name"):"";
                        QuranData.ReciterItem r=groups.get(code);
                        if(r==null) { r=new QuranData.ReciterItem(code,rec.getString("name")); groups.put(code,r); }
                        r.moshafs.add(new QuranData.MoshafItem(id,label+" · "+id.substring(id.lastIndexOf('/')+1),
                            template,covered.join(","),item.optBoolean("has_ayah_timings"),hafs));
                    }
                    JSONObject links=response.optJSONObject("links");
                    String next=links==null?"":links.optString("next","");
                    if(next.isEmpty() || "null".equals(next)) break;
                    url=new URL(new URL(API),next).toString();
                }
            } catch(Exception e) { android.util.Log.w("Quran","Catalogue unavailable",e); }
            if(!groups.containsKey("saad-ghamdi")) groups.put("saad-ghamdi",QuranData.defaultReader(ar));
            runUi(()->cb.onResult(new ArrayList<>(groups.values())));
        });
    }

    public static List<QuranData.AyahTiming> timings(Context ctx,QuranData.MoshafItem m,int n,boolean words) {
        List<QuranData.AyahTiming> result=new ArrayList<>();
        if(!m.timed) return result;
        String url=API+"recitations/"+m.id+"/surahs/"+n+(words?"/word-timings?include=text":"/ayah-timings");
        try {
            String body=fetchStringCached(ctx,"timings",sha1(url)+".json",url,false);
            if(body==null) return result;
            JSONObject data=new JSONObject(body).getJSONObject("data");
            if(data.getInt("surah")!=n) return result;
            int[] counts=new int[QuranData.AYAH_COUNTS[n-1]+1];
            if(words) {
                JSONObject text=data.getJSONObject("text");
                if(!"hafs".equals(text.getString("edition"))) return result;
                JSONArray verses=text.getJSONArray("ayahs");
                JSONObject ref=QuranData.getQcfData(ctx).getJSONObject(String.valueOf(n));
                JSONArray lengths=ref.getJSONArray("counts");
                for(int i=0;i<verses.length();i++){
                    JSONArray v=verses.getJSONArray(i);
                    int a=v.getInt(0);
                    int length=lengths.getInt(a-1);
                    if(v.getJSONArray(1).length()==length) counts[a]=length;
                }
            }
            JSONArray rows=data.getJSONArray(words?"words":"ayahs");
            for(int i=0;i<rows.length();i++){
                JSONArray row=rows.getJSONArray(i);
                int a=row.getInt(0), w=words?row.getInt(1):0;
                int start=row.getInt(words?2:1), end=row.getInt(words?3:2);
                if(a<=0 || a>=counts.length || start<0 || end<=start || (words && (w<=0 || w>counts[a]))) continue;
                result.add(new QuranData.AyahTiming(a,w,start,end));
            }
            java.util.Collections.sort(result,(a,b)->Integer.compare(a.fromMs,b.fromMs));
            int until=0;
            for(QuranData.AyahTiming t:result) t.until=until=Math.max(until,t.toMs);
        } catch(Exception e) {
            result.clear();
            android.util.Log.w("Quran","Invalid timing response",e);
        }
        return result;
    }

    public static File getCachedAudioFileIfPresent(Context ctx, String audioUrl) {
        if (audioUrl == null || audioUrl.isEmpty()) return null;
        File f = new File(getCacheSubDir(ctx, "audio"), sha1(audioUrl) + ".mp3");
        if (f.exists() && f.length() > 1024) return f;
        return null;
    }

    public static File downloadAudioToCacheSync(Context ctx, String audioUrl) throws Exception {
        File f = new File(getCacheSubDir(ctx, "audio"), sha1(audioUrl) + ".mp3");
        if (f.exists() && f.length() > 1024) return f;
        byte[] bytes = fetchBytes(audioUrl, 30000);
        writeFileBytes(f, bytes);
        return f;
    }

    // Fetch Surah Info from Quranpedia API
    public static JSONObject fetchSurahInfoSync(Context ctx, int surahNum) {
        String key = "surah_" + surahNum + "_info.json";
        String url = "https://api.quranpedia.net/v1/surahs/" + surahNum;
        String json = fetchStringCached(ctx, "texts", key, url, false);
        if (json != null) {
            try { return new JSONObject(json); } catch (Exception ignored) {}
        }
        return null;
    }

    // Load or Download Page Font (Tajweed TTF / QCF TTF) + Dark Mode CPAL Binary Patching!
    public static Typeface loadPageFontSync(Context ctx, String mode, int page, boolean isDarkTheme) {
        String cacheId = mode + "_p" + page + (isDarkTheme && "tajweed".equals(mode) ? "_dark" : "_light");
        synchronized (TYPEFACE_MEM_CACHE) {
            if (TYPEFACE_MEM_CACHE.get(cacheId)!=null) {
                return TYPEFACE_MEM_CACHE.get(cacheId);
            }
        }

        try {
            File fontsDir = getCacheSubDir(ctx, "fonts");
            File rawFontFile = new File(fontsDir, "p" + page + ".ttf");
            if (!rawFontFile.exists() || rawFontFile.length() < 1000) {
                String[] urls = new String[]{
                    "https://cdn.jsdelivr.net/gh/YaseenDotDev/quran-qcf-v4@main/p" + page + ".ttf",
                    "https://raw.githubusercontent.com/YaseenDotDev/quran-qcf-v4/main/p" + page + ".ttf"
                };
                byte[] fontBytes = null;
                for (String u : urls) {
                    try {
                        fontBytes = fetchBytes(u, 12000);
                        if (fontBytes != null && fontBytes.length > 1000) break;
                    } catch (Exception ignored) {}
                }
                if (fontBytes != null && fontBytes.length > 1000) {
                    writeFileBytes(rawFontFile, fontBytes);
                }
            }

            if (!rawFontFile.exists() || rawFontFile.length() < 1000) return null;

            File targetFile = rawFontFile;
            if ("tajweed".equals(mode) && isDarkTheme) {
                File darkFontFile = new File(fontsDir, "p" + page + "_dark.ttf");
                if (!darkFontFile.exists() || darkFontFile.length() < 1000) {
                    byte[] srcBytes = readFileBytes(rawFontFile);
                    byte[] darkBytes = patchCpalDarkTable(srcBytes);
                    writeFileBytes(darkFontFile, darkBytes);
                }
                targetFile = darkFontFile;
            }

            Typeface tf = Typeface.createFromFile(targetFile);
            if (tf != null) {
                synchronized (TYPEFACE_MEM_CACHE) {
                    TYPEFACE_MEM_CACHE.put(cacheId, tf);
                }
            }
            return tf;
        } catch (Exception e) {
            return null;
        }
    }

    // Native Java binary CPAL table patcher: converts black base glyphs in Tajweed COLR/CPAL font to pure white (#FFFFFF) for dark themes!
    public static byte[] patchCpalDarkTable(byte[] src) {
        try {
            byte[] buf = src.clone();
            ByteBuffer bb = ByteBuffer.wrap(buf).order(ByteOrder.BIG_ENDIAN);
            int numTables = bb.getShort(4) & 0xFFFF;
            int cpalRecOffset = -1;
            int cpalOffset = 0;
            int cpalLength = 0;
            for (int i = 0; i < numTables; i++) {
                int rec = 12 + i * 16;
                if (rec + 16 > buf.length) break;
                String tag = new String(buf, rec, 4, StandardCharsets.US_ASCII);
                if ("CPAL".equals(tag)) {
                    cpalRecOffset = rec;
                    cpalOffset = bb.getInt(rec + 8);
                    cpalLength = bb.getInt(rec + 12);
                    break;
                }
            }
            if (cpalOffset > 0 && cpalLength >= 12) {
                int numColorRecords = bb.getShort(cpalOffset + 6) & 0xFFFF;
                int colorRecordsOffset = bb.getInt(cpalOffset + 8);
                int absStart = cpalOffset + colorRecordsOffset;
                for (int c = 0; c < numColorRecords; c++) {
                    int pos = absStart + c * 4;
                    if (pos + 3 >= buf.length) break;
                    int b = buf[pos] & 0xFF;
                    int g = buf[pos + 1] & 0xFF;
                    int r = buf[pos + 2] & 0xFF;
                    int a = buf[pos + 3] & 0xFF;
                    if (a > 0 && r < 65 && g < 65 && b < 65) {
                        buf[pos] = (byte) 255;
                        buf[pos + 1] = (byte) 255;
                        buf[pos + 2] = (byte) 255;
                    }
                }
                if (cpalRecOffset >= 0) {
                    long sum = 0;
                    int end = cpalOffset + cpalLength;
                    for (int p = cpalOffset; p + 4 <= end && p + 4 <= buf.length; p += 4) {
                        sum = (sum + (bb.getInt(p) & 0xFFFFFFFFL)) & 0xFFFFFFFFL;
                    }
                    bb.putInt(cpalRecOffset + 4, (int) sum);
                }
            }
            return buf;
        } catch (Exception e) {
            return src;
        }
    }

    // Load Mushaf Page Image with fallback sources & disk caching
    public static Bitmap loadMushafPageBitmapSync(Context ctx, int sourceIdx, int pageNum) {
        QuranData.MushafSource[] sources = QuranData.MUSHAF_SOURCES;
        int count = sources.length;
        for (int attempt = 0; attempt < 3; attempt++) {
            QuranData.MushafSource src = sources[(sourceIdx + attempt) % count];
            File imgDir = getCacheSubDir(ctx, "images_" + src.id);
            File imgFile = new File(imgDir, "page_" + pageNum + ".img");
            if (imgFile.exists() && imgFile.length() > 1000) {
                Bitmap bm = BitmapFactory.decodeFile(imgFile.getAbsolutePath());
                if (bm != null) return bm;
            }
            try {
                byte[] bytes = fetchBytes(src.getPageUrl(pageNum), 12000);
                if (bytes != null && bytes.length > 1000) {
                    writeFileBytes(imgFile, bytes);
                    Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                    if (bm != null) return bm;
                }
            } catch (Exception ignored) {}
        }
        return null;
    }
}
