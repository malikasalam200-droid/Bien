package com.table.rec;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.text.InputType;
import android.util.Base64;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

public class MainActivity extends Activity {
    static final int SR = 16000;
    static final int BG = 0xFFFFF7E0, YELLOW = 0xFFFBE6A2, OLIVE = 0xFF9AA23C, DKG = 0xFF2E6B4E, WHITE = 0xFFFFFFFF, INK = 0xFF2B2A1E;
    static final int GREEN = 0xFF166534, RED = 0xFFB91C1C, ORANGE = 0xFFB45309;

    TextView status, dbTxt, devTxt, msg, urlTxt, hdrLive, hdrCount, liveState, listTxt, listenState, bStart, bProof, bLive, bListen;
    EditText etIp;
    ProgressBar bar;
    View[] pages = new View[5];
    TextView[] navs = new TextView[5];
    TextView usersTxt;
    int curTab = 0;
    boolean isAdmin = false;
    AudioRecord rec;
    volatile boolean running = false, live = false, listening = false;
    ServerSocket server;
    Socket ls;
    final List<Cl> clients = new CopyOnWriteArrayList<>();
    final Handler ui = new Handler(Looper.getMainLooper());
    int phase = 0;
    long since = 0, t0 = 0, okSince = 0, lastUpd = 0;
    boolean signalOk = false, confirmed = false;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    GradientDrawable round(int c, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(r));
        return g;
    }

    LinearLayout card(ViewGroup parent, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(round(color, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        parent.addView(c, lp);
        return c;
    }

    TextView tv(ViewGroup r, String s, int size, int color, boolean bold) {
        TextView x = new TextView(this);
        x.setText(s);
        x.setTextSize(size);
        x.setTextColor(color);
        x.setPadding(0, dp(4), 0, dp(4));
        if (bold) x.setTypeface(null, android.graphics.Typeface.BOLD);
        r.addView(x);
        return x;
    }

    TextView btn(ViewGroup r, String s, int bg, int fg) {
        TextView x = tv(r, s, 16, fg, true);
        x.setGravity(Gravity.CENTER);
        x.setPadding(dp(12), dp(14), dp(12), dp(14));
        x.setBackground(round(bg, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        x.setLayoutParams(lp);
        return x;
    }

    void en(View v, boolean on) { v.setEnabled(on); v.setAlpha(on ? 1f : 0.4f); }

    LinearLayout page(FrameLayout f, int i) {
        ScrollView sv = new ScrollView(this);
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(dp(16), dp(4), dp(16), dp(16));
        sv.addView(in);
        f.addView(sv);
        pages[i] = sv;
        return in;
    }

    void show(int k) {
        curTab = k;
        if (k == 3) refreshUsers();
        if (k == 4) refreshRecs();
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
            navs[i].setBackground(i == k ? round(YELLOW, 16) : null);
        }
    }

    static final String ADMIN_EMAIL = "sossoukouam@gmail.com";
    SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("auth", MODE_PRIVATE);
        recOn = prefs.getBoolean("recOn", true);
        deviceId = prefs.getString("dev", null);
        if (deviceId == null) { deviceId = UUID.randomUUID().toString(); prefs.edit().putString("dev", deviceId).apply(); }
        String e = prefs.getString("session", null);
        String u = e == null ? null : prefs.getString("u:" + e, null);
        if (u != null) buildMain(u.split("\\|")[0], e.equals(ADMIN_EMAIL));
        else showAuth(false);
    }

    EditText field(ViewGroup r, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(INK);
        e.setSingleLine(true);
        r.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    String hash(String salt, String pin) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((salt + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    void logout() {
        prefs.edit().remove("session").apply();
        recreate();
    }

    void showAuth(final boolean login) {
        onAuth = true;
        authLogin = login;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(48), dp(16), dp(16));
        tv(root, "Kouamé direct", 26, INK, true);
        LinearLayout c = card(root, YELLOW);
        tv(c, login ? "Connexion" : "Inscription", 20, INK, true);
        final EditText n = login ? null : field(c, "Nom", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final EditText m = field(c, "Email", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText p = field(c, "Code PIN (4 à 6 chiffres)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        final TextView err = tv(c, "", 14, RED, false);
        TextView go = btn(c, login ? "Se connecter" : "S’inscrire", DKG, WHITE);
        TextView sw = tv(root, login ? "Je n’ai pas de compte : m’inscrire" : "J’ai déjà un compte : me connecter", 15, DKG, true);
        sw.setGravity(Gravity.CENTER);
        sw.setPadding(0, dp(16), 0, dp(16));
        sw.setOnClickListener(v -> showAuth(!login));
        go.setOnClickListener(v -> {
            String email = m.getText().toString().trim().toLowerCase();
            String pin = p.getText().toString().trim();
            if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) { err.setText("Email invalide."); return; }
            if (!pin.matches("\\d{4,6}")) { err.setText("Le PIN doit avoir 4 à 6 chiffres."); return; }
            String u = prefs.getString("u:" + email, null);
            if (login) {
                if (u == null && email.equals(ADMIN_EMAIL)) {
                    String salt = Long.toHexString(new SecureRandom().nextLong());
                    u = "Administrateur|" + salt + "|" + hash(salt, pin);
                    prefs.edit().putString("u:" + email, u).apply();
                }
                if (u == null) { err.setText("Compte introuvable. Inscrivez-vous."); return; }
                String[] a = u.split("\\|");
                if (!hash(a[1], pin).equals(a[2])) { err.setText("PIN incorrect."); return; }
                prefs.edit().putString("session", email).apply();
                buildMain(a[0], email.equals(ADMIN_EMAIL));
            } else {
                String name = n.getText().toString().trim().replace("|", " ");
                if (name.isEmpty()) { err.setText("Entrez votre nom."); return; }
                if (u != null) { err.setText("Cet email est déjà inscrit. Connectez-vous."); return; }
                String salt = Long.toHexString(new SecureRandom().nextLong());
                prefs.edit().putString("u:" + email, name + "|" + salt + "|" + hash(salt, pin)).putString("session", email).apply();
                buildMain(name, email.equals(ADMIN_EMAIL));
            }
        });
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.addView(root);
        setContentView(sv);
    }

    void buildListen(LinearLayout parent) {
        LinearLayout rc = card(parent, YELLOW);
        tv(rc, "Écouter la diffusion en direct", 18, INK, true);
        etIp = new EditText(this);
        etIp.setHint("Adresse locale (vide = Internet)");
        etIp.setTextColor(INK);
        etIp.setSingleLine(true);
        rc.addView(etIp, new LinearLayout.LayoutParams(-1, -2));
        bListen = btn(rc, "▶ Écouter", DKG, WHITE);
        listenState = tv(rc, "", 14, INK, false);
        bListen.setOnClickListener(v -> toggleListen());
    }

    // ====== SUPABASE (diffusion par Internet) : remplissez ces 2 lignes ======
    static final String SUPABASE_URL = "https://hvjgqaxejqnvgvefjhnj.supabase.co";
    static final String SUPABASE_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Imh2amdxYXhlanFudmd2ZWZqaG5qIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ0OTQ0MzgsImV4cCI6MjExMDA3MDQzOH0.aX7HZsdFP6wQESB8u1tbacMhLGqLY7cvG4u5LWXl7vY";
    static final String CHANNEL = "diffusion-table";
    final OkHttpClient http = new OkHttpClient();
    final OkHttpClient upHttp = http.newBuilder().writeTimeout(120, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build();

    // ====== Base de données (Supabase) + enregistrement de la diffusion ======
    static final int PART_SEC = 1800; // une partie = 30 minutes (~5 Mo en AMR-WB)
    static final int AMR_FRAME = 61; // octets par trame AMR-WB 23,85 kbit/s (20 ms)
    static final String BUCKET = "diffusion-recordings";
    final ExecutorService uploader = Executors.newSingleThreadExecutor();
    final java.util.Set<String> queued = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());
    volatile Recorder recorder;
    volatile File activeRec;
    volatile int recSecs = 0, recPart = 0, upOk = 0, netListeners = 0, remoteListeners = 0, peakListeners = 0, pollGen = 0;
    volatile boolean remoteLive = false;
    volatile String netNames = "", sessionId = null, recErr = "";
    boolean recOn = true;
    String deviceId, userName = "";
    LinearLayout recList;
    TextView recTxt, bRec, recHint, playingRow;
    String playingLab = "";
    MediaPlayer mp;
    WebSocket ws;
    volatile boolean sbOpen = false;
    volatile long lastRx = 0;
    AudioTrack sbTrack;
    int sbRef = 1;
    final byte[] acc = new byte[3200];
    int accN = 0;
    boolean onAuth = false, authLogin = false;

    boolean sbConfigured() { return !SUPABASE_URL.contains("VOTRE"); }

    static byte ulaw(int pcm) {
        int sign = (pcm >> 8) & 0x80;
        if (sign != 0) pcm = -pcm;
        if (pcm > 32635) pcm = 32635;
        pcm += 0x84;
        int exp = 7;
        for (int m = 0x4000; (pcm & m) == 0 && exp > 0; m >>= 1) exp--;
        int mant = (pcm >> (exp + 3)) & 0x0F;
        return (byte) ~(sign | (exp << 4) | mant);
    }

    static short unulaw(byte u) {
        int x = ~u & 0xFF;
        int v = (((x & 0x0F) << 3) + 0x84) << ((x >> 4) & 7);
        v -= 0x84;
        return (short) ((x & 0x80) != 0 ? -v : v);
    }

    void sbConnect(final boolean listener) {
        sbClose();
        String url = SUPABASE_URL.replace("https://", "wss://") + "/realtime/v1/websocket?apikey=" + SUPABASE_KEY + "&vsn=1.0.0";
        ws = http.newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
            @Override
            public void onOpen(final WebSocket w, Response r) {
                w.send("{\"topic\":\"realtime:" + CHANNEL + "\",\"event\":\"phx_join\",\"payload\":{\"config\":{\"broadcast\":{\"ack\":false,\"self\":false},\"presence\":{\"key\":\"\"},\"private\":false}},\"ref\":\"1\",\"join_ref\":\"1\"}");
                sbOpen = true;
                new Thread(() -> {
                    while (sbOpen && ws == w) {
                        try { Thread.sleep(25000); } catch (Exception e) { return; }
                        if (sbOpen && ws == w) w.send("{\"topic\":\"phoenix\",\"event\":\"heartbeat\",\"payload\":{},\"ref\":\"" + (++sbRef) + "\"}");
                    }
                }).start();
            }

            @Override
            public void onMessage(WebSocket w, String t) { if (listener) sbReceive(t); }

            @Override
            public void onFailure(WebSocket w, Throwable e, Response r) {
                if (w == ws) sbOpen = false;
                ui.post(() -> { if (listening) listenState.setText("⛔ Connexion Internet perdue"); });
            }

            @Override
            public void onClosed(WebSocket w, int c, String m) { if (w == ws) sbOpen = false; }
        });
    }

    void sbClose() {
        sbOpen = false;
        WebSocket w = ws;
        ws = null;
        if (w != null) try { w.close(1000, null); } catch (Exception e) { }
    }

    void sbSend(byte[] u) {
        WebSocket w = ws;
        if (w == null || !sbOpen || w.queueSize() > 200000) return;
        w.send("{\"topic\":\"realtime:" + CHANNEL + "\",\"event\":\"broadcast\",\"payload\":{\"type\":\"broadcast\",\"event\":\"a\",\"payload\":{\"d\":\""
                + Base64.encodeToString(u, Base64.NO_WRAP) + "\"}},\"ref\":\"" + (++sbRef) + "\"}");
    }

    void sbReceive(String t) {
        try {
            JSONObject o = new JSONObject(t);
            if (!"broadcast".equals(o.optString("event"))) return;
            JSONObject p = o.getJSONObject("payload");
            if (!"a".equals(p.optString("event"))) return;
            byte[] u = Base64.decode(p.getJSONObject("payload").getString("d"), Base64.DEFAULT);
            short[] pcm = new short[u.length];
            for (int i = 0; i < u.length; i++) pcm[i] = unulaw(u[i]);
            AudioTrack tr = sbTrack;
            if (tr != null) { tr.write(pcm, 0, pcm.length); lastRx = SystemClock.uptimeMillis(); }
        } catch (Exception e) { }
    }

    void listenSb() {
        if (live) { listenState.setText("Arrêtez d’abord la diffusion pour écouter."); return; }
        listening = true;
        bListen.setText("⏹ Arrêter");
        listenState.setText("Connexion à Internet…");
        int min = Math.max(AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 16000);
        sbTrack = new AudioTrack(AudioManager.STREAM_MUSIC, SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, min, AudioTrack.MODE_STREAM);
        sbTrack.play();
        lastRx = 0;
        sbConnect(true);
        new Thread(() -> {
            int i = 0;
            while (listening) {
                if (i++ % 5 == 0) {
                    String r = rpc("diffusion_ping", "{\"p_device\":\"" + deviceId + "\",\"p_name\":" + JSONObject.quote(userName) + "}");
                    if (r != null) applyStatus(r);
                }
                try { Thread.sleep(1000); } catch (Exception e) { }
            }
        }).start();
        new Thread(() -> {
            while (listening) {
                try { Thread.sleep(1000); } catch (Exception e) { }
                final boolean on = lastRx != 0 && SystemClock.uptimeMillis() - lastRx < 3000;
                ui.post(() -> {
                    if (listening) listenState.setText(sbOpen ? (on ? "🔊 Réception du direct · " + remoteListeners + " 👂" : (remoteLive ? "⏳ Diffusion en cours, connexion au son…" : "⏳ Connecté, aucune diffusion pour le moment")) : "⛔ Connexion Internet perdue");
                });
            }
        }).start();
    }

    void stopSb() {
        sbClose();
        AudioTrack t = sbTrack;
        sbTrack = null;
        try { if (t != null) { t.stop(); t.release(); } } catch (Exception e) { }
    }

    void refreshUsers() {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, ?> en : prefs.getAll().entrySet()) {
            if (en.getKey().startsWith("u:"))
                sb.append("• ").append(String.valueOf(en.getValue()).split("\\|")[0]).append(" — ").append(en.getKey().substring(2)).append("\n");
        }
        usersTxt.setText(sb.length() == 0 ? "Aucun inscrit" : sb.toString());
    }

    @Override
    public void onBackPressed() {
        if (onAuth && authLogin) showAuth(false);
        else if (isAdmin && curTab != 0) show(0);
        else super.onBackPressed();
    }

    void buildMain(final String name, final boolean admin) {
        isAdmin = admin;
        userName = name;
        onAuth = false;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(0, dp(28), 0, 0);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dp(16), dp(8), dp(16), dp(8));
        TextView title = tv(hdr, "Kouamé direct", 22, INK, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        if (!admin) {
            TextView u = tv(hdr, "👤 " + name, 14, INK, true);
            u.setBackground(round(YELLOW, 20));
            u.setPadding(dp(12), dp(6), dp(12), dp(6));
        } else {
        hdrLive = tv(hdr, "⏹ Arrêté", 14, INK, true);
        hdrLive.setBackground(round(YELLOW, 20));
        hdrLive.setPadding(dp(12), dp(6), dp(12), dp(6));
        hdrCount = tv(hdr, "👂 0", 14, INK, true);
        hdrCount.setBackground(round(YELLOW, 20));
        hdrCount.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.leftMargin = dp(8);
        hdrCount.setLayoutParams(cp);
        }
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout fr = new FrameLayout(this);
        root.addView(fr, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (!admin) {
            LinearLayout pu = page(fr, 0);
            LinearLayout wc = card(pu, YELLOW);
            tv(wc, "Bonjour " + name, 20, INK, true);
            tv(wc, "Appuyez sur « Écouter » pour entendre le direct.", 14, INK, false);
            buildListen(pu);
            TextView out = btn(pu, "Se déconnecter", OLIVE, WHITE);
            out.setOnClickListener(v -> logout());
            setContentView(root);
            return;
        }

        // Page 0 : Table
        LinearLayout p0 = page(fr, 0);
        LinearLayout hero = card(p0, YELLOW);
        tv(hero, "Sortie REC de la table", 20, INK, true);
        status = tv(hero, "⏹ Arrêté", 18, INK, true);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(80);
        hero.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        dbTxt = tv(hero, "Niveau : —", 14, INK, false);
        devTxt = tv(hero, "Entrée : —", 14, INK, false);
        LinearLayout steps = card(p0, WHITE);
        tv(steps, "Étapes", 18, INK, true);
        bStart = btn(steps, "1. Écouter l’entrée du téléphone", OLIVE, WHITE);
        bProof = btn(steps, "2. Test de preuve : le son vient de la table", DKG, WHITE);
        en(bProof, false);
        msg = tv(steps, "Faites l’étape 1 avec du son sur la table (micro ou musique MP3).", 14, INK, false);
        TextView out = btn(p0, "Se déconnecter", OLIVE, WHITE);
        out.setOnClickListener(v -> logout());

        // Page 1 : En direct
        LinearLayout p1 = page(fr, 1);
        LinearLayout lc = card(p1, OLIVE);
        tv(lc, "Diffusion en direct", 20, WHITE, true);
        liveState = tv(lc, "⏹ Aucune diffusion en cours", 16, WHITE, false);
        bLive = btn(lc, "3. Démarrer la diffusion", WHITE, INK);
        en(bLive, false);
        urlTxt = tv(lc, "", 15, WHITE, true);
        LinearLayout rcard = card(p1, WHITE);
        tv(rcard, "Enregistrement de la diffusion", 18, INK, true);
        bRec = btn(rcard, "", OLIVE, WHITE);
        recTxt = tv(rcard, "", 14, INK, false);
        bRec.setOnClickListener(v -> {
            if (live) return;
            recOn = !recOn;
            prefs.edit().putBoolean("recOn", recOn).apply();
            updRecBtn();
        });
        updRecBtn();
        LinearLayout ic = card(p1, WHITE);
        tv(ic, "Comment écouter", 18, INK, true);
        tv(ic, "Les auditeurs ouvrent le lien dans un navigateur, ou bien utilisent l’onglet Récepteurs de cette application sur un autre téléphone (même Wi-Fi ou partage de connexion).", 14, INK, false);

        // Page 2 : Récepteurs
        LinearLayout p2 = page(fr, 2);
        LinearLayout ac = card(p2, WHITE);
        tv(ac, "Auditeurs connectés", 18, INK, true);
        listTxt = tv(ac, "Aucun auditeur", 14, INK, false);
        buildListen(p2);
        LinearLayout p3 = page(fr, 3);
        LinearLayout uc = card(p3, WHITE);
        tv(uc, "Inscrits sur cet appareil", 18, INK, true);
        usersTxt = tv(uc, "", 14, INK, false);
        LinearLayout p4 = page(fr, 4);
        buildRecs(p4);

        // Barre du bas
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(OLIVE);
        nav.setPadding(dp(8), dp(8), dp(8), dp(8));
        String[] names = {"🎚️\nTable", "🔴\nDirect", "👂\nRécepteurs", "📋\nInscrits", "💾\nEnreg."};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView n = new TextView(this);
            n.setText(names[i]);
            n.setGravity(Gravity.CENTER);
            n.setTextSize(11);
            n.setTextColor(INK);
            n.setPadding(0, dp(6), 0, dp(6));
            n.setOnClickListener(v -> show(k));
            nav.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            navs[i] = n;
        }
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        show(0);

        bStart.setOnClickListener(v -> {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            else startCapture();
        });
        bProof.setOnClickListener(v -> {
            phase = 1; since = 0; confirmed = false;
            t0 = SystemClock.uptimeMillis();
            en(bProof, false);
        });
        bLive.setOnClickListener(v -> toggleLive());
        retryPending();
    }

    void set(String t, int c) { status.setText(t); status.setTextColor(c); }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startCapture();
        else set("⛔ Permission micro refusée", RED);
    }

    AudioRecord make(int src, int buf) {
        try {
            AudioRecord r = new AudioRecord(src, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buf);
            if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
            r.release();
        } catch (Exception e) { }
        return null;
    }

    void startCapture() {
        if (running) return;
        int buf = Math.max(AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 8000);
        rec = make(MediaRecorder.AudioSource.UNPROCESSED, buf);
        if (rec == null) rec = make(MediaRecorder.AudioSource.MIC, buf);
        if (rec == null) { set("⛔ Impossible d’ouvrir l’entrée audio", RED); return; }
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioDeviceInfo ext = null;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            int ty = d.getType();
            if (ty == AudioDeviceInfo.TYPE_WIRED_HEADSET || ty == AudioDeviceInfo.TYPE_USB_DEVICE
                    || ty == AudioDeviceInfo.TYPE_USB_HEADSET || ty == AudioDeviceInfo.TYPE_LINE_ANALOG) ext = d;
        }
        if (ext != null) {
            rec.setPreferredDevice(ext);
            devTxt.setText("Entrée : ✅ externe (" + ext.getProductName() + ")");
        } else {
            devTxt.setText("Entrée : ⚠️ aucune entrée externe détectée, micro interne utilisé ? Vérifiez le câble.");
        }
        rec.startRecording();
        running = true;
        en(bStart, false);
        new Thread(this::loop).start();
    }

    void loop() {
        short[] s = new short[800];
        while (running) {
            int n = rec.read(s, 0, s.length);
            if (n <= 0) continue;
            double sum = 0;
            int pk = 0;
            for (int i = 0; i < n; i++) {
                int v = s[i];
                sum += (double) v * v;
                int a = Math.abs(v);
                if (a > pk) pk = a;
            }
            final double db = 20 * Math.log10(Math.sqrt(sum / n) / 32768.0 + 1e-9);
            final double peak = pk / 32768.0;
            Recorder rc = recorder;
            if (live && (!clients.isEmpty() || rc != null)) {
                ByteBuffer bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < n; i++) bb.putShort(s[i]);
                byte[] d = bb.array();
                for (Cl c : clients) c.q.offer(d);
                if (rc != null) rc.add(d);
            }
            if (live && sbOpen) {
                for (int i = 0; i < n; i++) {
                    acc[accN++] = ulaw(s[i]);
                    if (accN == acc.length) { sbSend(acc.clone()); accN = 0; }
                }
            }
            ui.post(() -> tick(db, peak));
        }
    }

    void tick(double db, double pk) {
        long now = SystemClock.uptimeMillis();
        bar.setProgress((int) Math.max(0, Math.min(80, db + 80)));
        dbTxt.setText("Niveau : " + Math.round(db) + " dB");
        if (db > -50) { if (okSince == 0) okSince = now; } else okSince = 0;
        signalOk = okSince != 0 && now - okSince > 1500;
        if (phase == 0) {
            if (pk > 0.98) set("🔴 Saturé : baissez le niveau REC de la table", RED);
            else if (signalOk) {
                set(confirmed ? "✅ CONFIRMÉ : le son vient bien de la table (REC)" : "✅ Signal reçu de la table", GREEN);
                en(bProof, true);
                en(bLive, true);
            } else if (db > -65) set("⚠️ Signal très faible", ORANGE);
            else set("⛔ Aucun signal : parlez dans un micro ou lancez une musique", RED);
        } else proof(db, now);
        if (now - lastUpd > 1000) { lastUpd = now; refresh(); }
    }

    void refresh() {
        int tot = clients.size() + netListeners;
        if (tot > peakListeners) peakListeners = tot;
        hdrLive.setText(live ? "🔴 EN DIRECT" : "⏹ Arrêté");
        hdrCount.setText("👂 " + tot);
        liveState.setText(live ? "🔴 EN DIRECT" + (sbOpen ? " · ☁️ Internet" : "") + " : " + clients.size() + " auditeur(s) en local, " + netListeners + " par Internet" : "⏹ Aucune diffusion en cours");
        StringBuilder sb = new StringBuilder();
        long now = SystemClock.uptimeMillis();
        for (Cl c : clients) sb.append("• ").append(c.s.getInetAddress().getHostAddress()).append("  (").append((now - c.t) / 1000).append(" s)\n");
        sb.append(netNames);
        listTxt.setText(sb.length() == 0 ? "Aucun auditeur" : sb.toString());
        updRecBtn();
        en(bRec, !live);
        String rt = recorder != null ? "🔴 Enregistrement AMR en cours : partie " + recPart + " · " + fmt(recSecs) : (recOn ? "Prêt à enregistrer (AMR) à la prochaine diffusion." : "Enregistrement désactivé.");
        if (!recErr.isEmpty()) rt += "\n" + recErr;
        int pend = pendingCount();
        rt += "\n☁️ " + upOk + " partie(s) envoyée(s) sur Supabase" + (pend > 0 ? " · ⏳ " + pend + " en attente d’envoi" : "");
        if (!sbConfigured()) rt += "\n⚠️ Supabase pas encore configuré : les fichiers restent sur le téléphone.";
        recTxt.setText(rt);
    }

    void proof(double db, long now) {
        if (now - t0 > 30000) { phase = 0; msg.setText("Temps écoulé. Recommencez le test."); return; }
        if (phase == 1) {
            set("👉 Baissez à fond les curseurs MAIN OUT de la table", ORANGE);
            msg.setText("Étape A : le niveau doit tomber au silence.");
            if (db < -65) { if (since == 0) since = now; if (now - since > 1200) { phase = 2; since = 0; } } else since = 0;
        } else if (phase == 2) {
            set("👉 Remontez les curseurs MAIN OUT", ORANGE);
            msg.setText("Étape B : le niveau doit remonter.");
            if (db > -50) { if (since == 0) since = now; if (now - since > 1200) phase = 3; } else since = 0;
        } else {
            confirmed = true;
            phase = 0;
            msg.setText("Le niveau a suivi vos curseurs : la liaison REC fonctionne.");
        }
    }

    void toggleLive() {
        if (!live) {
            try { server = new ServerSocket(8080); } catch (IOException e) { urlTxt.setText("Port 8080 indisponible."); return; }
            live = true;
            peakListeners = 0;
            netListeners = 0;
            netNames = "";
            sessionId = UUID.randomUUID().toString();
            final String sid = sessionId;
            bLive.setText("Arrêter la diffusion");
            urlTxt.setText("Lien local pour les auditeurs :\n" + addrs() + (sbConfigured() ? "Internet : les utilisateurs appuient sur « Écouter »." : "Internet : renseignez Supabase dans le code."));
            if (sbConfigured()) {
                sbConnect(false);
                new Thread(() -> rpc("diffusion_start", "{\"p_session\":\"" + sid + "\"}")).start();
            }
            if (recOn) {
                Recorder r = new Recorder(sid);
                recorder = r;
                r.start();
            }
            startPoll();
            new Thread(() -> {
                while (live) {
                    try {
                        final Socket s = server.accept();
                        new Thread(() -> serve(s)).start();
                    } catch (IOException e) { break; }
                }
            }).start();
        } else {
            live = false;
            try { server.close(); } catch (Exception e) { }
            for (Cl c : clients) c.close();
            sbClose();
            clients.clear();
            final String sid = sessionId;
            final int peak = peakListeners;
            Recorder r = recorder;
            recorder = null;
            if (r != null) r.finish();
            if (sbConfigured() && sid != null)
                new Thread(() -> rpc("diffusion_stop", "{\"p_session\":\"" + sid + "\",\"p_peak\":" + peak + "}")).start();
            netListeners = 0;
            netNames = "";
            bLive.setText("3. Démarrer la diffusion");
            urlTxt.setText("");
        }
        refresh();
    }

    String addrs() {
        StringBuilder sb = new StringBuilder();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && !a.isLoopbackAddress())
                        sb.append("http://").append(a.getHostAddress()).append(":8080\n");
        } catch (Exception e) { }
        return sb.length() == 0 ? "Aucun réseau détecté" : sb.toString();
    }

    void serve(Socket s) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream()));
            String line = r.readLine();
            OutputStream o = s.getOutputStream();
            if (line != null && line.contains("/live.wav")) {
                o.write("HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".getBytes());
                ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
                h.put("RIFF".getBytes()).putInt(0x7FFFFFFF).put("WAVEfmt ".getBytes()).putInt(16)
                        .putShort((short) 1).putShort((short) 1).putInt(SR).putInt(SR * 2)
                        .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(0x7FFFFFFF);
                o.write(h.array());
                o.flush();
                Cl c = new Cl(s, o);
                clients.add(c);
                c.start();
            } else {
                String html = "<!DOCTYPE html><meta name=viewport content='width=device-width,initial-scale=1'>"
                        + "<body style='font-family:sans-serif;text-align:center;padding:30px;background:#fff7e0'><h2>Son en direct</h2>"
                        + "<audio controls autoplay src='/live.wav' style='width:100%'></audio>";
                byte[] b = html.getBytes("UTF-8");
                o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length
                        + "\r\nConnection: close\r\n\r\n").getBytes());
                o.write(b);
                o.flush();
                s.close();
            }
        } catch (Exception e) {
            try { s.close(); } catch (Exception x) { }
        }
    }

    void toggleListen() {
        if (listening) {
            listening = false;
            stopSb();
            new Thread(() -> rpc("diffusion_leave", "{\"p_device\":\"" + deviceId + "\"}")).start();
            try { ls.close(); } catch (Exception e) { }
            bListen.setText("▶ Écouter");
            listenState.setText("");
            return;
        }
        final String a = etIp.getText().toString().trim();
        if (a.isEmpty()) { if (sbConfigured()) listenSb(); else listenState.setText("Entrez l’adresse locale de la diffusion."); return; }
        listening = true;
        bListen.setText("⏹ Arrêter");
        listenState.setText("Connexion…");
        new Thread(() -> {
            AudioTrack t = null;
            try {
                String host = a.replace("http://", "").replace("/", "");
                int port = 8080;
                if (host.contains(":")) {
                    port = Integer.parseInt(host.substring(host.indexOf(':') + 1));
                    host = host.substring(0, host.indexOf(':'));
                }
                ls = new Socket(host, port);
                ls.getOutputStream().write(("GET /live.wav HTTP/1.1\r\nHost: " + host + "\r\n\r\n").getBytes());
                InputStream in = ls.getInputStream();
                int w = 0;
                while (w != 0x0D0A0D0A) {
                    int c = in.read();
                    if (c < 0) throw new IOException();
                    w = (w << 8) | c;
                }
                for (int i = 0; i < 44; i++) in.read();
                int min = Math.max(AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 16000);
                t = new AudioTrack(AudioManager.STREAM_MUSIC, SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, min, AudioTrack.MODE_STREAM);
                t.play();
                ui.post(() -> listenState.setText("🔊 Réception du direct en cours"));
                byte[] buf = new byte[3200];
                while (listening) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    t.write(buf, 0, n);
                }
            } catch (Exception e) {
                ui.post(() -> listenState.setText("⛔ Connexion impossible : vérifiez l’adresse et le Wi-Fi"));
            } finally {
                listening = false;
                try { if (t != null) { t.stop(); t.release(); } } catch (Exception e) { }
                ui.post(() -> bListen.setText("▶ Écouter"));
            }
        }).start();
    }

    // ====== Supabase : appels à la base de données (fonctions SQL) ======
    String rpc(String fn, String body) {
        if (!sbConfigured()) return null;
        try {
            Request r = new Request.Builder().url(SUPABASE_URL + "/rest/v1/rpc/" + fn)
                    .header("apikey", SUPABASE_KEY).header("Authorization", "Bearer " + SUPABASE_KEY)
                    .post(RequestBody.create(body, MediaType.get("application/json"))).build();
            try (Response x = http.newCall(r).execute()) {
                String t = x.body() != null ? x.body().string() : "";
                return x.isSuccessful() ? t : null;
            }
        } catch (Exception e) { return null; }
    }

    void applyStatus(String t) {
        try {
            JSONObject o = new JSONObject(t);
            remoteLive = o.optBoolean("is_live");
            remoteListeners = o.optInt("listeners");
            JSONArray a = o.optJSONArray("names");
            StringBuilder sb = new StringBuilder();
            if (a != null) for (int i = 0; i < a.length(); i++) sb.append("• ").append(a.optString(i)).append("  (Internet)\n");
            netNames = sb.toString();
        } catch (Exception e) { }
    }

    void startPoll() {
        final int g = ++pollGen;
        final String sid = sessionId;
        new Thread(() -> {
            int i = 0;
            while (live && g == pollGen) {
                String t = rpc("diffusion_beat", "{\"p_session\":\"" + sid + "\"}");
                if (t != null) { applyStatus(t); netListeners = remoteListeners; }
                if (++i % 12 == 0) retryPending();
                try { Thread.sleep(5000); } catch (Exception e) { return; }
            }
        }).start();
    }

    // ====== Enregistrement de la diffusion ======
    String fmt(int s) {
        return s >= 3600 ? (s / 3600) + " h " + (s % 3600) / 60 + " min" : (s / 60) + " min " + (s % 60) + " s";
    }

    void updRecBtn() {
        bRec.setText(recOn ? "⏺ Enregistrement activé (toucher pour désactiver)" : "⏹ Enregistrement désactivé (toucher pour activer)");
    }

    File recDir() {
        File d = new File(getFilesDir(), "rec");
        d.mkdirs();
        return d;
    }

    int pendingCount() {
        File[] fs = recDir().listFiles((d, nm) -> nm.endsWith(".awb"));
        if (fs == null) return 0;
        int c = 0;
        for (File f : fs) if (!f.equals(activeRec)) c++;
        return c;
    }

    void retryPending() {
        if (!sbConfigured()) return;
        File[] fs = recDir().listFiles((d, nm) -> nm.endsWith(".awb") && nm.length() == 44);
        if (fs == null) return;
        for (File f : fs) if (!f.equals(activeRec)) queueUpload(f);
    }

    void queueUpload(final File f) {
        if (f == null || !queued.add(f.getName())) return;
        uploader.execute(() -> {
            try { upload(f); } finally { queued.remove(f.getName()); }
        });
    }

    void upload(File f) {
        if (!sbConfigured() || !f.exists()) return;
        try {
            String n = f.getName(); // <session>_<partie>.awb
            String sid = n.substring(0, 36);
            int part = Integer.parseInt(n.substring(37, 40));
            String path = sid + "/" + n.substring(37);
            Request r = new Request.Builder().url(SUPABASE_URL + "/storage/v1/object/" + BUCKET + "/" + path)
                    .header("apikey", SUPABASE_KEY).header("Authorization", "Bearer " + SUPABASE_KEY)
                    .post(RequestBody.create(f, MediaType.get("audio/amr-wb"))).build();
            boolean ok;
            try (Response x = upHttp.newCall(r).execute()) {
                String t = x.body() != null ? x.body().string() : "";
                ok = x.isSuccessful() || t.contains("Duplicate");
            }
            if (!ok) return;
            long secs = Math.max(0, (f.length() - 9) / AMR_FRAME / 50);
            String res = rpc("diffusion_add_recording", "{\"p_session\":\"" + sid + "\",\"p_part\":" + part
                    + ",\"p_path\":\"" + path + "\",\"p_seconds\":" + secs + ",\"p_size\":" + f.length() + "}");
            if (res != null) { upOk++; f.delete(); }
        } catch (Exception e) { }
    }

    class Recorder extends Thread {
        final String sid;
        final byte[] END = new byte[0];
        final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<>();
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        MediaCodec enc;
        FileOutputStream f;
        File cur;
        int part = 0;
        long bytesInPart = 0, totalBytes = 0, pts = 0;

        Recorder(String sid) { this.sid = sid; recErr = ""; }

        void add(byte[] d) { if (q.size() < 4000) q.offer(d); }

        void finish() { q.offer(END); }

        void openPart() throws IOException {
            part++;
            cur = new File(recDir(), sid + "_" + String.format("%03d", part) + ".awb");
            activeRec = cur;
            recPart = part;
            f = new FileOutputStream(cur);
            f.write("#!AMR-WB\n".getBytes());
            bytesInPart = 0;
        }

        void closePart() {
            try { if (f != null) { f.flush(); f.close(); } } catch (Exception e) { }
            f = null;
            activeRec = null;
            if (cur != null) queueUpload(cur);
            cur = null;
        }

        boolean drain(boolean waitEos) throws IOException {
            int tries = 0;
            while (true) {
                int oi = enc.dequeueOutputBuffer(info, waitEos ? 10000 : 0);
                if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!waitEos || ++tries > 300) return false;
                    continue;
                }
                if (oi < 0) continue;
                ByteBuffer ob = enc.getOutputBuffer(oi);
                boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (info.size > 0 && ob != null && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (f == null) openPart();
                    byte[] b = new byte[info.size];
                    ob.position(info.offset);
                    ob.get(b);
                    f.write(b);
                    bytesInPart += b.length;
                    totalBytes += b.length;
                    recSecs = (int) (totalBytes / AMR_FRAME / 50);
                }
                enc.releaseOutputBuffer(oi, false);
                if (bytesInPart >= (long) PART_SEC * 50 * AMR_FRAME) closePart();
                if (eos) return true;
            }
        }

        @Override
        public void run() {
            try {
                enc = MediaCodec.createEncoderByType("audio/amr-wb");
                MediaFormat fm = MediaFormat.createAudioFormat("audio/amr-wb", SR, 1);
                fm.setInteger(MediaFormat.KEY_BIT_RATE, 23850);
                enc.configure(fm, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                enc.start();
                while (true) {
                    byte[] d = q.take();
                    if (d == END) break;
                    int off = 0;
                    while (off < d.length) {
                        int ii = enc.dequeueInputBuffer(10000);
                        if (ii >= 0) {
                            ByteBuffer ib = enc.getInputBuffer(ii);
                            ib.clear();
                            int len = Math.min(ib.remaining(), d.length - off);
                            ib.put(d, off, len);
                            enc.queueInputBuffer(ii, 0, len, pts, 0);
                            pts += (long) (len / 2) * 1000000L / SR;
                            off += len;
                        }
                        drain(false);
                    }
                }
                int ii = -1;
                for (int k = 0; k < 50 && ii < 0; k++) {
                    ii = enc.dequeueInputBuffer(10000);
                    if (ii < 0) drain(false);
                }
                if (ii >= 0) {
                    enc.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                    drain(true);
                }
            } catch (Exception e) {
                recErr = "⚠️ Enregistrement AMR interrompu : " + e.getClass().getSimpleName();
            } finally {
                try { if (enc != null) { enc.stop(); enc.release(); } } catch (Exception e) { }
                closePart();
            }
        }
    }

    // ====== Onglet Enregistrements ======
    void buildRecs(LinearLayout p) {
        LinearLayout c = card(p, WHITE);
        tv(c, "Enregistrements des diffusions", 18, INK, true);
        TextView rf = btn(c, "↻ Actualiser", OLIVE, WHITE);
        recHint = tv(c, "", 14, INK, false);
        recList = new LinearLayout(this);
        recList.setOrientation(LinearLayout.VERTICAL);
        c.addView(recList, new LinearLayout.LayoutParams(-1, -2));
        rf.setOnClickListener(v -> { retryPending(); refreshRecs(); });
    }

    void refreshRecs() {
        if (!sbConfigured()) { recHint.setText("Supabase pas encore configuré dans le code."); return; }
        recHint.setText("Chargement…");
        new Thread(() -> {
            final String t = rpc("diffusion_list_recordings", "{}");
            ui.post(() -> showRecs(t));
        }).start();
    }

    void showRecs(String t) {
        stopPlay();
        recList.removeAllViews();
        if (t == null) { recHint.setText("⛔ Impossible de charger la liste (Internet ?)."); return; }
        try {
            JSONArray a = new JSONArray(t);
            recHint.setText(a.length() == 0 ? "Aucun enregistrement pour le moment." : "Touchez une partie pour l’écouter. Tout est effacé 20 min après la fin du direct.");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                tv(recList, "🎙️ " + o.optString("label"), 16, INK, true);
                JSONArray ps = o.optJSONArray("parts");
                if (ps == null) continue;
                for (int j = 0; j < ps.length(); j++) {
                    JSONObject pp = ps.getJSONObject(j);
                    final String url = SUPABASE_URL + "/storage/v1/object/public/" + BUCKET + "/" + pp.getString("path");
                    final String lab = "Partie " + pp.optInt("part") + " · " + fmt(pp.optInt("seconds"));
                    final TextView row = tv(recList, "▶ " + lab, 15, DKG, false);
                    row.setPadding(dp(8), dp(10), dp(8), dp(10));
                    row.setOnClickListener(v -> play(row, url, lab));
                }
            }
        } catch (Exception e) { recHint.setText("⛔ Liste illisible."); }
    }

    void stopPlay() {
        try { if (mp != null) mp.release(); } catch (Exception e) { }
        mp = null;
        if (playingRow != null) playingRow.setText("▶ " + playingLab);
        playingRow = null;
    }

    void play(final TextView row, String url, final String lab) {
        boolean same = row == playingRow;
        stopPlay();
        if (same) return;
        playingRow = row;
        playingLab = lab;
        row.setText("⏳ " + lab);
        try {
            mp = new MediaPlayer();
            mp.setDataSource(url);
            mp.setOnPreparedListener(m -> { m.start(); row.setText("⏹ " + lab); });
            mp.setOnCompletionListener(m -> stopPlay());
            mp.setOnErrorListener((m, w, x) -> {
                try { m.release(); } catch (Exception e) { }
                mp = null;
                playingRow = null;
                row.setText("⛔ " + lab);
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            mp = null;
            playingRow = null;
            row.setText("⛔ " + lab);
        }
    }

    class Cl extends Thread {
        final Socket s;
        final OutputStream o;
        final long t = SystemClock.uptimeMillis();
        final BlockingQueue<byte[]> q = new ArrayBlockingQueue<>(60);

        Cl(Socket s, OutputStream o) { this.s = s; this.o = o; }

        @Override
        public void run() {
            try { while (true) o.write(q.take()); } catch (Exception e) { } finally { close(); clients.remove(this); }
        }

        void close() {
            try { s.close(); } catch (Exception e) { }
            interrupt();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        running = false;
        live = false;
        listening = false;
        sbClose();
        Recorder rr = recorder;
        recorder = null;
        if (rr != null) rr.finish();
        stopPlay();
        try { if (server != null) server.close(); } catch (Exception e) { }
        try { rec.stop(); rec.release(); } catch (Exception e) { }
    }
}
