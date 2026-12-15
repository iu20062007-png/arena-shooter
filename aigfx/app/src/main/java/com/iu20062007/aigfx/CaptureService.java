package com.iu20062007.aigfx;
import android.app.*;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
public class CaptureService extends Service {
    MediaProjection proj; VirtualDisplay vd; WindowManager wm; EnhanceView view; TextView fps; Button bubble; LinearLayout panel;
    WindowManager.LayoutParams viewParams; ScrollView panelScroll; int capW,capH,capDpi; android.hardware.display.DisplayManager.DisplayListener dispL;
    android.os.PowerManager.OnThermalStatusChangedListener thermL;
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent intent,int flags,int startId){
        try{ return startInternal(intent); }
        catch(Throwable e){ // never crash the app: stop cleanly, user can retry
            android.util.Log.e("aigfx","start failed",e);
            try{Toast.makeText(this,"ما كدر يبدأ التحسين، جرّب مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
            stopSelf(); return START_NOT_STICKY; }
    }
    int startInternal(Intent intent){
        if(intent==null||intent.getParcelableExtra("data")==null){stopSelf();return START_NOT_STICKY;}
        if(view!=null){return START_NOT_STICKY;} // already running: keep session, ignore new start
        NotificationChannel ch=new NotificationChannel("cap","تحسين الجرافك",NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        Notification n=new Notification.Builder(this,"cap").setContentTitle("محسّن الجرافك AI شغال")
            .setSmallIcon(android.R.drawable.ic_dialog_info).build();
        // Android 14: pass the mediaProjection type explicitly or startForeground throws
        if(android.os.Build.VERSION.SDK_INT>=29)
            startForeground(1,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1,n);
        int code=intent.getIntExtra("code",0); Intent data=intent.getParcelableExtra("data");
        int preset=intent.getIntExtra("preset",0);
        MediaProjectionManager m=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        if(m==null){stopSelf();return START_NOT_STICKY;}
        proj=m.getMediaProjection(code,data);
        if(proj==null){stopSelf();return START_NOT_STICKY;}
        proj.registerCallback(new MediaProjection.Callback(){public void onStop(){stopSelf();}},null);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        DisplayMetrics dm=new DisplayMetrics(); wm.getDefaultDisplay().getRealMetrics(dm);
        view=new EnhanceView(this,preset);
        // FLAG_SECURE: overlay excluded from capture -> no feedback loop
        capW=dm.widthPixels;capH=dm.heightPixels;capDpi=dm.densityDpi;
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(dm.widthPixels,dm.heightPixels,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
            WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.START; p.alpha=0.8f; viewParams=p;
        view.setVisibility(android.view.View.INVISIBLE); // until first frame (watchdog)
        view.setSurfaceReady(surface->{
            if(vd==null){ vd=proj.createVirtualDisplay("aigfx",Math.max(320,(int)(capW*view.captureScale)),Math.max(320,(int)(capH*view.captureScale)),capDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null); }
            else vd.setSurface(surface);
        });
        wm.addView(view,p);
        fps=new TextView(this); fps.setTextColor(0xFF00FF88); fps.setTextSize(14);
        fps.setBackgroundColor(0x66000000); fps.setPadding(12,4,12,4);
        WindowManager.LayoutParams fp=new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
            WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT);
        fp.gravity=Gravity.TOP|Gravity.START; fp.alpha=0.8f; fp.x=16; fp.y=16;
        wm.addView(fps,fp);
        view.setFpsListener(f->fps.post(()->{fps.setText("AI "+f+" FPS");view.setVisibility(android.view.View.VISIBLE);}));

        // Floating bubble + control panel (Muhammad design)
        bubble=new Button(this); bubble.setText("AI"); bubble.setTextColor(Color.WHITE);
        {android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xFF7B2FF7,0xFF00C2FF});g.setCornerRadius(65);g.setStroke(3,0xAAFFFFFF);bubble.setBackground(g);bubble.setTextSize(17);} 
        WindowManager.LayoutParams bp=new WindowManager.LayoutParams(130,130,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT);
        bp.gravity=Gravity.TOP|Gravity.START; bp.alpha=0.8f; bp.x=24; bp.y=240;
        panel=new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL);
        {android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(0xF0101428);g.setCornerRadius(36);g.setStroke(2,0x557B2FF7);panel.setBackground(g);}  panel.setPadding(28,20,28,20); panel.setVisibility(android.view.View.GONE);
        TextView title=new TextView(this); title.setText("جودة وقوة التحسين"); title.setTextColor(Color.WHITE); title.setTextSize(18); panel.addView(title);
        String[] q={"DLSS حدة","انعكاسات","طبيعة زاهية","شخصيات","Neural v2 (أقرب DLSS5)","Silver Palace: مطر وانعكاس أرض"};
        // preset is fixed at start in v1; quality buttons restart hint
        Button[] qBtns=new Button[q.length];
        for(int i=0;i<q.length;i++){final int idx=i;Button b=new Button(this);b.setText(q[i]);qBtns[i]=b;
          b.setOnClickListener(v->{view.preset=idx;getSharedPreferences("aigfx",MODE_PRIVATE).edit().putInt("preset",idx).apply();
            for(int j=0;j<qBtns.length;j++)qBtns[j].setBackgroundColor(j==idx?0xFF7B2FF7:0xFF1B2340);});
          b.setTextColor(Color.WHITE);b.setBackgroundColor(i==preset?0xFF7B2FF7:0xFF1B2340);panel.addView(b);}
        panel.addView(slider("قوة التحسين",100,200,v->view.strength=v/100f));
        panel.addView(slider("قوة الانعكاسات",100,200,v->view.refl=v/100f));
        panel.addView(slider("Structure Intensity (تفاصيل)",100,200,v->view.structure=v/100f));
        panel.addView(slider("Tone Intensity (إضاءة/ألوان)",100,200,v->view.tone=v/100f));
        panel.addView(slider("Denoise (تنظيف ضجيج)",100,100,v->view.denoise=v/100f));
        panel.addView(slider("ثبات الصورة (ضد الوميض)",55,100,v->view.temporal=v/100f));
        panel.addView(slider("أرض مبللة/مطر",0,100,v->view.wet=v/100f));
        panel.addView(slider("دقة الالتقاط (أقل=أخف/أبرد)",100,100,v->{view.captureScale=Math.max(0.4f,Math.min(1f,v/100f));resizeCapture();}));
        panel.addView(slider("تفاصيل AI تجريبي (Real-ESRGAN)",0,100,v->view.aiDetail=v/100f));
        panel.addView(slider("عمق/ضباب (MiDaS تقريبي)",0,100,v->view.depthAmt=v/100f));
        panel.addView(toggle("مقارنة قبل/بعد (إطفاء التحسين)",v->view.strength=v?0f:1f));
        panel.addView(toggle("تحسين الشخصيات",v->view.charE=v?1f:0f));
        panel.addView(toggle("تحسين البنايات",v->view.buildE=v?1f:0f));
        panel.addView(toggle("تحسين النباتات",v->view.plantE=v?1f:0f));
        Button resetB=new Button(this); resetB.setText("إعادة ضبط القيم");
        resetB.setOnClickListener(v->{for(Object[] r:sliderReg){SeekBar sb=(SeekBar)r[0];sb.setProgress((Integer)r[1]);}
          Toast.makeText(this,"رجعت القيم الافتراضية",Toast.LENGTH_SHORT).show();}); panel.addView(resetB);
        Button stopB=new Button(this); stopB.setText("إيقاف التحسين"); stopB.setOnClickListener(v->stopSelf()); panel.addView(stopB);
        Button close=new Button(this); close.setText("إغلاق النافذة");
        close.setOnClickListener(v->{android.view.View pv=(android.view.View)v.getParent();while(pv!=null&&!(pv instanceof ScrollView))pv=(android.view.View)pv.getParent();if(pv!=null)pv.setVisibility(android.view.View.GONE);}); panel.addView(close);
        panelScroll=new ScrollView(this); panelScroll.addView(panel);
        panelScroll.setVisibility(android.view.View.GONE);
        WindowManager.LayoutParams pp=new WindowManager.LayoutParams(560,
            Math.min((int)(capH*0.85f),2400),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT);
        pp.gravity=Gravity.TOP|Gravity.START; pp.alpha=0.8f; pp.x=24; pp.y=390;
        wm.addView(panelScroll,pp); wm.addView(bubble,bp);
        bubble.setOnClickListener(v->panelScroll.setVisibility(panelScroll.getVisibility()==android.view.View.VISIBLE?android.view.View.GONE:android.view.View.VISIBLE));
        // drag bubble
        bubble.setOnTouchListener(new android.view.View.OnTouchListener(){float dx,dy;int ix,iy;long down;
          public boolean onTouch(android.view.View v,MotionEvent e){
            if(e.getAction()==MotionEvent.ACTION_DOWN){dx=e.getRawX();dy=e.getRawY();ix=bp.x;iy=bp.y;down=System.currentTimeMillis();return true;}
            if(e.getAction()==MotionEvent.ACTION_MOVE){bp.x=Math.max(0,Math.min(capW-130,ix+(int)(e.getRawX()-dx)));bp.y=Math.max(0,Math.min(capH-130,iy+(int)(e.getRawY()-dy)));wm.updateViewLayout(bubble,bp);return true;}
            if(e.getAction()==MotionEvent.ACTION_UP && System.currentTimeMillis()-down<250) bubble.performClick();
            return true;}});
        // rotation / resize: follow display size, resize capture + overlay
        dispL=new android.hardware.display.DisplayManager.DisplayListener(){
          public void onDisplayAdded(int id){}
          public void onDisplayRemoved(int id){}
          public void onDisplayChanged(int id){ DisplayMetrics m2=new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(m2);
            if(m2.widthPixels!=capW||m2.heightPixels!=capH){capW=m2.widthPixels;capH=m2.heightPixels;capDpi=m2.densityDpi;
              if(viewParams!=null&&view!=null){viewParams.width=capW;viewParams.height=capH;
                try{wm.updateViewLayout(view,viewParams);}catch(Exception e){}}
              resizeCapture(); } } };
        ((android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE)).registerDisplayListener(dispL,null);
        // thermal governor: hotter phone -> gentler enhancement, never sudden off (no flicker)
        if(android.os.Build.VERSION.SDK_INT>=29){
          android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
          thermL=status->{ float f=status>=3?0.45f:status==2?0.65f:status==1?0.85f:1f;
            if(view!=null)view.thermalFactor=f; };
          pm.addThermalStatusListener(thermL); }
        return START_NOT_STICKY;
    }
    void resizeCapture(){ if(vd!=null&&view!=null){ try{vd.resize(Math.max(320,(int)(capW*view.captureScale)),
        Math.max(320,(int)(capH*view.captureScale)),capDpi);}catch(Exception e){} } }

    java.util.ArrayList<Object[]> sliderReg=new java.util.ArrayList<>();
    LinearLayout slider(String label,int init,int max,java.util.function.IntConsumer cb){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        android.content.SharedPreferences sp=getSharedPreferences("aigfx",MODE_PRIVATE);
        int saved=sp.getInt(label,init); cb.accept(saved);
        TextView t=new TextView(this);t.setText(label+"  "+saved+"%");t.setTextColor(Color.WHITE);l.addView(t);
        SeekBar sb=new SeekBar(this);sb.setMax(max);sb.setProgress(Math.min(saved,max));sliderReg.add(new Object[]{sb,init,label});
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
          public void onProgressChanged(SeekBar s,int v,boolean u){cb.accept(v);t.setText(label+"  "+v+"%");sp.edit().putInt(label,v).apply();}
          public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}});
        l.addView(sb);return l;}
    Switch toggle(String label,java.util.function.Consumer<Boolean> cb){
        Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(Color.WHITE);sw.setChecked(!label.startsWith("مقارنة"));
        sw.setOnCheckedChangeListener((b,v)->cb.accept(v));return sw;}
    public void onDestroy(){
        try{if(dispL!=null)((android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(dispL);}catch(Exception e){}
        try{if(thermL!=null&&android.os.Build.VERSION.SDK_INT>=29)((android.os.PowerManager)getSystemService(POWER_SERVICE)).removeThermalStatusListener(thermL);}catch(Exception e){}
        if(vd!=null)vd.release(); if(proj!=null)proj.stop();
        try{if(view!=null)wm.removeView(view);}catch(Exception e){} try{if(fps!=null)wm.removeView(fps);}catch(Exception e){} try{if(bubble!=null)wm.removeView(bubble);}catch(Exception e){} try{if(panelScroll!=null)wm.removeView(panelScroll);}catch(Exception e){}
        super.onDestroy();
    }
}
