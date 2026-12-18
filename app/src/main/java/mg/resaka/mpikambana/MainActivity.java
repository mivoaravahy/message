package mg.resaka.mpikambana;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {

    private static final int CHOIX_FICHIER = 1;
    private WebView web;
    private ValueCallback<Uri[]> rappelFichier;
    private volatile boolean premierPlan = false;
    static final String CANAL_MSG = "messages";

    private final java.util.HashMap<String, Integer> comptes = new java.util.HashMap<>();

    private android.webkit.PermissionRequest demandeMedia;
    private volatile boolean sansVerrou = false;
    private boolean aVerrouiller = false;
    private android.os.CancellationSignal bioAnnul;
    private int bioId = 0;

    private boolean bioDispo() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.hardware.biometrics.BiometricManager bm = getSystemService(android.hardware.biometrics.BiometricManager.class);
                return bm != null && bm.canAuthenticate() == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
            } else if (Build.VERSION.SDK_INT >= 23) {
                android.hardware.fingerprint.FingerprintManager fm = getSystemService(android.hardware.fingerprint.FingerprintManager.class);
                return fm != null && fm.isHardwareDetected() && fm.hasEnrolledFingerprints();
            }
        } catch (Exception e) { }
        return false;
    }

    private void bioStop() {
        bioId++;
        try { if (bioAnnul != null) bioAnnul.cancel(); } catch (Exception e) { }
        bioAnnul = null;
    }

    private void bioRes(final boolean ok) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.bioRes&&window.bioRes(" + ok + ")", null); });
    }

    @SuppressWarnings("deprecation")
    private void bioLancer(String titre, String annuler) {
        bioStop();
        if (!bioDispo()) { bioRes(false); return; }
        final int mon = bioId;
        bioAnnul = new android.os.CancellationSignal();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.hardware.biometrics.BiometricPrompt p = new android.hardware.biometrics.BiometricPrompt.Builder(this)
                        .setTitle(titre)
                        .setNegativeButton(annuler, getMainExecutor(), (d, w) -> { if (mon == bioId) bioRes(false); })
                        .build();
                p.authenticate(bioAnnul, getMainExecutor(), new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { if (mon == bioId) bioRes(true); }
                    @Override public void onAuthenticationError(int code, CharSequence msg) { if (mon == bioId) bioRes(false); }
                });
            } else {
                android.hardware.fingerprint.FingerprintManager fm = getSystemService(android.hardware.fingerprint.FingerprintManager.class);
                fm.authenticate(null, bioAnnul, 0, new android.hardware.fingerprint.FingerprintManager.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(android.hardware.fingerprint.FingerprintManager.AuthenticationResult r) { if (mon == bioId) bioRes(true); }
                    @Override public void onAuthenticationError(int code, CharSequence msg) { if (mon == bioId) bioRes(false); }
                }, null);
            }
        } catch (Exception e) { bioRes(false); }
    }

    private class Pont {
        @JavascriptInterface
        public boolean biometrieDispo() { return bioDispo(); }

        @JavascriptInterface
        public void biometrie(final String titre, final String annuler) { runOnUiThread(() -> bioLancer(titre, annuler)); }

        @JavascriptInterface
        public void biometrieStop() { runOnUiThread(() -> bioStop()); }

        @SuppressWarnings("deprecation")
        @JavascriptInterface
        public void audioAppel(final boolean actif, final boolean hautParleur) {
            runOnUiThread(() -> {
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (actif) {
                        am.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
                        am.setSpeakerphoneOn(hautParleur);
                        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } else {
                        am.setSpeakerphoneOn(false);
                        am.setMode(android.media.AudioManager.MODE_NORMAL);
                        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    }
                } catch (Exception e) { }
            });
        }

        @JavascriptInterface
        public void notifier(String cle, String texte, String textePluriel) {
            if (premierPlan) return;
            int n;
            synchronized (comptes) {
                Integer c = comptes.get(cle);
                n = (c == null ? 0 : c) + 1;
                comptes.put(cle, n);
            }
            String t = n > 1 ? textePluriel.replace("{n}", String.valueOf(n)) : texte;
            afficherNotif(cle, t);
        }
    }

    private void effacerNotifs() {
        java.util.ArrayList<String> cles;
        synchronized (comptes) { cles = new java.util.ArrayList<>(comptes.keySet()); comptes.clear(); }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        for (String k : cles) nm.cancel(Math.abs(k.hashCode()));
    }

    private void afficherNotif(String cle, String texte) {
        String titre = "Soya message";
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(CANAL_MSG, "Hafatra", NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(c);
            b = new Notification.Builder(this, CANAL_MSG);
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        }
        Intent ouvrir = new Intent(this, MainActivity.class);
        ouvrir.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, ouvrir, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = b.setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(titre)
                .setContentText(texte)
                .setStyle(new Notification.BigTextStyle().bigText(texte))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(Math.abs(cle.hashCode()), n);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sch = u.getScheme();
                if ("file".equals(sch) || "data".equals(sch) || "blob".equals(sch)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (ActivityNotFoundException e) { }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (rappelFichier != null) rappelFichier.onReceiveValue(null);
                rappelFichier = cb;
                sansVerrou = true;
                try {
                    startActivityForResult(p.createIntent(), CHOIX_FICHIER);
                } catch (Exception e) {
                    rappelFichier = null;
                    sansVerrou = false;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final android.webkit.PermissionRequest req) {
                runOnUiThread(() -> {
                    try {
                        if (!"file".equals(req.getOrigin().getScheme())) { req.deny(); return; }
                        java.util.ArrayList<String> besoin = new java.util.ArrayList<>();
                        for (String r : req.getResources()) {
                            if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) besoin.add(Manifest.permission.RECORD_AUDIO);
                            if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) besoin.add(Manifest.permission.CAMERA);
                        }
                        if (besoin.isEmpty()) {
                            req.grant(req.getResources());
                        } else {
                            if (demandeMedia != null) demandeMedia.deny();
                            demandeMedia = req;
                            requestPermissions(besoin.toArray(new String[0]), 8);
                        }
                    } catch (Exception e) {
                        try { req.deny(); } catch (Exception x) { }
                    }
                });
            }
        });

        web.addJavascriptInterface(new Pont(), "AndroidApp");

        // Fahazoan-dalana: fampandrenesana (Android 13+) sy fitahirizana (Android 9-)
        java.util.ArrayList<String> mila = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) mila.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) mila.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (!mila.isEmpty()) requestPermissions(mila.toArray(new String[0]), 7);

        try {
            android.content.SharedPreferences sp = getSharedPreferences("soya", MODE_PRIVATE);
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (!sp.getBoolean("batterie", false) && pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                sp.edit().putBoolean("batterie", true).apply();
                Intent bat = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
                startActivity(bat);
            }
        } catch (Exception e) { }

        try {
            Intent sv = new Intent(this, ServiceVeille.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(sv); else startService(sv);
        } catch (Exception e) { }

        // Telechargement des sary (data: URL)
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            if (url != null && url.startsWith("data:")) enregistrerData(url, mime);
        });

        if (b != null) web.restoreState(b);
        else web.loadUrl("file:///android_asset/index.html");
    }

    private void enregistrerData(String url, String mime) {
        try {
            int virgule = url.indexOf(',');
            byte[] octets = Base64.decode(url.substring(virgule + 1), Base64.DEFAULT);
            String type = (mime == null || mime.isEmpty()) ? "image/jpeg" : mime;
            String nom = "resaka_" + System.currentTimeMillis() + ".jpg";
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, nom);
                cv.put(MediaStore.Downloads.MIME_TYPE, type);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new Exception("uri");
                try (OutputStream os = getContentResolver().openOutputStream(uri)) { os.write(octets); }
            } else {
                File dossier = checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                        ? Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        : getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                dossier.mkdirs();
                try (OutputStream os = new FileOutputStream(new File(dossier, nom))) { os.write(octets); }
            }
            Toast.makeText(this, "Voatahiry ao amin'ny Downloads", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Tsy nahomby ny fampidinana", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        sansVerrou = false;
        if (req == CHOIX_FICHIER && rappelFichier != null) {
            rappelFichier.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            rappelFichier = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("(function(){return !!(window.retourAndroid && window.retourAndroid());})()", r -> {
            if (!"true".equals(r)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override protected void onPause() { super.onPause(); premierPlan = false; if (web != null) web.resumeTimers(); }
    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != 8 || demandeMedia == null) return;
        android.webkit.PermissionRequest r = demandeMedia;
        demandeMedia = null;
        try {
            java.util.ArrayList<String> ok = new java.util.ArrayList<>();
            for (String x : r.getResources()) {
                if (android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) ok.add(x);
                if (android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(x) && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ok.add(x);
            }
            if (ok.isEmpty()) r.deny(); else r.grant(ok.toArray(new String[0]));
        } catch (Exception e) { }
    }

    @Override protected void onStop() {
        super.onStop();
        bioStop();
        aVerrouiller = !sansVerrou;
        if (aVerrouiller && web != null) web.evaluateJavascript("window.verrouiller&&window.verrouiller()", null);
    }
    @Override protected void onResume() {
        super.onResume(); premierPlan = true; effacerNotifs();
        if (web != null) {
            web.onResume(); web.resumeTimers();
            web.evaluateJavascript("window.auReveil&&window.auReveil(" + aVerrouiller + ")", null);
        }
        aVerrouiller = false;
    }
}
