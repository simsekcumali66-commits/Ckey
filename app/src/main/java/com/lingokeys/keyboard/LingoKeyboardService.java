package com.lingokeys.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

public class LingoKeyboardService extends InputMethodService {
    private static final Locale TR=new Locale("tr","TR");
    private static final String[][] LETTERS={{"q","w","e","r","t","y","u","ı","o","p","ğ","ü"},{"a","s","d","f","g","h","j","k","l","ş","i"},{"z","x","c","v","b","n","m","ö","ç"}};
    private static final String[][] SPANISH={{"q","w","e","r","t","y","u","i","o","p"},{"a","s","d","f","g","h","j","k","l","ñ"},{"z","x","c","v","b","n","m"}};
    private static final String[][] SPANISH_SYMBOLS={{"1","2","3","4","5","6","7","8","9","0"},{"á","é","í","ó","ú","ü","¿","¡","-","+"},{"@","#","!","?","'","/",";",":","="}};
    private static final String[][] SYMBOLS={{"1","2","3","4","5","6","7","8","9","0"},{"@","#","₺","%","&","*","(",")","-","+"},{"!","?","'","\"","/",":",";","_","="}};
    private static final int MAX_LENGTH=4000;
    private Prefs prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private Future<?> active;
    private long generation=0;
    private boolean panel=false,reverse=false,shift=false,symbols=false,protectedField=true,shown=false;
    private final StringBuilder draft=new StringBuilder();
    private String result="",notice="";
    private LinearLayout root,keyArea,panelArea,toolbar;
    private TextView sourceView,resultView,statusView,insertButton,translateButton,directionButton,speakerButton,recipientButton,panelButton;
    private final Runnable autoTranslate=()->{if(shown&&panel&&!protectedField&&prefs.live()&&draft.length()>0)requestTranslation();};

