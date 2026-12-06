package ua.microvolume;

import android.app.*;
import android.content.*;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Equalizer;
import android.os.*;

public class VolumeService extends Service {
    public static final String STOP = "ua.microvolume.STOP";
    public static volatile String status = "Вимкнено";
    public static volatile boolean active = false;
    private final Handler idleHandler = new Handler(Looper.getMainLooper());
    private long offSince = -1;
    private final Runnable idleStop = () -> { if (offSince >= 0) stopSelf(); };
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) beginIdle();
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                if (offSince >= 0 && SystemClock.elapsedRealtime() - offSince >= 60000) stopSelf();
                offSince = -1; idleHandler.removeCallbacks(idleStop);
            }
        }
    };
    private void beginIdle() {
        offSince = SystemClock.elapsedRealtime();
        idleHandler.removeCallbacks(idleStop);
        idleHandler.postDelayed(idleStop, 60000);
    }
    @Override public void onCreate() {
        super.onCreate();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screen, f);
        PowerManager p = getSystemService(PowerManager.class);
        if (p != null && !p.isInteractive()) beginIdle();
    }
    private DynamicsProcessing effect;
    private LoudnessEnhancer loudness;
    private Equalizer equalizer;
    private short[] originalBands;
    private boolean originalEqEnabled;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || STOP.equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("volume", "AntiTikTok", NotificationManager.IMPORTANCE_LOW));
        int piFlags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), piFlags);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, VolumeService.class).setAction(STOP), piFlags);
        startForeground(1, new Notification.Builder(this, "volume").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setContentTitle("AntiTikTok").setContentText("Експериментальне приглушення звуку")
                .setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel, "Вимкнути", stop).build());
        int percent = Math.max(0, Math.min(100, i.getIntExtra("percent", 100)));
        int channel = i.getIntExtra("channel", 0);
        float gain = percent == 0 ? -60f : (float)(20 * Math.log10(percent / 100.0));
        String stage = "створення DynamicsProcessing";
        String first;
        try {
            if (effect == null) {
                release();
                effect = new DynamicsProcessing(0, 0, null);
            }
            stage = "перевірка контролю";
            if (!effect.hasControl()) throw new IllegalStateException("Ефект зайнятий системою");
            stage = "читання каналів";
            int n = effect.getChannelCount();
            if (n < 1) throw new IllegalStateException("Немає каналів");
            stage = "встановлення гучності";
            try { effect.setInputGainAllChannelsTo(gain); }
            catch (IllegalArgumentException ex) { effect.setInputGainAllChannelsTo(Math.max(-30f, gain)); }
            stage = "баланс каналів";
            if (channel != 0 && n == 2) {
                try { effect.setInputGainbyChannel(channel == 1 ? 1 : 0, -60f); }
                catch (IllegalArgumentException ex) { effect.setInputGainbyChannel(channel == 1 ? 1 : 0, -30f); }
            }
            stage = "увімкнення";
            if (effect.setEnabled(true) != 0) throw new IllegalStateException("Відхилено системою");
            active = true;
            status = "DynamicsProcessing · " + n + " канал(и)" + (channel != 0 && n != 2 ? " · баланс недоступний" : " · перевір звук");
            return START_NOT_STICKY;
        } catch (RuntimeException e) {
            first = stage + ": " + e.getClass().getSimpleName() + " · " + e.getMessage();
            release();
        }
        String second;
        try {
            loudness = new LoudnessEnhancer(0);
            if (!loudness.hasControl()) throw new IllegalStateException("Немає контролю");
            int mb = Math.round(Math.max(-30f, gain) * 100);
            loudness.setTargetGain(mb);
            if (Math.abs(loudness.getTargetGain() - mb) > 10) throw new IllegalStateException("Gain не прийнятий");
            if (loudness.setEnabled(true) != 0) throw new IllegalStateException("Відхилено системою");
            active = true;
            status = "Резерв: LoudnessEnhancer · " + (mb / 100f) + " dB · без балансу. Перевір звук. DP: " + first;
            return START_NOT_STICKY;
        } catch (RuntimeException e) {
            second = e.getClass().getSimpleName() + ": " + e.getMessage();
            release();
        }
        try {
            equalizer = new Equalizer(0, 0);
            if (!equalizer.hasControl() || equalizer.getNumberOfBands() < 1) throw new IllegalStateException("Немає контролю або смуг");
            originalEqEnabled = equalizer.getEnabled();
            originalBands = new short[equalizer.getNumberOfBands()];
            for (short b = 0; b < originalBands.length; b++) originalBands[b] = equalizer.getBandLevel(b);
            short[] range = equalizer.getBandLevelRange();
            short mb = (short)Math.max(range[0], Math.min(0, Math.round(gain * 100)));
            for (short b = 0; b < equalizer.getNumberOfBands(); b++) equalizer.setBandLevel(b, mb);
            if (equalizer.setEnabled(true) != 0) throw new IllegalStateException("Відхилено системою");
            active = true;
            status = "Резерв: Equalizer · " + (mb / 100f) + " dB на смугу · без балансу. Перевір звук. DP: " + first;
        } catch (RuntimeException e) {
            release();
            status = "Недоступно: DP " + first + " | LE " + second + " | EQ " + e.getClass().getSimpleName() + ": " + e.getMessage();
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void release() {
        if (effect != null) {
            try { if (effect.hasControl()) effect.setEnabled(false); } catch (RuntimeException ignored) {}
            try { effect.release(); } catch (RuntimeException ignored) {}
            effect = null;
        }
        if (loudness != null) {
            try { if (loudness.hasControl()) loudness.setEnabled(false); } catch (RuntimeException ignored) {}
            try { loudness.release(); } catch (RuntimeException ignored) {}
            loudness = null;
        }
        if (equalizer != null) {
            try { if (equalizer.hasControl() && originalBands != null) {
                for (short b = 0; b < originalBands.length; b++) equalizer.setBandLevel(b, originalBands[b]);
                equalizer.setEnabled(originalEqEnabled);
            } } catch (RuntimeException ignored) {}
            try { equalizer.release(); } catch (RuntimeException ignored) {}
            equalizer = null;
            originalBands = null;
        }
        active = false;
    }
    @Override public void onDestroy() { idleHandler.removeCallbacksAndMessages(null); try { unregisterReceiver(screen); } catch (RuntimeException ignored) {} release(); if (!status.startsWith("Недоступно")) status = "Вимкнено"; super.onDestroy(); }
}
