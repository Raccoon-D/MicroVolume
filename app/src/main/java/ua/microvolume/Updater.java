package ua.microvolume;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.widget.EditText;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.regex.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

public final class Updater {
    private static final String API = "https://api.github.com/repos/Raccoon-D/MicroVolume";
    private static final String RELEASE = "https://github.com/Raccoon-D/MicroVolume/releases/tag/microvolume-test";
    private static final String PREF = "updates";
    private static final String KEY = "microvolume.update.token.v1";
    private static final int JOB = 6401, NOTIFICATION = 6402;
    private static final long LIMIT = 32L * 1024 * 1024;
    private final Activity activity;
    private boolean running, installPending, resumed;
    private long lastCheck, prompted = -1;
    Updater(Activity a) { activity = a; }
    private static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }
    private static javax.crypto.SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(KEY)) return (javax.crypto.SecretKey) ks.getKey(KEY, null);
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    private static void saveToken(Context c, String t) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        prefs(c).edit().putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
            .putString("token", Base64.encodeToString(cipher.doFinal(t.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP))
            .remove("notified").apply();
    }
    private static String token(Context c) throws Exception {
        String t = prefs(c).getString("token", "");
        if (t.isEmpty()) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128,
            Base64.decode(prefs(c).getString("iv", ""), Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(t, Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
    private static long installed(Context c) throws Exception {
        return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
    }
    private static File apk(Context c) { return new File(c.getCacheDir(), "microvolume-update.apk"); }
    private static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s != null && s.getPendingJob(JOB) == null) {
            s.schedule(new JobInfo.Builder(JOB, new ComponentName(c, CheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(60 * 60 * 1000L)
                .setPersisted(true).build());
        }
    }
    private static class Release {
        final long code, asset, size; final String version;
        Release(long c, long a, long s, String v) { code = c; asset = a; size = s; version = v; }
    }
    private static HttpURLConnection connect(URL url, String auth, String accept) throws Exception {
        if (!"https".equals(url.getProtocol())) throw new IOException("HTTPS required");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", accept); c.setRequestProperty("User-Agent", "MicroVolume-Android");
        if ("api.github.com".equalsIgnoreCase(url.getHost())) {
            c.setRequestProperty("Authorization", "Bearer " + auth);
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        }
        return c;
    }
    private static String error(int code) {
        return code == 401 || code == 403 || code == 404
            ? "GitHub не надав доступ (" + code + "). Перевір токен і дозвіл Contents: Read-only."
            : "GitHub HTTP " + code;
    }
    private static byte[] read(InputStream in, long max) throws IOException {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192]; int n; long total = 0;
            while ((n = input.read(b)) != -1) {
                total += n; if (total > max) throw new IOException("Файл завеликий");
                out.write(b, 0, n);
            }
            return out.toByteArray();
        }
    }
    private static Release latest(String auth) throws Exception {
        HttpURLConnection c = connect(new URL(API + "/releases/tags/microvolume-test"), auth, "application/vnd.github+json");
        try {
            int http = c.getResponseCode();
            if (http != 200) throw new IOException(error(http));
            JSONObject j = new JSONObject(new String(read(c.getInputStream(), 512 * 1024), StandardCharsets.UTF_8));
            Matcher m = Pattern.compile("^MicroVolume (0\\.\\d+\\.(\\d+))$").matcher(j.optString("name"));
            if (!m.matches() || j.optBoolean("draft")) throw new IOException("Невідомий формат версії");
            String version = m.group(1); long code = 100L + Long.parseLong(m.group(2));
            JSONArray assets = j.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if ("MicroVolume.apk".equals(a.optString("name")) && "uploaded".equals(a.optString("state"))) {
                    long size = a.getLong("size");
                    if (size <= 0 || size > LIMIT) throw new IOException("Неприпустимий розмір APK");
                    return new Release(code, a.getLong("id"), size, version);
                }
            }
            throw new IOException("APK ще не опубліковано");
        } finally { c.disconnect(); }
    }
    private static void verify(Context c, File f, long expected) throws Exception {
        PackageManager pm = c.getPackageManager();
        PackageInfo incoming = pm.getPackageArchiveInfo(f.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo old = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (incoming == null || !c.getPackageName().equals(incoming.packageName)
            || incoming.getLongVersionCode() <= old.getLongVersionCode()
            || (expected > 0 && incoming.getLongVersionCode() != expected)
            || incoming.signingInfo == null || old.signingInfo == null
            || !Arrays.equals(incoming.signingInfo.getApkContentsSigners(), old.signingInfo.getApkContentsSigners()))
            throw new IOException("APK не пройшов перевірку версії або підпису. Не встановлено.");
    }
    private static void download(Context ctx, String auth, Release r) throws Exception {
        URL url = new URL(API + "/releases/assets/" + r.asset);
        File temp = new File(ctx.getCacheDir(), "microvolume-update.pending.apk");
        try {
            for (int i = 0; i < 5; i++) {
                String host = url.getHost().toLowerCase(java.util.Locale.ROOT);
                if (!host.equals("api.github.com") && !host.equals("github.com") && !host.endsWith(".githubusercontent.com"))
                    throw new IOException("Невідомий сервер завантаження");
                HttpURLConnection c = connect(url, auth, "application/octet-stream");
                try {
                    int http = c.getResponseCode();
                    if (http == 301 || http == 302 || http == 303 || http == 307 || http == 308) {
                        String loc = c.getHeaderField("Location");
                        if (loc == null) throw new IOException("Немає посилання на APK");
                        url = new URL(url, loc); continue;
                    }
                    if (http != 200) throw new IOException(error(http));
                    try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(temp)) {
                        byte[] b = new byte[16384]; int n; long total = 0;
                        while ((n = in.read(b)) != -1) {
                            total += n; if (total > LIMIT || total > r.size) throw new IOException("Невірний розмір APK");
                            out.write(b, 0, n);
                        }
                        if (total != r.size) throw new IOException("Неповний APK");
                    }
                    verify(ctx, temp, r.code);
                    File dest = apk(ctx);
                    if (dest.exists() && !dest.delete()) throw new IOException("Не вдалося очистити старий APK");
                    if (!temp.renameTo(dest)) throw new IOException("Не вдалося зберегти APK");
                    return;
                } finally { c.disconnect(); }
            }
            throw new IOException("Забагато перенаправлень");
        } finally { if (temp.exists()) temp.delete(); }
    }
    private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_LONG).show(); }
    private void browser(String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (ActivityNotFoundException e) { toast("Відкрий GitHub у браузері"); }
    }
    void settings() {
        EditText input = new EditText(activity);
        input.setSingleLine(true); input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("Fine-grained token");
        new AlertDialog.Builder(activity).setTitle("Автооновлення")
            .setMessage("Приватний GitHub: створи fine-grained token лише для MicroVolume з дозволом Contents: Read-only. Встав токен сюди, не в чат. Він зберігається зашифрованим лише на телефоні.")
            .setView(input).setPositiveButton("Зберегти", (d,w) -> {
                String t = input.getText().toString().trim();
                if (!t.startsWith("github_pat_")) { toast("Потрібен fine-grained token GitHub"); return; }
                try { saveToken(activity,t); schedule(activity); prompted = -1; check(true); }
                catch (Exception e) { toast("Не вдалося зберегти доступ"); }
            }).setNeutralButton("Створити токен", (d,w) -> browser("https://github.com/settings/personal-access-tokens/new"))
            .setNegativeButton("Вимкнути", (d,w) -> {
                prefs(activity).edit().clear().apply();
                activity.getSystemService(JobScheduler.class).cancel(JOB);
                activity.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
                apk(activity).delete(); toast("Автооновлення вимкнено");
            }).show();
    }
    void manual() {
        if (prefs(activity).getString("token", "").isEmpty()) {
            new AlertDialog.Builder(activity).setTitle("Оновлення")
                .setMessage("Налаштуй автоматичні перевірки один раз або відкрий APK у браузері.")
                .setPositiveButton("Автооновлення", (d,w) -> settings())
                .setNeutralButton("GitHub", (d,w) -> browser(RELEASE)).setNegativeButton("Скасувати", null).show();
        } else check(true);
    }
    void resume() {
        resumed = true;
        if (installPending) {
            installPending = false;
            if (activity.getPackageManager().canRequestPackageInstalls()) install();
            return;
        }
        if (!prefs(activity).getString("token", "").isEmpty()) {
            schedule(activity);
            if (SystemClock.elapsedRealtime() - lastCheck > 60000 || lastCheck == 0) check(false);
        }
    }
    void pause() { resumed = false; }
    void check(boolean manual) {
        if (running) return;
        running = true; lastCheck = SystemClock.elapsedRealtime();
        new Thread(() -> {
            try {
                String t = token(activity);
                if (t.isEmpty()) { activity.runOnUiThread(() -> { running = false; if (manual) settings(); }); return; }
                Release r = latest(t); boolean newer = r.code > installed(activity);
                activity.runOnUiThread(() -> {
                    running = false;
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (!newer) { if (manual) toast("У тебе актуальна версія"); return; }
                    if (!resumed) { notifyUpdate(activity,r); return; }
                    if (!manual && prompted == r.code) return;
                    prompted = r.code;
                    new AlertDialog.Builder(activity).setTitle("Доступне оновлення " + r.version)
                        .setMessage("Завантажити нову версію MicroVolume? Після завантаження Android попросить підтвердити встановлення.")
                        .setPositiveButton("Оновити", (d,w) -> fetch(r))
                        .setNegativeButton("Пізніше", null).show();
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    running = false;
                    if (manual && !activity.isFinishing()) toast(e instanceof IOException ? e.getMessage() : "Не вдалося перевірити оновлення");
                });
            }
        }, "update-check").start();
    }
    private void fetch(Release r) {
        if (running) return;
        running = true;
        ProgressDialog p = new ProgressDialog(activity);
        p.setMessage("Завантаження та перевірка APK…"); p.setCancelable(false); p.show();
        new Thread(() -> {
            try {
                download(activity, token(activity), r);
                activity.runOnUiThread(() -> { running = false; if (!activity.isDestroyed()) { p.dismiss(); if (resumed) install(); else toast("APK готовий. Відкрий MicroVolume та натисни Оновити."); } });
            } catch (Exception e) {
                activity.runOnUiThread(() -> { running = false; if (!activity.isDestroyed()) { p.dismiss(); toast(e instanceof IOException ? e.getMessage() : "Не вдалося завантажити оновлення"); } });
            }
        }, "update-download").start();
    }
    private void install() {
        try {
            verify(activity, apk(activity), -1);
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                new AlertDialog.Builder(activity).setTitle("Дозвіл Android")
                    .setMessage("Android потребує дозволу на встановлення оновлення з MicroVolume. Можна не надавати його і встановлювати APK вручну через GitHub.")
                    .setPositiveButton("Відкрити налаштування", (d,w) -> {
                        try { installPending = true; activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.getPackageName()))); }
                        catch (ActivityNotFoundException ex) { installPending = false; toast("Відкрий APK через GitHub"); }
                    }).setNegativeButton("Скасувати", null).show();
                return;
            }
            Uri uri = Uri.parse("content://" + activity.getPackageName() + ".updates/apk");
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("MicroVolume APK",uri));
            activity.startActivity(i);
        } catch (Exception e) { toast(e instanceof IOException ? e.getMessage() : "Android не відкрив встановлення"); }
    }
    private static void notifyUpdate(Context c, Release r) {
        if (prefs(c).getString("token","").isEmpty() || prefs(c).getLong("notified", -1) == r.code) return;
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) return;
        nm.createNotificationChannel(new NotificationChannel("updates","Оновлення MicroVolume",NotificationManager.IMPORTANCE_DEFAULT));
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, JOB, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTIFICATION,new Notification.Builder(c,"updates").setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("MicroVolume " + r.version).setContentText("Доступне оновлення. Натисни, щоб встановити.")
            .setContentIntent(pi).setAutoCancel(true).build());
        prefs(c).edit().putLong("notified",r.code).apply();
    }
    public static class CheckJob extends JobService {
        private volatile boolean cancelled;
        @Override public boolean onStartJob(JobParameters p) {
            cancelled = false;
            new Thread(() -> {
                try {
                    String t = token(this);
                    if (!t.isEmpty()) { Release r = latest(t); if (!cancelled && r.code > installed(this)) notifyUpdate(this,r); }
                } catch (Exception ignored) {}
                if (!cancelled) jobFinished(p,false);
            }, "update-job").start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { cancelled = true; return true; }
    }
    public static class ApkProvider extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        private boolean valid(Uri uri) { return "/apk".equals(uri.getPath()); }
        @Override public String getType(Uri uri) { return valid(uri) ? "application/vnd.android.package-archive" : null; }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (!valid(uri) || !"r".equals(mode)) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(apk(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort) {
            if (!valid(uri)) return null;
            String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
            MatrixCursor c = new MatrixCursor(cols); Object[] row = new Object[cols.length];
            for (int n=0;n<cols.length;n++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[n])) row[n] = "MicroVolume.apk";
                if (OpenableColumns.SIZE.equals(cols[n])) row[n] = apk(getContext()).length();
            }
            c.addRow(row); return c;
        }
        @Override public Uri insert(Uri u,ContentValues v) { throw new UnsupportedOperationException(); }
        @Override public int delete(Uri u,String s,String[] a) { throw new UnsupportedOperationException(); }
        @Override public int update(Uri u,ContentValues v,String s,String[] a) { throw new UnsupportedOperationException(); }
    }
}
