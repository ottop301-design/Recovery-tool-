package de.recoverytool.app;

import android.app.*;
import com.spotify.android.appremote.api.*;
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
                String link=r.getUrl().toString();
                if(link.matches("https://i[.]scdn[.]co/image/[a-fA-F0-9]{32,80}")&&"GET".equals(r.getMethod())){
                    HttpURLConnection image=null;
                    try{
                        image=login.request(link);
                        if(image.getResponseCode()==200&&"image/jpeg".equalsIgnoreCase(image.getContentType()))
                            return new WebResourceResponse("image/jpeg",null,new ByteArrayInputStream(read(image.getInputStream(),LIMIT)));
                    }catch(Exception ignored){}finally{if(image!=null)image.disconnect();}
                }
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

        web.addJavascriptInterface(new UpdateBridge(), "NativeUpdate");
        setContentView(web);
        web.addJavascriptInterface(new Player(),"Player27");
        web.loadUrl(HOME);showRest(getIntent());login.receive(getIntent());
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
    private static final String REST_ACTION="de.recoverytool.app.stable.REST";
    private AlertDialog largeRest;
    private void showRest(Intent intent){
        if(!REST_ACTION.equals(intent.getAction()))return;
        intent.setAction(null);
        long end=getPreferences(0).getLong("restEnd",0);
        if(end<=System.currentTimeMillis()||end>System.currentTimeMillis()+3600000)return;
        if(largeRest!=null)largeRest.dismiss();
        android.widget.Chronometer display=new android.widget.Chronometer(this);
        display.setGravity(android.view.Gravity.CENTER);
        display.setTypeface(android.graphics.Typeface.MONOSPACE,android.graphics.Typeface.BOLD);
        display.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,getResources().getDisplayMetrics().widthPixels*.19f);
        display.setTextColor(0xff70f5db);
        display.setBackgroundColor(0xff071721);
        display.setPadding(0,55,0,55);
        display.setCountDown(true);
        display.setBase(android.os.SystemClock.elapsedRealtime()+end-System.currentTimeMillis());
        AlertDialog d=new AlertDialog.Builder(this,android.R.style.Theme_Material_Dialog_Alert)
         .setTitle("Satzpause").setView(display).setPositiveButton("Zum Training",null).create();
        largeRest=d;
        display.setOnChronometerTickListener(c->{if(System.currentTimeMillis()>=end)d.dismiss();});
        d.setOnDismissListener(x->display.stop());
        d.show();display.start();
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);showRest(i);login.receive(i);}
    // OAuth is handled only in native code. WebView receives playback information only.
    private final BrowserLogin login=new BrowserLogin();
    private class BrowserLogin {
        final String redirect="recoverytool://spotify/callback";
        final String accounts="https://accounts.spotify.com";
        final ExecutorService io=Executors.newSingleThreadExecutor();
        final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        android.content.SharedPreferences prefs(){return getSharedPreferences("music209",MODE_PRIVATE);}
        int epoch;
        boolean busy;
        String access="";
        long expires;
        final Runnable next=this::poll;
        boolean active(){return busy||prefs().contains("grant")||prefs().contains("state");}
        String encode(byte[] bytes){
            return android.util.Base64.encodeToString(bytes,11);
        }
        String random(){
            byte[] data=new byte[48];new java.security.SecureRandom().nextBytes(data);return encode(data);
        }
        void reset(){
            epoch++;busy=false;working=false;lists="";songs="";notice="";blockedUntil=0;access="";expires=0;handler.removeCallbacks(next);
            prefs().edit().clear().apply();
        }
        void open(String id,boolean includeLists){
            epoch++;busy=false;working=false;notice="";pause();
            try{
                String verifier=random(),state=random();
                String scopes="user-read-currently-playing user-modify-playback-state"+(includeLists?" playlist-read-private":"");
                String challenge=encode(java.security.MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
                prefs().edit().putString("requested",scopes).putString("state",state).putString("verifier",verifier)
                    .putLong("until",System.currentTimeMillis()+600000).putString("id",id).apply();
                Uri url=Uri.parse(accounts+"/authorize").buildUpon()
                    .appendQueryParameter("client_id",id).appendQueryParameter("response_type","code")
                    .appendQueryParameter("redirect_uri",redirect).appendQueryParameter("state",state)
                    .appendQueryParameter("scope",scopes)
                    .appendQueryParameter("code_challenge_method","S256").appendQueryParameter("code_challenge",challenge)
                    .appendQueryParameter("show_dialog","true").build();
                stateMessage("Im Browser bei Spotify anmelden und zustimmen. Bei Abbruch erneut auf Verbinden tippen.");
                startActivity(new Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE));
            }catch(Exception e){prefs().edit().remove("state").remove("verifier").apply();stateMessage("Browser konnte nicht geöffnet werden. Prüfe deinen Standardbrowser.");}
        }
        void receive(Intent i){
            Uri uri=i==null?null:i.getData();
            if(uri==null||!Intent.ACTION_VIEW.equals(i.getAction())||!uri.isHierarchical()
                ||!redirect.equals(uri.buildUpon().clearQuery().fragment(null).build().toString()))return;
            setIntent(new Intent(MainActivity.this,MainActivity.class));
            String state=prefs().getString("state",null);
            if(state==null||!state.equals(uri.getQueryParameter("state")))return;
            String code=uri.getQueryParameter("code"),verifier=prefs().getString("verifier","");
            boolean expired=System.currentTimeMillis()>prefs().getLong("until",0);
            prefs().edit().remove("state").remove("verifier").remove("until").apply();
            if(expired||code==null||code.isEmpty()||uri.getQueryParameter("error")!=null){
                stateMessage(expired?"Anmeldung abgelaufen. Bitte erneut verbinden.":"Anmeldung abgebrochen. Bitte erneut verbinden.");
                return;
            }
            stateMessage("Spotify prüft die Anmeldung …");
            authorize(code,verifier);
        }
        String protect(String value,boolean encrypt) throws Exception {
            String alias="recovery.spotify.v1";
            java.security.KeyStore store=java.security.KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if(encrypt&&!store.containsAlias(alias)){
                javax.crypto.KeyGenerator gen=javax.crypto.KeyGenerator.getInstance("AES","AndroidKeyStore");
                gen.init(new android.security.keystore.KeyGenParameterSpec.Builder(alias,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT|android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
                gen.generateKey();
            }
            javax.crypto.Cipher c=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            java.security.Key key=store.getKey(alias,null);
            if(encrypt){
                c.init(javax.crypto.Cipher.ENCRYPT_MODE,key);
                return encode(c.getIV())+"."+encode(c.doFinal(value.getBytes(StandardCharsets.UTF_8)));
            }
            int dot=value.indexOf('.');
            c.init(javax.crypto.Cipher.DECRYPT_MODE,key,new javax.crypto.spec.GCMParameterSpec(128,
                android.util.Base64.decode(value.substring(0,dot),11)));
            return new String(c.doFinal(android.util.Base64.decode(value.substring(dot+1),11)),StandardCharsets.UTF_8);
        }
        void schedule(int delay){
            handler.removeCallbacks(next);
            if(foreground&&!isDestroyed())handler.postDelayed(next,delay);
        }
        void pause(){handler.removeCallbacks(next);}
        void authorize(String code,String verifier){
            int task=epoch;busy=true;
            String id=prefs().getString("id",""),grant=prefs().getString("grant","");
            io.execute(()->{
                HttpURLConnection c=null;
                try{
                    String params="client_id="+Uri.encode(id)+(code==null
                        ?"&grant_type=refresh_token&refresh_token="+Uri.encode(protect(grant,false))
                        :"&grant_type=authorization_code&redirect_uri="+Uri.encode(redirect)+"&code="+Uri.encode(code)+"&code_verifier="+Uri.encode(verifier));
                    c=request(accounts+"/api/token");
                    c.setRequestMethod("POST");c.setDoOutput(true);
                    c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                    try(OutputStream out=c.getOutputStream()){out.write(params.getBytes(StandardCharsets.UTF_8));}
                    int status=c.getResponseCode();
                    if(status!=200){
                        handler.post(()->{
                            if(epoch!=task)return;
                            busy=false;
                            if(code==null&&(status==400||status==401))reset();
                            stateMessage("Spotify-Anmeldung fehlgeschlagen (HTTP "+status+"). Bitte erneut verbinden.");
                        });return;
                    }
                    JSONObject body=json(c);
                    String token=body.getString("access_token");
                    String scopes=body.optString("scope",prefs().getString(code==null?"scopes":"requested",""));
                    String saved=body.has("refresh_token")?protect(body.getString("refresh_token"),true):grant;
                    handler.post(()->{
                        if(epoch!=task)return;
                        busy=false;access=token;
                        prefs().edit().putString("scopes",scopes).apply();
                        expires=System.currentTimeMillis()+Math.max(30,body.optInt("expires_in",3600)-60)*1000L;
                        if(!saved.isEmpty())prefs().edit().putString("grant",saved).apply();
                        stateMessage("Spotify verbunden. Starte einen Titel.");
                        schedule(0);
                    });
                }catch(Exception e){
                    handler.post(()->{if(epoch==task){busy=false;stateMessage("Anmeldung fehlgeschlagen. Internet prüfen und erneut verbinden.");}});
                }finally{if(c!=null)c.disconnect();}
            });
        }
        HttpURLConnection request(String url)throws Exception{
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(7000);c.setReadTimeout(8000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            return c;
        }
        JSONObject json(HttpURLConnection c)throws Exception{
            return new JSONObject(new String(read(c.getInputStream(),1048576),StandardCharsets.UTF_8));
        }
                volatile String lists="",songs="",notice="";
        volatile boolean working;
        long blockedUntil;
        boolean scope(String name){
            return (" "+prefs().getString("scopes","")+" ").contains(" "+name+" ");
        }
        void action(String op,int value,String playlist){
            if(!foreground||working)return;
            boolean tracks="songs".equals(op),browsing="lists".equals(op)||tracks;
            if(tracks)songs="";
            if(!scope(browsing?"playlist-read-private":"user-modify-playback-state")){
                notice="Bitte zuerst die Spotify-Freigabe erweitern.";return;
            }
            if(System.currentTimeMillis()<blockedUntil){notice="Spotify bittet um eine kurze Pause.";return;}
            if(access.isEmpty()||System.currentTimeMillis()>=expires){
                poll();notice="Anmeldung wird aktualisiert. Gleich erneut tippen.";return;
            }
            String path,method="PUT",payload="";
            switch(op){
                case "lists":
                    if(value<0||value>100000)return;
                    path="me/playlists?limit=20&offset="+value;method="GET";break;
                case "songs":
                    if(value<0||value>100000||playlist==null||!playlist.matches("[A-Za-z0-9]{22}"))return;
                    path="playlists/"+playlist+"/items?limit=20&offset="+value;method="GET";break;
                case "shuffle":path="me/player/shuffle?state="+(value==1);break;
                case "ordered":case "random":case "song":case "playlist":
                    if(playlist==null||!playlist.matches("[A-Za-z0-9]{22}"))return;
                    path="me/player/play";payload="{\"context_uri\":\"spotify:playlist:"+playlist+"\""+(op.equals("song")?",\"offset\":{\"position\":"+Math.max(0,value)+"}":"")+"}";break;
                case "seek":path="me/player/seek?position_ms="+Math.max(0,value);break;
                case "next":case "previous":method="POST";path="me/player/"+op;break;
                case "play":case "pause":path="me/player/"+op;break;
                default:return;
            }
            int task=epoch;String token=access,verb=method,body=payload;
            working=true;notice=browsing?"Lade Playlists …":"";
            io.execute(()->{
                HttpURLConnection c=null;
                try{
                    if(op.equals("random")||op.equals("ordered")){
                        c=request("https://api.spotify.com/v1/me/player/shuffle?state="+op.equals("random"));
                        c.setRequestMethod("PUT");c.setRequestProperty("Authorization","Bearer "+token);
                        int response=c.getResponseCode();
                        if(response<200||response>=300){
                            handler.post(()->{if(task==epoch){working=false;notice="Reihenfolge nicht verfügbar ("+response+"). Spotify öffnen und Wiedergabe starten.";}});return;
                        }
                        c.disconnect();
                    }
                    c=request("https://api.spotify.com/v1/"+path);
                    c.setRequestMethod(verb);
                    c.setRequestProperty("Authorization","Bearer "+token);
                    if(!body.isEmpty()){
                        c.setRequestProperty("Content-Type","application/json");
                        c.setDoOutput(true);
                        try(OutputStream out=c.getOutputStream()){out.write(body.getBytes(StandardCharsets.UTF_8));}
                    }
                    int status=c.getResponseCode();
                    long retry=Math.max(30,c.getHeaderFieldInt("Retry-After",30))*1000L;
                    JSONObject page=new JSONObject();
                    if(browsing&&status==200){
                        JSONObject data=json(c);
                        org.json.JSONArray items=data.getJSONArray("items"),rows=new org.json.JSONArray();
                        for(int i=0;i<items.length();i++){
                            JSONObject p=items.optJSONObject(i);
                            if(tracks&&p!=null){
                                JSONObject t=p.optJSONObject("item");
                                if(t==null)t=p.optJSONObject("track");
                                if(t!=null&&!t.optBoolean("is_local")&&t.optBoolean("is_playable",true)){
                                    org.json.JSONArray artists=t.optJSONArray("artists");
                                    JSONObject artist=artists==null?null:artists.optJSONObject(0);
                                    rows.put(new JSONObject().put("name",t.optString("name")).put("pos",value+i)
                                        .put("artist",artist==null?"":artist.optString("name")).put("duration",t.optInt("duration_ms"))
                                        .put("id",t.optString("id")));
                                }
                            }else if(p!=null&&p.optString("id").matches("[A-Za-z0-9]{22}"))
                                rows.put(new JSONObject().put("id",p.getString("id")).put("name",p.optString("name","Playlist")));
                        }
                        page.put("context",tracks?playlist:"").put("rows",rows).put("offset",value).put("more",!data.isNull("next"));
                    }
                    handler.post(()->{
                        if(epoch!=task)return;
                        working=false;
                        if(status>=200&&status<300){
                            notice="";
                            if(tracks)songs=page.toString();else if(browsing)lists=page.toString();
                            else schedule(550);
                        }else if(status==401){expires=0;notice="Anmeldung wird erneuert. Gleich erneut tippen.";schedule(0);}
                        else if(tracks&&(status==404||status==403))notice="Spotify gibt diese Titelliste nicht frei. Öffne sie direkt in Spotify.";
                        else if(status==403)notice="Spotify erlaubt das gerade nicht. Premium und Freigabe prüfen.";
                        else if(status==404)notice="Kein aktives Gerät. Spotify öffnen, Musik starten und zurückkehren.";
                        else if(status==429){blockedUntil=System.currentTimeMillis()+retry;notice="Spotify bittet um eine Pause.";}
                        else notice="Spotify meldet Fehler "+status+". Bitte erneut versuchen.";
                    });
                }catch(Exception e){
                    handler.post(()->{if(epoch==task){working=false;notice="Spotify nicht erreichbar. Erneut versuchen.";}});
                }finally{if(c!=null)c.disconnect();}
            });
        }
void poll(){
            if(!foreground||busy||isDestroyed())return;
            if(prefs().contains("state")&&System.currentTimeMillis()>prefs().getLong("until",0))prefs().edit().remove("state").remove("verifier").apply();
            if(prefs().contains("state")&&!prefs().contains("grant")){
                stateMessage("Anmeldung offen. Im Browser bestätigen oder erneut auf Verbinden tippen.");return;
            }
            if(System.currentTimeMillis()>=expires){
                if(prefs().contains("grant"))authorize(null,null);
                return;
            }
            busy=true;
            int task=epoch;String token=access;
            io.execute(()->{
                HttpURLConnection c=null;
                try{
                    c=request("https://api.spotify.com/v1/me/player/currently-playing");
                    c.setRequestProperty("Authorization","Bearer "+token);
                    int status=c.getResponseCode();
                    JSONObject result=new JSONObject().put("status","Spotify verbunden. Starte einen Titel.");
                    if(status==200){
                        JSONObject data=json(c),item=data.optJSONObject("item");
                        if(item!=null){
                            org.json.JSONArray artists=item.optJSONArray("artists");
                            JSONObject artist=artists==null?null:artists.optJSONObject(0);
                            JSONObject album=item.optJSONObject("album");
                                org.json.JSONArray covers=album==null?null:album.optJSONArray("images");
                                if(covers!=null&&covers.optJSONObject(0)!=null)result.put("cover",covers.optJSONObject(0).optString("url"));
                                result.put("id",item.optString("id")).put("title",item.optString("name","Spotify")).put("artist",artist==null?"":artist.optString("name"))
                                .put("paused",!data.optBoolean("is_playing"))
                                .put("duration",item.optInt("duration_ms")).put("progress",data.optInt("progress_ms"))
                                .put("sample",System.currentTimeMillis());
                        }
                    }
                    int retry=Math.max(30,c.getHeaderFieldInt("Retry-After",30));
                    handler.post(()->{
                        if(task!=epoch)return;
                        busy=false;
                        if(status==401){expires=0;stateMessage("Sitzung abgelaufen. Bitte neu verbinden.");return;}
                        if(status==403){stateMessage("Spotify verweigert den Titelzugriff (403). Konto und Benutzerfreigabe prüfen.");return;}
                        if(status==429){stateMessage("Spotify bittet um eine Pause.");schedule(Math.min(retry,86400)*1000);return;}
                        if(status==200||status==204)musicState=result.toString();
                        else stateMessage("Spotify meldet HTTP "+status+". Neuer Versuch folgt.");
                        schedule(status>=400?30000:6000);
                    });
                }catch(Exception e){
                    handler.post(()->{if(task==epoch){busy=false;stateMessage("Spotify nicht erreichbar. Neuer Versuch folgt.");schedule(20000);}});
                }finally{if(c!=null)c.disconnect();}
            });
        }
    }
    private SpotifyAppRemote remote;
    private volatile String musicState="{}";
    private boolean connecting;
    private int attempt;
    private boolean foreground;
    private void stateMessage(String msg){
        musicState="{\"status\":"+JSONObject.quote(msg)+"}";
    }
    private void disconnectMusic(){
        ++attempt;connecting=false;
        SpotifyAppRemote old=remote;remote=null;
        if(old!=null)SpotifyAppRemote.disconnect(old);
    }
    private void failMusic(int token,Throwable cause){
        if(token!=attempt)return;
        disconnectMusic();
        String kind=cause==null?"Timeout":cause.getClass().getSimpleName();
        String msg;
        switch(kind){
            case "UserNotAuthorizedException":msg="Freigabe fehlt. Prüfe dein Spotify-Konto und bestätige den Zugriff in Spotify.";break;
            case "NotLoggedInException":msg="Melde dich zuerst in der Spotify-App an.";break;
            case "CouldNotFindSpotifyApp":msg="Installiere oder aktualisiere die Spotify-App.";break;
            case "Timeout":msg="Keine Antwort. Öffne Spotify, starte Musik und versuche es erneut.";break;
            case "AuthenticationFailedException":msg="Prüfe Client ID, Android-Paket, SHA-1 und Redirect URI im Dashboard.";break;
            default:msg="Verbindung unterbrochen. Starte Spotify und versuche es erneut.";
        }
        stateMessage(msg+" ("+kind+")");
    }
    private void connectMusic(boolean ask){
        String id=getPreferences(0).getString("spotifyId","");
        if(id.isEmpty()||!foreground||connecting||remote!=null&&remote.isConnected())return;
        if(!SpotifyAppRemote.isSpotifyInstalled(this)){
            stateMessage("Spotify-App nicht gefunden. Bitte Spotify auf diesem Gerät installieren und anmelden.");return;
        }
        int token=++attempt;
        connecting=true;stateMessage("Verbindung läuft … Bitte die Freigabe in Spotify bestätigen.");
        web.postDelayed(()->{if(token==attempt&&connecting)failMusic(token,null);},15000);
        try{
            ConnectionParams params=new ConnectionParams.Builder(id)
                .setRedirectUri("recoverytool://spotify/callback").showAuthView(ask).build();
            SpotifyAppRemote.connect(this,params,new Connector.ConnectionListener(){
                @Override public void onConnected(SpotifyAppRemote r){
                    runOnUiThread(()->{
                        if(token!=attempt||isDestroyed()){if(r!=remote)SpotifyAppRemote.disconnect(r);return;}
                        if(!foreground){SpotifyAppRemote.disconnect(r);disconnectMusic();stateMessage("Freigabe erhalten. Kehre zur App zurück.");return;}
                        remote=r;connecting=false;
                        stateMessage("Spotify verbunden. Warte auf Titel …");
                        try{
                            r.getPlayerApi().subscribeToPlayerState().setEventCallback(p->runOnUiThread(()->{
                                if(remote!=r||token!=attempt)return;
                                String title=p.track==null?"Spotify":p.track.name;
                                String artist=p.track==null||p.track.artist==null?"":p.track.artist.name;
                                musicState="{\"title\":"+JSONObject.quote(title)+",\"artist\":"+JSONObject.quote(artist)+",\"paused\":"+p.isPaused+"}";
                            })).setErrorCallback(e->runOnUiThread(()->failMusic(token,e)));
                            web.postDelayed(()->{if(token==attempt&&remote==r&&!musicState.contains("\"title\":"))failMusic(token,null);},15000);
                        }catch(RuntimeException e){failMusic(token,e);}
                    });
                }
                @Override public void onFailure(Throwable e){runOnUiThread(()->failMusic(token,e));}
            });
        }catch(RuntimeException e){failMusic(token,e);}
    }
    @Override protected void onStart(){super.onStart();foreground=true;if(login.active())login.poll();else connectMusic(false);}
    @Override protected void onStop(){
        foreground=false;login.pause();
        if(!connecting&&remote!=null){disconnectMusic();stateMessage("Spotify pausiert die Verbindung.");}
        super.onStop();
    }
    private class Player {
        @JavascriptInterface public String songs(){return login.songs;}
        @JavascriptInterface public int volume(){
            android.media.AudioManager audio=getSystemService(android.media.AudioManager.class);
            return Math.round(100f*audio.getStreamVolume(3)/Math.max(1,audio.getStreamMaxVolume(3)));
        }
        @JavascriptInterface public String features(){
            return (login.scope("user-modify-playback-state")?"C":"")+(login.scope("playlist-read-private")?"L":"");
        }
        @JavascriptInterface public String playlists(){return login.lists;}
        @JavascriptInterface public String hint(){return login.notice;}
        @JavascriptInterface public void spotify(String op,int value,String list){
            runOnUiThread(()->{
                if(!foreground||!hasWindowFocus()||!HOME.equals(web.getUrl())||op==null)return;
                if(op.equals("volume")){
                    try{
                        android.media.AudioManager a=getSystemService(android.media.AudioManager.class);
                        a.adjustStreamVolume(3,value<0?-1:1,0);
                    }catch(RuntimeException e){login.notice="Lautstärke am Gerät ändern.";}
                }else if((op.equals("trackLink")||op.equals("listLink"))&&list!=null&&list.matches("[A-Za-z0-9]{22}")){
                    try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://open.spotify.com/"+(op.equals("listLink")?"playlist/":"track/")+list)));}
                    catch(Exception e){login.notice="Spotify konnte nicht geöffnet werden.";}
                }else if(op.equals("launch")){
                    try{
                        Intent i=getPackageManager().getLaunchIntentForPackage("com.spotify.music");
                        if(i==null)throw new IllegalStateException();
                        login.notice="";startActivity(i);
                    }catch(Exception e){login.notice="Spotify-App nicht gefunden.";}
                }else if(op.equals("upgrade")){
                    String id=client();
                    if(id.isEmpty())return;
                    disconnectMusic();login.open(id,value==1||login.scope("playlist-read-private"));
                }else login.action(op,value,list);
            });
        }

        @JavascriptInterface public String status(){return musicState;}
        @JavascriptInterface public String client(){return getPreferences(0).getString("spotifyId","");}
        @JavascriptInterface public void configure(String id){configureMode(id,true);}
        @JavascriptInterface public void nativeLogin(String id){configureMode(id,false);}
        private void configureMode(String id,boolean browser){
            runOnUiThread(()->{
                if(!foreground||!HOME.equals(web.getUrl())||id==null||!id.matches("([0-9A-Fa-f]{32})?"))return;
                disconnectMusic();getPreferences(0).edit().putString("spotifyId",id).apply();
                login.reset();
                if(id.isEmpty())musicState="{}";
                else if(browser)login.open(id,false);
                else connectMusic(true);
            });
        }
        @JavascriptInterface public void press(int key){
            runOnUiThread(()->{
                if(!hasWindowFocus()||!HOME.equals(web.getUrl())||key<0||key>2)return;
                try{
                    if(remote!=null&&remote.isConnected()){
                        if(key==0)remote.getPlayerApi().skipPrevious();
                        else if(key==2)remote.getPlayerApi().skipNext();
                        else if(musicState.contains("\"paused\":true"))remote.getPlayerApi().resume();
                        else remote.getPlayerApi().pause();
                        return;
                    }
                    android.media.AudioManager audio=getSystemService(android.media.AudioManager.class);
                    int code=new int[]{android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS,android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,android.view.KeyEvent.KEYCODE_MEDIA_NEXT}[key];
                    long now=android.os.SystemClock.uptimeMillis();
                    for(int action:new int[]{0,1})audio.dispatchMediaKeyEvent(new android.view.KeyEvent(now,now,action,code,0));
                }catch(RuntimeException e){Toast.makeText(MainActivity.this,"Starte zuerst Musik in Spotify.",Toast.LENGTH_SHORT).show();}
            });
        }
    }
    private long until;
    private void countdown(long end, boolean ask) {
        until = end;
        getPreferences(0).edit().putLong("restEnd",end).apply();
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
        if(!manager.areNotificationsEnabled() || manager.getNotificationChannel("rest").getImportance()==NotificationManager.IMPORTANCE_NONE){
            Toast.makeText(this,"Bitte Satzpausen in den Benachrichtigungseinstellungen erlauben.",Toast.LENGTH_LONG).show();
            return;
        }
        Bundle extras = new Bundle();
        extras.putBoolean("android.requestPromotedOngoing", true);
        PendingIntent open = PendingIntent.getActivity(this,81,new Intent(this,MainActivity.class).setAction(REST_ACTION),PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this,"rest").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Satzpause").setContentIntent(open).setOngoing(true)
            .setContentText("Satzpause läuft").setColor(0xff29dfcf).setCategory("stopwatch").setVisibility(Notification.VISIBILITY_PUBLIC)
            .setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOnlyAlertOnce(true).setTimeoutAfter(remaining).addExtras(extras).build();
        manager.notify(81,n);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==81){
            if(results.length>0&&results[0]==0)countdown(until,false);
            else Toast.makeText(this,"Ohne Benachrichtigungen bleibt der Timer in der App.",Toast.LENGTH_LONG).show();
        }
    }
    private class UpdateBridge {
        @JavascriptInterface public void timer(long end){
            runOnUiThread(() -> countdown(end,true));
        }
        @JavascriptInterface public void restSettings(){
            runOnUiThread(()->{
                if(!hasWindowFocus()||!HOME.equals(web.getUrl()))return;
                try{
                    Intent i=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName());
                    startActivity(i);
                }catch(Exception e){Toast.makeText(MainActivity.this,"Öffne die App-Info in Android.",Toast.LENGTH_LONG).show();}
            });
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
        login.epoch++;login.pause();login.io.shutdownNow();worker.shutdownNow();
        web.removeJavascriptInterface("Player27");if(largeRest!=null)largeRest.dismiss();web.removeJavascriptInterface("NativeUpdate");
        web.destroy();
        super.onDestroy();
    }
}
