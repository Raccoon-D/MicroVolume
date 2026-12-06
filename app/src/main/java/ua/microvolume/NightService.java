package ua.microvolume;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.animation.PathInterpolator;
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
        int level=Math.max(0,Math.min(100,getSharedPreferences("ui",MODE_PRIVATE).getInt("percent",15)));
        final int p=level;
        if(Settings.canDrawOverlays(this)){
            try{
                wm=getSystemService(WindowManager.class);
                LinearLayout card=new LinearLayout(this);card.setOrientation(1);
                LayerDrawable rim=new LayerDrawable(new Drawable[]{bg(0xffba80f4,0xff6e4693,27,0),bg(0xff34313b,0xff222028,25,0)});
                rim.setLayerInset(1,dp(1.5f),dp(1.5f),dp(1.5f),dp(1.5f));
                card.setBackground(rim);card.setPadding(dp(16),dp(14),dp(16),dp(14));card.setElevation(dp(12));
                LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);card.addView(header);
                ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.antitiktok_icon);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                header.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
                LinearLayout heading=new LinearLayout(this);heading.setOrientation(1);
                LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(0,-2,1);headingParams.leftMargin=dp(10);header.addView(heading,headingParams);
                heading.addView(text("AntiTikTok",15,0xfff4eef9,true));
                TextView close=text("×",24,0xffc9bfd1,false);close.setGravity(Gravity.CENTER);close.setContentDescription("Закрити");close.setClickable(true);
                close.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33c18aff),bg(0xff393540,0xff26242c,19,0xff51495a),null));
                header.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));
                LinearLayout body=new LinearLayout(this);body.setOrientation(0);body.setGravity(Gravity.CENTER_VERTICAL);body.setPadding(dp(13),dp(10),dp(13),dp(10));
                body.setBackground(bg(0xff201e26,0xff2c2933,18,0xff494052));
                LinearLayout.LayoutParams bodyParams=new LinearLayout.LayoutParams(-1,-2);bodyParams.topMargin=dp(12);card.addView(body,bodyParams);
                LinearLayout words=new LinearLayout(this);words.setOrientation(1);body.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                words.addView(text("Гучність",16,0xfff6f1fb,true));
                TextView number=text(p+"%",28,0xffdeb4ff,true);number.setGravity(Gravity.CENTER);number.setPadding(dp(8),0,0,0);
                body.addView(number,new LinearLayout.LayoutParams(-2,dp(44)));
                final int[] chosen={p};
                final Runnable timeout=()->{if(popup==card)dismissAnimated();};
                SeekBar levelSlider=new SeekBar(this);levelSlider.setMax(100);levelSlider.setProgress(p);
                levelSlider.setContentDescription("Гучність від 0 до 100 відсотків");
                levelSlider.setProgressTintList(ColorStateList.valueOf(0xffc18aff));
                levelSlider.setProgressBackgroundTintList(ColorStateList.valueOf(0xff4d425b));
                levelSlider.setThumbTintList(ColorStateList.valueOf(0xffdeb4ff));
                levelSlider.setPadding(dp(8),0,dp(8),0);
                LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(44));sp.topMargin=dp(4);card.addView(levelSlider,sp);
                levelSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                    @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser){
                        chosen[0]=value;number.setText(value+"%");
                        if(fromUser){h.removeCallbacks(timeout);h.postDelayed(timeout,20000);}
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar){h.removeCallbacks(timeout);}
                    @Override public void onStopTrackingTouch(SeekBar bar){h.removeCallbacks(timeout);h.postDelayed(timeout,20000);}
                });
                LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(0);
                LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(12);card.addView(buttons,bp);
                TextView later=text("Не зараз",14,0xffddd5e4,true),yes=text("Приглушити",14,0xff22152e,true);
                for(TextView v:new TextView[]{later,yes}){v.setGravity(Gravity.CENTER);v.setPadding(dp(6),dp(8),dp(6),dp(8));v.setClickable(true);v.setFocusable(true);}
                later.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33c18aff),bg(0xff3b3742,0xff292630,19,0xff53485d),null));
                yes.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),bg(0xffe3b6ff,0xffae76e8,19,0xffe8c6ff),null));
                buttons.addView(later,new LinearLayout.LayoutParams(0,dp(48),1));
                LinearLayout.LayoutParams yp=new LinearLayout.LayoutParams(0,dp(48),1.25f);yp.leftMargin=dp(9);buttons.addView(yes,yp);
                close.setOnClickListener(v->dismissAnimated());
                later.setOnClickListener(v->dismissAnimated());
                yes.setOnClickListener(v->{v.setEnabled(false);try{startForegroundService(volume(chosen[0]));getSharedPreferences("ui",MODE_PRIVATE).edit().putInt("percent",chosen[0]).apply();}catch(RuntimeException ex){Toast.makeText(this,"Відкрий AntiTikTok для приглушення",Toast.LENGTH_LONG).show();}dismissAnimated();});
                int width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(420));
                WindowManager.LayoutParams w=new WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
                w.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;w.y=dp(36);
                card.setAlpha(0);card.setTranslationY(-dp(38));card.setScaleX(.94f);card.setScaleY(.94f);
                wm.addView(card,w);popup=card;
                card.animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(380).setInterpolator(new PathInterpolator(.18f,.85f,.28f,1f)).start();
                number.setAlpha(0);number.setTranslationY(dp(8));number.animate().alpha(1).translationY(0).setStartDelay(110).setDuration(240).start();
                h.postDelayed(timeout,20000);return;
            }catch(RuntimeException e){dismiss();}
        }
        NotificationManager nm=getSystemService(NotificationManager.class);
        PendingIntent open=PendingIntent.getActivity(this,83,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent apply=PendingIntent.getForegroundService(this,84,volume(p),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(PROMPT,new Notification.Builder(this,"night_prompt").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setContentTitle("AntiTikTok").setContentText("Приглушити TikTok до "+p+"%").setContentIntent(open).setAutoCancel(true).setTimeoutAfter(20000).addAction(android.R.drawable.ic_media_pause,"Приглушити",apply).build());
    }
    private Intent volume(int p){return new Intent(this,VolumeService.class).putExtra("percent",p).putExtra("channel",0);}
    private void dismissAnimated(){View v=popup;if(v==null)return;v.animate().alpha(0).translationY(-dp(26)).scaleX(.96f).scaleY(.96f).setDuration(220).setInterpolator(new DecelerateInterpolator()).withEndAction(()->{if(popup==v)dismiss();}).start();}
    private void dismiss(){View v=popup;popup=null;if(v!=null){v.animate().cancel();try{wm.removeView(v);}catch(RuntimeException ignored){}}}
    @Override public void onDestroy(){running=false;h.removeCallbacksAndMessages(null);dismiss();getSystemService(NotificationManager.class).cancel(PROMPT);super.onDestroy();}
}
