package com.lingokeys.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** English QWERTY keyboard with local typing tools and user-controlled live DeepL translation. */
public class LingoKeyboardService extends InputMethodService {
    private static final int MAX_LENGTH=4000;
    private static final long DEBOUNCE_MS=500, MAX_WAIT_MS=1500;
    private Prefs prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private Future<?> active;
    private long generation=0, pendingSince=0;
    private String requestText="";
    private boolean panel=false,reverse=false,shift=false,caps=false,protectedField=true,shown=false;
    private boolean emoji=false,finishAfterResponse=false,liveBlocked=false;
    private int symbols=0, draftCursor=0, selectionStart=-1,selectionEnd=-1,anchor=-1,expectedCursor=-1;
    private long lastShift=0,lastSpace=0;
    private final StringBuilder draft=new StringBuilder();
    private String result="",lastApplied="",translatedDraft="",notice="";
    private LinearLayout root,keyArea,panelArea,toolbar,suggestionsArea;
    private TextView sourceView,statusView,insertButton,translateButton,directionButton,panelButton,langButton;
    private PopupWindow preview,alternatives;
    private final Runnable autoTranslate=()->{if(shown&&panel&&!protectedField&&prefs.live()&&!liveBlocked&&draft.length()>0)requestTranslation(false);};
    private final ArrayList<TouchKey> touchKeys=new ArrayList<>();
    private static final class TouchKey {final View view;final String letter;TouchKey(View view,String letter){this.view=view;this.letter=letter;}}
    private int background,keyColor,controlColor,ink,muted,accent,accentInk,surface;
    private void palette(){
        boolean dark=prefs.dark();
        background=dark?0xFF17282B:0xFFE2EBE8;keyColor=dark?0xFF2B4144:0xFFF9FCFB;
        controlColor=dark?0xFF456063:0xFFC6DBD5;ink=dark?0xFFF3FAF9:0xFF183633;
        muted=dark?0xFFAAC6C3:0xFF526B65;accent=dark?0xFF9DE5C4:0xFF226D5E;
        accentInk=dark?0xFF143A31:Color.WHITE;surface=dark?0xFF223639:0xFFF0F6F4;
    }
    @Override public void onCreate(){super.onCreate();prefs=new Prefs(this);}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        palette();
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(background);
        root.setPadding(dp(3),dp(3),dp(3),dp(5));
        toolbar=new LinearLayout(this);toolbar.setOrientation(LinearLayout.HORIZONTAL);root.addView(toolbar);
        panelArea=new LinearLayout(this);panelArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(panelArea,new LinearLayout.LayoutParams(-1,-2));
        suggestionsArea=new LinearLayout(this);suggestionsArea.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(suggestionsArea,new LinearLayout.LayoutParams(-1,-2));
        keyArea=new LinearLayout(this);keyArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(keyArea,new LinearLayout.LayoutParams(-1,-2));
        refresh();return root;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        super.onStartInput(info,restarting);resetSession();protectedField=isProtected(info);lastSpace=0;
        selectionStart=info==null?-1:info.initialSelStart;selectionEnd=info==null?-1:info.initialSelEnd;
        int cls=info==null?0:info.inputType&InputType.TYPE_MASK_CLASS;
        symbols=(cls==InputType.TYPE_CLASS_NUMBER||cls==InputType.TYPE_CLASS_PHONE)?1:0;
        emoji=false;shift=false;caps=false;
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);shown=true;protectedField=isProtected(info);
        if(protectedField)resetSession();
        autoShift();refresh();
    }
    @Override public void onFinishInputView(boolean finishing){
        shown=false;dismissPopups();resetSession();super.onFinishInputView(finishing);
    }
    @Override public void onFinishInput(){shown=false;dismissPopups();resetSession();super.onFinishInput();}
    @Override public void onDestroy(){shown=false;dismissPopups();resetSession();executor.shutdownNow();super.onDestroy();}
    @Override public void onUpdateSelection(int oldStart,int oldEnd,int newStart,int newEnd,int candidatesStart,int candidatesEnd){
        super.onUpdateSelection(oldStart,oldEnd,newStart,newEnd,candidatesStart,candidatesEnd);
        selectionStart=newStart;selectionEnd=newEnd;
        if(panel&&draft.length()>0){
            // Never replace a previous translation at a new cursor or selected range.
            int wanted=expectedCursor>=0?expectedCursor:anchor;
            if((newStart>=0&&newEnd>=0&&newStart!=newEnd)
                ||(wanted>=0&&newEnd>=0&&newEnd!=wanted)){
                if(!lastApplied.isEmpty()&&!validOwnedSuffix()){
                    abandonLive("İmleç değişti. Önceki çeviri korundu.");
                }else if(lastApplied.isEmpty()){
                    abandonLive("İmleç değişti. Yeni metin yazabilirsin.");
                }
            }
        }
        if(!panel&&!caps&&prefs.autoCaps()){
            boolean old=shift;autoShift();if(old!=shift&&keyArea!=null)buildKeys();
        }
        renderSuggestions();
    }
    private static boolean isProtected(EditorInfo info){
        if(info==null||(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return true;
        int cls=info.inputType&InputType.TYPE_MASK_CLASS,variation=info.inputType&InputType.TYPE_MASK_VARIATION;
        return cls!=InputType.TYPE_CLASS_TEXT||variation==InputType.TYPE_TEXT_VARIATION_PASSWORD
            ||variation==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||variation==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }
    private int dp(float n){return Ui.dp(this,n);}
    private int keyHeight(){return getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE?38:50;}
    private void refresh(){
        if(root==null)return;palette();root.setBackgroundColor(background);buildToolbar();buildPanel();buildKeys();renderSuggestions();
    }
    private void buildToolbar(){
        toolbar.removeAllViews();
        panelButton=button(toolbar,panel?"⇄ Çeviri açık":"⇄ DeepL",1.55f,37,panel?accent:controlColor,panel?accentInk:ink,()->togglePanel());
        panelButton.setEnabled(!protectedField);panelButton.setAlpha(protectedField?.5f:1f);
        button(toolbar,"☺",.65f,37,surface,ink,()->{emoji=!emoji;symbols=0;buildKeys();}).setContentDescription("Emoji");
        button(toolbar,"▣",.65f,37,surface,ink,()->paste()).setContentDescription("Panodan yapıştır");
        langButton=button(toolbar,panel?(reverse?"ES":"TR"):prefs.typingLanguage(),.7f,37,surface,ink,()->cycleLanguage());
        button(toolbar,"⌨",.65f,37,surface,ink,()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker()).setContentDescription("Klavye değiştir");
        button(toolbar,"⚙",.65f,37,surface,ink,()->openSettings()).setContentDescription("Ayarlar");
    }
    private void cycleLanguage(){
        if(panel){reverse=!reverse;resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;buildPanel();buildToolbar();renderSuggestions();return;}
        String old=prefs.typingLanguage();prefs.typingLanguage("TR".equals(old)?"EN":"EN".equals(old)?"ES":"TR");
        buildToolbar();buildKeys();renderSuggestions();
    }
    private void togglePanel(){
        if(protectedField)return;
        if(panel){resetSession();notice="";autoShift();}
        else{
            panel=true;emoji=false;symbols=0;anchor=selectionEnd;expectedCursor=selectionEnd;liveBlocked=false;
            notice=prefs.live()?"Canlı çeviri açık":"Elle çeviri";autoShift();
        }
        refresh();
    }
    private void openSettings(){startActivity(new Intent(this,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
    private void buildPanel(){
        panelArea.removeAllViews();sourceView=null;statusView=null;insertButton=null;translateButton=null;
        panelArea.setVisibility(panel&&!protectedField?View.VISIBLE:View.GONE);
        if(!panel||protectedField)return;
        panelArea.setBackground(Ui.bg(this,surface,14));panelArea.setPadding(dp(5),dp(4),dp(5),dp(3));
        LinearLayout options=new LinearLayout(this);panelArea.addView(options);
        directionButton=button(options,reverse?"ES → TR":"TR → ES",1.5f,32,controlColor,ink,()->cycleLanguage());
        TextView speaker=button(options,"Ben: "+gender(prefs.speaker()),1f,32,keyColor,ink,()->{
            prefs.speaker(nextGender(prefs.speaker()));invalidateRequest();changed();buildPanel();
        });
        TextView recipient=button(options,"O: "+gender(prefs.recipient()),1f,32,keyColor,ink,()->{
            prefs.recipient(nextGender(prefs.recipient()));invalidateRequest();changed();buildPanel();
        });
        speaker.setEnabled(!reverse);recipient.setEnabled(!reverse);
        speaker.setAlpha(reverse?.45f:1f);recipient.setAlpha(reverse?.45f:1f);
        button(options,"×",.5f,32,surface,ink,()->clearCurrent()).setContentDescription("Çeviri taslağını temizle");
        sourceView=Ui.label(this,"",18,ink);sourceView.setMaxLines(2);sourceView.setEllipsize(TextUtils.TruncateAt.START);
        sourceView.setPadding(dp(9),dp(8),dp(9),dp(8));sourceView.setBackground(Ui.bg(this,keyColor,10));
        sourceView.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);panelArea.addView(sourceView,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);panelArea.addView(actions);
        statusView=Ui.label(this,"",11,muted);statusView.setGravity(Gravity.CENTER_VERTICAL);statusView.setMaxLines(2);
        actions.addView(statusView,new LinearLayout.LayoutParams(0,dp(35),4.2f));
        translateButton=button(actions,"↻",.8f,31,controlColor,ink,()->requestTranslation(false));translateButton.setContentDescription("Çevir");
        insertButton=button(actions,prefs.live()?"Bitti":"Ekle",1.1f,31,accent,accentInk,()->finishOrInsert());
        renderPanel();
    }
    private String gender(String value){return value.equals("male")?"E":value.equals("female")?"K":"—";}
    private String nextGender(String s){return s.equals("male")?"female":s.equals("female")?"unspecified":"male";}
    private void renderPanel(){
        if(sourceView==null||statusView==null)return;
        if(draft.length()==0){sourceView.setText(reverse?"Escribe en español…":"Türkçe yaz…");sourceView.setTextColor(muted);}
        else{
            String source=draft.toString();String withCaret=source.substring(0,draftCursor)+"│"+source.substring(draftCursor);
            SpannableString text=new SpannableString(withCaret);
            text.setSpan(new ForegroundColorSpan(accent),draftCursor,draftCursor+1,0);
            sourceView.setTextColor(ink);sourceView.setText(text);
        }
        String msg=notice;
        if(!prefs.live()&&!result.isEmpty())msg=result;
        statusView.setText(msg.isEmpty()?(prefs.live()?"Canlı · DeepL":"Elle · DeepL"):msg);
        translateButton.setEnabled(draft.length()>0&&!liveBlocked);translateButton.setAlpha(translateButton.isEnabled()?1f:.45f);
        insertButton.setEnabled(draft.length()>0&&!liveBlocked);insertButton.setAlpha(insertButton.isEnabled()?1f:.45f);
    }
    private String typingLang(){return panel?(reverse?"ES":"TR"):prefs.typingLanguage();}
    private void renderSuggestions(){
        if(suggestionsArea==null)return;suggestionsArea.removeAllViews();
        suggestionsArea.setVisibility(prefs.suggestions()&&!protectedField&&!emoji&&symbols==0?View.VISIBLE:View.GONE);
        if(suggestionsArea.getVisibility()!=View.VISIBLE)return;
        String word=currentWord();
        List<String> items=KeyboardLogic.suggestions(word,typingLang());
        if(items.isEmpty()){
            TextView prompt=Ui.label(this,panel?(reverse?"Español → Türkçe":"Türkçe → Español"):"QWERTY · "+typingLang(),12,muted);
            prompt.setGravity(Gravity.CENTER);suggestionsArea.addView(prompt,new LinearLayout.LayoutParams(-1,dp(30)));return;
        }
        for(int i=0;i<3;i++){
            String suggestion=i<items.size()?items.get(i):"";
            TextView t=button(suggestionsArea,suggestion,1f,32,surface,ink,()->{if(!suggestion.isEmpty())chooseSuggestion(suggestion);});
            if(suggestion.isEmpty())t.setEnabled(false);
        }
    }
    private String currentWord(){
        if(protectedField)return "";
        if(panel)return KeyboardLogic.wordBefore(draft.toString(),draftCursor);
        InputConnection ic=getCurrentInputConnection();if(ic==null)return "";
        CharSequence before=ic.getTextBeforeCursor(48,0);return before==null?"":KeyboardLogic.wordBefore(before.toString(),before.length());
    }
    private void chooseSuggestion(String suggestion){
        String word=currentWord();if(word.isEmpty())return;
        if(panel){
            draft.replace(draftCursor-word.length(),draftCursor,suggestion+" ");draftCursor+=suggestion.length()+1-word.length();changed();
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic==null)return;
            CharSequence before=ic.getTextBeforeCursor(word.length(),0);
            if(before==null||!before.toString().equals(word)||hasSelection(ic))return;
            ic.beginBatchEdit();try{if(ic.deleteSurroundingText(word.length(),0))ic.commitText(suggestion+" ",1);}finally{ic.endBatchEdit();}
        }
        shift=false;renderSuggestions();buildKeys();
    }
    private void buildKeys(){
        if(keyArea==null)return;keyArea.removeAllViews();touchKeys.clear();
        String[][] chars=emoji?KeyboardLogic.EMOJI:symbols==1?KeyboardLogic.SYMBOLS:symbols==2?KeyboardLogic.SYMBOLS_MORE:KeyboardLogic.QWERTY;
        if(!emoji&&symbols==0&&prefs.numberRow()){
            LinearLayout numbers=new LinearLayout(this);keyArea.addView(numbers);
            for(String digit:KeyboardLogic.SYMBOLS[0])key(numbers,digit,digit,1f,dp(32),false);
        }
        for(int i=0;i<chars.length;i++){
            LinearLayout row=new LinearLayout(this);keyArea.addView(row);
            if(i==1){spacer(row,.5f);}
            if(i==2){
                TextView sh=button(row,emoji?"ABC":symbols>0?(symbols==1?"=\\<":"?123"):(caps?"⇪":"⇧"),1.5f,keyHeight(),
                    !emoji&&symbols==0&&(shift||caps)?accent:controlColor,!emoji&&symbols==0&&(shift||caps)?accentInk:ink,()->shiftKey());
                sh.setContentDescription("Büyük harf veya sembol sayfası");
                if(!emoji&&symbols==0)sh.setOnLongClickListener(v->{caps=true;shift=true;buildKeys();return true;});
            }
            for(String lower:chars[i]){
                String display=!emoji&&symbols==0&&(shift||caps)?lower.toUpperCase(Locale.ENGLISH):lower;
                key(row,lower,display,1f,dp(keyHeight()),!emoji&&symbols==0);
            }
            if(i==1)spacer(row,.5f);
            if(i==2){
                TextView del=button(row,"⌫",1.5f,keyHeight(),controlColor,ink,()->backspace());
                del.setContentDescription("Sil");installRepeatBackspace(del);
            }
        }
        LinearLayout bottom=new LinearLayout(this);keyArea.addView(bottom);
        button(bottom,emoji||symbols>0?"ABC":"?123",1.5f,keyHeight(),controlColor,ink,()->{
            if(emoji||symbols>0){emoji=false;symbols=0;}else symbols=1;
            buildKeys();renderSuggestions();
        });
        key(bottom,",",",",.85f,dp(keyHeight()),true);
        TextView space=button(bottom,panel?(reverse?"Español":"Türkçe"):typingLang()+" · English QWERTY",5f,keyHeight(),keyColor,ink,()->space());
        space.setContentDescription("Boşluk, kaydırarak imleci taşı");space.setTextSize(13);installSpaceGesture(space);
        key(bottom,".",".",.85f,dp(keyHeight()),true);
        button(bottom,panel?"✓":"↵",1.5f,keyHeight(),accent,accentInk,()->enter()).setContentDescription(panel?"Çeviriyi tamamla":"Enter");
    }
    private void spacer(LinearLayout row,float weight){View v=new View(this);row.addView(v,new LinearLayout.LayoutParams(0,1,weight));}
    private TextView button(LinearLayout row,String label,float weight,int height,int color,int fg,Runnable call){
        TextView t=Ui.button(this,label,height<=38?13:21,color,fg);
        t.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(height),weight);lp.setMargins(dp(1.5f),dp(2),dp(1.5f),dp(2));row.addView(t,lp);
        t.setOnClickListener(v->{feedback(t);call.run();});return t;
    }
    private void key(LinearLayout row,String lower,String display,float weight,int heightPx,boolean alt){
        TextView t=Ui.button(this,display,emoji?22:23,keyColor,ink);t.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,heightPx,weight);
        lp.setMargins(dp(1.5f),dp(2),dp(1.5f),dp(2));row.addView(t,lp);
        t.setOnClickListener(v->type(display));
        String[] variants=alt?KeyboardLogic.alternatives(lower):new String[0];
        boolean glideKey=!protectedField&&!emoji&&symbols==0&&lower.matches("[a-z]")&&prefs.glide();
        if(glideKey)touchKeys.add(new TouchKey(t,lower));
        t.setOnTouchListener(new View.OnTouchListener(){
            float downX,downY;boolean held,moved;StringBuilder path=new StringBuilder();
            final Runnable longPress=()->{if(variants.length>0&&!moved){held=true;dismissPreview();showAlternatives(t,variants);}};
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        downX=e.getX();downY=e.getY();held=false;moved=false;path.setLength(0);if(glideKey)path.append(lower);feedback(t);t.setPressed(true);
                        if(prefs.previews()&&!protectedField&&!emoji)showPreview(t,display);
                        if(variants.length>0)handler.postDelayed(longPress,ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.abs(e.getX()-downX)>dp(18)||Math.abs(e.getY()-downY)>dp(18)){moved=true;handler.removeCallbacks(longPress);dismissPreview();}
                        if(glideKey&&moved&&!held&&path.length()<40){
                            String crossed=letterAt(e.getRawX(),e.getRawY());
                            if(!crossed.isEmpty()&&(path.length()==0||path.charAt(path.length()-1)!=crossed.charAt(0)))path.append(crossed);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(longPress);dismissPreview();t.setPressed(false);
                        if(!held&&glideKey&&moved&&path.length()>=3){
                            String crossed=letterAt(e.getRawX(),e.getRawY());if(!crossed.isEmpty()&&path.charAt(path.length()-1)!=crossed.charAt(0))path.append(crossed);
                            String guessed=KeyboardLogic.swipeCandidate(path.toString(),typingLang());
                            if(!guessed.isEmpty()){if(caps)guessed=guessed.toUpperCase(Locale.ENGLISH);else if(shift)guessed=guessed.substring(0,1).toUpperCase(Locale.ENGLISH)+guessed.substring(1);type(guessed+" ");}
                            else if(panel){notice="Kaydırılan kelime bulunamadı.";renderPanel();}
                            return true;
                        }
                        if(!held&&e.getX()>-dp(14)&&e.getX()<t.getWidth()+dp(14)&&e.getY()>-dp(16)&&e.getY()<t.getHeight()+dp(16))t.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL: handler.removeCallbacks(longPress);dismissPreview();t.setPressed(false);return true;
                    default:return true;
                }
            }
        });
    }
    private String letterAt(float x,float y){
        int[] location=new int[2];for(TouchKey key:touchKeys){key.view.getLocationOnScreen(location);
            if(x>=location[0]&&x<location[0]+key.view.getWidth()&&y>=location[1]&&y<location[1]+key.view.getHeight())return key.letter;
        }return "";
    }
    private void feedback(View view){
        if(prefs.vibration())view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if(prefs.sound()){AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);if(audio!=null)audio.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD,.35f);}
    }
    private void showPreview(View key,String text){
        dismissPreview();if(!shown||key.getWindowToken()==null)return;
        TextView glyph=Ui.button(this,text,32,accent,accentInk);glyph.setClickable(false);
        preview=new PopupWindow(glyph,Math.max(dp(48),key.getWidth()),dp(58),false);
        preview.setTouchable(false);preview.setClippingEnabled(true);preview.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));preview.setElevation(dp(5));
        try{preview.showAsDropDown(key,(key.getWidth()-preview.getWidth())/2,-key.getHeight()-dp(53));}catch(Exception ignored){dismissPreview();}
    }
    private void showAlternatives(View key,String[] variants){
        dismissAlternatives();LinearLayout choices=new LinearLayout(this);choices.setOrientation(LinearLayout.HORIZONTAL);choices.setBackground(Ui.bg(this,surface,12));choices.setPadding(dp(3),dp(4),dp(3),dp(4));
        int width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(8),dp(40)*variants.length+dp(6));
        for(String item:variants){
            String value=(caps||shift)&&item.codePointCount(0,item.length())==1?item.toUpperCase(Locale.ENGLISH):item;
            button(choices,value,1f,45,keyColor,ink,()->{dismissAlternatives();type(value);});
        }
        alternatives=new PopupWindow(choices,width,dp(56),false);alternatives.setTouchable(true);alternatives.setOutsideTouchable(true);
        alternatives.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);alternatives.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));alternatives.setElevation(dp(8));
        try{alternatives.showAsDropDown(key,(key.getWidth()-width)/2,-key.getHeight()-dp(52));}catch(Exception ignored){dismissAlternatives();}
    }
    private void dismissPreview(){if(preview!=null){preview.dismiss();preview=null;}}
    private void dismissAlternatives(){if(alternatives!=null){alternatives.dismiss();alternatives=null;}}
    private void dismissPopups(){dismissPreview();dismissAlternatives();}
    private void installRepeatBackspace(TextView del){
        del.setOnTouchListener(new View.OnTouchListener(){
            boolean repeated,down;
            final Runnable repeat=new Runnable(){public void run(){if(!down||!shown)return;repeated=true;backspace();handler.postDelayed(this,55);}};
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:down=true;repeated=false;del.setPressed(true);feedback(del);handler.postDelayed(repeat,350);return true;
                    case MotionEvent.ACTION_UP:down=false;handler.removeCallbacks(repeat);del.setPressed(false);if(!repeated)backspace();return true;
                    case MotionEvent.ACTION_CANCEL:down=false;handler.removeCallbacks(repeat);del.setPressed(false);return true;
                    default:return true;
                }
            }
        });
    }
    private void installSpaceGesture(TextView view){
        view.setOnTouchListener(new View.OnTouchListener(){
            float lastX,firstX;boolean moving;
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:firstX=lastX=e.getX();moving=false;view.setPressed(true);feedback(view);return true;
                    case MotionEvent.ACTION_MOVE:
                        if(!moving&&Math.abs(e.getX()-firstX)>dp(10))moving=true;
                        if(moving){float delta=e.getX()-lastX;int steps=(int)(delta/dp(9));if(steps!=0){moveCursor(Math.max(-10,Math.min(10,steps)));lastX+=steps*dp(9);}}
                        return true;
                    case MotionEvent.ACTION_UP:view.setPressed(false);if(!moving)space();return true;
                    case MotionEvent.ACTION_CANCEL:view.setPressed(false);return true;
                    default:return true;
                }
            }
        });
    }
    private void moveCursor(int steps){
        lastSpace=0;
        if(panel){
            for(int i=0;i<Math.abs(steps);i++)draftCursor=steps<0?KeyboardLogic.previousCodePoint(draft.toString(),draftCursor):KeyboardLogic.nextCodePoint(draft.toString(),draftCursor);
            renderPanel();renderSuggestions();
        }else{
            for(int i=0;i<Math.abs(steps);i++)sendDownUpKeyEvents(steps<0?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
        }
    }
    private void shiftKey(){
        if(emoji){emoji=false;symbols=0;buildKeys();return;}
        if(symbols>0){symbols=symbols==1?2:1;buildKeys();return;}
        long now=SystemClock.uptimeMillis();
        if(caps){caps=false;shift=false;lastShift=0;}
        else if(now-lastShift<420){caps=true;shift=true;lastShift=0;}
        else{shift=!shift;lastShift=now;}
        buildKeys();
    }
    private void autoShift(){
        if(caps||!prefs.autoCaps()||protectedField||symbols!=0||emoji)return;
        String before;
        if(panel)before=draft.substring(0,draftCursor);
        else{InputConnection ic=getCurrentInputConnection();CharSequence s=ic==null?null:ic.getTextBeforeCursor(64,0);before=s==null?"":s.toString();}
        shift=KeyboardLogic.sentenceStart(before);
    }
    private void type(String value){
        lastSpace=0;
        if(panel&&!protectedField){
            if(draft.length()+value.length()>MAX_LENGTH){notice="En fazla 4.000 karakter.";renderPanel();return;}
            draft.insert(draftCursor,value);draftCursor+=value.length();changed();
        }else{InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.commitText(value,1);}
        boolean old=shift;if(!caps&&symbols==0&&!emoji){shift=false;if(value.equals(".")||value.equals("!")||value.equals("?"))autoShift();}
        if(old!=shift)buildKeys();renderSuggestions();
    }
    private void space(){
        long now=SystemClock.uptimeMillis();boolean doubleTap=prefs.doubleSpace()&&now-lastSpace<650;
        if(panel){
            if(doubleTap&&draftCursor>=2&&draft.charAt(draftCursor-1)==' '&&Character.isLetterOrDigit(draft.codePointBefore(draftCursor-1))){
                draft.replace(draftCursor-1,draftCursor,". ");draftCursor++;changed();
            }else{
                if(draft.length()>=MAX_LENGTH)return;correctDraftWord();draft.insert(draftCursor," ");draftCursor++;changed();
            }
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic==null)return;
            CharSequence before=ic.getTextBeforeCursor(2,0);
            if(doubleTap&&!hasSelection(ic)&&before!=null&&before.length()==2&&before.charAt(1)==' '&&Character.isLetterOrDigit(before.charAt(0))){
                ic.beginBatchEdit();try{if(ic.deleteSurroundingText(1,0))ic.commitText(". ",1);}finally{ic.endBatchEdit();}
            }else{
                if(prefs.autoCorrect()&&!protectedField){
                    String word=currentWord();String fixed=KeyboardLogic.correction(word,typingLang());
                    if(!word.isEmpty()&&!fixed.equals(word)&&!hasSelection(ic)){CharSequence check=ic.getTextBeforeCursor(word.length(),0);
                        if(check!=null&&check.toString().equals(word)){ic.beginBatchEdit();try{if(ic.deleteSurroundingText(word.length(),0))ic.commitText(fixed,1);}finally{ic.endBatchEdit();}}}
                }
                ic.commitText(" ",1);
            }
        }
        lastSpace=doubleTap?0:now;boolean old=shift;autoShift();if(old!=shift)buildKeys();renderSuggestions();
    }
    private void correctDraftWord(){
        if(!prefs.autoCorrect())return;String word=currentWord(),fixed=KeyboardLogic.correction(word,typingLang());
        if(!word.isEmpty()&&!fixed.equals(word)&&draft.length()-word.length()+fixed.length()+1<=MAX_LENGTH){draft.replace(draftCursor-word.length(),draftCursor,fixed);draftCursor+=fixed.length()-word.length();}
    }
    private void backspace(){
        lastSpace=0;
        if(panel&&!protectedField){
            if(draftCursor>0){int start=KeyboardLogic.previousCodePoint(draft.toString(),draftCursor);draft.delete(start,draftCursor);draftCursor=start;changed();}
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic!=null){
                if(hasSelection(ic))ic.commitText("",1);else ic.deleteSurroundingTextInCodePoints(1,0);
            }
        }
        boolean old=shift;autoShift();if(old!=shift)buildKeys();renderSuggestions();
    }
    private void enter(){
        lastSpace=0;
        if(panel&&!protectedField){finishOrInsert();return;}
        if(!sendDefaultEditorAction(true)){InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.commitText("\n",1);}
        autoShift();buildKeys();renderSuggestions();
    }
    private void paste(){
        if(protectedField)return;
        if(!panel){InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.performContextMenuAction(android.R.id.paste);return;}
        try{
            ClipboardManager cb=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip=cb.getPrimaryClip();if(clip==null||clip.getItemCount()==0){notice="Pano boş.";renderPanel();return;}
            CharSequence s=clip.getItemAt(0).getText();if(s==null){notice="Panoda düz metin bulunamadı.";renderPanel();return;}
            if(s.length()+draft.length()>MAX_LENGTH){notice="Metin 4.000 karakteri aşamaz.";renderPanel();return;}
            draft.insert(draftCursor,s);draftCursor+=s.length();changed();renderSuggestions();
        }catch(Exception e){notice="Panoya erişilemedi.";renderPanel();}
    }
    private boolean hasSelection(InputConnection ic){CharSequence selected=ic.getSelectedText(0);return selected!=null&&selected.length()>0;}
    private boolean validOwnedSuffix(){
        InputConnection ic=getCurrentInputConnection();if(ic==null||hasSelection(ic))return false;
        CharSequence before=lastApplied.isEmpty()?"":ic.getTextBeforeCursor(lastApplied.length(),0);
        return KeyboardLogic.ownsSuffix(before==null?null:before.toString(),lastApplied,selectionStart>=0&&selectionEnd>=0&&selectionStart!=selectionEnd,
            selectionEnd,expectedCursor);
    }
    /** Replace ONLY the exact earlier text that this session inserted, leaving existing messages untouched. */
    private boolean applyLive(String text){
        InputConnection ic=getCurrentInputConnection();if(ic==null||!validOwnedSuffix())return false;
        int oldLength=lastApplied.length();
        int current=selectionEnd>=0?selectionEnd:expectedCursor;
        int target=current>=0?current-oldLength+text.length():-1;
        String previous=lastApplied;int oldExpected=expectedCursor;
        // Update ownership before the batch so asynchronous selection notifications see the expected cursor.
        expectedCursor=target;lastApplied=text;
        ic.beginBatchEdit();
        try{
            if(oldLength>0&&!ic.deleteSurroundingText(oldLength,0)){lastApplied=previous;expectedCursor=oldExpected;return false;}
            if(!text.isEmpty()&&!ic.commitText(text,1)){
                if(oldLength>0)ic.commitText(previous,1);
                lastApplied=previous;expectedCursor=oldExpected;return false;
            }
        }finally{ic.endBatchEdit();}
        if(target>=0){selectionStart=target;selectionEnd=target;}
        return true;
    }
    private void clearCurrent(){
        if(!lastApplied.isEmpty()&&!applyLive("")){abandonLive("İmleç değişti. Eski çeviri silinmedi.");return;}
        resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;notice="Metni yaz";autoShift();buildKeys();renderPanel();renderSuggestions();
    }
    private void changed(){
        String source=draft.toString();
        // Keep an in-flight prefix request when the user is appending letters. A result for
        // that exact prefix may update the field, then a newer request catches up. Edits to
        // the middle, deletion, language and gender changes invalidate the old request.
        boolean prefixInFlight=prefs.live()&&active!=null&&!requestText.isEmpty()&&source.startsWith(requestText)&&source.length()>requestText.length();
        if(!prefixInFlight)invalidateRequest();
        else{handler.removeCallbacks(autoTranslate);finishAfterResponse=false;}
        result="";translatedDraft="";
        if(source.trim().isEmpty()){
            pendingSince=0;
            if(!lastApplied.isEmpty()&&!applyLive("")){abandonLive("İmleç değişti. Eski çeviri korundu.");return;}
            notice="Metni yaz";
        }else{
            notice=prefs.live()?"Çeviri güncelleniyor…":"Çevir'e dokun";
            if(panel&&shown&&!protectedField&&prefs.live()&&!liveBlocked&&active==null)scheduleLive();
        }
        renderPanel();renderSuggestions();
    }
    private void scheduleLive(){
        handler.removeCallbacks(autoTranslate);
        long now=SystemClock.uptimeMillis();
        if(pendingSince==0)pendingSince=now;
        long delay=Math.max(0,Math.min(DEBOUNCE_MS,MAX_WAIT_MS-(now-pendingSince)));
        handler.postDelayed(autoTranslate,delay);
    }
    private void invalidateRequest(){
        generation++;finishAfterResponse=false;handler.removeCallbacks(autoTranslate);
        if(active!=null){active.cancel(true);active=null;requestText="";pendingSince=0;}
    }
    private void resetTranslationDraft(boolean blocked){
        invalidateRequest();pendingSince=0;requestText="";draft.setLength(0);draftCursor=0;result="";translatedDraft="";lastApplied="";notice="";liveBlocked=blocked;lastSpace=0;
    }
    private void resetSession(){resetTranslationDraft(false);panel=false;anchor=-1;expectedCursor=-1;shift=false;caps=false;lastShift=0;}
    private void abandonLive(String why){
        resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;notice=why;renderPanel();renderSuggestions();
    }
    private void requestTranslation(boolean finish){
        if(!shown||protectedField||!panel||liveBlocked||draft.toString().trim().isEmpty())return;
        boolean live=prefs.live();
        if(live&&!validOwnedSuffix()){abandonLive("İmleç değişti. Eski çeviri korundu.");return;}
        if(active!=null){if(finish)finishAfterResponse=true;return;}
        handler.removeCallbacks(autoTranslate);pendingSince=0;generation++;finishAfterResponse=finish;
        notice="DeepL çeviriyor…";renderPanel();
        final long ticket=generation;final String text=draft.toString();requestText=text;
        final boolean direction=reverse;final String s=prefs.speaker(),r=prefs.recipient(),tone=prefs.tone();final boolean rules=prefs.instructions();
        active=executor.submit(()->{
            String output="",message="";
            try{output=DeepLClient.translate(prefs.getKey(),text,direction,s,r,tone,rules);message="DeepL · hazır";}
            catch(DeepLClient.ApiException|IllegalArgumentException e){message=e.getMessage();}
            catch(Exception e){message="Bağlantı/API anahtarını kontrol et.";}
            final String translated=output,detail=message;
            handler.post(()->{
                String current=draft.toString();
                if(ticket!=generation||!shown||protectedField||!panel||(!text.equals(current)&&!(live&&current.startsWith(text))))return;
                boolean latest=text.equals(current), finishRequested=finishAfterResponse;
                active=null;requestText="";result=translated;notice=detail;
                if(!translated.isEmpty()){
                    translatedDraft=text;
                    if(live){
                        if(!applyLive(translated)){abandonLive("Metin alanı değişti. Otomatik ekleme durduruldu.");return;}
                        notice="Mesaj alanı güncellendi";
                    }
                    if(latest&&finishRequested){finishAfterResponse=false;finishOrInsert();return;}
                }
                finishAfterResponse=false;
                if(!latest&&live){
                    if(!translated.isEmpty()&&finishRequested){requestTranslation(true);return;}
                    if(!translated.isEmpty()){notice="Çeviri güncelleniyor…";scheduleLive();}
                }
                renderPanel();
            });
        });
    }
    private void finishOrInsert(){
        if(draft.toString().trim().isEmpty())return;
        if(!translatedDraft.equals(draft.toString())||result.isEmpty()){requestTranslation(true);return;}
        if(!prefs.live()){
            InputConnection ic=getCurrentInputConnection();if(ic==null||!ic.commitText(result,1)){notice="Metin eklenemedi.";renderPanel();return;}
        }else if(!validOwnedSuffix()){abandonLive("İmleç değişti. Eski çeviri korundu.");return;}
        resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;notice="Hazır · yeni mesaj yaz";autoShift();buildKeys();renderPanel();renderSuggestions();
    }
}
