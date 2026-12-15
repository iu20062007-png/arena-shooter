package com.iu20062007.aigfx;
import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;
public class MainActivity extends Activity {
    static int preset = 0;
    String[] names = {"وضع DLSS: حدة + وضوح","وضع الانعكاسات: لمعة وانعكاس","وضع الطبيعة: نباتات وبنايات زاهية","وضع الشخصيات: تفاصيل الوجوه والملابس","وضع Neural v2: أقرب تقليد DLSS5 (إضاءة+مواد+تنظيف)","وضع Silver Palace: مطر، انعكاس أرض مبللة، إضاءة أقوى"};
    protected void onCreate(Bundle b){ super.onCreate(b);
        preset=getSharedPreferences("aigfx",MODE_PRIVATE).getInt("preset",5);
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},3);
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER); root.setPadding(48,48,48,48);
        root.setBackgroundColor(0xFF0B1020);
        TextView t=new TextView(this); t.setText("محسّن جرافك الألعاب AI"); t.setTextSize(28); t.setTextColor(0xFFFFFFFF); t.setGravity(Gravity.CENTER);
        TextView s=new TextView(this); s.setText("يحسّن صورة اللعبة فوق الشاشة: حدة، ألوان، لمعة انعكاسات، وتفاصيل شخصيات وبنايات ونباتات.\nملاحظة صادقة: هذا تحسين صورة فوري، مو DLSS حقيقي من داخل اللعبة.");
        s.setTextColor(0xFFB8C4E0); s.setGravity(Gravity.CENTER); s.setPadding(0,24,0,24);
        root.addView(t); root.addView(s);
        RadioGroup rg=new RadioGroup(this);
        for(int i=0;i<names.length;i++){ RadioButton rb=new RadioButton(this); rb.setText(names[i]); rb.setTextColor(0xFFFFFFFF); rb.setId(i); if(i==preset)rb.setChecked(true); rg.addView(rb); }
        rg.setOnCheckedChangeListener((g,id)->{preset=id;getSharedPreferences("aigfx",MODE_PRIVATE).edit().putInt("preset",id).apply();});
        root.addView(rg);
        Button start=new Button(this); start.setText("تشغيل التحسين");
        start.setOnClickListener(v->{
            if(!Settings.canDrawOverlays(this)){
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName())));
                Toast.makeText(this,"فعّل الظهور فوق التطبيقات ثم ارجع",Toast.LENGTH_LONG).show(); return;
            }
            MediaProjectionManager m=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            android.content.Intent cap = android.os.Build.VERSION.SDK_INT>=34
                ? m.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                : m.createScreenCaptureIntent();
            startActivityForResult(cap, 7);
        });
        Button stop=new Button(this); stop.setText("إيقاف");
        stop.setOnClickListener(v->stopService(new Intent(this,CaptureService.class)));
        root.addView(start); root.addView(stop);
        ScrollView sv=new ScrollView(this);sv.addView(root);setContentView(sv);
    }
    protected void onActivityResult(int req,int res,Intent data){
        if(req==7 && res!=RESULT_OK) Toast.makeText(this,"ما انعطى إذن الالتقاط",Toast.LENGTH_LONG).show();
        if(req==7 && res==RESULT_OK && data!=null){
            Intent i=new Intent(this,CaptureService.class);
            i.putExtra("code",res); i.putExtra("data",data); i.putExtra("preset",preset);
            startForegroundService(i);
            Toast.makeText(this,"اشتغل التحسين، افتح اللعبة",Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
        }
    }
}
