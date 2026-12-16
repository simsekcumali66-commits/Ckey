package com.lingokeys.keyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.Locale;

/**
 * One stable drawing surface and pointer-ID based input. Visual gaps do not
 * create dead zones: hitboxes tile every row including its side gutters.
 * No child buttons or PopupWindow are created during typing.
 */
final class FastKeyboardView extends View {
    static final long CONTROL_HOLD_MS=350;
    private static final long REPEAT_MS=55;
    static final String SHIFT="@shift", DELETE="@delete", SPACE="@space", ENTER="@enter", MODE="@mode";
    interface Listener {
        void feedback();
        void key(String value);
        void held(String value);
        void glide(String path, String fallback);
        void moveCursor(int steps);
        default void sample(TouchSample sample){}
    }
    static final class TouchSample {
        final float x,y;final int geometry;final String raw,assigned;final boolean hold;
        TouchSample(float x,float y,int geometry,String raw,String assigned,boolean hold){
            this.x=x;this.y=y;this.geometry=geometry;this.raw=raw;this.assigned=assigned;this.hold=hold;
        }
    }
    static final class Key {
        final String id;final float weight;final boolean letter;final RectF cell=new RectF(),visual=new RectF();
        Key(String id,float weight,boolean letter){this.id=id;this.weight=weight;this.letter=letter;}
    }
    private final class Press {
        final int pointerId;final Key key;final float x,y;final long startTime;
        final int holdDelay;
        final StringBuilder path=new StringBuilder();
        float lastX,lastY,dragX;boolean moved,dragging,disableGlide,resolved,cancelled,dispatched,hold,glideAction;
        String value;
        final Runnable timer=()->handleHold(this);
        final Runnable repeat=new Runnable(){
            @Override public void run(){
                if(active.get(pointerId)!=Press.this||cancelled)return;
                if(dispatched)listener.key(DELETE);handler.postDelayed(this,REPEAT_MS);
            }
        };
        Press(int pointerId,Key key,float x,float y,long time){
            this.pointerId=pointerId;this.key=key;this.x=x;this.y=y;this.lastX=x;this.lastY=y;this.dragX=x;this.startTime=time;
            this.holdDelay=key.letter?KeyboardLogic.accentHoldMs(key.id,language,holdFor(key.id)):(int)CONTROL_HOLD_MS;
            if(key.letter)path.append(key.id);
        }
    }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Key[]> rows=new ArrayList<>();
    private final ArrayList<Key> keys=new ArrayList<>();
    private final SparseArray<Press> active=new SparseArray<>();
    private final KeyboardLogic.TapOrder<Press> ordered=new KeyboardLogic.TapOrder<>();
    private Listener listener;
    private int mode=0,rowDp=54,accentMs=100,geometryEpoch;
    private TouchModel touchModel;
    private boolean adaptive,calibration;
    private int[] keyHold;
    void setAdaptive(TouchModel model,boolean enabled,int[] holds,boolean calibrating){
        touchModel=model;adaptive=enabled;keyHold=holds;calibration=calibrating;
    }
    private int holdFor(String key){
        int i="icsuog".indexOf(key);
        return keyHold!=null&&i>=0&&key.length()==1?keyHold[i]:accentMs;
    }
    private boolean shifted,caps,numberRow,previews,glideEnabled,protectedMode,panel;
    private String language="TR";
    private int bg=0xFFE2EBE8,normal=0xFFF9FCFB,control=0xFFC6DBD5,ink=0xFF183633,muted=0xFF526B65,accent=0xFF226D5E,accentInk=0xFFFFFFFF;
    private int accessibilityFocused=-1;
    FastKeyboardView(Context context,Listener listener){
        super(context);this.listener=listener;setFocusable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        paint.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));setLayerType(View.LAYER_TYPE_NONE,null);
    }
    void configure(int mode,boolean shifted,boolean caps,boolean numberRow,int rowDp,String language,
            boolean previews,boolean glideEnabled,boolean protectedMode,boolean panel,int accentMs,int bg,int normal,int control,int ink,int muted,int accent,int accentInk){
        boolean geometryChanged=rows.isEmpty()||this.mode!=mode||this.numberRow!=numberRow||this.rowDp!=rowDp;
        this.mode=mode;this.shifted=shifted;this.caps=caps;this.numberRow=numberRow;this.rowDp=rowDp;
        this.language=language;this.accentMs=accentMs;this.previews=previews;this.glideEnabled=glideEnabled;this.protectedMode=protectedMode;this.panel=panel;
        this.bg=bg;this.normal=normal;this.control=control;this.ink=ink;this.muted=muted;this.accent=accent;this.accentInk=accentInk;
        if(geometryChanged){
            cancelAllTouches();buildGeometry();requestLayout();if(getWidth()>0)positionRows(getWidth());sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        }
        invalidate();
    }
    private float dp(float px){return px*getResources().getDisplayMetrics().density;}
    private float sp(float x){return x*getResources().getDisplayMetrics().scaledDensity;}
    private void addRow(Key... row){rows.add(row);for(Key k:row)keys.add(k);}
    private Key k(String id,float weight,boolean letter){return new Key(id,weight,letter);}
    private void buildGeometry(){
        rows.clear();keys.clear();
        String[][] data=mode==3?KeyboardLogic.EMOJI:mode==1?KeyboardLogic.SYMBOLS:mode==2?KeyboardLogic.SYMBOLS_MORE:KeyboardLogic.QWERTY;
        if(mode==0&&numberRow){
            Key[] numbers=new Key[10];for(int i=0;i<10;i++)numbers[i]=k(KeyboardLogic.SYMBOLS[0][i],1,false);addRow(numbers);
        }
        for(int r=0;r<3;r++){
            boolean controls=r==2;Key[] row=new Key[data[r].length+(controls?2:0)];int offset=controls?1:0;
            if(controls)row[0]=k(SHIFT,1.5f,false);
            for(int i=0;i<data[r].length;i++)row[i+offset]=k(data[r][i],1,mode==0);
            if(controls)row[row.length-1]=k(DELETE,1.5f,false);addRow(row);
        }
        addRow(k(MODE,1.5f,false),k(",",.85f,false),k(SPACE,5,false),k(".",.85f,false),k(ENTER,1.5f,false));
    }
    int keyboardHeight(){return Math.round(dp(rowDp*4+(mode==0&&numberRow?34:0)));}
    private float rowHeight(int i){return dp(mode==0&&numberRow&&i==0?34:rowDp);}
    @Override protected void onMeasure(int widthSpec,int heightSpec){setMeasuredDimension(MeasureSpec.getSize(widthSpec),keyboardHeight());}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);positionRows(w);}
    private void positionRows(float width){
        geometryEpoch++;float top=0;
        for(int r=0;r<rows.size();r++){
            Key[] row=rows.get(r);float h=rowHeight(r),total=0;
            float[] weights=new float[row.length];for(int i=0;i<row.length;i++){weights[i]=row[i].weight;total+=weights[i];}
            int letterRow=r-(mode==0&&numberRow?1:0);
            boolean centerShort=letterRow==1;
            float unit=width/(centerShort?total+1:total),x=centerShort?unit*.5f:0;
            float[] edges=KeyboardLogic.rowHitEdges(width,weights,centerShort);
            for(int i=0;i<row.length;i++){
                Key key=row[i];float next=x+unit*key.weight;
                key.cell.set(edges[i],top,edges[i+1],top+h);
                // Visual surfaces are inset, but the full cell always accepts touch.
                key.visual.set(x+dp(1.5f),top+dp(2),next-dp(1.5f),top+h-dp(2));x=next;
            }
            top+=h;
        }
    }
    private Key rawHit(float x,float y){
        if(keys.isEmpty()||x<0||y<0||x>getWidth()||y>getHeight())return null;
        for(Key key:keys)if(key.cell.contains(Math.min(x,getWidth()-.01f),Math.min(y,getHeight()-.01f)))return key;
        return null;
    }
    private Key hit(float x,float y){return select(x,y,adaptive&&!protectedMode?touchModel:null);}
    private Key select(float x,float y,TouchModel model){
        Key raw=rawHit(x,y);if(raw==null||model==null||mode!=0)return raw;
        float unit=Math.max(1,getWidth()/10f),height=Math.max(1,dp(rowDp));
        // Function keys always keep their real hitbox. A separate release rule
        // handles a deliberate short move across the M/delete boundary.
        if(DELETE.equals(raw.id))return raw;
        if(!raw.letter)return raw;
        float rawDX=(x-raw.visual.centerX())/unit,rawDY=(y-raw.visual.centerY())/height;
        if(Math.abs(rawDX)<.19f&&Math.abs(rawDY)<.19f)return raw;
        Key best=raw;float bestScore=model.score(raw.id,rawDX,rawDY)-.025f;
        for(Key k:keys){if(k==raw||!k.letter)continue;
            float dx=(x-k.visual.centerX())/unit,dy=(y-k.visual.centerY())/height;
            if(Math.abs(dx)>1.12f||Math.abs(dy)>1.12f)continue;
            float score=model.score(k.id,dx,dy);
            if(score<bestScore){best=k;bestScore=score;}
        }
        return best;
    }
    String predict(TouchSample sample,TouchModel model){
        if(sample==null||sample.geometry!=geometryEpoch)return "";
        Key k=select(sample.x,sample.y,model);return k==null?"":k.id;
    }
    boolean learn(TouchSample sample,String expected,TouchModel model){return learn(sample,expected,model,true);}
    boolean learn(TouchSample sample,String expected,TouchModel model,boolean explicit){
        if(sample==null||sample.geometry!=geometryEpoch||model==null||sample.hold)return false;
        float unit=Math.max(1,getWidth()/10f),height=Math.max(1,dp(rowDp));
        for(Key k:keys)if(k.letter&&k.id.equals(expected)){
            return model.learn(expected,(sample.x-k.visual.centerX())/unit,(sample.y-k.visual.centerY())/height,explicit);
        }return false;
    }
    private boolean special(Key key){return key.id.startsWith("@");}
    private String label(Key key){
        switch(key.id){
            case SHIFT:return mode==3?"ABC":mode==1?"=\\<":mode==2?"?123":caps?"⇪":"⇧";
            case DELETE:return "⌫";
            case SPACE:return panel?(language.equals("ES")?"Español":"Türkçe"):language+" · QWERTY";
            case ENTER:return panel?"✓":"↵";
            case MODE:return mode==0?"?123":"ABC";
            default:return key.letter&&(shifted||caps)?key.id.toUpperCase(Locale.ENGLISH):key.id;
        }
    }
    private String displayHeld(String value){return (shifted||caps)?value.toUpperCase("TR".equals(language)?new Locale("tr","TR"):Locale.ENGLISH):value;}
    private boolean isPressed(Key k){for(int i=0;i<active.size();i++)if(active.valueAt(i).key==k&&!active.valueAt(i).cancelled)return true;return false;}
    private void round(Canvas c,RectF r,float radius,int color){paint.setColor(color);paint.setStyle(Paint.Style.FILL);c.drawRoundRect(r,dp(radius),dp(radius),paint);}
    private void text(Canvas c,String s,float cx,float cy,float size,int color){
        paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(sp(size));paint.setColor(color);
        Paint.FontMetrics fm=paint.getFontMetrics();c.drawText(s,cx,cy-(fm.ascent+fm.descent)*.5f,paint);
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);canvas.drawColor(bg);
        for(Key key:keys){
            boolean pressed=isPressed(key),action=key.id.equals(ENTER)||(key.id.equals(SHIFT)&&mode==0&&(shifted||caps));
            int fill=action?accent:special(key)&&!SPACE.equals(key.id)?control:normal,fg=action?accentInk:ink;
            if(pressed){fill=accent;fg=accentInk;}
            round(canvas,key.visual,9,fill);
            float size=SPACE.equals(key.id)?12.5f:MODE.equals(key.id)?14.5f:mode==3?22:23;
            text(canvas,label(key),key.visual.centerX(),key.visual.centerY(),size,fg);
            if(key.letter&&mode==0&&"icsuog".contains(key.id)&&!"ES".equals(language)){
                String alt=KeyboardLogic.holdOutput(key.id,language,shifted||caps);
                text(canvas,alt,key.visual.right-dp(7),key.visual.top+dp(7),9,pressed?accentInk:muted);
            }
        }
        // The preview is painted on this SAME canvas; it never opens or closes windows.
        if(previews&&!protectedMode&&mode==0){
            for(int i=0;i<active.size();i++){
                Press p=active.valueAt(i);if(p.cancelled||p.dragging||!p.key.letter||p.hold)continue;
                RectF b=p.key.visual;float w=Math.max(dp(43),b.width()),h=dp(42),cx=b.centerX();
                float left=Math.max(dp(1),Math.min(getWidth()-w-dp(1),cx-w/2));
                float top=Math.max(dp(1),b.top-h-dp(3));
                RectF bubble=new RectF(left,top,left+w,top+h);
                round(canvas,bubble,10,accent);text(canvas,label(p.key),bubble.centerX(),bubble.centerY(),29,accentInk);
            }
        }
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        int action=event.getActionMasked(),index=event.getActionIndex();
        switch(action){
            case MotionEvent.ACTION_DOWN:
                cancelAllTouches();down(event,index);return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                // Multi-thumb typing is never treated as a glide gesture.
                finishEarlierTaps(event.getEventTime());
                down(event,index);Press added=active.get(event.getPointerId(index));if(added!=null)added.disableGlide=true;return true;
            case MotionEvent.ACTION_MOVE:
                for(int i=0;i<event.getPointerCount();i++)move(event.getPointerId(i),event.getX(i),event.getY(i));
                return true;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                up(event.getPointerId(index),event.getX(index),event.getY(index),event.getEventTime());return true;
            case MotionEvent.ACTION_CANCEL:cancelAllTouches();return true;
            default:return true;
        }
    }
    private void down(MotionEvent event,int index){
        Key key=hit(event.getX(index),event.getY(index));if(key==null)return;
        int id=event.getPointerId(index);Press p=new Press(id,key,event.getX(index),event.getY(index),event.getEventTime());
        active.put(id,p);ordered.add(p);listener.feedback();invalidate();
        if(!calibration&&(key.id.equals(DELETE)||key.id.equals(SHIFT)||(key.letter&&!KeyboardLogic.holdCharacter(key.id,language).isEmpty())))handler.postAtTime(p.timer,Math.max(SystemClock.uptimeMillis(),p.startTime+p.holdDelay));
    }
    private void move(int id,float x,float y){
        Press p=active.get(id);if(p==null||p.cancelled||p.hold||p.resolved)return;
        p.lastX=x;p.lastY=y;
        float dx=x-p.x,dy=y-p.y;
        if(Math.abs(dx)>dp(14)||Math.abs(dy)>dp(14)){
            p.moved=true;handler.removeCallbacks(p.timer);
        }
        if(!calibration&&p.key.id.equals(SPACE)&&Math.abs(dx)>dp(11)){
            p.dragging=true;int steps=(int)((x-p.dragX)/dp(9));
            if(steps!=0){listener.moveCursor(Math.max(-10,Math.min(10,steps)));p.dragX+=steps*dp(9);}
        }else if(p.key.letter&&glideEnabled&&!p.disableGlide&&p.moved&&p.path.length()<40){
            Key at=hit(x,y);if(at!=null&&at.letter&&p.path.charAt(p.path.length()-1)!=at.id.charAt(0))p.path.append(at.id);
        }
        invalidate();
    }
    private float normalizedDistance(Key k,float x,float y){
        return (float)Math.hypot((x-k.visual.centerX())/Math.max(1,k.cell.width()),(y-k.visual.centerY())/Math.max(1,k.cell.height()));
    }
    private String tapValue(Press p,float x,float y){
        Key target=hit(x,y);Key rawTarget=rawHit(x,y);
        if(rawTarget!=null&&(DELETE.equals(p.key.id)&&"m".equals(rawTarget.id)||"m".equals(p.key.id)&&DELETE.equals(rawTarget.id))){
            for(Key k:keys)if(DELETE.equals(k.id)){
                float unit=Math.max(1,getWidth()/10f);
                if(y>=k.cell.top&&y<k.cell.bottom&&TouchModel.crossMDelete((p.x-k.cell.left)/unit,(x-k.cell.left)/unit))
                    return rawTarget.id;
                break;
            }
            return p.key.id;
        }
        if(!p.key.letter||target==null||!target.letter||target==p.key)return p.key.id;
        float travel=(float)Math.hypot((x-p.x)/Math.max(1,p.key.cell.width()),(y-p.y)/Math.max(1,p.key.cell.height()));
        return KeyboardLogic.retarget(normalizedDistance(p.key,p.x,p.y),normalizedDistance(p.key,x,y),normalizedDistance(target,x,y),travel)?target.id:p.key.id;
    }
    private boolean accentEligible(Press p,long eventTime){
        return !calibration&&p.key.letter&&KeyboardLogic.holdReached(p.startTime,eventTime,p.holdDelay,p.moved,p.disableGlide)
            &&!KeyboardLogic.holdCharacter(p.key.id,language).isEmpty();
    }
    private void finishEarlierTaps(long eventTime){
        // On a new thumb press, resolve already-down ordinary keys rather than blocking
        // later taps until an earlier finger lifts. Long holds that reached their
        // threshold keep their alternate; overlap before the threshold is a quick tap.
        for(int i=0;i<active.size();i++){
            Press p=active.valueAt(i);if(p.resolved)continue;
            if(p.dragging){p.cancelled=true;p.resolved=true;continue;}
            if(accentEligible(p,eventTime)){p.hold=true;p.value=KeyboardLogic.holdOutput(p.key.id,language,shifted||caps);}
            else p.value=tapValue(p,p.lastX,p.lastY);
            p.disableGlide=true;p.resolved=true;handler.removeCallbacks(p.timer);
        }
        flush();
    }
    private void up(int id,float x,float y,long eventTime){
        Press p=active.get(id);if(p==null)return;
        p.lastX=x;p.lastY=y;
        handler.removeCallbacks(p.timer);handler.removeCallbacks(p.repeat);active.remove(id);
        if(!p.resolved){
            if(p.dragging)p.cancelled=true;
            else if(p.key.letter&&glideEnabled&&!p.disableGlide&&p.path.length()>=3&&Math.hypot(x-p.x,y-p.y)>dp(35)){
                Key at=hit(x,y);if(at!=null&&at.letter&&p.path.charAt(p.path.length()-1)!=at.id.charAt(0))p.path.append(at.id);
                p.glideAction=true;p.value=p.path.toString();
            }else if(accentEligible(p,eventTime)&&Math.hypot(x-p.x,y-p.y)<=dp(14)){
                p.hold=true;p.value=KeyboardLogic.holdOutput(p.key.id,language,shifted||caps);
            }else p.value=tapValue(p,x,y);
            p.resolved=true;
        }
        flush();invalidate();
    }
    private void handleHold(Press p){
        if(active.get(p.pointerId)!=p||p.moved||p.resolved)return;
        // Do not accidentally convert rolling two-thumb taps into accents.
        if(p.key.letter&&p.disableGlide)return;
        p.hold=true;p.resolved=true;
        if(p.key.id.equals(DELETE)){p.value=DELETE;flush();handler.postDelayed(p.repeat,REPEAT_MS);}
        else if(p.key.id.equals(SHIFT)){p.value=SHIFT;flush();}
        else{p.value=KeyboardLogic.holdOutput(p.key.id,language,shifted||caps);if(p.value.isEmpty())p.value=p.key.id;flush();}
        invalidate();
    }
    private void flush(){
        // Resolve taps in DOWN order so overlapping thumbs cannot reverse letters.
        ordered.drain(p->p.resolved,p->{
            if(p.cancelled||p.dispatched)return;p.dispatched=true;
            if(!p.glideAction&&!protectedMode){
                float px=(p.x+p.lastX)*.5f,py=(p.y+p.lastY)*.5f;
                Key raw=rawHit(px,py);
                listener.sample(new TouchSample(px,py,geometryEpoch,raw==null?"":raw.id,p.value,p.hold));
            }
            if(p.glideAction)listener.glide(p.value,p.key.id);
            else if(p.hold)listener.held(p.value);
            else listener.key(p.value);
        });
    }
    void cancelAllTouches(){
        for(int i=0;i<active.size();i++){Press p=active.valueAt(i);handler.removeCallbacks(p.timer);handler.removeCallbacks(p.repeat);p.cancelled=true;}
        active.clear();ordered.clear();invalidate();
    }
    @Override protected void onDetachedFromWindow(){cancelAllTouches();super.onDetachedFromWindow();}
    @Override public boolean performClick(){super.performClick();return true;}
    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider(){return provider;}
    private final AccessibilityNodeProvider provider=new AccessibilityNodeProvider(){
        @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualId){
            if(virtualId==View.NO_ID){AccessibilityNodeInfo info=AccessibilityNodeInfo.obtain(FastKeyboardView.this);onInitializeAccessibilityNodeInfo(info);for(int i=0;i<keys.size();i++)info.addChild(FastKeyboardView.this,i+1);return info;}
            if(virtualId<1||virtualId>keys.size())return null;
            Key key=keys.get(virtualId-1);AccessibilityNodeInfo info=AccessibilityNodeInfo.obtain();info.setSource(FastKeyboardView.this,virtualId);info.setParent(FastKeyboardView.this);info.setClassName("android.widget.Button");info.setPackageName(getContext().getPackageName());info.setEnabled(true);info.setClickable(true);info.setFocusable(true);info.setVisibleToUser(isShown());
            String description=SPACE.equals(key.id)?"Boşluk":DELETE.equals(key.id)?"Sil":SHIFT.equals(key.id)?"Büyük harf":ENTER.equals(key.id)?"Enter":label(key);
            info.setContentDescription(description);info.setText(description);info.addAction(AccessibilityNodeInfo.ACTION_CLICK);
            if(key.letter&&!KeyboardLogic.holdCharacter(key.id,language).isEmpty())info.addAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);
            boolean focused=accessibilityFocused==virtualId;info.setAccessibilityFocused(focused);info.addAction(focused?AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
            Rect rect=new Rect();key.cell.roundOut(rect);info.setBoundsInParent(rect);int[] loc=new int[2];getLocationOnScreen(loc);rect.offset(loc[0],loc[1]);info.setBoundsInScreen(rect);return info;
        }
        @Override public boolean performAction(int virtualId,int action,Bundle args){
            if(virtualId<1||virtualId>keys.size())return false;Key k=keys.get(virtualId-1);
            if(action==AccessibilityNodeInfo.ACTION_CLICK){listener.feedback();listener.key(k.id);return true;}
            if(action==AccessibilityNodeInfo.ACTION_LONG_CLICK){String alt=KeyboardLogic.holdOutput(k.id,language,shifted||caps);if(!alt.isEmpty()){listener.held(alt);return true;}}
            if(action==AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS||action==AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS){
                accessibilityFocused=action==AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS?virtualId:-1;
                AccessibilityEvent event=AccessibilityEvent.obtain(action==AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS?AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED:AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);event.setSource(FastKeyboardView.this,virtualId);event.setPackageName(getContext().getPackageName());event.setClassName("android.widget.Button");if(getParent()!=null)getParent().requestSendAccessibilityEvent(FastKeyboardView.this,event);return true;
            }
            return false;
        }
    };
}
