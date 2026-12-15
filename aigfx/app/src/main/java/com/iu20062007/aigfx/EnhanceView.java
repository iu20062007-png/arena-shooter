package com.iu20062007.aigfx;
import android.content.Context;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.view.Surface;
import java.nio.*;
import java.util.function.Consumer;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
public class EnhanceView extends GLSurfaceView implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {
    volatile int preset; volatile float wet=0f; volatile float strength=1f,refl=1f,charE=1f,buildE=1f,plantE=1f,structure=1f,tone=1f,denoise=1f,temporal=0.55f;
    float sStrength=1f,sRefl=1f,sChar=1f,sBuild=1f,sPlant=1f,sStruct=1f,sTone=1f,sDenoise=1f;
    SurfaceTexture st; int tex, prog, progComp, progCopy; volatile boolean frame; boolean hasPrev; Surface cachedSurface;
    int[] fbo=new int[3]; int[] fboTex=new int[3]; int hist=1,out=2; // 0=enhance, hist=prev blended, out=new blended
    Consumer<Surface> ready; Consumer<Integer> fpsL; long lastT; int frames;
    volatile float captureScale=1f; volatile float thermalFactor=1f; volatile float aiDetail=0f, depthAmt=0f; int detailTex; long frameMsEma=16;
    java.util.HashMap<String,Integer> uni=new java.util.HashMap<>();
    int U(int pr,String n){String k=pr+":"+n;Integer v=uni.get(k);if(v==null){v=GLES20.glGetUniformLocation(pr,n);uni.put(k,v);}return v;}
    float[] mtx=new float[16];
    static final String VS="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;uniform mat4 uMtx;"+
      "void main(){gl_Position=aPos;vUv=(uMtx*vec4(aUv,0.,1.)).xy;}";
    static final String FS="#extension GL_OES_EGL_image_external : require\nprecision mediump float;"+
      "varying vec2 vUv;uniform samplerExternalOES uTex;uniform vec2 uRes;uniform int uPreset;"+
      "uniform float uStrength;uniform float uRefl;uniform float uChar;uniform float uBuild;uniform float uPlant;"+
      "uniform float uStruct;uniform float uTone;uniform float uDenoise;uniform float uTime;uniform float uWet;uniform float uDepth;uniform sampler2D uDetail;uniform float uDetailAmt;"+
      "vec3 samp(vec2 uv){return texture2D(uTex,clamp(uv,0.001,0.999)).rgb;}"+
      "vec3 gt(vec3 x){float P=1.0;float a=1.0;float m=0.22;float l=0.4;float cc=1.33;float b=0.0;"+
      "float l0=((P-m)*l)/a;"+
      "vec3 w0=vec3(1.0)-smoothstep(vec3(0.0),vec3(m),x);vec3 w2=step(vec3(m+l0),x);vec3 w1=vec3(1.0)-w0-w2;"+
      "vec3 T=m*pow(max(x,0.001)/m,vec3(cc))+b;vec3 S=vec3(P)-(P-m)*exp(-a*(x-(m+l0))/(P-m));vec3 L=vec3(m)+a*(x-m);"+
      "return clamp(T*w0+L*w1+S*w2,0.0,1.0);}"+
      "void main(){vec2 px=1.0/uRes;vec3 c=samp(vUv);"+
      "vec3 blur=(samp(vUv+vec2(px.x,0.))+samp(vUv-vec2(px.x,0.))+samp(vUv+vec2(0.,px.y))+samp(vUv-vec2(0.,px.y)))*0.25;"+
      "float sharp=1.4;float sat=1.18;float con=1.08;float bloom=0.25;float refl=0.0;"+
      "if(uPreset==1){sharp=1.1;sat=1.12;bloom=0.7;refl=0.35;}"+
      "if(uPreset==2){sharp=1.2;sat=1.45;con=1.05;bloom=0.35;}"+
      "if(uPreset==3){sharp=1.9;sat=1.08;con=1.12;bloom=0.15;}"+
      "if(uPreset==4){sharp=1.65;sat=1.28;con=1.14;bloom=0.55;refl=0.5;}float wet=0.0;if(uPreset==5){sharp=1.5;sat=1.22;con=1.16;bloom=0.85;refl=0.9;wet=1.0;}wet=max(wet,uWet);"+
      // bilateral denoise (ray-reconstruction approximation)
      "vec3 dn=c;float wsum=1.0;if(uDenoise>0.01){"+
      "for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){if(i==0&&j==0)continue;"+
      "vec3 s=samp(vUv+vec2(float(i)*px.x*2.0,float(j)*px.y*2.0));"+
      "float w=exp(-dot(s-c,s-c)*28.0);dn+=s*w;wsum+=w;}}dn/=wsum;"+
      "vec3 base=mix(c,dn,clamp(uDenoise,0.0,1.0)*0.65);"+
      "vec3 col=base+(base-blur)*sharp*uStrength*uStruct*(0.6+0.4*uChar);"
      +"col=clamp(col,min(base,blur)-0.06,max(base,blur)+0.06);" // CAS halo guard: no ringing edges
      +"float lc=dot(base-blur,vec3(0.333));col+=lc*0.18*uStruct*uStrength;"+
      "float cb=-0.1687*c.r-0.3313*c.g+0.5*c.b+0.5;float cr=0.5*c.r-0.4187*c.g-0.0813*c.b+0.5;"
      +"float skin=smoothstep(0.03,0.0,abs(cb-0.40))*smoothstep(0.04,0.0,abs(cr-0.60))*step(0.18,c.r)*step(c.b,c.r);"
      +"float lum=dot(col,vec3(0.299,0.587,0.114));"+
      "col=mix(vec3(lum),col,mix(1.0,sat,uStrength*(0.5+0.5*uPlant))*(1.0-0.55*skin));col=(col-0.5)*con+0.5;"+
      // fake reflection: vertical smear of bright areas + highlight bloom
      "vec3 smear=vec3(0.0);if(refl>0.01)for(int i=1;i<=6;i++){vec3 s=samp(vUv+vec2(0.0,px.y*float(i)*6.0));"+
      "smear+=max(s-0.55,0.0);}smear/=6.0;"+
      "float ground=smoothstep(0.45,0.95,vUv.y);"+
      "vec3 streak=vec3(0.0);if(wet>0.01)for(int i=1;i<=10;i++){float fi=float(i);vec2 suv=vUv+vec2(sin(vUv.y*180.0+uTime*3.0+fi)*px.x*2.0,px.y*fi*7.0);streak+=max(samp(suv)-0.42,0.0)*(1.0-fi/12.0);}streak/=5.0;"+
      "float puddle=ground*smoothstep(0.55,0.25,lum)*smoothstep(0.35,0.12,length(c-vec3(lum)))*smoothstep(0.10,0.02,length(c-blur));"
      +"float pud=clamp(0.25+1.6*puddle,0.0,1.6);"
      +"float hud=smoothstep(0.0,0.10,min(min(vUv.x,1.0-vUv.x),min(vUv.y,1.0-vUv.y)));"
      +"col+=smear*refl*uRefl*2.2*hud;col+=streak*wet*pud*uRefl*1.6*hud;col+=max(c-0.72,0.0)*bloom*hud;"+
      // edge separation for buildings/characters
      "float edge=length(c-blur);col+=edge*0.35*uBuild*uStrength*uStruct;"+
      // semantic-ish masks: skin / foliage / glass relight (DLSS5 material approximation)
      
