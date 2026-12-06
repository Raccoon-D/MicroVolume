package ua.microvolume;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int BG=0xff28262d, PANEL=0xff2b2932, INK=0xff201e26, TEXT=0xfff4f1fa, MUTED=0xffbdb3c7, PURPLE=0xffc18aff, EDGE=0xff514958;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView live, action, reset, nightState;
    private boolean applyRequested;
    private SeekBar slider;
    private Dial dial;
    private RadioGroup modes;
    private final RadioButton[] speakers = new RadioButton[3];
    private final TextView[] presets = new TextView[5];
    private final int[] levels = {1,5,10,25,100};
    private boolean swapped, resetting;
    private Updater updater;
    private int percent = 15;
    private String previousStatus="";
    private boolean previousActive;
    private final Runnable monitor = new Runnable() {
        public void run() {
            refreshStatus();
            handler.postDelayed(this, 500);
        }
    };
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, float radius, int stroke) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        if(stroke!=0) d.setStroke(dp(1),stroke);
        return d;
    }
    private GradientDrawable gradient(int top,int bottom,float radius,int stroke) {
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});
        d.setCornerRadius(dp(radius)); if(stroke!=0)d.setStroke(dp(1),stroke); return d;
    }
    private Drawable softSurface(boolean selected, int radius) {
        GradientDrawable outer=gradient(0xff48454f,0xff17161b,radius,selected?0xff9363c2:0xff39363f);
        GradientDrawable inner=selected?gradient(0xff38313f,0xff2b2535,radius-3,PURPLE):gradient(0xff36343d,0xff292730,radius-3,0);
        LayerDrawable layers=new LayerDrawable(new Drawable[]{outer,inner});
        layers.setLayerInset(1,dp(2),dp(2),dp(3),dp(4));return layers;
    }
    private void pressStyle(View v, boolean selected) {
        Drawable fill = softSurface(selected,20);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33c18aff),fill,shape(Color.WHITE,16,0)));
        v.setElevation(dp(selected?5:4));
        v.setTranslationZ(dp(1));
    }
    private TextView label(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextColor(color); t.setTextSize(size);
        t.setFontFeatureSettings("tnum"); t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(true); return t;
    }
    private LinearLayout stack() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private void add(LinearLayout parent, View v,int h,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,h<0?h:dp(h)); p.topMargin=dp(top); parent.addView(v,p);
    }
    private void weighted(LinearLayout parent,View v,int h,int margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,h<0?h:dp(h),1);
        p.leftMargin=dp(margin); parent.addView(v,p);
    }
    private LinearLayout panel(LinearLayout root) {
        LinearLayout p=stack(); p.setPadding(dp(16),dp(16),dp(16),dp(16));
        GradientDrawable rim=gradient(0xffd8a1ff,0xff8054aa,26,0); GradientDrawable body=gradient(0xff35323b,PANEL,24,0xff51445f);
        LayerDrawable layers=new LayerDrawable(new Drawable[]{rim,body});layers.setLayerInset(1,dp(1.6f),dp(1.6f),dp(1.6f),dp(1.6f));
        p.setBackground(layers); p.setPadding(dp(16),dp(16),dp(16),dp(16));p.setElevation(dp(7));add(root,p,-2,16);return p;
    }
    private TextView control(String title,boolean selected,Runnable fn) {
        TextView t=label(title,14,selected?PURPLE:TEXT,true);
        t.setGravity(Gravity.CENTER); t.setMinHeight(dp(46)); t.setPadding(dp(8),dp(8),dp(8),dp(8));
        t.setClickable(true); t.setFocusable(true); pressStyle(t,selected);
        t.setOnClickListener(v -> {v.animate().scaleX(.97f).scaleY(.97f).setDuration(75).withEndAction(()->v.animate().scaleX(1f).scaleY(1f).setDuration(150).start()).start();fn.run();});
        return t;
    }
    private void apply() {
        int id=modes.getCheckedRadioButtonId();
        int ch=id==102?(swapped?2:1):id==103?(swapped?1:2):0;
        Intent i=new Intent(this,VolumeService.class).putExtra("percent",percent).putExtra("channel",ch);
        try { applyRequested=true; startForegroundService(i); }
        catch(RuntimeException e){applyRequested=false;Toast.makeText(this,"Не вдалося приглушити звук",Toast.LENGTH_LONG).show();}
    }
    private void refreshStatus() {
        String now=VolumeService.status;
        boolean active=VolumeService.active;
        if(!now.equals(previousStatus)) {
            if(applyRequested && now.startsWith("Недоступно")) Toast.makeText(this,"Телефон не підтримує цей спосіб приглушення",Toast.LENGTH_LONG).show();
            applyRequested=false;
            previousStatus=now;
        }
        if(active!=previousActive || live.length()==0) {
            live.setText(active?"●  АКТИВНО":"○  НЕАКТИВНО");
            live.setTextColor(active?0xffce9bff:MUTED);
            live.setBackground(shape(active?0xff372544:INK,20,active?PURPLE:EDGE));
            action.setText(active?"Застосувати зміни":"Приглушити звук");
            previousActive=active;
        }
        if(nightState!=null){String ns=NightService.running?"●  УВІМКНЕНО":"○  ВИМКНЕНО";if(!ns.contentEquals(nightState.getText())){nightState.setText(ns);nightState.setTextColor(NightService.running?PURPLE:MUTED);}}
    }
    private void refreshLevels() {
        dial.invalidate();
        dial.setContentDescription("Додаткова гучність "+percent+" відсотків");
        for(int i=0;i<levels.length;i++) {
            if(presets[i]==null)continue;
            boolean on=levels[i]==percent;
            if(presets[i].isSelected()!=on || presets[i].getBackground()==null) {
                presets[i].setSelected(on); presets[i].setTextColor(on?PURPLE:TEXT); pressStyle(presets[i],on);
            }
        }
    }
    private void refreshSpeakers() {
        for(RadioButton b:speakers)if(b!=null) {
            boolean on=b.isChecked();
            b.setTextColor(on?PURPLE:TEXT);
            pressStyle(b,on);
        }
    }
    private void remember() {
        getSharedPreferences("ui",MODE_PRIVATE).edit().putInt("percent",percent)
            .putInt("speaker",modes.getCheckedRadioButtonId()).putBoolean("swap",swapped).apply();
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        updater=new Updater(this);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        android.content.SharedPreferences prefs=getSharedPreferences("ui",MODE_PRIVATE);
        percent=Math.max(0,Math.min(100,prefs.getInt("percent",15))); swapped=prefs.getBoolean("swap",false);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(BG);
        scroll.setClipToPadding(false); scroll.setVerticalScrollBarEnabled(false);
        LinearLayout root=stack(); root.setPadding(dp(20),dp(16),dp(20),dp(24));
        root.setClipChildren(false); root.setClipToPadding(false); scroll.addView(root); setContentView(scroll);

        LinearLayout header=row(); add(root,header,-2,0);
        ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.antitiktok_icon); logo.setContentDescription("AntiTikTok"); header.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout brand=stack(); weighted(header,brand,-2,9);
        brand.addView(label("NIGHT / AUDIO",10,PURPLE,true));
        brand.addView(label("AntiTikTok",25,TEXT,true));
        TextView update=control("↻",false,updater::manual); update.setTextSize(24); update.setContentDescription("Перевірити оновлення");
        header.addView(update,new LinearLayout.LayoutParams(dp(48),dp(48)));
        String version="0.8"; try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(PackageManager.NameNotFoundException ignored){}
        TextView subtitle=label("Версія "+version+"  ·  Не заебуй Олега в ночі",11,MUTED,false); add(root,subtitle,-2,4);

        LinearLayout volume=panel(root);
        LinearLayout title=row(); add(volume,title,-2,0);
        weighted(title,label("Гучність",20,TEXT,true),-2,0);
        live=label("",10,PURPLE,true); live.setGravity(Gravity.CENTER); live.setPadding(dp(10),dp(6),dp(10),dp(6)); title.addView(live);
        add(volume,label("Точне приглушення медіа",12,MUTED,false),-2,4);
        dial=new Dial(); add(volume,dial,180,2);
        slider=new SeekBar(this); slider.setMax(100); slider.setProgress(percent);
        slider.setContentDescription("Додаткова гучність");
        slider.setProgressTintList(ColorStateList.valueOf(PURPLE)); slider.setProgressBackgroundTintList(ColorStateList.valueOf(0xff14131b));
        slider.setThumbTintList(ColorStateList.valueOf(0xffd5b2ff)); add(volume,slider,40,0);
        LinearLayout scale=row(); add(volume,scale,-2,0);
        weighted(scale,label("0%  Тиша*",11,MUTED,false),-2,0);
        TextView max=label("100%  Норма",11,MUTED,false); max.setGravity(Gravity.END); weighted(scale,max,-2,0);
        LinearLayout presetRow=row(); add(volume,presetRow,-2,12);
        for(int i=0;i<levels.length;i++){
            final int p=levels[i];
            presets[i]=control(p+"%",false,()->{slider.setProgress(p);remember();if(VolumeService.active)apply();});
            presets[i].setTextSize(13); presets[i].setPadding(0,dp(5),0,dp(5));
            weighted(presetRow,presets[i],44,i==0?0:6);
        }

        LinearLayout output=panel(root);
        add(output,label("Динаміки",20,TEXT,true),-2,0);
        add(output,label("Вибір аудіоканалу · експеримент",12,MUTED,false),-2,3);
        modes=new RadioGroup(this); modes.setOrientation(RadioGroup.VERTICAL); add(output,modes,-2,12);
        String[] names={"Обидва динаміки","Тільки нижній","Тільки верхній"};
        for(int i=0;i<3;i++){
            RadioButton r=new RadioButton(this); speakers[i]=r; r.setId(101+i); r.setText(names[i]); r.setTextSize(14);
            r.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{PURPLE,MUTED}));
            r.setPadding(dp(12),dp(4),dp(12),dp(4)); r.setGravity(Gravity.CENTER_VERTICAL);
            RadioGroup.LayoutParams rp=new RadioGroup.LayoutParams(-1,dp(48));rp.topMargin=dp(i==0?0:7);modes.addView(r,rp);
        }
        int selected=prefs.getInt("speaker",101); modes.check(selected>=101&&selected<=103?selected:101); refreshSpeakers();
        Switch reverse=new Switch(this); reverse.setText("Поміняти канали місцями"); reverse.setTextColor(MUTED); reverse.setTextSize(13);
        reverse.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{PURPLE,0xffaaa4b2}));
        reverse.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff67418c,0xff48434e}));
        reverse.setChecked(swapped); add(output,reverse,48,6);

        action=control("Приглушити звук",true,this::apply); action.setTextSize(16); add(root,action,56,18);
        reset=control("Відновити стандартний звук",false,()->{
            resetting=true; VolumeService.active=false; stopService(new Intent(this,VolumeService.class));
            slider.setProgress(100); modes.check(101); reverse.setChecked(false); resetting=false; remember(); refreshStatus();
        }); add(root,reset,52,9);
        LinearLayout night=panel(root);
        LinearLayout nh=row();add(night,nh,-2,0);weighted(nh,label("☾  Нічний режим",19,TEXT,true),-2,0);
        nightState=label("",10,MUTED,true);nh.addView(nightState);
        add(night,label("22:00 – 07:00  ·  TikTok",14,PURPLE,true),-2,7);
        add(night,label("Пропонує приглушити звук при відкритті TikTok. Після 1 хв із вимкненим екраном звук відновлюється.",12,MUTED,false),-2,6);
        LinearLayout nt=row();add(night,nt,-2,12);
        weighted(nt,control("Увімкнути",true,this::startNight),46,0);
        weighted(nt,control("Вимкнути",false,()->stopService(new Intent(this,NightService.class))),46,8);
        add(night,control("Дозволити спливаюче вікно",false,this::overlaySettings),46,8);
        add(root,label("Канали можуть не відповідати фізичним динамікам. Приглушення залежить від телефону.",11,MUTED,false),-2,14);
        add(root,control("Системне моноаудіо",false,()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),46,8);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean user){percent=p;refreshLevels();}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){remember();if(VolumeService.active&&!resetting)apply();}
        });
        modes.setOnCheckedChangeListener((g,id)->{refreshSpeakers();if(!resetting){remember();if(VolumeService.active)apply();}});
        reverse.setOnCheckedChangeListener((v,c)->{swapped=c;if(!resetting){remember();if(VolumeService.active)apply();}});
        refreshLevels();refreshStatus();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},5);
    }
    private void startNight(){
        if(!NightService.permitted(this)){
            new android.app.AlertDialog.Builder(this).setTitle("Нічний режим")
                .setMessage("Для локального визначення відкриття TikTok потрібен доступ до статистики використання. Дані не зберігаються та не передаються. Надай дозвіл, потім натисни Увімкнути ще раз.")
                .setPositiveButton("Налаштування",(d,w)->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
                .setNegativeButton("Скасувати",null).show();return;
        }
        try{startForegroundService(new Intent(this,NightService.class));}
        catch(RuntimeException e){Toast.makeText(this,"Не вдалося запустити нічний режим",Toast.LENGTH_LONG).show();}
    }
    private void overlaySettings(){
        if(Settings.canDrawOverlays(this)){Toast.makeText(this,"Спливаючі вікна вже дозволені",Toast.LENGTH_SHORT).show();return;}
        new android.app.AlertDialog.Builder(this).setTitle("Спливаюча пропозиція")
            .setMessage("Дозвіл потрібен для анімованої пропозиції поверх TikTok. Без нього буде звичайне сповіщення.")
            .setPositiveButton("Налаштування",(d,w)->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName()))))
            .setNegativeButton("Скасувати",null).show();
    }
    private final class Dial extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc=new RectF();
        Dial(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            float cx=getWidth()/2f,cy=getHeight()/2f;
            float r=Math.min(getWidth(),getHeight())/2f-dp(16);
            if(r<=0)return;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx,cy,r,new int[]{0xff38343f,0xff2b2832,0xff211f27},null,Shader.TileMode.CLAMP));
            p.setShadowLayer(dp(6),dp(3),dp(4),0xff18171d);c.drawCircle(cx,cy,r-dp(9),p);p.clearShadowLayer();p.setShader(null);
            p.setColor(0xff121118); p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(10));p.setStrokeCap(Paint.Cap.ROUND);
            arc.set(cx-r,cy-r,cx+r,cy+r);c.drawArc(arc,140,260,false,p);
            float sweep=260f*percent/100f;
            if(sweep>0){
                p.setStrokeWidth(dp(7));p.setColor(PURPLE);p.setShadowLayer(dp(9),0,0,0xffad67ff);
                p.setShader(new LinearGradient(cx-r,cy+r,cx+r,cy-r,0xff9657ed,0xffe4b6ff,Shader.TileMode.CLAMP));
                c.drawArc(arc,140,sweep,false,p);p.setShader(null);p.clearShadowLayer();
            }
            for(int i=0;i<=20;i++){
                double a=Math.toRadians(140+i*13);
                float inner=r-dp(17),outer=r-dp(i%5==0?10:13);
                p.setStrokeWidth(dp(1));p.setColor(i*5<=percent?0xffae80d6:0xff504959);
                c.drawLine(cx+(float)Math.cos(a)*inner,cy+(float)Math.sin(a)*inner,cx+(float)Math.cos(a)*outer,cy+(float)Math.sin(a)*outer,p);
            }
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            p.setTextSize(dp(48));p.setColor(TEXT);c.drawText(percent+"%",cx,cy+dp(7),p);
            p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextSize(dp(10));p.setColor(MUTED);
            c.drawText("ДОДАТКОВА ГУЧНІСТЬ",cx,cy+dp(28),p);
        }
    }
    @Override protected void onResume(){super.onResume();handler.post(monitor);updater.resume();}
    @Override protected void onPause(){handler.removeCallbacks(monitor);updater.pause();super.onPause();}
}
