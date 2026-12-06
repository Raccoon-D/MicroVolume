package ua.microvolume;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.GradientDrawable.Orientation;
import android.content.res.ColorStateList;
import android.view.animation.PathInterpolator;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;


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
    private boolean interactive(){
        PowerManager p=getSystemService(PowerManager.class);
        KeyguardManager k=getSystemService(KeyguardManager.class);
        return p!=null&&p.isInteractive()&&(k==null||!k.isKeyguardLocked());
    }
    private boolean target(String s){return "com.zhiliaoapp.musically".equals(s)||"com.ss.android.ugc.trill".equals(s)||"com.zhiliaoapp.musically.go".equals(s)||"com.ss.android.ugc.tiktok.lite".equals(s);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&STOP.equals(i.getAction())){getSharedPreferences("ui",MODE_PRIVATE).edit().putBoolean("watch_enabled",false).apply();stopSelf();return START_NOT_STICKY;}
        if(!getSharedPreferences("ui",MODE_PRIVATE).getBoolean("watch_enabled",true)){stopSelf();return START_NOT_STICKY;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("night_watch","Контроль TikTok",NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("night_prompt","Пропозиція приглушення",NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open=PendingIntent.getActivity(this,81,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,82,new Intent(this,NightService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(FOREGROUND,new Notification.Builder(this,"night_watch").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setContentTitle("AntiTikTok · Контроль звуку").setContentText("Контроль відкриття TikTok увімкнено").setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"Вимкнути",stop).build());
        if(!permitted(this)){stopSelf();return START_NOT_STICKY;}
        if(!running){running=true;lastQuery=0;h.post(poll);}
        return START_STICKY;
    }
    private void check(){
        if(!permitted(this)){stopSelf();return;}
        if(!interactive()){lastQuery=0;current="";wasTikTok=false;offered=false;dismiss();getSystemService(NotificationManager.class).cancel(PROMPT);return;}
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
    private GradientDrawable spectrum(int radius){
        GradientDrawable d=new GradientDrawable(Orientation.LEFT_RIGHT,new int[]{0xff1764ff,0xff7947fa,0xffdf51ef});
        d.setCornerRadius(dp(radius));return d;
    }
    private Drawable softButton(boolean primary){
        GradientDrawable edge=primary?spectrum(20):bg(0xff4a4956,0xff171922,20,0);
        GradientDrawable inner=primary?spectrum(18):bg(0xff343947,0xff20232e,18,0xff3e4455);
        LayerDrawable l=new LayerDrawable(new Drawable[]{edge,inner});
        l.setLayerInset(1,dp(1),dp(1),dp(1),dp(2));
        return new RippleDrawable(ColorStateList.valueOf(0x33ffffff),l,null);
    }
    private void styleSlider(SeekBar bar){
        GradientDrawable base=bg(0xff11131b,0xff272b36,10,0xff3b4050);
        ClipDrawable progress=new ClipDrawable(spectrum(10),Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable track=new LayerDrawable(new Drawable[]{base,progress});
        track.setId(0,android.R.id.background);track.setId(1,android.R.id.progress);
        for(int i=0;i<2;i++){track.setLayerHeight(i,dp(12));track.setLayerGravity(i,Gravity.FILL_HORIZONTAL|Gravity.CENTER_VERTICAL);}
        bar.setProgressDrawable(track);
        bar.setSplitTrack(false);
        GradientDrawable ring=new GradientDrawable(Orientation.TL_BR,new int[]{0xfffaf6ff,0xffc5c1e3});
        ring.setShape(GradientDrawable.OVAL);ring.setSize(dp(24),dp(24));ring.setStroke(dp(1),0xffe1dcff);
        GradientDrawable center=new GradientDrawable(Orientation.TL_BR,new int[]{0xfff4edff,0xffd6c8ff});
        center.setShape(GradientDrawable.OVAL);
        LayerDrawable thumb=new LayerDrawable(new Drawable[]{ring,center});thumb.setLayerInset(1,dp(5),dp(5),dp(5),dp(5));
        bar.setThumb(thumb);bar.setThumbOffset(dp(12));bar.setPadding(dp(13),0,dp(13),0);bar.setElevation(dp(2));
    }
    private final class WaveMeter extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        int level;
        WaveMeter(int p){super(NightService.this);level=p;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void update(int p){level=p;invalidate();}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(), h=getHeight(), step=w/7f;
            float[] heights={.32f,.56f,.82f,1f,.72f,.49f,.29f};
            paint.setShader(new LinearGradient(0,h,0,0,new int[]{0xff1764ff,0xff9051ff,0xffe15bf4},null,Shader.TileMode.CLAMP));
            for(int i=0;i<7;i++){float top=h*(1-heights[i]*(.55f+.45f*level/100f));paint.setAlpha(150+i*12);c.drawRoundRect(i*step+step*.25f,top,i*step+step*.75f,h,dp(3),dp(3),paint);}
            paint.setShader(null);paint.setAlpha(255);
        }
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
                LayerDrawable rim=new LayerDrawable(new Drawable[]{bg(0xff4b5064,0xff131620,30,0),bg(0xff2b3040,0xff1b1e29,28,0)});
                rim.setLayerInset(1,dp(1),dp(1),dp(2),dp(3));
                card.setBackground(rim);card.setPadding(dp(16),dp(14),dp(16),dp(16));card.setElevation(dp(15));card.setClipChildren(false);
                LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);card.addView(header);
                ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.antitiktok_icon);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                header.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
                LinearLayout heading=new LinearLayout(this);heading.setOrientation(1);
                LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(0,-2,1);headingParams.leftMargin=dp(10);header.addView(heading,headingParams);
                heading.addView(text("AntiTikTok",20,0xfff4f5ff,true));
                TextView close=text("×",24,0xffc9bfd1,false);close.setGravity(Gravity.CENTER);close.setContentDescription("Закрити");close.setClickable(true);
                close.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33c18aff),bg(0xff393c49,0xff22252e,22,0xff4a4d5c),null));
                header.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));
                LinearLayout body=new LinearLayout(this);body.setOrientation(0);body.setGravity(Gravity.CENTER_VERTICAL);body.setPadding(dp(13),dp(10),dp(13),dp(10));
                body.setBackground(bg(0xff161922,0xff252936,22,0xff373e50));
                LinearLayout.LayoutParams bodyParams=new LinearLayout.LayoutParams(-1,-2);bodyParams.topMargin=dp(12);card.addView(body,bodyParams);
                LinearLayout words=new LinearLayout(this);words.setOrientation(1);body.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                words.addView(text("Гучність",15,0xffc4cadb,true));
                WaveMeter meter=new WaveMeter(p);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(75),dp(23));mp.topMargin=dp(5);words.addView(meter,mp);
                TextView number=text(p+"%",40,0xfff8f5ff,true);number.setFontFeatureSettings("tnum");number.setGravity(Gravity.CENTER);number.setPadding(dp(8),0,0,0);
                body.addView(number,new LinearLayout.LayoutParams(-2,dp(54)));
                final int[] chosen={p};
                final boolean[] dragging={false};
                final Runnable timeout=()->{if(popup==card)dismissAnimated();};
                SeekBar levelSlider=new SeekBar(this);levelSlider.setMax(100);levelSlider.setProgress(p);
                levelSlider.setContentDescription("Гучність від 0 до 100 відсотків");
                styleSlider(levelSlider);
                levelSlider.setProgress(p);
                LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(48));sp.topMargin=dp(4);card.addView(levelSlider,sp);
                levelSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                    @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser){
                        chosen[0]=value;number.setText(value+"%");meter.update(value);
                        if(fromUser){h.removeCallbacks(timeout);if(!dragging[0])h.postDelayed(timeout,20000);}
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar){dragging[0]=true;h.removeCallbacks(timeout);number.animate().scaleX(1.06f).scaleY(1.06f).setDuration(130).start();}
                    @Override public void onStopTrackingTouch(SeekBar bar){dragging[0]=false;number.animate().scaleX(1).scaleY(1).setDuration(180).start();h.removeCallbacks(timeout);h.postDelayed(timeout,20000);}
                });
                LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(0);
                LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(12);card.addView(buttons,bp);
                TextView later=text("Не зараз",14,0xffddd5e4,true),yes=text("Приглушити",14,0xffffffff,true);
                for(TextView v:new TextView[]{later,yes}){v.setGravity(Gravity.CENTER);v.setPadding(dp(6),dp(8),dp(6),dp(8));v.setClickable(true);v.setFocusable(true);}
                later.setBackground(softButton(false));later.setElevation(dp(3));
                yes.setBackground(softButton(true));yes.setElevation(dp(6));
                buttons.addView(later,new LinearLayout.LayoutParams(0,dp(48),1));
                LinearLayout.LayoutParams yp=new LinearLayout.LayoutParams(0,dp(48),1.25f);yp.leftMargin=dp(9);buttons.addView(yes,yp);
                close.setOnClickListener(v->dismissAnimated());
                later.setOnClickListener(v->dismissAnimated());
                yes.setOnClickListener(v->{v.setEnabled(false);try{startForegroundService(volume(chosen[0]));getSharedPreferences("ui",MODE_PRIVATE).edit().putInt("percent",chosen[0]).apply();}catch(RuntimeException ex){Toast.makeText(this,"Відкрий AntiTikTok для приглушення",Toast.LENGTH_LONG).show();}dismissAnimated();});
                int width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(420));
                WindowManager.LayoutParams w=new WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
                w.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;w.y=dp(36);
                card.setAlpha(0);card.setTranslationY(-dp(44));card.setScaleX(.94f);card.setScaleY(.94f);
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
    private Intent volume(int p){SharedPreferences prefs=getSharedPreferences("ui",MODE_PRIVATE);int id=prefs.getInt("speaker",101);boolean swap=prefs.getBoolean("swap",false);int ch=id==102?(swap?2:1):id==103?(swap?1:2):0;return new Intent(this,VolumeService.class).putExtra("percent",p).putExtra("channel",ch);}
    private void dismissAnimated(){View v=popup;if(v==null)return;v.animate().alpha(0).translationY(-dp(26)).scaleX(.96f).scaleY(.96f).setDuration(220).setInterpolator(new DecelerateInterpolator()).withEndAction(()->{if(popup==v)dismiss();}).start();}
    private void dismiss(){View v=popup;popup=null;if(v!=null){v.animate().cancel();try{wm.removeView(v);}catch(RuntimeException ignored){}}}
    @Override public void onDestroy(){running=false;h.removeCallbacksAndMessages(null);dismiss();getSystemService(NotificationManager.class).cancel(PROMPT);super.onDestroy();}
}
