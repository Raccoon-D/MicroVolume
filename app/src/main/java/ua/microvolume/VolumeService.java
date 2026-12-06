package ua.microvolume;

import android.app.*;
import android.content.*;
import android.media.audiofx.DynamicsProcessing;
import android.os.IBinder;

public class VolumeService extends Service {
    public static final String STOP = "ua.microvolume.STOP";
    public static volatile String status = "Вимкнено";
    public static volatile boolean active = false;
    private DynamicsProcessing effect;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || STOP.equals(i.getAction())) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("volume", "MicroVolume", NotificationManager.IMPORTANCE_LOW));
        int piFlags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), piFlags);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, VolumeService.class).setAction(STOP), piFlags);
        startForeground(1, new Notification.Builder(this, "volume").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setContentTitle("MicroVolume").setContentText("Експериментальне приглушення звуку")
                .setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel, "Вимкнути", stop).build());
        int percent = Math.max(0, Math.min(100, i.getIntExtra("percent", 100)));
        int channel = i.getIntExtra("channel", 0);
        try {
            if (effect == null) {
                DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2, false, 0, false, 0, false, 0, false).build();
                effect = new DynamicsProcessing(0, 0, cfg);
            }
            if (!effect.hasControl()) throw new IllegalStateException("Аудіоефект зайнятий системою");
            int n = effect.getChannelCount();
            if (n < 1) throw new IllegalStateException("Немає аудіоканалів");
            float gain = percent == 0 ? -96f : (float)(20 * Math.log10(percent / 100.0));
            effect.setInputGainAllChannelsTo(gain);
            if (channel != 0 && n == 2) effect.setInputGainbyChannel(channel == 1 ? 1 : 0, -96f);
            if (effect.setEnabled(true) != 0) throw new IllegalStateException("Система не дозволила ввімкнути ефект");
            active = true;
            status = "Ефект увімкнено · " + n + " канал(и)" + (channel != 0 && n != 2 ? " · баланс недоступний" : " · перевір звук");
        } catch (RuntimeException e) {
            release();
            status = "Недоступно: " + e.getClass().getSimpleName() + " · " + e.getMessage();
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
        active = false;
    }
    @Override public void onDestroy() { release(); if (!status.startsWith("Недоступно")) status = "Вимкнено"; super.onDestroy(); }
}