    @Override public void onCreate(){super.onCreate();prefs=new Prefs(this);}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.INK);
        root.setPadding(dp(5),dp(4),dp(5),dp(5));
        buildToolbar();
        panelArea=new LinearLayout(this);panelArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(panelArea,new LinearLayout.LayoutParams(-1,-2));
        keyArea=new LinearLayout(this);keyArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(keyArea,new LinearLayout.LayoutParams(-1,-2));
        refresh();
        return root;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        super.onStartInput(info,restarting);
        // A fresh editor never inherits a prior editor's conversation draft or response.
        clearSession(); protectedField=isProtected(info);
        symbols=info!=null && (((info.inputType & InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_NUMBER)||((info.inputType & InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_PHONE));
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);shown=true;protectedField=isProtected(info);
        if(protectedField){clearSession();}
        refresh();
    }
    @Override public void onFinishInputView(boolean finishing){shown=false;clearSession();super.onFinishInputView(finishing);}
    @Override public void onFinishInput(){shown=false;clearSession();super.onFinishInput();}
    @Override public void onDestroy(){shown=false;clearSession();executor.shutdownNow();super.onDestroy();}
    private static boolean isProtected(EditorInfo info){
        if(info==null||(info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return true;
        int cls=info.inputType & InputType.TYPE_MASK_CLASS;
        int variation=info.inputType & InputType.TYPE_MASK_VARIATION;
        if(cls!=InputType.TYPE_CLASS_TEXT)return true;
        return variation==InputType.TYPE_TEXT_VARIATION_PASSWORD||variation==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||
            variation==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }
    private int dp(float n){return Ui.dp(this,n);}
    private int keyHeight(){return getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE?35:45;}
    private void buildToolbar(){
        toolbar=new LinearLayout(this);toolbar.setOrientation(LinearLayout.HORIZONTAL);root.addView(toolbar);
        TextView brand=Ui.label(this,"LingoKeys",14,Ui.MINT);brand.setTypeface(null,Typeface.BOLD);brand.setGravity(android.view.Gravity.CENTER_VERTICAL);
        toolbar.addView(brand,new LinearLayout.LayoutParams(0,dp(38),1.2f));
        panelButton=rowButton(toolbar,"⇄ Çeviri",1.45f,38,Ui.KEY_ALT,Ui.WHITE,()->togglePanel());
        rowButton(toolbar,"⌨",0.65f,38,Ui.PANEL,Ui.MUTED,()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker()).setContentDescription("Klavye değiştir");
        rowButton(toolbar,"⚙",0.65f,38,Ui.PANEL,Ui.MUTED,()->openSettings()).setContentDescription("Ayarlar");
    }
    private void refresh(){
        if(root==null)return;
        panelButton.setText(panel?"Kapat  ×":"⇄ Çeviri");
        panelButton.setAlpha(protectedField?0.45f:1f);
        panelButton.setEnabled(!protectedField);
        buildPanel();buildKeys();
    }
    private void togglePanel(){
        if(protectedField)return;
        if(panel){clearSession();}
        else {panel=true;notice=prefs.live()?"Otomatik önizleme açık":"Metni yaz ve Çevir'e bas";}
        refresh();
    }
    private void openSettings(){
        Intent i=new Intent(this,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }
    private void buildPanel(){
        panelArea.removeAllViews();sourceView=null;resultView=null;statusView=null;insertButton=null;translateButton=null;
        panelArea.setVisibility(panel&&!protectedField?View.VISIBLE:View.GONE);
        if(!panel||protectedField)return;
        panelArea.setBackground(Ui.bg(this,Ui.PANEL,12));panelArea.setPadding(dp(7),dp(5),dp(7),dp(6));
        LinearLayout row=new LinearLayout(this);panelArea.addView(row);
        directionButton=rowButton(row,reverse?"ES → TR":"TR → ES",1.3f,30,Ui.KEY,Ui.MINT,()->{
            reverse=!reverse;changed();buildPanel();buildKeys();
        });
        speakerButton=rowButton(row,"Ben: "+gender(prefs.speaker()),1.15f,30,Ui.KEY,Ui.WHITE,()->{
            prefs.speaker(nextGender(prefs.speaker()));changed();buildPanel();
        });
        recipientButton=rowButton(row,"O: "+gender(prefs.recipient()),1.1f,30,Ui.KEY,Ui.WHITE,()->{
            prefs.recipient(nextGender(prefs.recipient()));changed();buildPanel();
        });
        speakerButton.setEnabled(!reverse);recipientButton.setEnabled(!reverse);
        speakerButton.setAlpha(reverse?.45f:1f);recipientButton.setAlpha(reverse?.45f:1f);
        sourceView=Ui.label(this,"",16,Ui.WHITE);sourceView.setMaxLines(2);sourceView.setEllipsize(TextUtils.TruncateAt.START);
        sourceView.setPadding(dp(8),dp(5),dp(8),dp(5));sourceView.setBackground(Ui.bg(this,Ui.INK,8));
        panelArea.addView(sourceView,new LinearLayout.LayoutParams(-1,-2));
        resultView=Ui.label(this,"",16,Ui.MINT);resultView.setMaxLines(3);resultView.setMovementMethod(ScrollingMovementMethod.getInstance());resultView.setVerticalScrollBarEnabled(true);
        resultView.setPadding(dp(8),dp(5),dp(8),dp(5));
        panelArea.addView(resultView,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);panelArea.addView(actions);
        rowButton(actions,"Yapıştır",1f,34,Ui.KEY,Ui.WHITE,()->pasteDraft());
        rowButton(actions,"Temizle",1f,34,Ui.KEY,Ui.WHITE,()->{draft.setLength(0);changed();});
        translateButton=rowButton(actions,"Çevir",1f,34,Ui.KEY_ALT,Ui.WHITE,()->requestTranslation());
        insertButton=rowButton(actions,"Ekle ↵",1.15f,34,Ui.MINT,Ui.INK,()->insertResult());
        statusView=Ui.label(this,"",11,Ui.MUTED);statusView.setPadding(dp(4),dp(4),0,0);panelArea.addView(statusView);
        renderPanel();
    }
    private String gender(String value){
        switch(value){case "male":return "E";case "female":return "K";default:return "—";}
    }
    private String nextGender(String s){return s.equals("male")?"female":s.equals("female")?"unspecified":"male";}
    private void renderPanel(){
        if(sourceView==null||resultView==null)return;
        sourceView.setText(draft.length()==0?(reverse?"İspanyolca yaz…":"Türkçe yaz…"):draft.toString());
        sourceView.setTextColor(draft.length()==0?Ui.MUTED:Ui.WHITE);
        resultView.setText(result.isEmpty()?"Çeviri burada görünecek":result);
        resultView.setTextColor(result.isEmpty()?Ui.MUTED:Ui.MINT);
        statusView.setText(notice);
        boolean ready=!result.isEmpty();
        insertButton.setEnabled(ready);insertButton.setAlpha(ready?1f:.45f);
        translateButton.setEnabled(draft.length()>0);translateButton.setAlpha(draft.length()>0?1f:.45f);
    }
    private void buildKeys(){
        keyArea.removeAllViews();boolean spanish=panel&&reverse;String[][] chars=symbols?(spanish?SPANISH_SYMBOLS:SYMBOLS):(spanish?SPANISH:LETTERS);
        for(int i=0;i<chars.length;i++){
            LinearLayout row=new LinearLayout(this);keyArea.addView(row);
            if(i==2)rowButton(row,symbols?"ABC":shift?"⇧":"⇧",1.3f,keyHeight(),shift?Ui.MINT:Ui.KEY_ALT,shift?Ui.INK:Ui.WHITE,()->{
                if(symbols){symbols=false;shift=false;}else shift=!shift;buildKeys();
            }).setContentDescription("Büyük harf");
            for(String letter:chars[i]){
                final String shownLetter=!symbols&&shift?letter.toUpperCase(spanish?new Locale("es"):TR):letter;
                rowButton(row,shownLetter,1f,keyHeight(),Ui.KEY,Ui.WHITE,()->type(shownLetter));
            }
            if(i==2){
                TextView del=rowButton(row,"⌫",1.3f,keyHeight(),Ui.KEY_ALT,Ui.WHITE,()->backspace());
                del.setContentDescription("Sil");del.setOnLongClickListener(v->{if(panel){draft.setLength(0);changed();return true;}return false;});
            }
        }
        LinearLayout bottom=new LinearLayout(this);keyArea.addView(bottom);
        rowButton(bottom,symbols?"ABC":"?123",1.35f,keyHeight(),Ui.KEY_ALT,Ui.WHITE,()->{symbols=!symbols;shift=false;buildKeys();});
        rowButton(bottom,",",0.85f,keyHeight(),Ui.KEY,Ui.WHITE,()->type(","));
        rowButton(bottom,panel?(reverse?"Español":"Türkçe"):"Türkçe",4.2f,keyHeight(),Ui.KEY,Ui.WHITE,()->type(" ")).setContentDescription("Boşluk");
        rowButton(bottom,".",0.85f,keyHeight(),Ui.KEY,Ui.WHITE,()->type("."));
        rowButton(bottom,"↵",1.4f,keyHeight(),Ui.MINT,Ui.INK,()->enter()).setContentDescription(panel?"Çevir veya ekle":"Enter");
    }
    private TextView rowButton(LinearLayout row,String s,float weight,int height,int base,int color,Runnable call){
        TextView b=Ui.button(this,s,height<=38?12:17,base,color);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(height),weight);
        lp.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(b,lp);
        b.setOnClickListener(v->call.run());return b;
    }
    private void type(String value){
        if(panel&&!protectedField){
            if(draft.length()+value.length()>MAX_LENGTH){notice="En fazla 4.000 karakter.";renderPanel();return;}
            draft.append(value);changed();
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.commitText(value,1);
        }
        if(shift&&!symbols){shift=false;buildKeys();}
    }
    private void backspace(){
        if(panel&&!protectedField){
            if(draft.length()>0){int start=draft.offsetByCodePoints(draft.length(),-1);draft.delete(start,draft.length());changed();}
        } else {
            InputConnection ic=getCurrentInputConnection();
            if(ic!=null){
                CharSequence selected=ic.getSelectedText(0);
                if(selected!=null&&selected.length()>0)ic.commitText("",1);
                else ic.deleteSurroundingTextInCodePoints(1,0);
            }
        }
    }
    private void enter(){
        if(panel&&!protectedField){if(!result.isEmpty())insertResult();else requestTranslation();return;}
        if(!sendDefaultEditorAction(true)){InputConnection c=getCurrentInputConnection();if(c!=null)c.commitText("\n",1);}
    }
    private void pasteDraft(){
        if(protectedField||!panel)return;
        try{
            ClipboardManager cb=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip=cb.getPrimaryClip();if(clip==null||clip.getItemCount()==0){notice="Pano boş.";renderPanel();return;}
            CharSequence s=clip.getItemAt(0).getText();
            if(s==null){notice="Panoda düz metin bulunamadı.";renderPanel();return;}
            if(s.length()+draft.length()>MAX_LENGTH){notice="Metin 4.000 karakteri aşamaz.";renderPanel();return;}
            draft.append(s);changed();
        }catch(Exception e){notice="Panoya erişilemedi.";renderPanel();}
    }
    private void changed(){
        invalidateRequest();result="";notice=draft.length()==0?"Metni yaz":"Çeviri bekleniyor";renderPanel();
        if(panel&&shown&&!protectedField&&prefs.live()&&draft.length()>0)handler.postDelayed(autoTranslate,1200);
    }
    private void invalidateRequest(){
        generation++;handler.removeCallbacks(autoTranslate);
        if(active!=null){active.cancel(true);active=null;}
    }
    private void clearSession(){
        invalidateRequest();draft.setLength(0);result="";notice="";panel=false;shift=false;
    }
    private void requestTranslation(){
        if(!shown||protectedField||!panel||draft.toString().trim().isEmpty())return;
        invalidateRequest();result="";notice="DeepL çeviriyor…";renderPanel();
        final long ticket=generation;final String text=draft.toString();
        final boolean direction=reverse;final String s=prefs.speaker(),r=prefs.recipient(),tone=prefs.tone();final boolean rules=prefs.instructions();
        active=executor.submit(()->{
            String translated="",message="";
            try{translated=DeepLClient.translate(prefs.getKey(),text,direction,s,r,tone,rules);message="Hazır · kontrol et ve ekle";}
            catch(DeepLClient.ApiException|IllegalArgumentException e){message=e.getMessage();}
            catch(Exception e){message="Çeviri yapılamadı. İnterneti ve API anahtarını kontrol et.";}
            final String output=translated,detail=message;
            handler.post(()->{
                // Ignore an old response after editing, hiding the keyboard or moving to another field.
                if(ticket!=generation||!shown||protectedField||!panel||!text.equals(draft.toString()))return;
                result=output;notice=detail;active=null;renderPanel();
            });
        });
    }
    private void insertResult(){
        if(!shown||protectedField||!panel||result.isEmpty())return;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        if(ic.commitText(result,1)){
            invalidateRequest();draft.setLength(0);result="";notice="Eklendi. Mesajı uygulamadan gönder.";renderPanel();
        }else{notice="Bu metin alanına eklenemedi.";renderPanel();}
    }
}
