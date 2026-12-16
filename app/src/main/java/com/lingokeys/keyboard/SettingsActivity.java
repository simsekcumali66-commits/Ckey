package com.lingokeys.keyboard;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.Context;
import android.provider.Settings;
import android.text.InputType;
import android.view.WindowManager;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.graphics.Color;
import android.graphics.Typeface;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsActivity extends Activity {
    private Prefs prefs;
    private EditText key,prompt;
    private SeekBar holdDelay;
    private final SeekBar[] individualHold=new SeekBar[6];
    private Spinner sensitivity;
    private Switch adaptive,learning,contextual;
    private ProfileStore profileStore;
    private TextView learningStats;
    private Spinner speaker,recipient,tone;
    private Switch live,instructions,vibration,sound,previews,suggestions,autoCaps,doubleSpace,numberRow,dark,autoCorrect,glide;
    private TextView status;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final String[] GENDER={"male","female","unspecified"};
    private static final String[] TONE={"casual","neutral","formal"};
    @Override public void onCreate(Bundle state){
        super.onCreate(state); prefs=new Prefs(this);profileStore=ProfileStore.get(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this,20),Ui.dp(this,20),Ui.dp(this,20),Ui.dp(this,28));
        root.setBackgroundColor(0xFFF3F7F6);scroll.addView(root);
        TextView title=Ui.label(this,"LingoKeys",32,Ui.INK);title.setTypeface(null,Typeface.BOLD);root.addView(title);
        TextView sub=Ui.label(this,"Türkçe · Español   /   DeepL",15,Ui.DARK_GREEN);root.addView(sub);space(root,12);
        LinearLayout setup=section(root,"Klavyeyi etkinleştir");
        addButton(setup,"1  ·  Android klavye ayarlarını aç",false,()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        addButton(setup,"2  ·  LingoKeys klavyesini seç",true,()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        hint(setup,"Sonra WhatsApp veya başka bir mesajlaşma uygulamasını aç. Klavyedeki Çeviri düğmesini kullan.");
        LinearLayout api=section(root,"DeepL bağlantısı");
        hint(api,"Kendi DeepL API anahtarını kullan. Anahtar cihazda şifreli saklanır. Çeviriler yalnızca çeviri panelinden DeepL'e gönderilir.");
        key=new EditText(this);key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setHint(prefs.hasKey()?"Anahtar kayıtlı · değiştirmek için yaz":"DeepL API anahtarın");
        key.setTextSize(15);api.addView(key);
        addButton(api,"API anahtarını kaldır",false,()->{prefs.clearKey();key.setText("");key.setHint("DeepL API anahtarın");status.setText("API anahtarı kaldırıldı.");});
        LinearLayout language=section(root,"Konuşma tercihleri");
        speaker=spinner(language,"Ben",new String[]{"Erkek","Kadın","Belirtme"},index(GENDER,prefs.speaker()));
        recipient=spinner(language,"Karşımdaki kişi",new String[]{"Erkek","Kadın","Belirtme"},index(GENDER,prefs.recipient()));
        tone=spinner(language,"Konuşma biçimi",new String[]{"Samimi (tú)","Nötr","Resmî (usted)"},index(TONE,prefs.tone()));
        instructions=new Switch(this);instructions.setText("DeepL özel talimatları");instructions.setChecked(prefs.instructions());language.addView(instructions);
        hint(language,"Cinsiyet bağlamı her zaman kullanılır. Bu ek seçenek destekleyen API planlarında doğrudan dilbilgisi talimatı gönderir; sonuç kesin değildir.");
        hint(language,"Özel çeviri promptu · her satır ayrı talimat (en çok 7 satır, satır başına 300 karakter). Özel talimatlar açıkken canlı ve elle çeviride DeepL'e gönderilir.");
        prompt=new EditText(this);prompt.setTextSize(15);prompt.setMinLines(3);prompt.setMaxLines(8);
        prompt.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        prompt.setHint("Örn. Doğal ve samimi İspanyolca kullan. Mesajın anlamını değiştirme.");
        prompt.setText(prefs.prompt());language.addView(prompt);
        live=new Switch(this);live.setText("Yazarken canlı çeviri");live.setChecked(prefs.live());language.addView(live);
        hint(language,"Yaklaşık 0,5 saniyelik duraklamada DeepL çevirisi mesaj alanını günceller. Her istek kotadan düşebilir. Kapalıyken elle Çevir / Ekle yapılır.");
        LinearLayout typing=section(root,"Yazma deneyimi");
        hint(typing,"English QWERTY · i/c/s/u/o/g tuşlarına uzun basınca Türkçe harf doğrudan yazılır. Boşluk tuşunda kaydırarak imleci taşı.");
        TextView holdLabel=Ui.label(this,"Uzun basma: "+prefs.holdMs()+" ms",15,Ui.INK);typing.addView(holdLabel);
        holdDelay=new SeekBar(this);holdDelay.setMax(450);holdDelay.setProgress(prefs.holdMs()-50);typing.addView(holdDelay);
        holdDelay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){holdLabel.setText("Uzun basma: "+(50+progress)+" ms");}
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        hint(typing,"Genel uzun basma süresi (50–500 ms). Aşağıdaki altı Türkçe harf için ayrı değerler kullanılır.");
        String letters="icsuog";
        for(int i=0;i<letters.length();i++){
            String letter=letters.substring(i,i+1);TextView label=Ui.label(this,letter+" · "+prefs.holdFor(letter)+" ms",14,Ui.INK);typing.addView(label);
            SeekBar bar=new SeekBar(this);bar.setMax(450);bar.setProgress(prefs.holdFor(letter)-50);typing.addView(bar);individualHold[i]=bar;
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int p,boolean u){label.setText(letter+" · "+(p+50)+" ms");}
                public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}
            });
        }
        vibration=toggle(typing,"Tuş titreşimi",prefs.vibration());
        sound=toggle(typing,"Tuş sesi",prefs.sound());
        previews=toggle(typing,"Hafif harf önizlemesi",prefs.previews());
        suggestions=toggle(typing,"Çevrimdışı kelime önerileri (kişisel öğrenme yok)",prefs.suggestions());
        autoCaps=toggle(typing,"Otomatik büyük harf",prefs.autoCaps());
        doubleSpace=toggle(typing,"Çift boşlukla nokta",prefs.doubleSpace());
        autoCorrect=toggle(typing,"Türkçe aksan ve yaygın yazım düzeltme",prefs.autoCorrect());
        glide=toggle(typing,"Kaydırarak kelime yazma (deneysel, isteğe bağlı)",prefs.glide());
        numberRow=toggle(typing,"Sayı satırı",prefs.numberRow());
        dark=toggle(typing,"Koyu klavye teması",prefs.dark());
        LinearLayout smart=section(root,"Kişisel yazma motoru");
        adaptive=toggle(smart,"Adaptif dokunma alanları",prefs.adaptive());
        learning=toggle(smart,"Dokunma ve düzeltme tercihlerini öğren",prefs.learning());
        contextual=toggle(smart,"Cümlenin tamamına göre kelime seç",prefs.contextual());
        sensitivity=spinner(smart,"Otomatik düzeltme hassasiyeti",new String[]{"Düşük","Dengeli","Yüksek"},prefs.sensitivity());
        hint(smart,"Türkçe cümle bağlamı cihazdaki dil modeliyle değerlendirilir. Sonraki kelimeler önceki seçimleri değiştirebilir. Öneri çubuğu kişisel öğrenmeden bağımsızdır. Kalibrasyon ve düzeltme tercihleri yalnızca cihazda şifreli tutulur. Şifre ve kişiselleştirme kapalı alanlarda öğrenilmez.");
        addButton(smart,"Dokunma kalibrasyonunu başlat",true,()->{if(save())startActivity(new Intent(this,CalibrationActivity.class));});
        learningStats=Ui.label(this,"",13,Ui.INK);smart.addView(learningStats);updateLearningStats();
        addButton(smart,"Öğrenilen profili sıfırla",false,()->new android.app.AlertDialog.Builder(this).setTitle("Kişisel profili sıfırla?")
            .setMessage("Dikey ve yatay kalibrasyon, dokunma istatistikleri ve düzeltme tercihleri silinecek. API anahtarı ve prompt korunacak.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Sıfırla",(d,w)->{profileStore.reset();updateLearningStats();}).show());
        status=Ui.label(this,"",14,Ui.DARK_GREEN);status.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,4));
        addButton(root,"Ayarları kaydet",true,()->save());
        addButton(root,"Bağlantıyı test et",false,()->testConnection());
        root.addView(status);
        hint(root,"Sözlük: Hermit Dave / FrequencyWords (OpenSubtitles 2018), CC BY-SA 4.0. Kaynak ve lisans bilgileri uygulama paketinde yer alır.");
        hint(root,"Gizlilik: Şifre alanlarında ve özel yazma modunda çeviri devre dışıdır. Mesaj arşivi tutulmaz.");
        setContentView(scroll);
    }
    @Override protected void onResume(){super.onResume();if(learningStats!=null){updateLearningStats();learningStats.postDelayed(this::updateLearningStats,500);}}
    private void updateLearningStats(){
        if(learningStats==null||profileStore==null)return;
        LearningProfile p=profileStore.data();TouchModel a=p.touch(false),b=p.touch(true);
        learningStats.setText("Dikey: "+a.samples()+" eğitim dokunuşu"+calibrationStats(a)+"\nYatay: "+b.samples()+" eğitim dokunuşu"+calibrationStats(b)+"\nOnaylanan düzeltme: "+p.accepted()+" · Geri alınan: "+p.rejected()+(profileStore.failed()?"\nŞifreli profil kaydetme/yükleme hatası.":""));
    }
    private String calibrationStats(TouchModel t){if(t.trials()==0)return "";return String.format(java.util.Locale.forLanguageTag("tr-TR")," · Test: %.1f%% → %.1f%%",100.0*t.errors()/t.trials(),100.0*t.adaptiveErrors()/t.trials());}
    private int index(String[] values,String value){for(int i=0;i<values.length;i++)if(values[i].equals(value))return i;return 0;}
    private void space(LinearLayout p,int height){View v=new View(this);p.addView(v,new LinearLayout.LayoutParams(1,Ui.dp(this,height)));}
    private LinearLayout section(LinearLayout root,String caption){
        LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(Ui.bg(this,Color.WHITE,16));p.setPadding(Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,16),Ui.dp(this,14));
        TextView heading=Ui.label(this,caption,18,Ui.INK);heading.setTypeface(null,Typeface.BOLD);p.addView(heading);space(p,8);root.addView(p);space(root,12);return p;
    }
    private void hint(LinearLayout parent,String message){
        TextView t=Ui.label(this,message,13,0xFF49616A);t.setPadding(0,Ui.dp(this,7),0,Ui.dp(this,7));parent.addView(t);
    }
    private void addButton(LinearLayout parent,String name,boolean primary,Runnable action){
        TextView b=Ui.button(this,name,14,primary?Ui.DARK_GREEN:0xFFE0EDE9,primary?Color.WHITE:Ui.INK);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Ui.dp(this,48));lp.topMargin=Ui.dp(this,7);parent.addView(b,lp);b.setOnClickListener(v->action.run());
    }
    private Spinner spinner(LinearLayout parent,String label,String[] values,int selected){
        TextView title=Ui.label(this,label,14,Ui.INK);parent.addView(title);
        Spinner s=new Spinner(this);ArrayAdapter<String>a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection(selected);
        parent.addView(s,new LinearLayout.LayoutParams(-1,Ui.dp(this,48)));return s;
    }
    private Switch toggle(LinearLayout parent,String label,boolean enabled){
        Switch sw=new Switch(this);sw.setText(label);sw.setChecked(enabled);
        sw.setMinHeight(Ui.dp(this,44));parent.addView(sw);return sw;
    }
    private boolean save(){
        try{
            String instructionText=prompt.getText().toString().trim();
            try{PromptRules.parse(instructionText);}catch(IllegalArgumentException e){status.setText(e.getMessage());return false;}
            String candidate=key.getText().toString().trim();
            if(!candidate.isEmpty()) {
                if(candidate.matches(".*\\s+.*")){status.setText("API anahtarı boşluk içermemeli.");return false;}
                prefs.setKey(candidate);key.setText("");key.setHint("Anahtar kayıtlı · değiştirmek için yaz");
            }
            prefs.save(GENDER[speaker.getSelectedItemPosition()],GENDER[recipient.getSelectedItemPosition()],
                TONE[tone.getSelectedItemPosition()],live.isChecked(),instructions.isChecked());
            prefs.saveTyping(vibration.isChecked(),sound.isChecked(),previews.isChecked(),suggestions.isChecked(),
                autoCaps.isChecked(),doubleSpace.isChecked(),numberRow.isChecked(),dark.isChecked(),autoCorrect.isChecked(),glide.isChecked());
            prefs.savePrompt(instructionText,50+holdDelay.getProgress());
            int[] delays=new int[6];for(int i=0;i<6;i++)delays[i]=50+individualHold[i].getProgress();
            prefs.saveLearning(adaptive.isChecked(),learning.isChecked(),contextual.isChecked(),sensitivity.getSelectedItemPosition(),delays);
            status.setText("Ayarlar kaydedildi.");return true;
        }catch(Exception e){status.setText("Anahtar güvenli biçimde kaydedilemedi.");return false;}
    }
    private void testConnection(){
        if(!save())return;
        if(!prefs.hasKey()){status.setText("Önce DeepL API anahtarını gir.");return;}
        status.setText("DeepL'e örnek «Merhaba» gönderiliyor…");
        final String s=prefs.speaker(),r=prefs.recipient(),t=prefs.tone();final boolean rules=prefs.instructions();final String custom=prefs.prompt();
        worker.submit(()->{
            String result;
            try{result="Bağlantı başarılı: "+DeepLClient.translate(prefs.getKey(),"Merhaba",false,s,r,t,rules,custom);}
            catch(DeepLClient.ApiException|IllegalArgumentException e){result=e.getMessage();}
            catch(Exception e){result="Bağlantı kurulamadı. İnternetini ve API anahtarını kontrol et.";}
            final String display=result;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())status.setText(display);});
        });
    }
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