      "col+=skin*vec3(0.045,0.018,0.004)*uChar*uTone;"+
      "float mx=max(c.r,max(c.g,c.b));float mn=min(c.r,min(c.g,c.b));float satv=(mx-mn)/max(mx,0.001);"
      +"float leaf=smoothstep(0.02,0.14,c.g-max(c.r,c.b))*smoothstep(0.12,0.35,satv);col+=leaf*vec3(-0.01,0.05,0.005)*uPlant*uTone;"+
      "float glass=smoothstep(0.05,0.2,c.b-c.r)*smoothstep(0.35,0.75,lum);col+=glass*vec3(0.02,0.035,0.06)*uRefl;"+
      // HDR filmic tonemap, Tone Intensity analogue
      "vec2 cell=floor(vUv*uRes/3.0);float h=fract(sin(dot(cell,vec2(12.9898,78.233)))*43758.5453);"+
      "float tw=pow(0.5+0.5*sin(uTime*9.0+h*40.0),8.0);float spark=step(0.93,h)*tw;"+
      "col+=spark*hud*wet*ground*smoothstep(0.25,0.7,lum)*vec3(0.5,0.6,0.75)*uRefl;"+
      "col+=wet*(1.0-lum)*vec3(0.012,0.02,0.035)*uTone;col=mix(col,col*vec3(0.96,1.0,1.08),wet*0.5);"+
      "col=col/(1.0+max(col-0.85,0.0)*0.6);"
      +"vec3 filmic=gt(col);"+
      "col=mix(col,filmic,clamp(uTone,0.0,1.5)*0.45);"+
      // MiDaS route: until model measured, depth proxy = height+luminance (far=high+bright): gentle aerial fog + contact darkening low
      "float dproxy=clamp(vUv.y*0.75+lum*0.35,0.0,1.0);col=mix(col,vec3(0.62,0.68,0.78),uDepth*smoothstep(0.55,1.0,dproxy)*0.18);"
      +"col*=1.0-uDepth*smoothstep(0.35,0.0,dproxy)*0.10;"
      // Real-ESRGAN async residual slot: texture holds clamped high-freq residual (zero until model benchmarked)
      +"col+=texture2D(uDetail,vUv).rgb*uDetailAmt;"+
      "gl_FragColor=vec4(clamp(col,0.0,1.0),1.0);}";
    static final String VS2="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;"+
      "void main(){gl_Position=aPos;vUv=aUv;}";
    // Temporal stability (TAA-like): blend with previous enhanced frame, adaptively.
    // Small change -> strong blend (no flicker); large change (fast run/turn) -> weak blend (no ghosting).
    // Previous colour is clamped near current (neighbourhood clamp) so trails cannot form.
    static final String FSC="precision mediump float;varying vec2 vUv;"+
      "uniform sampler2D uCur;uniform sampler2D uPrev;uniform float uTemporal;uniform float uHasPrev;uniform vec2 uRes;"+
      "void main(){vec3 c=texture2D(uCur,vUv).rgb;vec2 px=1.0/uRes;"+
      "vec3 mu=vec3(0.0);vec3 mu2=vec3(0.0);"+
      "for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){vec3 s=texture2D(uCur,vUv+vec2(float(i),float(j))*px).rgb;mu+=s;mu2+=s*s;}"+
      "mu/=9.0;vec3 sig=sqrt(max(mu2/9.0-mu*mu,0.0));"+
      "vec3 p=texture2D(uPrev,vUv).rgb;float bd=dot(c-p,c-p);"+
      "for(int k=0;k<8;k++){float ang=float(k)*0.785398;vec2 off=vec2(cos(ang),sin(ang))*px*3.0;"+
      "vec3 q=texture2D(uPrev,vUv+off).rgb;float d=dot(c-q,c-q);if(d<bd){bd=d;p=q;}}"+
      "p=clamp(p,mu-1.25*sig-0.02,mu+1.25*sig+0.02);float diff=length(c-p);float page=texture2D(uPrev,vUv).a;"+
      "float a=uTemporal*exp(-diff*9.0)*uHasPrev;a=min(a,0.65);"+
      "float age=clamp(page+(diff<0.012?0.025:-0.25),0.0,1.0)*uHasPrev;"+"gl_FragColor=vec4(mix(c,p,a),age);}";
    // AMD CAS (approx) AFTER temporal blend: final crispness without amplifying flicker
    static final String FSK="precision mediump float;varying vec2 vUv;uniform sampler2D uTex;uniform vec2 uRes;uniform float uCas;"+
      "void main(){vec2 px=1.0/uRes;vec4 e4=texture2D(uTex,vUv);vec3 e=e4.rgb;"+
      "vec3 b=texture2D(uTex,vUv-vec2(0.0,px.y)).rgb;vec3 d=texture2D(uTex,vUv-vec2(px.x,0.0)).rgb;"+
      "vec3 f=texture2D(uTex,vUv+vec2(px.x,0.0)).rgb;vec3 h=texture2D(uTex,vUv+vec2(0.0,px.y)).rgb;"+
      "vec3 mn=min(e,min(min(b,d),min(f,h)));vec3 mx=max(e,max(max(b,d),max(f,h)));"+
      "vec3 amp=clamp(min(mn,1.0-mx)/max(mx,0.001),0.0,1.0);float w=-0.125-0.075*clamp(uCas,0.0,2.0);"+
      "float age=e4.a;float edgeF=1.0-smoothstep(0.0,0.22,min(min(vUv.x,1.0-vUv.x),min(vUv.y,1.0-vUv.y)));"
      +"float hudStatic=smoothstep(0.45,0.9,age)*edgeF;w*=1.0-0.9*hudStatic;"
      +"vec3 col=(b*w*amp+d*w*amp+f*w*amp+h*w*amp+e)/(1.0+4.0*w*amp);"+
      "col=clamp(col,mn-0.03,mx+0.03);"
      +"float dh=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453);"
      +"col+=(dh-0.5)*(1.5/255.0)*(1.0-hudStatic);gl_FragColor=vec4(clamp(col,0.0,1.0),1.0);}";
    public EnhanceView(Context ctx,int preset){ super(ctx); this.preset=preset;
        setEGLContextClientVersion(2); setEGLConfigChooser(8,8,8,8,0,0); setPreserveEGLContextOnPause(true); setRenderer(this); setRenderMode(RENDERMODE_WHEN_DIRTY); }
    void setSurfaceReady(Consumer<Surface> r){ready=r;if(cachedSurface!=null)r.accept(cachedSurface);}
    void setFpsListener(Consumer<Integer> l){fpsL=l;}
    public void onFrameAvailable(SurfaceTexture s){frame=true;requestRender();}
    int shader(int type,String src){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);int[] ok=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);if(ok[0]==0)android.util.Log.e("aigfx","shader: "+GLES20.glGetShaderInfoLog(s));return s;}
    public void onSurfaceCreated(GL10 gl,EGLConfig cfg){
        int[] t=new int[1];GLES20.glGenTextures(1,t,0);tex=t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,tex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
        st=new SurfaceTexture(tex); st.setOnFrameAvailableListener(this);
        uni.clear(); att.clear(); prog=makeProg(VS,FS); progComp=makeProg(VS2,FSC); progCopy=makeProg(VS2,FSK); hasPrev=false;
        {int[] dt=new int[1];GLES20.glGenTextures(1,dt,0);detailTex=dt[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,detailTex);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);java.nio.ByteBuffer zb=java.nio.ByteBuffer.allocateDirect(4);zb.put(new byte[]{0,0,0,(byte)255});zb.position(0);GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,1,1,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,zb);}cachedSurface=new Surface(st);if(ready!=null)ready.accept(cachedSurface);
    }
    int makeProg(String vs,String fs){int pr=GLES20.glCreateProgram();
        GLES20.glAttachShader(pr,shader(GLES20.GL_VERTEX_SHADER,vs));
        GLES20.glAttachShader(pr,shader(GLES20.GL_FRAGMENT_SHADER,fs));
        GLES20.glLinkProgram(pr);int[] ok=new int[1];GLES20.glGetProgramiv(pr,GLES20.GL_LINK_STATUS,ok,0);if(ok[0]==0)android.util.Log.e("aigfx","link: "+GLES20.glGetProgramInfoLog(pr));return pr;}
    void makeFbos(){ if(w<=0||h<=0)return;
        if(fbo[0]!=0){GLES20.glDeleteFramebuffers(3,fbo,0);GLES20.glDeleteTextures(3,fboTex,0);}
        GLES20.glGenFramebuffers(3,fbo,0); GLES20.glGenTextures(3,fboTex,0);
        for(int i=0;i<3;i++){GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[i]);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
          GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,w,h,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);
          GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fbo[i]);
          GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,fboTex[i],0);}
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0); hasPrev=false; }
    FloatBuffer quadBuf;
    FloatBuffer quad(){if(quadBuf==null){float[] verts={-1,-1,0,0, 1,-1,1,0, -1,1,0,1, 1,1,1,1};
        quadBuf=ByteBuffer.allocateDirect(verts.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quadBuf.put(verts);}quadBuf.position(0);return quadBuf;}
    java.util.HashMap<String,Integer> att=new java.util.HashMap<>();
    int A(int pr,String n){String k=pr+":"+n;Integer v=att.get(k);if(v==null){v=GLES20.glGetAttribLocation(pr,n);att.put(k,v);}return v;}
    void bindQuad(int pr,FloatBuffer buf){
        int aPos=A(pr,"aPos"),aUv=A(pr,"aUv");
        GLES20.glEnableVertexAttribArray(aPos);GLES20.glEnableVertexAttribArray(aUv);
        buf.position(0);GLES20.glVertexAttribPointer(aPos,2,GLES20.GL_FLOAT,false,16,buf);
        buf.position(2);GLES20.glVertexAttribPointer(aUv,2,GLES20.GL_FLOAT,false,16,buf);}
    float lerp(float a,float b){return a+(b-a)*0.12f;} // smooth control changes: no strength pops
    int w,h;
    public void onSurfaceChanged(GL10 gl,int width,int height){w=width;h=height;GLES20.glViewport(0,0,w,h);makeFbos();}
    public void onDrawFrame(GL10 gl){
        if(frame){st.updateTexImage();frame=false;}
        st.getTransformMatrix(mtx);
        // smoothed controls -> consistent strength frame to frame
        sStrength=lerp(sStrength,strength);sRefl=lerp(sRefl,refl);sChar=lerp(sChar,charE);
        sBuild=lerp(sBuild,buildE);sPlant=lerp(sPlant,plantE);sStruct=lerp(sStruct,structure);
        sTone=lerp(sTone,tone);sDenoise=lerp(sDenoise,denoise);
        FloatBuffer buf=quad();
        
        // pass 1: enhance into FBO[cur]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fbo[0]);
        GLES20.glViewport(0,0,w,h);
        GLES20.glUseProgram(prog); bindQuad(prog,buf);
        GLES20.glUniformMatrix4fv(U(prog,"uMtx"),1,false,mtx,0);
        GLES20.glUniform2f(U(prog,"uRes"),w,h);
        GLES20.glUniform1i(U(prog,"uPreset"),preset);
        GLES20.glUniform1f(U(prog,"uStrength"),sStrength*thermalFactor);
        GLES20.glUniform1f(U(prog,"uRefl"),sRefl);
        GLES20.glUniform1f(U(prog,"uChar"),sChar);
        GLES20.glUniform1f(U(prog,"uBuild"),sBuild);
        GLES20.glUniform1f(U(prog,"uPlant"),sPlant);
        GLES20.glUniform1f(U(prog,"uStruct"),sStruct);
        GLES20.glUniform1f(U(prog,"uTone"),sTone);
        GLES20.glUniform1f(U(prog,"uDenoise"),sDenoise);GLES20.glUniform1f(U(prog,"uTime"),(System.currentTimeMillis()%100000)/1000f);GLES20.glUniform1f(U(prog,"uWet"),wet);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,tex);
        GLES20.glUniform1i(U(prog,"uTex"),0);GLES20.glActiveTexture(GLES20.GL_TEXTURE2);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,detailTex);GLES20.glUniform1i(U(prog,"uDetail"),2);GLES20.glUniform1f(U(prog,"uDetailAmt"),aiDetail*thermalFactor);GLES20.glUniform1f(U(prog,"uDepth"),depthAmt);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        // pass 2: temporal blend enhance+history into FBO[out] (never sample the bound target)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fbo[out]);
        GLES20.glUseProgram(progComp); bindQuad(progComp,buf);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[0]);
        GLES20.glUniform1i(U(progComp,"uCur"),0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[hist]);
        GLES20.glUniform1i(U(progComp,"uPrev"),1);
        GLES20.glUniform1f(U(progComp,"uTemporal"),temporal);GLES20.glUniform2f(U(progComp,"uRes"),w,h);
        GLES20.glUniform1f(U(progComp,"uHasPrev"),hasPrev?1f:0f);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        // pass 3: copy blended frame to screen
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
        GLES20.glViewport(0,0,w,h);
        GLES20.glUseProgram(progCopy); bindQuad(progCopy,buf);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[out]);
        GLES20.glUniform1i(U(progCopy,"uTex"),0);GLES20.glUniform2f(U(progCopy,"uRes"),w,h);GLES20.glUniform1f(U(progCopy,"uCas"),sStrength*thermalFactor);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        hasPrev=true; int tmp=hist;hist=out;out=tmp; // blended frame becomes next history
        frames++;long now=System.currentTimeMillis();
        if(now-lastT>=1000){if(fpsL!=null)fpsL.accept(frames);frames=0;lastT=now;}
    }
}
