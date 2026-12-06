package ua.microvolume;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.Calendar;

public class NightService extends Service {
    public static volatile boolean running=false;
    private static final String STOP="ua.microvolume.NIGHT_STOP";
    private static final int FOREGROUND=81, PROMPT=82;
    private final Handler h=new Handler(Looper.getMainLooper());
    private long lastQuery=0;
    private boolean wasTikTok=false, offered=false;
    private String current="";
    private View popup;
    private WindowManager wm;
    private final Runnable poll=new Runnable(){public void run(){if(running){check();h.postDelayed(this,3000);}}};
    public static boolean permitted(Context c){
        AppOpsManager a=c.getSystemService(AppOpsManager.class);
        return a!=null&&a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    private boolean night(){
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour>=22||hour<7;
    }
    private boolean interactive(){
        PowerManager p=getSystemService(PowerManager.class);
        KeyguardManager k=getSystemService(KeyguardManager.class);
        return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked());
    }
    private boolean target(String s){return "com.zhiliaoapp.musically".equals(s)||"com.ss.android.ugc.trill".equals(s)||"com.zhiliaoapp.musically.go".equals(s)||"com.ss.android.ugc.tiktok.lite".equals(s);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("night_watch","Нічний режим",NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("night_prompt","Нічна пропозиція",NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open=PendingIntent.getActivity(this,81,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,82,new Intent(this,NightService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(FOREGROUND,new Notification.Builder(this,"night_watch").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setContentTitle("AntiTikTok · Нічний режим").setContentText("Локальна перевірка відкриття TikTok · 22:00–07:00").setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"Вимкнути",stop).build());
        if(!permitted(this)){stopSelf();return START_NOT_STICKY;}
        if(!running){running=true;lastQuery=0;h.post(poll);}
        return START_NOT_STICKY;
    }
    private void check(){
        if(!permitted(this)){stopSelf();return;}
        if(!interactive()||!night()){lastQuery=0;current="";wasTikTok=false;offered=false;dismiss();getSystemService(NotificationManager.class).cancel(PROMPT);return;}
        long now=System.currentTimeMillis();
        long start=lastQuery==0||lastQuery>now?now-300000:Math.max(now-300000,lastQuery-1000);
        lastQuery=now;
        try{
            UsageStatsManager us=getSystemService(UsageStatsManager.class);
            UsageEvents events=us.queryEvents(start,now);
            if(events==null)return;
            UsageEvents.Event e=new UsageEvents.Event();
            while(events.hasNextEvent()){
                events.getNextEvent(e);
                if(e.getEventType()==UsageEvents.Event.ACTIVITY_RESUMED&&e.getPackageName()!=null)current=e.getPackageName();
            }
        }catch(RuntimeException e){return;}
        boolean on=target(current);
        if(!on){offered=false;dismiss();getSystemService(NotificationManager.class).cancel(PROMPT);}
        if(on&&!wasTikTok)offered=false;
        wasTikTok=on;
        if(on&&!offered&&!VolumeService.active){offered=true;offer();}
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int a,int b,int radius,int stroke){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});
        d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));return t;
    }
    private void offer(){
        int level=Math.max(1,Math.min(100,getSharedPreferences("ui",MODE_PRIVATE).getInt("percent",15)));
        if(level==100)level=15;
        final int p=level;
        if(Settings.canDrawOverlays(this)){
            try{
                wm=getSystemService(WindowManager.class);
                LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(20),dp(18),dp(20),dp(18));
                card.setBackground(bg(0xff37323d,0xff24212a,24,0xffc18aff));card.setElevation(dp(8));
                TextView moon=text("☾   NIGHT / AUDIO",12,0xffd6a3ff,true);card.addView(moon);
                TextView title=text("Тихіше цієї ночі?",22,0xfffaf5ff,true);
                LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(8);card.addView(title,tp);
                TextView desc=text("Зменшити звук TikTok до "+p+"%?",15,0xffc9c0d0,false);
                card.addView(desc);
                LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(0);
                LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(16);card.addView(buttons,bp);
                TextView later=text("Пізніше",14,0xffddd5e4,true),yes=text("Приглушити",14,0xffe7c8ff,true);
                for(TextView v:new TextView[]{later,yes}){v.setGravity(Gravity.CENTER);v.setPadding(dp(6),dp(10),dp(6),dp(10));v.setClickable(true);v.setFocusable(true);}
                later.setBackground(bg(0xff39343f,0xff25232c,22,0xff52495d));yes.setBackground(bg(0xff453052,0xff2d2339,22,0xffd098ff));
                buttons.addView(later,new LinearLayout.LayoutParams(0,dp(46),1));
                LinearLayout.LayoutParams yp=new LinearLayout.LayoutParams(0,dp(46),1);yp.leftMargin=dp(9);buttons.addView(yes,yp);
                later.setOnClickListener(v->dismissAnimated());
                yes.setOnClickListener(v->{try{startForegroundService(volume(p));}catch(RuntimeException ex){Toast.makeText(this,"Відкрий AntiTikTok для приглушення",Toast.LENGTH_LONG).show();}dismissAnimated();});
                int width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(28),dp(420));
                WindowManager.LayoutParams w=new WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
                w.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;w.y=dp(64);
                card.setAlpha(0);card.setTranslationY(-dp(24));card.setScaleX(.96f);card.setScaleY(.96f);
                wm.addView(card,w);popup=card;card.animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(320).setInterpolator(new DecelerateInterpolator()).start();
                h.postDelayed(()->{if(popup==card)dismissAnimated();},20000);return;
            }catch(RuntimeException e){dismiss();}
        }
        NotificationManager nm=getSystemService(NotificationManager.class);
        PendingIntent open=PendingIntent.getActivity(this,83,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent apply=PendingIntent.getForegroundService(this,84,volume(p),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(PROMPT,new Notification.Builder(this,"night_prompt").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setContentTitle("Тихіше цієї ночі?").setContentText("Приглушити TikTok до "+p+"%").setContentIntent(open).setAutoCancel(true).setTimeoutAfter(20000).addAction(android.R.drawable.ic_media_pause,"Приглушити",apply).build());
    }
    private Intent volume(int p){return new Intent(this,VolumeService.class).putExtra("percent",p).putExtra("channel",0);}
    private void dismissAnimated(){View v=popup;if(v==null)return;v.animate().alpha(0).translationY(-dp(16)).setDuration(180).withEndAction(()->{if(popup==v)dismiss();}).start();}
    private void dismiss(){View v=popup;popup=null;if(v!=null){v.animate().cancel();try{wm.removeView(v);}catch(RuntimeException ignored){}}}
    @Override public void onDestroy(){running=false;h.removeCallbacksAndMessages(null);dismiss();getSystemService(NotificationManager.class).cancel(PROMPT);super.onDestroy();}
}
