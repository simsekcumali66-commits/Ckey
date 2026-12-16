package com.lingokeys.keyboard;

import android.app.Activity;
import android.os.Bundle;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Guided, known-target calibration. Raw tap coordinates are discarded after aggregation. */
public final class CalibrationActivity extends Activity {
    private static final String TRAIN="merhaba nasilsin bugun guzel bir gun bugun toplantim var merhaba mimar minimum tamam numaram kitap kagit telefon whatsapp yuz yedi soru cevap taxi qwerty qwx";
    private static final String VALID="yarin guzel bir gun olacak ben cok mutluyum merhaba tamam mimar minimum mesaj whatsapp";
    private ProfileStore store;
    private Prefs prefs;
    private FastKeyboardView keyboard;
    private TouchModel trial;
    private TextView prompt,status,save;
    private boolean wide,testing,done;
    private int index,rawErrors,adaptiveErrors,compared,learned;
    private String expected=TRAIN;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store=ProfileStore.get(this);prefs=new Prefs(this);wide=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        trial=new TouchModel();
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xFFF3F7F6);
        LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(14),dp(12),dp(14),dp(8));root.addView(info,new LinearLayout.LayoutParams(-1,0,1f));
        TextView heading=Ui.label(this,"Kişisel dokunma kalibrasyonu",wide?19:23,Ui.INK);heading.setTypeface(null,Typeface.BOLD);info.addView(heading);
        status=Ui.label(this,"",13,Ui.DARK_GREEN);info.addView(status);
        prompt=Ui.label(this,"",wide?17:22,Ui.INK);prompt.setGravity(Gravity.CENTER_VERTICAL);prompt.setMaxLines(3);info.addView(prompt,new LinearLayout.LayoutParams(-1,0,1f));
        LinearLayout actions=new LinearLayout(this);info.addView(actions);
        TextView reset=Ui.button(this,"Yeniden başlat",13,0xFFE0EDE9,Ui.INK);actions.addView(reset,new LinearLayout.LayoutParams(0,dp(38),1f));reset.setOnClickListener(v->restart());
        save=Ui.button(this,"Profili kaydet",13,Ui.DARK_GREEN,Color.WHITE);actions.addView(save,new LinearLayout.LayoutParams(0,dp(38),1f));save.setOnClickListener(v->save());
        keyboard=new FastKeyboardView(this,new FastKeyboardView.Listener(){
            public void feedback(){if(prefs.vibration())keyboard.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);}
            public void key(String v){}public void held(String v){}public void glide(String a,String b){}public void moveCursor(int n){}
            @Override public void sample(FastKeyboardView.TouchSample s){receive(s);}
        });
        root.addView(keyboard,new LinearLayout.LayoutParams(-1,-2));
        keyboard.configure(0,false,false,prefs.numberRow(),wide?42:54,"TR",prefs.previews(),false,false,false,100,0xFFE2EBE8,0xFFF9FCFB,0xFFC6DBD5,0xFF183633,0xFF526B65,0xFF226D5E,Color.WHITE);
        keyboard.setAdaptive(trial,false,null,true);
        setContentView(root);render();
    }
    private int dp(int n){return Ui.dp(this,n);}
    private void restart(){trial=new TouchModel();testing=done=false;index=rawErrors=adaptiveErrors=compared=learned=0;expected=TRAIN;keyboard.setAdaptive(trial,false,null,true);render();}
    private void receive(FastKeyboardView.TouchSample sample){
        if(done||index>=expected.length())return;
        char c=expected.charAt(index);String wanted=c==' '?FastKeyboardView.SPACE:String.valueOf(c);
        // Explicitly guided target; no real conversation or typed text is retained.
        if(testing){
            boolean raw=!wanted.equals(sample.raw),adapt=!wanted.equals(keyboard.predict(sample,trial));
            rawErrors+=raw?1:0;adaptiveErrors+=adapt?1:0;compared++;
            trial.trial(raw,adapt);
        }else if(c!=' '&&keyboard.learn(sample,wanted,trial))learned++;
        index++;
        if(index==expected.length()){
            if(!testing){testing=true;index=0;expected=VALID;keyboard.setAdaptive(trial,true,null,true);}
            else done=true;
        }
        render();
    }
    private String pct(int error){return compared==0?"—":String.format(java.util.Locale.forLanguageTag("tr-TR"),"%.1f%%",100.0*error/compared);}
    private void render(){
        if(done){
            status.setText("Test tamamlandı · "+learned+" eğitim dokunuşu");
            prompt.setText("Aynı test dokunuşlarında eski alan hatası: "+pct(rawErrors)+"\nAdaptif alan hatası: "+pct(adaptiveErrors)+"\n"+(adaptiveErrors>rawErrors?"Yeni profil şu testte daha kötü. Yeniden denemeni öneririz.":"İstersen bu profili kaydet."));
        }else{
            status.setText((testing?"2/2 Doğrulama":"1/2 Öğrenme")+" · "+index+"/"+expected.length()+" · Normal hızında yaz, hatayı silme.");
            int start=Math.max(0,index-18),end=Math.min(expected.length(),index+55);
            String line=expected.substring(start,end).replace(" ","·");
            SpannableString span=new SpannableString(line);
            if(index-start<line.length())span.setSpan(new ForegroundColorSpan(0xFFB24B00),index-start,index-start+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            prompt.setText(span);
        }
        save.setEnabled(done);save.setAlpha(done?1f:.45f);
    }
    private void save(){
        if(!done)return;
        if(!store.ready()){status.setText("Profil yükleniyor, tekrar dokun.");return;}
        store.data().setTouch(wide,trial);store.changed();
        new android.app.AlertDialog.Builder(this).setMessage("Bu ekran yönünün dokunma profili kaydediliyor. Sohbet metni saklanmadı.").setPositiveButton("Tamam",(d,w)->finish()).show();
    }
}
