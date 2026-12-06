package ua.microvolume;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import java.util.Calendar;

public class NightService extends Service {
    public static volatile boolean running=false, quiet=false;
    public static volatile String status="Очікування";
    public static final String STOP="ua.microvolume.NIGHT_STOP", BOUNDARY="ua.microvolume.QUIET_BOUNDARY", REFRESH="ua.microvolume.QUIET_REFRESH";
    private static final int FOREGROUND=81;
    private static final int START=22*60+9, END=7*60;
    private final Handler h=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs, state;
    private AudioManager audio;
    private long scheduledAt=-1;
    private String lastNotification="";
    private static NightService instance;
    public static boolean inWindow(){
        Calendar c=Calendar.getInstance();int m=c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE);
        return m>=START||m<END;
    }
    public static boolean enabled(Context c){return c.getSharedPreferences("ui",MODE_PRIVATE).getBoolean("quiet_schedule_enabled",true);}
    public static boolean exactAllowed(Context c){
        AlarmManager a=c.getSystemService(AlarmManager.class);
        return a!=null&&(Build.VERSION.SDK_INT<31||a.canScheduleExactAlarms());
    }
    static long nextBoundary(){
        Calendar now=Calendar.getInstance(), next=(Calendar)now.clone();
        int m=now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE);
        if(m>=START){next.add(Calendar.DAY_OF_YEAR,1);next.set(Calendar.HOUR_OF_DAY,7);next.set(Calendar.MINUTE,0);}
        else if(m<END){next.set(Calendar.HOUR_OF_DAY,7);next.set(Calendar.MINUTE,0);}
        else{next.set(Calendar.HOUR_OF_DAY,22);next.set(Calendar.MINUTE,9);}
        next.set(Calendar.SECOND,0);next.set(Calendar.MILLISECOND,0);return next.getTimeInMillis();
    }
    static PendingIntent boundaryIntent(Context c){
        return PendingIntent.getBroadcast(c,85,new Intent(c,WatchRestartReceiver.class).setAction(BOUNDARY),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static void cancelBoundary(Context c){AlarmManager a=c.getSystemService(AlarmManager.class);if(a!=null)a.cancel(boundaryIntent(c));}
    static void signal(Context c){
        if(instance!=null&&running){instance.scheduledAt=-1;instance.reconcile();return;}
        if(enabled(c))try{c.startForegroundService(new Intent(c,NightService.class));}catch(RuntimeException ignored){}
    }
    private final Runnable poll=new Runnable(){public void run(){if(running){reconcile();if(running)h.postDelayed(this,quiet?15000:60000);}}};
    private final BroadcastReceiver clock=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){scheduledAt=-1;if(running)reconcile();}
    };
    @Override public void onCreate(){
        super.onCreate();instance=this;prefs=getSharedPreferences("ui",MODE_PRIVATE);state=getSharedPreferences("quiet_state",MODE_PRIVATE);
        audio=getSystemService(AudioManager.class);
        IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_TIME_TICK);f.addAction(Intent.ACTION_TIME_CHANGED);f.addAction(Intent.ACTION_TIMEZONE_CHANGED);f.addAction(Intent.ACTION_SCREEN_ON);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(clock,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(clock,f);
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&STOP.equals(i.getAction())){prefs.edit().putBoolean("quiet_schedule_enabled",false).apply();restore();cancelBoundary(this);stopSelf();return START_NOT_STICKY;}
        if(!enabled(this)){restore();cancelBoundary(this);stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("quiet_schedule","Тихий звук за розкладом",NotificationManager.IMPORTANCE_LOW));
        nm.cancel(82);
        startForeground(FOREGROUND,notification("22:09 – 07:00 · автоматичний режим"));
        if(!running){running=true;h.post(poll);}else{scheduledAt=-1;reconcile();}
        return START_STICKY;
    }
    private Notification notification(String message){
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,81,new Intent(this,MainActivity.class),flags);
        PendingIntent stop=PendingIntent.getService(this,82,new Intent(this,NightService.class).setAction(STOP),flags);
        return new Notification.Builder(this,"quiet_schedule").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setContentTitle("AntiTikTok").setContentText(message).setContentIntent(open).setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Вимкнути",stop).build();
    }
    private void reconcile(){
        if(!enabled(this)){restore();cancelBoundary(this);stopSelf();return;}
        quiet=inWindow();
        if(quiet)limit();else{restore();status="Очікування · 22:09";}
        String message=quiet?status:"Очікування · 22:09 – 07:00";
        if(!message.equals(lastNotification)){lastNotification=message;getSystemService(NotificationManager.class).notify(FOREGROUND,notification(message));}
        schedule();
    }
    private void schedule(){
        long at=nextBoundary();if(at==scheduledAt)return;
        AlarmManager a=getSystemService(AlarmManager.class);if(a==null)return;
        PendingIntent pi=boundaryIntent(this);
        try{if(exactAllowed(this))a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);else a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);scheduledAt=at;}
        catch(SecurityException e){a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);scheduledAt=at;}
    }
    private void limit(){
        if(audio==null||audio.isVolumeFixed()){status="Системна гучність недоступна";return;}
        try{
            int stream=AudioManager.STREAM_MUSIC,max=audio.getStreamMaxVolume(stream),min=audio.getStreamMinVolume(stream);
            int percent=Math.max(0,Math.min(100,prefs.getInt("percent",15)));
            int cap=Math.max(min,Math.min(max,Math.round(max*percent/100f)));
            if(percent>0&&max>0)cap=Math.max(cap,Math.max(min,1));
            int now=audio.getStreamVolume(stream);
            if(!state.getBoolean("saved",false))state.edit().putBoolean("saved",true).putInt("original",now).putInt("applied",-1).commit();
            int applied=state.getInt("applied",-1), original=state.getInt("original",now);
            if(applied>=0&&now!=applied){state.edit().putInt("applied",-1).commit();applied=-1;}
            int desired=Math.min(now,cap);
            if(applied>=0&&now==applied&&cap>now)desired=Math.min(original,cap);
            if(desired!=now){
                audio.setStreamVolume(stream,desired,0);
                int actual=audio.getStreamVolume(stream);
                state.edit().putInt("applied",actual==now?-1:actual).commit();
                if(actual>cap){status="Android не дозволив зменшити звук";return;}
            }
            status="Тихий звук · "+percent+"% · до 07:00";
        }catch(RuntimeException e){status="Не вдалося змінити медіагучність";}
    }
    private void restore(){
        if(state==null||!state.getBoolean("saved",false))return;
        try{
            if(audio!=null&&!audio.isVolumeFixed()){
                int stream=AudioManager.STREAM_MUSIC,applied=state.getInt("applied",-1);
                if(applied>=0&&audio.getStreamVolume(stream)==applied){
                    int original=Math.max(audio.getStreamMinVolume(stream),Math.min(audio.getStreamMaxVolume(stream),state.getInt("original",applied)));
                    audio.setStreamVolume(stream,original,0);
                }
            }
            state.edit().clear().commit();
        }catch(RuntimeException e){status="Не вдалося відновити гучність";}
    }
    @Override public void onDestroy(){
        running=false;quiet=false;h.removeCallbacksAndMessages(null);
        try{unregisterReceiver(clock);}catch(RuntimeException ignored){}
        restore();if(!enabled(this))cancelBoundary(this);instance=null;super.onDestroy();
    }
}
