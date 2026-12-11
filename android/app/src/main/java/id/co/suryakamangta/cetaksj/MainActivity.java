package id.co.suryakamangta.cetaksj;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;

/**
 * Surat Jalan Container – PT. Surya Kamangta.
 * WebView yang membuka web app suryakamangta.co.id/cetak-sj, ditambah:
 *  - refresh cache otomatis setiap kali versi web app di server berubah,
 *  - cek & pasang pembaruan APK otomatis (dari rilis GitHub "sj-latest"),
 *  - buka / bagikan PDF Surat Jalan (WA, dll.) dan upload foto SJ TTD.
 */
public class MainActivity extends Activity {

    private static final String HOST = "https://suryakamangta.co.id";
    private static final String START_URL = HOST + "/cetak-sj/";
    private static final String WEB_VER_URL = HOST + "/cetak-sj/api.php?a=ver";
    private static final String APK_VER_URL = "https://github.com/suryakamangta/cetak-sj/releases/download/latest/version.json";
    private static final long CEK_JEDA_MS = 15 * 60 * 1000L; // cek pembaruan paling sering tiap 15 menit
    private static final int REQ_FILE = 12;

    private WebView web;
    private ValueCallback<Uri[]> fileCb;
    private SharedPreferences pref;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long terakhirCek = 0;
    private File apkSiap;          // APK pembaruan yang sudah diunduh, menunggu dipasang
    private boolean dialogTampil = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 21) getWindow().setStatusBarColor(Color.parseColor("#1f2f7a"));
        pref = getSharedPreferences("sj", MODE_PRIVATE);

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " SKCetakSJ/" + BuildConfig.VERSION_NAME);
        CookieManager.getInstance().setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "SKApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (Build.VERSION.SDK_INT >= 21 && req.isForMainFrame()) tampilOffline();
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView view, int code, String desc, String failingUrl) {
                if (failingUrl != null && failingUrl.startsWith(START_URL)) tampilOffline();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return arahkan(req.getUrl().toString());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return arahkan(url);
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try {
                    Intent i = params.createIntent();
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(Intent.createChooser(i, "Pilih foto / file SJ"), REQ_FILE);
                } catch (Exception e) {
                    fileCb = null;
                    return false;
                }
                return true;
            }
        });

        // PDF / file yang tidak bisa ditampilkan WebView → unduh lalu buka di aplikasi PDF
        web.setDownloadListener((url, ua, cd, mime, len) -> unduhLaluBuka(url, namaDari(url, cd), false));

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(START_URL);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (apkSiap != null && apkSiap.exists()) { pasangApk(apkSiap); return; }
        if (System.currentTimeMillis() - terakhirCek > CEK_JEDA_MS) {
            terakhirCek = System.currentTimeMillis();
            new Thread(this::cekPembaruan).start();
        }
    }

    // ---------- Navigasi ----------
    private boolean arahkan(String url) {
        if (url.startsWith(HOST + "/cetak-sj/api.php") && url.contains("a=file")) {
            unduhLaluBuka(url, null, false);
            return true;
        }
        if (url.startsWith(HOST + "/cetak-sj") || url.startsWith(HOST + "/logo")) return false;
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
        return true;
    }

    private void tampilOffline() {
        String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                + "<body style='font-family:sans-serif;text-align:center;padding:60px 24px;color:#1d2433'>"
                + "<h2 style='color:#1f2f7a'>Tidak ada koneksi</h2><p>Aplikasi Surat Jalan butuh internet.<br>Periksa data / WiFi, lalu coba lagi.</p>"
                + "<button onclick=\"location.href='" + START_URL + "'\" style='background:#1f2f7a;color:#fff;border:0;border-radius:10px;padding:12px 26px;font-size:16px'>Coba lagi</button></body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE && fileCb != null) {
            Uri[] hasil = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            fileCb.onReceiveValue(hasil);
            fileCb = null;
        }
    }

    // ---------- Pembaruan otomatis ----------
    private void cekPembaruan() {
        // 1) Web app berubah versi → bersihkan cache WebView supaya tampilan terbaru langsung dipakai
        try {
            JSONObject j = new JSONObject(new String(ambil(WEB_VER_URL + "&t=" + System.currentTimeMillis(), false), "UTF-8"));
            final String v = j.optString("ver", "");
            String lama = pref.getString("webver", "");
            if (!v.isEmpty() && !v.equals(lama)) {
                pref.edit().putString("webver", v).apply();
                if (!lama.isEmpty()) main.post(() -> {
                    web.clearCache(true);
                    web.reload();
                    Toast.makeText(this, "Aplikasi diperbarui ke versi web " + v, Toast.LENGTH_SHORT).show();
                });
            }
        } catch (Exception ignored) { }

        // 2) Ada APK versi baru → unduh otomatis, lalu minta konfirmasi pasang (wajib oleh Android)
        try {
            JSONObject j = new JSONObject(new String(ambil(APK_VER_URL + "?t=" + System.currentTimeMillis(), false), "UTF-8"));
            int kode = j.optInt("versionCode", 0);
            if (kode > BuildConfig.VERSION_CODE) {
                String nama = j.optString("versionName", "");
                String url = j.optString("apk", "");
                File f = new File(FileShare.dir(this), "CetakSJ-" + kode + ".apk");
                if (!f.exists() || f.length() < 100000) simpan(ambil(url, false), f);
                main.post(() -> tawarkanPasang(f, nama, j.optString("catatan", "")));
            }
        } catch (Exception ignored) { }
    }

    private void tawarkanPasang(File apk, String versi, String catatan) {
        if (dialogTampil || isFinishing()) return;
        dialogTampil = true;
        new AlertDialog.Builder(this)
                .setTitle("Pembaruan aplikasi " + versi)
                .setMessage("Versi baru Surat Jalan SK sudah diunduh." + (catatan.isEmpty() ? "" : "\n\n" + catatan) + "\n\nKetuk Pasang untuk memperbarui.")
                .setCancelable(false)
                .setPositiveButton("Pasang", (d, w) -> { dialogTampil = false; pasangApk(apk); })
                .setNegativeButton("Nanti", (d, w) -> dialogTampil = false)
                .show();
    }

    private void pasangApk(File apk) {
        apkSiap = null;
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            apkSiap = apk; // lanjut otomatis setelah izin diberikan (onResume)
            Toast.makeText(this, "Izinkan \"Pasang aplikasi tidak dikenal\" untuk Surat Jalan SK, lalu kembali.", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) { }
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(FileShare.uri(apk), "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (Exception e) {
            Toast.makeText(this, "Gagal membuka pemasang: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ---------- File: unduh, buka, bagikan ----------
    private void unduhLaluBuka(String url, String nama, boolean bagikan) {
        final ProgressDialog pd = ProgressDialog.show(this, null, "Mengunduh file…", true, false);
        new Thread(() -> {
            try {
                String[] nm = new String[]{nama};
                byte[] b = ambil(url, true, nm);
                String n = bersih(nm[0] != null ? nm[0] : "SuratJalan.pdf");
                File f = new File(FileShare.dir(this), n);
                simpan(b, f);
                main.post(() -> { pd.dismiss(); bukaAtauBagikan(f, bagikan); });
            } catch (Exception e) {
                main.post(() -> { pd.dismiss(); Toast.makeText(this, "Gagal mengunduh: " + e.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    private void unduhLaluBagikan(String[] urls, String judul) {
        final ProgressDialog pd = ProgressDialog.show(this, null, "Menyiapkan file…", true, false);
        new Thread(() -> {
            try {
                java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
                for (String url : urls) {
                    if (url.trim().isEmpty()) continue;
                    String[] nm = new String[]{null};
                    String full = url.startsWith("http") ? url : (url.startsWith("/") ? HOST + url : START_URL + url);
                    byte[] b = ambil(full, true, nm);
                    File f = new File(FileShare.dir(this), bersih(nm[0] != null ? nm[0] : "SuratJalan-" + uris.size() + ".pdf"));
                    simpan(b, f);
                    uris.add(FileShare.uri(f));
                }
                main.post(() -> {
                    pd.dismiss();
                    if (uris.isEmpty()) return;
                    Intent i = new Intent(uris.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
                    i.setType("application/pdf");
                    if (uris.size() == 1) i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
                    else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                    if (judul != null) i.putExtra(Intent.EXTRA_TEXT, judul);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(Intent.createChooser(i, "Kirim Surat Jalan")); } catch (Exception e) {
                        Toast.makeText(this, "Tidak ada aplikasi untuk mengirim file.", Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                main.post(() -> { pd.dismiss(); Toast.makeText(this, "Gagal mengunduh: " + e.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    private void bukaAtauBagikan(File f, boolean bagikan) {
        Uri u = FileShare.uri(f);
        String mime = getContentResolver().getType(u);
        Intent i;
        if (bagikan) {
            i = new Intent(Intent.ACTION_SEND);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.putExtra(Intent.EXTRA_TEXT, f.getName().replaceAll("\\.pdf$", ""));
            i = Intent.createChooser(i, "Kirim Surat Jalan");
        } else {
            i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, mime);
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka file ini. Pasang aplikasi pembaca PDF.", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- HTTP ----------
    private byte[] ambil(String url, boolean pakaiCookie) throws Exception { return ambil(url, pakaiCookie, null); }

    private byte[] ambil(String url, boolean pakaiCookie, String[] namaOut) throws Exception {
        String u = url;
        for (int lompat = 0; lompat < 6; lompat++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", "SKCetakSJ/" + BuildConfig.VERSION_NAME);
            if (pakaiCookie && u.startsWith(HOST)) {
                String ck = CookieManager.getInstance().getCookie(u);
                if (ck != null) c.setRequestProperty("Cookie", ck);
            }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new Exception("redirect tanpa tujuan");
                u = new URL(new URL(u), loc).toString();
                continue;
            }
            if (code != 200) throw new Exception("HTTP " + code);
            if (namaOut != null && namaOut[0] == null) namaOut[0] = namaDari(u, c.getHeaderField("Content-Disposition"));
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            c.disconnect();
            return out.toByteArray();
        }
        throw new Exception("terlalu banyak redirect");
    }

    private static void simpan(byte[] b, File f) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        OutputStream o = new FileOutputStream(tmp);
        o.write(b);
        o.close();
        if (!tmp.renameTo(f)) throw new Exception("gagal menyimpan file");
    }

    private static String namaDari(String url, String cd) {
        try {
            if (cd != null) {
                int i = cd.toLowerCase().indexOf("filename*=utf-8''");
                if (i >= 0) return URLDecoder.decode(cd.substring(i + 17).split(";")[0].trim(), "UTF-8");
                i = cd.toLowerCase().indexOf("filename=");
                if (i >= 0) return cd.substring(i + 9).split(";")[0].replace("\"", "").trim();
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static String bersih(String n) {
        n = n.replaceAll("[^A-Za-z0-9 ._()\\-]", "_").trim();
        if (n.isEmpty()) n = "SuratJalan.pdf";
        return n;
    }

    /** Dipanggil dari web app (window.SKApp). */
    private class Bridge {
        @JavascriptInterface public String version() { return BuildConfig.VERSION_NAME; }
        @JavascriptInterface public int versionCode() { return BuildConfig.VERSION_CODE; }

        /** Unduh file SJ lewat sesi login lalu buka menu bagikan (WA, email, dll.). Beberapa URL dipisah baris baru. */
        @JavascriptInterface public void share(String urls, String judul) {
            main.post(() -> unduhLaluBagikan(urls.split("\n"), judul));
        }

        /** Unduh file SJ lalu buka di aplikasi PDF. */
        @JavascriptInterface public void open(String url, String nama) {
            main.post(() -> unduhLaluBuka(abs(url), nama, false));
        }

        /** Cek pembaruan sekarang (tombol di web). */
        @JavascriptInterface public void checkUpdate() {
            terakhirCek = System.currentTimeMillis();
            new Thread(MainActivity.this::cekPembaruan).start();
        }

        private String abs(String u) {
            if (u.startsWith("http")) return u;
            return u.startsWith("/") ? HOST + u : START_URL + u;
        }
    }
}
