package com.lingokeys.keyboard;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/** Per-key, bounded spatial offsets. Only aggregate numeric statistics are retained. */
final class TouchModel {
    private final float[] x=new float[26],y=new float[26];
    private final int[] count=new int[26];
    private long trials,errors,adjusted;
    TouchModel(){
        // Conservative initial layout bias: lower borders of upper-row letters,
        // and the right-hand border of A/Z. The calibration can override it.
        for(char c:"truyidg".toCharArray())y[c-'a']=.075f;
        for(char c:"azw".toCharArray())x[c-'a']=.055f;
        x['m'-'a']=.10f;
    }
    private static int index(String key){return key!=null&&key.length()==1&&key.charAt(0)>='a'&&key.charAt(0)<='z'?key.charAt(0)-'a':-1;}
    private static float clamp(float value,float bound){return Math.max(-bound,Math.min(bound,value));}
    /** Crossing a control boundary is allowed only on a clear short slide, never a stationary tap. */
    static boolean crossMDelete(float start,float end){
        return start*end<0&&Math.abs(start)<=.18f&&Math.abs(end)>=.28f&&Math.abs(end-start)<=.80f;
    }
    synchronized float score(String key,float dx,float dy){
        int i=index(key);float bx=i<0?0:x[i],by=i<0?0:y[i];
        return (dx-bx)*(dx-bx)+(dy-by)*(dy-by);
    }
    synchronized boolean learn(String expected,float dx,float dy){return learn(expected,dx,dy,true);}
    synchronized boolean learn(String expected,float dx,float dy,boolean explicit){
        int i=index(expected);
        if(i<0||!Float.isFinite(dx)||!Float.isFinite(dy)||Math.abs(dx)>1.2f||Math.abs(dy)>1.2f)return false;
        float rate=explicit?(count[i]<5?.27f:.10f):.025f;
        x[i]=clamp(x[i]*(1-rate)+clamp(dx,.65f)*rate,.32f);
        y[i]=clamp(y[i]*(1-rate)+clamp(dy,.65f)*rate,.30f);
        count[i]=Math.min(10000,count[i]+1);return true;
    }
    synchronized void trial(boolean rawWrong,boolean adaptiveWrong){trials++;if(rawWrong)errors++;if(adaptiveWrong)adjusted++;}
    synchronized long trials(){return trials;}
    synchronized long errors(){return errors;}
    synchronized long adaptiveErrors(){return adjusted;}
    synchronized int samples(){int n=0;for(int c:count)n+=c;return n;}
    synchronized TouchModel copy(){
        TouchModel t=new TouchModel();System.arraycopy(x,0,t.x,0,26);System.arraycopy(y,0,t.y,0,26);System.arraycopy(count,0,t.count,0,26);
        t.trials=trials;t.errors=errors;t.adjusted=adjusted;return t;
    }
    synchronized void write(DataOutput out)throws IOException{
        for(int i=0;i<26;i++){out.writeFloat(x[i]);out.writeFloat(y[i]);out.writeInt(count[i]);}
        out.writeLong(trials);out.writeLong(errors);out.writeLong(adjusted);
    }
    static TouchModel read(DataInput in)throws IOException{
        TouchModel t=new TouchModel();
        for(int i=0;i<26;i++){
            float a=in.readFloat(),b=in.readFloat();int n=in.readInt();
            if(!Float.isFinite(a)||!Float.isFinite(b)||n<0)throw new IOException("invalid touch profile");
            t.x[i]=clamp(a,.32f);t.y[i]=clamp(b,.30f);t.count[i]=Math.min(n,10000);
        }
        t.trials=Math.max(0,in.readLong());t.errors=Math.max(0,in.readLong());t.adjusted=Math.max(0,in.readLong());return t;
    }
}
