package de.recoverytool.app;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.AtomicFile;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final String HOME = "https://appassets.androidplatform.net/recovery/index.html";
    private static final String BASE = "https://raw.githubusercontent.com/ottop301-design/Recovery-tool-/main/";
    private static final int EXPORT = 32, IMPORT = 33, LIMIT = 2 * 1024 * 1024;
    private static final Pattern VERSION = Pattern.compile("data-version=\"([0-9]+)\"");
    private WebView web;
    private AtomicFile updatedHtml;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile int pendingVersion = 0;
    private volatile String pendingHash = "";
    private String exportText;
    private ValueCallback<Uri[]> fileChooser;

    @Override public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        updatedHtml = new AtomicFile(new File(getFilesDir(), "web-index.html"));
        web = new WebView(this);
        web.setBackgroundColor(0xff071321);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true); // Android document picker only
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                return !HOME.equals(r.getUrl().toString());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
                if (HOME.equals(r.getUrl().toString()) && "GET".equals(r.getMethod())) {
                    try {
                        return new WebResourceResponse("text/html", "UTF-8", 200, "OK",
                                Collections.singletonMap("Cache-Control", "no-store"),
                                new ByteArrayInputStream(currentHtml()));
                    } catch (Exception ex) { /* fail closed */ }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                        Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                                       FileChooserParams params) {
                if (fileChooser != null) fileChooser.onReceiveValue(null);
                fileChooser = callback;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.setType("application/json");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(i, IMPORT); }
                catch (Exception ex) { fileChooser.onReceiveValue(null); fileChooser = null; }
                return true;
            }
        });
        web.addJavascriptInterface(new MusicBridge(),"Music26");
        web.addJavascriptInterface(new UpdateBridge(), "NativeUpdate");
        setContentView(web);
        web.loadUrl(HOME);
    }
    private static byte[] read(InputStream input, int limit) throws Exception {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) != -1) {
                if (out.size() + n > limit) throw new Exception("size");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
    private byte[] currentHtml() throws Exception {
        byte[] base = read(getAssets().open("index.html"), LIMIT);
        if (updatedHtml.getBaseFile().exists()) {
            try {
                byte[] candidate = read(updatedHtml.openRead(), LIMIT);
                if (version(candidate) >= version(base)) return candidate;
            } catch (Exception ignored) {}
        }
        return base;
    }
    private static int version(byte[] bytes) throws Exception {
        Matcher m = VERSION.matcher(new String(bytes, StandardCharsets.UTF_8));
        if (!m.find()) throw new Exception("version");
        return Integer.parseInt(m.group(1));
    }
    private static byte[] get(String exactFile, int max) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(BASE + exactFile).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(18000);
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (conn.getResponseCode() != 200) throw new Exception("HTTP " + conn.getResponseCode());
            return read(conn.getInputStream(), max);
        } finally { conn.disconnect(); }
    }
    private static String hash(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder out = new StringBuilder();
        for (byte b : digest) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
    private void status(String msg, boolean ready) {
        runOnUiThread(() -> {
            if (!isFinishing() && HOME.equals(web.getUrl())) web.evaluateJavascript(
                    "window.nativeUpdateStatus && window.nativeUpdateStatus(" + JSONObject.quote(msg) + "," + ready + ")", null);
        });
    }
    private long until;
    private void countdown(long end, boolean ask) {
        until = end;
        NotificationManager manager = getSystemService(NotificationManager.class);
        long remaining = end - System.currentTimeMillis();
        if (remaining <= 0 || remaining > 3600000) { manager.cancel(81); return; }
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            if (ask) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 81);
            return;
        }
        NotificationChannel channel = new NotificationChannel("rest", "Satzpause", NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null,null);
        channel.enableVibration(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
        Bundle extras = new Bundle();
        extras.putBoolean("android.requestPromotedOngoing", true);
        PendingIntent open = PendingIntent.getActivity(this,81,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this,"rest").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Satzpause").setContentIntent(open).setOngoing(true)
            .setCategory("stopwatch").setVisibility(Notification.VISIBILITY_PUBLIC)
            .setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOnlyAlertOnce(true).setTimeoutAfter(remaining).addExtras(extras).build();
        manager.notify(81,n);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==81) countdown(until,false);
    }
    public static class MusicAccess extends android.service.notification.NotificationListenerService {}
    private final class MusicBridge {
        private android.content.ComponentName listener() {
            return new android.content.ComponentName(MainActivity.this, MusicAccess.class);
        }
        private android.media.session.MediaController spotify(){
            android.media.session.MediaSessionManager m=getSystemService(android.media.session.MediaSessionManager.class);
            for(android.media.session.MediaController c:m.getActiveSessions(listener()))
                if("com.spotify.music".equals(c.getPackageName()))return c;
            return null;
        }
        @JavascriptInterface public String status(){
            try {
                android.media.session.MediaController c=spotify();
                if(c==null)return "idle";
                android.media.MediaMetadata m=c.getMetadata();
                android.media.session.PlaybackState p=c.getPlaybackState();
                JSONObject o=new JSONObject();
                if(m!=null){
                    o.put("title",m.getString(android.media.MediaMetadata.METADATA_KEY_TITLE));
                    o.put("artist",m.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST));
                }
                o.put("playing",p!=null&&p.getState()==android.media.session.PlaybackState.STATE_PLAYING);
                o.put("actions",p==null?0:p.getActions());
                return o.toString();
            } catch(SecurityException e){return "access";} catch(Exception e){return "error";}
        }
        @JavascriptInterface public void press(String action){
            runOnUiThread(()->{
                try{
                    if(!hasWindowFocus()||!HOME.equals(web.getUrl()))return;
                    if("access".equals(action)){
                        startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));return;
                    }
                    android.media.session.MediaController c=spotify();
                    if(c==null)return;
                    android.media.session.MediaController.TransportControls t=c.getTransportControls();
                    switch(action){
                        case "play":t.play();break;
                        case "pause":t.pause();break;
                        case "next":t.skipToNext();break;
                        case "prev":t.skipToPrevious();break;
                    }
                }catch(Exception e){Toast.makeText(MainActivity.this,"Spotify nicht erreichbar",Toast.LENGTH_SHORT).show();}
            });
        }
    }
    private class UpdateBridge {
        @JavascriptInterface public void timer(long end){
            runOnUiThread(() -> countdown(end,true));
        }
        private volatile int pendingApk;
        private int nativeVersion() throws Exception {
            return getPackageManager().getPackageInfo(getPackageName(),0).versionCode;
        }
        private int availableApk() throws Exception {
            HttpURLConnection conn=(HttpURLConnection)new URL("https://api.github.com/repos/ottop301-design/Recovery-tool-/releases/latest").openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setRequestProperty("Cache-Control","no-cache");
            try {
                if(conn.getResponseCode()==404)return 0;
                if(conn.getResponseCode()!=200)throw new Exception("Release check");
                JSONObject obj=new JSONObject(new String(read(conn.getInputStream(),262144),StandardCharsets.UTF_8));
                String tag=obj.getString("tag_name");
                if(!tag.matches("stable-[0-9]{1,9}"))return 0;
                return Integer.parseInt(tag.substring(7));
            } finally {conn.disconnect();}
        }
        @JavascriptInterface public int androidBuild(){
            try{return nativeVersion();}catch(Exception e){return 0;}
        }
        @JavascriptInterface public void check() {
            worker.execute(() -> {
                try {
                    pendingVersion = 0;
                    pendingApk = 0;
                    boolean partial=false;
                    try{
                        int build=availableApk();
                        if(build>nativeVersion()){
                            pendingApk=build;
                            status("Android-Update verfügbar. Zur Installation die APK im Browser herunterladen und öffnen.",true);
                            return;
                        }
                    }catch(Exception e){partial=true;}
                    JSONObject v = new JSONObject(new String(get("version.json", 16384), StandardCharsets.UTF_8));
                    int next = v.getInt("version");
                    String h = v.getString("sha256");
                    if (!h.matches("[a-f0-9]{64}")) throw new Exception("hash");
                    if (next > version(currentHtml())) {
                        pendingHash = h; pendingVersion = next;
                        status("Ein Funktionsupdate ist verfügbar.", true);
                    } else if(partial)status("Funktionen aktuell. Android-Prüfung bitte später wiederholen.",false);else status("Du verwendest die aktuell veröffentlichte Version.", false);
                } catch (Exception e) { status("Update-Prüfung nicht möglich. Bitte Internetverbindung prüfen.", false); }
            });
        }
        @JavascriptInterface public void apply() {
            int build=pendingApk;
            if(build>0){
                runOnUiThread(()->{
                    if(!hasWindowFocus()||!HOME.equals(web.getUrl()))return;
                    try{
                        Uri uri=Uri.parse("https://github.com/ottop301-design/Recovery-tool-/releases/download/stable-"+build+"/Recovery-Tool.apk");
                        startActivity(new Intent(Intent.ACTION_VIEW,uri));
                    }catch(Exception e){status("Bitte einen Browser installieren.",true);}
                });
                return;
            }
            worker.execute(() -> {
                try {
                    int next = pendingVersion;
                    if (next <= version(currentHtml())) throw new Exception("version");
                    byte[] content = get("index.html", LIMIT);
                    if (version(content) != next || !hash(content).equals(pendingHash)) throw new Exception("hash mismatch");
                    FileOutputStream out = updatedHtml.startWrite();
                    try { out.write(content); updatedHtml.finishWrite(out); }
                    catch (Exception ex) { updatedHtml.failWrite(out); throw ex; }
                    pendingVersion = 0;
                    runOnUiThread(() -> { if (!isFinishing()) web.reload(); });
                } catch (Exception e) {
                    status("Update konnte nicht geladen werden. Die bisherige Version bleibt erhalten. Bitte erneut prüfen.", false);
                }
            });
        }
        @JavascriptInterface public void exportData(String json) {
            if (json == null || json.length() > 5_000_000) return;
            runOnUiThread(() -> {
                exportText = json;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "Recovery-Tool-Sicherung.json");
                try { startActivityForResult(i, EXPORT); }
                catch (Exception ex) { exportText = null; Toast.makeText(MainActivity.this,"Export nicht möglich",Toast.LENGTH_SHORT).show(); }
            });
        }
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (requestCode == IMPORT && fileChooser != null) {
            fileChooser.onReceiveValue(uri == null ? null : new Uri[]{uri});
            fileChooser = null;
        } else if (requestCode == EXPORT) {
            String content = exportText; exportText = null;
            if (uri != null && content != null) worker.execute(() -> {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new Exception();
                    out.write(content.getBytes(StandardCharsets.UTF_8));
                    runOnUiThread(() -> Toast.makeText(this,"Sicherung gespeichert",Toast.LENGTH_SHORT).show());
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this,"Sicherung nicht gespeichert",Toast.LENGTH_SHORT).show());
                }
            });
        }
    }
    @Override public void onBackPressed() {
        web.evaluateJavascript("window.goBackInApp && window.goBackInApp()", result -> {
            if (!"true".equals(result)) super.onBackPressed();
        });
    }
    @Override protected void onDestroy() {
        worker.shutdownNow();
        web.removeJavascriptInterface("Music26");web.removeJavascriptInterface("NativeUpdate");
        web.destroy();
        super.onDestroy();
    }
}
