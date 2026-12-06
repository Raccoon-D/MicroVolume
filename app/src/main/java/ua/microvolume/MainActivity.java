package ua.microvolume;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView value, status;
    private SeekBar slider;
    private RadioGroup modes;
    private boolean swapped;
    private int percent = 15;
    private final Runnable monitor = new Runnable() { public void run() { status.setText(VolumeService.status); handler.postDelayed(this, 500); } };
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(Color.WHITE); t.setPadding(0,dp(7),0,dp(7)); return t; }
    private Button button(String s, Runnable r) { Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(v -> r.run()); return b; }
    private void apply() {
        int ch = modes.getCheckedRadioButtonId();
        ch = ch == 102 ? (swapped ? 2 : 1) : ch == 103 ? (swapped ? 1 : 2) : 0;
        Intent i = new Intent(this, VolumeService.class).putExtra("percent", percent).putExtra("channel", ch);
        try { startForegroundService(i); } catch (RuntimeException e) { status.setText("Не вдалося запустити: " + e.getMessage()); }
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        getWindow().setStatusBarColor(0xff14161c); getWindow().setNavigationBarColor(0xff14161c);
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(0xff14161c);
        LinearLayout root = new LinearLayout(this); root.setOrientation(1); root.setPadding(dp(22),dp(22),dp(22),dp(22)); scroll.addView(root); setContentView(scroll);
        root.addView(text("MicroVolume", 32));
        String version = "0.3";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException ignored) {}
        root.addView(text("Тестова версія · " + version, 14));
        root.addView(button("Оновити MicroVolume ↓", this::openUpdate));
        root.addView(text("Завантаження APK через GitHub. Потрібно увійти у свій акаунт і підтвердити встановлення.", 12));
        root.addView(text("Додаткова гучність", 20)); value = text(percent + "%", 46); value.setGravity(Gravity.CENTER); root.addView(value);
        slider = new SeekBar(this); slider.setMax(100); slider.setProgress(percent); root.addView(slider);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int p,boolean u) { percent=p; value.setText(p+"%"); }
            public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) { if(VolumeService.active) apply(); }
        });
        LinearLayout presets = new LinearLayout(this); root.addView(presets);
        for (int p : new int[]{1,5,10,25,100}) { Button k = button(p+"%", () -> { slider.setProgress(p); if(VolumeService.active) apply(); }); presets.addView(k,new LinearLayout.LayoutParams(0,dp(52),1)); }
        root.addView(text("Динаміки (експеримент)", 20)); modes = new RadioGroup(this); modes.setOrientation(1);
        String[] labels = {"Обидва", "Тільки нижній (тест)", "Тільки верхній (тест)"};
        for(int n=0;n<3;n++){ RadioButton r = new RadioButton(this); r.setId(101+n); r.setText(labels[n]); modes.addView(r); } modes.check(101); root.addView(modes);
        modes.setOnCheckedChangeListener((g,id) -> { if(VolumeService.active) apply(); });
        Switch reverse = new Switch(this); reverse.setText("Поміняти місцями канали"); root.addView(reverse); reverse.setOnCheckedChangeListener((v,c) -> { swapped=c; if(VolumeService.active) apply(); });
        root.addView(button("Увімкнути / застосувати", this::apply));
        root.addView(button("Вимкнути та відновити звук", () -> { VolumeService.active = false; stopService(new Intent(this,VolumeService.class)); slider.setProgress(100); modes.check(101); }));
        root.addView(button("Системні налаштування моноаудіо", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        status = text(VolumeService.status,16); root.addView(status);
        root.addView(text("Постав штатну гучність на перший рівень і перевір звук у відео. 100% = без додаткового приглушення. Канали можуть не відповідати фізичним динамікам. Системний ефект може не працювати або зачепити інші звуки; вимикай його після тесту, особливо перед будильником.",14));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},5);
    }
    private void openUpdate() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Raccoon-D/MicroVolume/releases/download/microvolume-test/MicroVolume.apk")));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Відкрий GitHub → MicroVolume → Releases у браузері", Toast.LENGTH_LONG).show();
        }
    }
    @Override protected void onResume(){ super.onResume(); handler.post(monitor); }
    @Override protected void onPause(){ handler.removeCallbacks(monitor); super.onPause(); }
}
