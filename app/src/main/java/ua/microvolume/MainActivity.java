package ua.microvolume;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int BG=0xff1d202a, PANEL=0xff292e3c, INK=0xff171a23, TEXT=0xfff5f4fb, MUTED=0xffb7bdce, BLUE=0xff1764ff, PURPLE=0xffa566ff, PINK=0xffdf51ef;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private Updater updater;
    private LinearLayout root, pages, nav;
    private final TextView[] tabs=new TextView[3];
    private TextView protection, protectionDetail, statusDetail, activateButton;
    private ToggleView toggle;
    private Dial dial;
    private SeekBar slider;
    private int percent=15, page=1;
    private boolean updating, dragging, manualRequested;
    private final Runnable monitor=new Runnable(){public void run(){refresh();handler.postDelayed(this,600);}};
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable gradient(int a,int b,float radius,int stroke){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{a,b});d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    private GradientDrawable spectrum(float radius){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.BL_TR,new int[]{BLUE,0xff7243ff,PINK});d.setCornerRadius(dp(radius));return d;
    }
    private Drawable soft(float radius,boolean selected){
        LayerDrawable d=new LayerDrawable(new Drawable[]{selected?spectrum(radius):gradient(0xff454b60,0xff141721,radius,0),gradient(selected?0xff39314d:0xff313646,selected?0xff20263a:0xff20242f,radius-2,0)});
        d.setLayerInset(1,dp(selected?2:1),dp(selected?2:1),dp(2),dp(3));return d;
    }
    private TextView label(String text,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setClipChildren(false);l.setClipToPadding(false);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);l.setClipChildren(false);return l;}
    private void add(LinearLayout p,View v,int height,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height<0?height:dp(height));lp.topMargin=dp(top);p.addView(v,lp);}
    private void weight(LinearLayout p,View v,int height,int left){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,height<0?height:dp(height),1);lp.leftMargin=dp(left);p.addView(v,lp);}
    private TextView button(String title,boolean accent,Runnable action){
        TextView b=label(title,14,accent?Color.WHITE:TEXT,true);b.setGravity(Gravity.CENTER);b.setPadding(dp(8),dp(7),dp(8),dp(7));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),accent?spectrum(22):soft(22,false),null));b.setElevation(dp(5));b.setClickable(true);b.setFocusable(true);
        b.setOnClickListener(v->{v.animate().scaleX(.95f).scaleY(.95f).setDuration(85).withEndAction(()->v.animate().scaleX(1).scaleY(1).setDuration(150).start()).start();action.run();});return b;
    }
    private LinearLayout panel(LinearLayout parent){
        LinearLayout c=column();c.setBackground(soft(24,false));c.setElevation(dp(7));c.setPadding(dp(16),dp(16),dp(16),dp(16));add(parent,c,-2,16);return c;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences("ui",MODE_PRIVATE);updater=new Updater(this);percent=prefs.getInt("percent",15);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        root=column();root.setBackground(gradient(0xff242837,BG,0,0));root.setPadding(dp(18),dp(12),dp(18),dp(10));setContentView(root);
        LinearLayout header=row();add(root,header,-2,0);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.antitiktok_icon);logo.setContentDescription("AntiTikTok");header.addView(logo,new LinearLayout.LayoutParams(dp(59),dp(59)));
        LinearLayout brand=column();weight(header,brand,-2,12);brand.addView(label("AntiTikTok",27,TEXT,true));add(brand,label("Незаебуй Олега",13,MUTED,false),-2,5);
        TextView update=button("↻",false,updater::manual);update.setTextSize(24);update.setContentDescription("Перевірити оновлення");header.addView(update,new LinearLayout.LayoutParams(dp(46),dp(46)));
        String version="0.10";try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
        TextView versionText=label("Версія "+version,10,MUTED,false);add(root,versionText,-2,7);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.setClipToPadding(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        pages=column();pages.setPadding(0,dp(4),0,dp(10));scroll.addView(pages);
        nav=row();nav.setBackground(soft(28,false));nav.setElevation(dp(8));nav.setPadding(dp(10),dp(8),dp(10),dp(10));add(root,nav,67,8);
        String[] names={"Звук","Головна","Налаштування"};
        for(int i=0;i<3;i++){final int index=i;TextView t=button(new String[]{"▥","⌂","⚙"}[i],i==1,()->show(index));t.setTextSize(25);t.setContentDescription(names[i]);tabs[i]=t;weight(nav,t,48,i==0?0:12);}
        show(1);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},5);
    }
    private void show(int which){
        page=which;pages.removeAllViews();dial=null;slider=null;protection=null;protectionDetail=null;toggle=null;statusDetail=null;activateButton=null;
        for(int i=0;i<3;i++)tabs[i].setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),i==which?spectrum(22):soft(22,false),null));
        if(which==1)home();else if(which==0)audio();else settings();
        refresh();
        pages.setAlpha(.4f);pages.animate().alpha(1).setDuration(180).start();
    }
    private void home(){
        dial=new Dial();dial.setContentDescription("Гучність "+percent+" відсотків");add(pages,dial,255,10);
        LinearLayout controls=row();add(pages,controls,55,2);
        TextView minus=button("−",false,()->change(Math.max(0,percent-1),true));minus.setTextSize(26);minus.setContentDescription("Зменшити на 1 відсоток");
        controls.addView(minus,new LinearLayout.LayoutParams(dp(45),dp(45)));
        slider=new SeekBar(this);slider.setMax(100);slider.setContentDescription("Рівень приглушення медіа");styleSlider(slider);slider.setProgress(percent);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(48),1);sp.leftMargin=dp(10);sp.rightMargin=dp(10);controls.addView(slider,sp);
        TextView plus=button("+",false,()->change(Math.min(100,percent+1),true));plus.setTextSize(25);plus.setContentDescription("Збільшити на 1 відсоток");
        controls.addView(plus,new LinearLayout.LayoutParams(dp(45),dp(45)));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int p,boolean user){if(user)change(p,!dragging);}
            public void onStartTrackingTouch(SeekBar bar){dragging=true;dial.animate().scaleX(1.025f).scaleY(1.025f).setDuration(130).start();}
            public void onStopTrackingTouch(SeekBar bar){dragging=false;dial.animate().scaleX(1).scaleY(1).setDuration(180).start();saveLevel();}
        });
        activateButton=button("Активувати",true,this::toggleManual);activateButton.setTextSize(17);add(pages,activateButton,54,12);
        LinearLayout card=panel(pages);LinearLayout line=row();add(card,line,-2,0);
        Shield shield=new Shield();line.addView(shield,new LinearLayout.LayoutParams(dp(47),dp(49)));
        LinearLayout words=column();weight(line,words,-2,11);
        protection=label("",17,TEXT,true);add(words,protection,-2,0);protectionDetail=label("",12,MUTED,false);add(words,protectionDetail,-2,5);
        toggle=new ToggleView();toggle.setClickable(true);toggle.setFocusable(true);toggle.setOnClickListener(v->toggleProtection());line.addView(toggle,new LinearLayout.LayoutParams(dp(62),dp(44)));
        View waves=new Waves();LinearLayout.LayoutParams wave=new LinearLayout.LayoutParams(-1,0,1);wave.topMargin=dp(20);waves.setMinimumHeight(dp(80));pages.addView(waves,wave);
    }
    private void styleSlider(SeekBar bar){
        GradientDrawable base=gradient(0xff10131c,0xff282e3d,14,0xff41495b);
        ClipDrawable fill=new ClipDrawable(spectrum(12),Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable track=new LayerDrawable(new Drawable[]{base,fill});track.setId(0,android.R.id.background);track.setId(1,android.R.id.progress);
        for(int i=0;i<2;i++){track.setLayerHeight(i,dp(17));track.setLayerGravity(i,Gravity.FILL_HORIZONTAL|Gravity.CENTER_VERTICAL);}
        bar.setProgressDrawable(track);bar.setSplitTrack(false);bar.setPadding(dp(15),0,dp(15),0);
        GradientDrawable knob=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffffffff,0xffd9c9f7});knob.setShape(GradientDrawable.OVAL);knob.setSize(dp(28),dp(28));knob.setStroke(dp(1),0xffeee6ff);bar.setThumb(knob);bar.setThumbOffset(dp(14));
    }
    private void change(int p,boolean commit){percent=Math.max(0,Math.min(100,p));if(slider!=null&&slider.getProgress()!=percent)slider.setProgress(percent);if(dial!=null){dial.invalidate();dial.setContentDescription("Гучність "+percent+" відсотків");}if(commit)saveLevel();}
    private void saveLevel(){prefs.edit().putInt("percent",percent).apply();if(VolumeService.active)apply();if(enabled())NightService.signal(this);}
    private boolean enabled(){return NightService.enabled(this);}
    private void ensureWatcher(){
        if(enabled()&&!NightService.running){try{startForegroundService(new Intent(this,NightService.class));}catch(RuntimeException ignored){}}
    }
    private void exactSettings(){if(Build.VERSION.SDK_INT>=31&&!NightService.exactAllowed(this)){try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+getPackageName())));}catch(RuntimeException e){Toast.makeText(this,"Дозвіл недоступний",Toast.LENGTH_SHORT).show();}}else Toast.makeText(this,"Точний розклад дозволено",Toast.LENGTH_SHORT).show();}
    private void toggleProtection(){
        boolean next=!enabled();prefs.edit().putBoolean("quiet_schedule_enabled",next).apply();
        if(next)ensureWatcher();else{NightService.cancelBoundary(this);stopService(new Intent(this,NightService.class));}refresh();
    }
    private void refresh(){
        if(manualRequested&&(VolumeService.active||VolumeService.status.startsWith("Недоступно"))){manualRequested=false;if(!VolumeService.active)Toast.makeText(this,"Телефон не підтримує цей спосіб приглушення",Toast.LENGTH_LONG).show();}
        if(!dragging&&page==1){int saved=prefs.getInt("percent",15);if(saved!=percent)change(saved,false);}
        if(protection!=null){
            boolean on=enabled();
            protection.setText(!on?"Розклад вимкнено":NightService.running&&NightService.quiet?"Тихий звук активний":"Тихий звук за розкладом");
            protectionDetail.setText("22:09 – 07:00");
            toggle.setOn(on);toggle.setContentDescription(on?"Вимкнути розклад":"Увімкнути розклад");
        }
        if(activateButton!=null){
            String title=VolumeService.active?"Деактивувати":"Активувати";
            if(!title.contentEquals(activateButton.getText())){activateButton.setText(title);activateButton.setContentDescription(title+" ручне приглушення");activateButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),VolumeService.active?soft(22,true):spectrum(22),null));}
        }
        if(statusDetail!=null)statusDetail.setText(VolumeService.active?"Ручне приглушення активне":NightService.running&&NightService.quiet?NightService.status:"Стандартний звук");
    }
    private int channel(){
        int id=prefs.getInt("speaker",101);boolean swap=prefs.getBoolean("swap",false);return id==102?(swap?1:2):id==103?(swap?2:1):0;
    }
    private void toggleManual(){if(VolumeService.active){stopService(new Intent(this,VolumeService.class));}else{prefs.edit().putInt("percent",percent).apply();apply();}refresh();}
    private void apply(){try{manualRequested=true;startForegroundService(new Intent(this,VolumeService.class).putExtra("percent",percent).putExtra("channel",channel()));}catch(RuntimeException e){manualRequested=false;Toast.makeText(this,"Не вдалося приглушити",Toast.LENGTH_SHORT).show();}}
    private void audio(){
        LinearLayout c=panel(pages);add(c,label("Керування звуком",21,TEXT,true),-2,0);
        statusDetail=label("",14,MUTED,false);add(c,statusDetail,-2,10);
        add(c,button("Приглушити до "+percent+"%",true,this::apply),52,18);
        add(c,button("Відновити стандартний звук",false,()->stopService(new Intent(this,VolumeService.class))),50,10);
        LinearLayout out=panel(pages);add(out,label("Динаміки",19,TEXT,true),-2,0);add(out,label("Вибір аудіоканалу · експеримент",12,MUTED,false),-2,6);
        RadioGroup modes=new RadioGroup(this);modes.setOrientation(1);add(out,modes,-2,10);String[] names={"Обидва динаміки","Тільки нижній","Тільки верхній"};
        for(int i=0;i<3;i++){RadioButton b=new RadioButton(this);b.setId(101+i);b.setText(names[i]);b.setTextColor(TEXT);b.setButtonTintList(ColorStateList.valueOf(PURPLE));modes.addView(b,new RadioGroup.LayoutParams(-1,dp(46)));}
        modes.check(prefs.getInt("speaker",101));modes.setOnCheckedChangeListener((g,id)->{prefs.edit().putInt("speaker",id).apply();if(VolumeService.active)apply();});
        Switch swap=new Switch(this);swap.setText("Поміняти канали місцями");swap.setTextColor(MUTED);swap.setChecked(prefs.getBoolean("swap",false));add(out,swap,46,4);swap.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("swap",on).apply();if(VolumeService.active)apply();});
        add(out,label("Фізичні динаміки можуть не відповідати каналам. Ефект залежить від телефону.",12,MUTED,false),-2,8);
    }
    private void settings(){
        LinearLayout c=panel(pages);add(c,label("Налаштування",21,TEXT,true),-2,0);
        add(c,button("Дозволити точний розклад",false,this::exactSettings),52,14);
        add(c,button("Перевірити оновлення",false,updater::manual),52,10);
        add(c,label("Щодня з 22:09 до 07:00 обмежується системна гучність медіа. Вранці попередній рівень відновлюється, якщо його не змінено вручну. Будильники, дзвінки та сповіщення не змінюються.",13,MUTED,false),-2,16);
        add(c,label("Без дозволу на точні будильники та при обмеженнях батареї розклад може спрацьовувати із затримкою. Рівень медіа округлюється до системних кроків.",12,MUTED,false),-2,12);
    }
    private final class ToggleView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);boolean on;float position=0;android.animation.ValueAnimator animation;
        ToggleView(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        void setOn(boolean next){if(next==on)return;on=next;if(animation!=null)animation.cancel();animation=android.animation.ValueAnimator.ofFloat(position,on?1f:0f);animation.setDuration(220);animation.setInterpolator(new DecelerateInterpolator());animation.addUpdateListener(a->{position=(float)a.getAnimatedValue();invalidate();});animation.start();}
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Switch");info.setCheckable(true);info.setChecked(on);}
        protected void onDraw(Canvas c){float w=getWidth(),h=getHeight(),top=dp(6),bottom=h-dp(6),r=(bottom-top)/2f;
            paint.setColor(0xff151923);paint.setShadowLayer(dp(4),0,dp(2),0xff10131b);c.drawRoundRect(dp(2),top,w-dp(2),bottom,r,r,paint);paint.clearShadowLayer();
            if(position>0){paint.setAlpha(Math.round(255*position));paint.setShader(new LinearGradient(0,bottom,w,top,BLUE,PINK,Shader.TileMode.CLAMP));c.drawRoundRect(dp(2),top,w-dp(2),bottom,r,r,paint);paint.setShader(null);paint.setAlpha(255);}
            float x=dp(2)+r+position*(w-dp(4)-2*r),y=h/2f;paint.setShader(new LinearGradient(x-r,y-r,x+r,y+r,0xfffefbff,0xffc7cce0,Shader.TileMode.CLAMP));paint.setShadowLayer(dp(3),0,dp(1),0xff1a1c2a);c.drawCircle(x,y,r-dp(3),paint);paint.clearShadowLayer();paint.setShader(null);
        }
    }
    private final class Dial extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final RectF arc=new RectF();
        Dial(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        protected void onDraw(Canvas c){
            float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(getHeight()*.41f,getWidth()*.31f);
            if(r<=0)return;
            p.setStyle(Paint.Style.FILL);
            float[] heights={.33f,.56f,.87f,.65f,.38f};
            for(int side=0;side<2;side++)for(int i=0;i<5;i++){
                float available=Math.max(dp(20),cx-r-dp(10)),step=available/5f, x=side==0?i*step+step/2:getWidth()-i*step-step/2;
                float h=dp(57)*heights[i],y=cy-h/2;
                p.setShader(new LinearGradient(x,y+h,x,y,new int[]{0x103c62ff,0xff7647db,0xffd754eb},null,Shader.TileMode.CLAMP));
                c.drawRoundRect(x-dp(3),y,x+dp(3),y+h,dp(4),dp(4),p);
            }
            p.setShader(new LinearGradient(cx-r,cy-r,cx+r,cy+r,0xff414758,0xff161923,Shader.TileMode.CLAMP));p.setShadowLayer(dp(13),dp(4),dp(8),0xff10121a);c.drawCircle(cx,cy,r,p);p.clearShadowLayer();
            p.setShader(new RadialGradient(cx,cy,r-dp(17),new int[]{0xff252938,0xff1a1d28},null,Shader.TileMode.CLAMP));c.drawCircle(cx,cy,r-dp(16),p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(13));p.setStrokeCap(Paint.Cap.ROUND);p.setColor(0xff282d3b);arc.set(cx-r+dp(7),cy-r+dp(7),cx+r-dp(7),cy+r-dp(7));c.drawArc(arc,145,250,false,p);
            if(percent>0){p.setShader(new LinearGradient(cx-r,cy+r,cx+r,cy-r,new int[]{BLUE,0xff7745ff,PINK},null,Shader.TileMode.CLAMP));p.setShadowLayer(dp(10),0,0,0xff7146ef);c.drawArc(arc,145,250f*percent/100,false,p);p.clearShadowLayer();p.setShader(null);}
            p.setStrokeWidth(dp(2.5f));p.setStrokeJoin(Paint.Join.ROUND);p.setColor(0xffdce1ef);
            float y=cy-dp(38);Path speaker=new Path();speaker.moveTo(cx-dp(16),y-dp(6));speaker.lineTo(cx-dp(9),y-dp(6));speaker.lineTo(cx+dp(2),y-dp(14));speaker.lineTo(cx+dp(2),y+dp(14));speaker.lineTo(cx-dp(9),y+dp(6));speaker.lineTo(cx-dp(16),y+dp(6));speaker.close();c.drawPath(speaker,p);
            c.drawArc(cx-dp(1),y-dp(10),cx+dp(14),y+dp(10),-65,130,false,p);c.drawArc(cx-dp(3),y-dp(17),cx+dp(24),y+dp(17),-65,130,false,p);
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));p.setColor(TEXT);p.setTextSize(dp(49));c.drawText(percent+"%",cx,cy+dp(15),p);
            p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextSize(dp(12));p.setColor(MUTED);c.drawText("рівень гучності",cx,cy+dp(35),p);c.drawText("нічний ліміт медіа",cx,cy+dp(51),p);
        }
    }
    private final class Shield extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Shield(){super(MainActivity.this);}
        protected void onDraw(Canvas c){float w=getWidth(),h=getHeight();Path path=new Path();path.moveTo(w*.5f,h*.07f);path.lineTo(w*.9f,h*.24f);path.lineTo(w*.84f,h*.65f);path.quadTo(w*.75f,h*.84f,w*.5f,h*.94f);path.quadTo(w*.24f,h*.84f,w*.16f,h*.65f);path.lineTo(w*.1f,h*.24f);path.close();p.setStyle(Paint.Style.FILL);p.setColor(0xff22283d);c.drawPath(path,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setStrokeJoin(Paint.Join.ROUND);p.setShader(new LinearGradient(0,h,w,0,BLUE,PINK,Shader.TileMode.CLAMP));c.drawPath(path,p);p.setShader(null);p.setColor(TEXT);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(w*.3f,h*.49f,w*.45f,h*.63f,p);c.drawLine(w*.45f,h*.63f,w*.72f,h*.35f,p);}
    }
    private final class Waves extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Waves(){super(MainActivity.this);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        protected void onDraw(Canvas c){float w=getWidth(),h=getHeight();if(h<=0)return;
            for(int i=0;i<2;i++){Path wave=new Path();float base=h*(.56f+i*.16f);wave.moveTo(0,base);wave.cubicTo(w*.17f,base-h*.8f,w*.33f,base+h*.35f,w*.5f,base);wave.cubicTo(w*.7f,base-h*.75f,w*.86f,base-h*.1f,w,base-h*.15f);wave.lineTo(w,h);wave.lineTo(0,h);wave.close();p.setShader(new LinearGradient(0,0,w,h,new int[]{0x993269ff,0x996339e9,0xbbc33ee6,0x00272a38},null,Shader.TileMode.CLAMP));c.drawPath(wave,p);p.setShader(null);}
        }
    }
    @Override protected void onResume(){super.onResume();ensureWatcher();handler.post(monitor);updater.resume();}
    @Override protected void onPause(){handler.removeCallbacks(monitor);updater.pause();super.onPause();}
}
