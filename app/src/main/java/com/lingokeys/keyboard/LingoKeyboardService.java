package com.lingokeys.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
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
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** English QWERTY keyboard with local typing tools and user-controlled live DeepL translation. */
public class LingoKeyboardService extends InputMethodService {
    private static final int MAX_LENGTH=4000;
    private static final long DEBOUNCE_MS=500, MAX_WAIT_MS=1500;
    private Prefs prefs;
    private ProfileStore profileStore;
    private final ExecutorService correctionWorker=Executors.newSingleThreadExecutor();
    private Future<?> correctionFuture;
    private long correctionEpoch;
    private final StringBuilder ownedTail=new StringBuilder();
    private final Map<Integer,String> originalWords=new HashMap<>();
    private final Set<String> sessionRejected=new HashSet<>();
    private UndoChange undo;
    private TextView undoButton;
    private FastKeyboardView.TouchSample pendingTap,deletedTap;
    private long deletedAt;
    private final ArrayList<FastKeyboardView.TouchSample> wordTaps=new ArrayList<>();
    private static final class UndoChange{
        final String before,after,lang;final boolean panel;final java.util.List<ContextCorrector.Change> changes;
        UndoChange(String before,String after,String lang,boolean panel,java.util.List<ContextCorrector.Change> changes){this.before=before;this.after=after;this.lang=lang;this.panel=panel;this.changes=changes;}
    }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private final ExecutorService suggestionWorker=Executors.newSingleThreadExecutor();
    private Future<?> suggestionFuture;
    private long suggestionGeneration=0;
    private String shownSuggestionWord="",shownSuggestionLang="",shownSuggestionBefore="";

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
    private FastKeyboardView fastKeyboard;
    private final TextView[] suggestionCells=new TextView[3];
    private final String[] suggestionValues={"","",""};
    private final StringBuilder normalBefore=new StringBuilder();
    private final ArrayDeque<Integer> normalOwnCursors=new ArrayDeque<>();
    private boolean normalKnown=false;
    private int normalCaret=-1;
    private long lastTypedAt=0;
    private final Runnable suggestionTask=this::updateSuggestions;
    private final Runnable contextTask=this::syncNormalContext;
    private final Runnable idleCorrection=()->{
        if(shown&&!protectedField&&(correctionFuture==null||correctionFuture.isDone()))scheduleCorrection(false,false);
    };
    private final Runnable autoTranslate=()->{if(shown&&panel&&!protectedField&&prefs.live()&&!liveBlocked&&draft.length()>0)requestTranslation(false);};
    private int background,keyColor,controlColor,ink,muted,accent,accentInk,surface;
    private void palette(){
        boolean dark=prefs.dark();
        background=dark?0xFF17282B:0xFFE2EBE8;keyColor=dark?0xFF2B4144:0xFFF9FCFB;
        controlColor=dark?0xFF456063:0xFFC6DBD5;ink=dark?0xFFF3FAF9:0xFF183633;
        muted=dark?0xFFAAC6C3:0xFF526B65;accent=dark?0xFF9DE5C4:0xFF226D5E;
        accentInk=dark?0xFF143A31:Color.WHITE;surface=dark?0xFF223639:0xFFF0F6F4;
    }
    @Override public void onCreate(){
        super.onCreate();prefs=new Prefs(this);profileStore=ProfileStore.get(this);
        suggestionWorker.submit(()->{
            for(String lang:new String[]{"TR","EN","ES"}){
                java.util.List<java.io.Reader> readers=new java.util.ArrayList<>();
                try{
                    String lower=lang.toLowerCase(Locale.ROOT);
                    String[] names=getAssets().list("lexicon");java.util.Arrays.sort(names);
                    for(String name:names)if(name.equals(lower+".txt")||name.startsWith(lower+"_")&&name.endsWith(".txt"))
                        readers.add(new java.io.InputStreamReader(getAssets().open("lexicon/"+name),java.nio.charset.StandardCharsets.UTF_8));
                    if(!readers.isEmpty())WordLexicon.install(lang,WordLexicon.readAll(readers));
                }catch(java.io.IOException ignored){for(java.io.Reader reader:readers)try{reader.close();}catch(java.io.IOException e){}}
            }
            try(java.io.Reader model=new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(getAssets().open("context/tr.tsv.gz")),java.nio.charset.StandardCharsets.UTF_8)){
                SentenceLanguageModel.install("TR",SentenceLanguageModel.read(model));
            }catch(java.io.IOException ignored){}
            handler.post(()->{if(shown){renderSuggestions();scheduleCorrection(false,false);}});
        });
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        cancelTouches();fastKeyboard=null;palette();
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(background);
        root.setPadding(0,dp(3),0,dp(5));
        toolbar=new LinearLayout(this);toolbar.setOrientation(LinearLayout.HORIZONTAL);root.addView(toolbar);
        panelArea=new LinearLayout(this);panelArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(panelArea,new LinearLayout.LayoutParams(-1,-2));
        suggestionsArea=new LinearLayout(this);suggestionsArea.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(suggestionsArea,new LinearLayout.LayoutParams(-1,dp(36)));
        for(int i=0;i<3;i++){
            final int index=i;TextView t=Ui.label(this,"",14,ink);t.setGravity(Gravity.CENTER);t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(36),1f);
            t.setPadding(dp(4),0,dp(4),0);suggestionsArea.addView(t,lp);suggestionCells[i]=t;
            t.setOnClickListener(v->{String suggestion=suggestionValues[index];if(!suggestion.isEmpty())chooseSuggestion(suggestion);});
        }
        keyArea=new LinearLayout(this);keyArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(keyArea,new LinearLayout.LayoutParams(-1,-2));
        refresh();return root;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        super.onStartInput(info,restarting);resetSession();protectedField=isProtected(info);lastSpace=0;
        selectionStart=info==null?-1:info.initialSelStart;selectionEnd=info==null?-1:info.initialSelEnd;
        int cls=info==null?0:info.inputType&InputType.TYPE_MASK_CLASS;
        symbols=(cls==InputType.TYPE_CLASS_NUMBER||cls==InputType.TYPE_CLASS_PHONE)?1:0;
        emoji=false;shift=false;caps=false;resetNormalContext(info);
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);shown=true;protectedField=isProtected(info);
        if(protectedField)resetSession();
        if(!protectedField&&!normalKnown)scheduleContextSync();
        autoShift();refresh();
        handler.postDelayed(()->{if(shown)buildKeys();},400);
    }
    @Override public void onFinishInputView(boolean finishing){
        shown=false;cancelTouches();clearNormalContext();resetSession();super.onFinishInputView(finishing);
    }
    @Override public void onFinishInput(){shown=false;cancelTouches();clearNormalContext();resetSession();super.onFinishInput();}
    @Override public void onDestroy(){shown=false;cancelTouches();clearNormalContext();resetSession();executor.shutdownNow();suggestionWorker.shutdownNow();correctionWorker.shutdownNow();super.onDestroy();}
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
        if(!panel&&!protectedField){
            boolean recent=SystemClock.uptimeMillis()-lastTypedAt<300;
            boolean own=KeyboardLogic.ownsCursorUpdate(normalCaret,newStart,newEnd,recent,normalOwnCursors.contains(newEnd),ownedTail.length()>0);
            if(own){
                if(normalCaret<0){normalCaret=newEnd;normalOwnCursors.addLast(newEnd);}
                // Keep recently expected positions for duplicate/delayed notifications.
                // A potential stale callback cannot authorize an edit: the exact
                // current app suffix and selection are checked again on replacement.
                if(normalCaret!=newEnd&&recent)selectionStart=selectionEnd=normalCaret;
            }else{
                // External selection/cursor changes invalidate only the local context. Resync
                // after typing idles; never do a binder text query for every typed character.
                normalBefore.setLength(0);normalOwnCursors.clear();normalCaret=newEnd;normalKnown=false;
                clearCorrectionState(true);
                scheduleContextSync();
            }
        }
        renderSuggestions();
    }
    private static boolean isProtected(EditorInfo info){
        if(info==null||(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return true;
        int cls=info.inputType&InputType.TYPE_MASK_CLASS,variation=info.inputType&InputType.TYPE_MASK_VARIATION;
        return cls!=InputType.TYPE_CLASS_TEXT||variation==InputType.TYPE_TEXT_VARIATION_PASSWORD
            ||variation==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD||variation==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ||variation==InputType.TYPE_TEXT_VARIATION_URI||variation==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            ||variation==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS||variation==InputType.TYPE_TEXT_VARIATION_FILTER;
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
        undoButton=button(toolbar,"↶",.65f,37,surface,ink,()->undoCorrection());undoButton.setContentDescription("Son otomatik düzeltmeyi geri al");updateUndo();
        langButton=button(toolbar,panel?(reverse?"ES":"TR"):prefs.typingLanguage(),.7f,37,surface,ink,()->cycleLanguage());
        button(toolbar,"⌨",.65f,37,surface,ink,()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker()).setContentDescription("Klavye değiştir");
        button(toolbar,"⚙",.65f,37,surface,ink,()->openSettings()).setContentDescription("Ayarlar");
    }
    private void cycleLanguage(){
        if(panel){reverse=!reverse;resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;buildPanel();buildToolbar();buildKeys();renderSuggestions();return;}
        clearCorrectionState(true);String old=prefs.typingLanguage();prefs.typingLanguage("TR".equals(old)?"EN":"EN".equals(old)?"ES":"TR");
        buildToolbar();buildKeys();renderSuggestions();
    }
    private void togglePanel(){
        if(protectedField)return;clearCorrectionState(true);
        if(panel){resetSession();notice="";normalBefore.setLength(0);normalOwnCursors.clear();normalKnown=false;normalCaret=selectionEnd;scheduleContextSync();autoShift();}
        else{
            panel=true;handler.removeCallbacks(contextTask);emoji=false;symbols=0;anchor=selectionEnd;expectedCursor=selectionEnd;liveBlocked=false;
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
        sourceView=Ui.label(this,"",18,ink);sourceView.setLines(2);sourceView.setMinLines(2);sourceView.setMaxLines(2);sourceView.setEllipsize(TextUtils.TruncateAt.START);
        sourceView.setPadding(dp(9),dp(8),dp(9),dp(8));sourceView.setBackground(Ui.bg(this,keyColor,10));
        sourceView.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);panelArea.addView(sourceView,new LinearLayout.LayoutParams(-1,dp(64)));
        LinearLayout actions=new LinearLayout(this);panelArea.addView(actions);
        statusView=Ui.label(this,"",11,muted);statusView.setGravity(Gravity.CENTER_VERTICAL);statusView.setMaxLines(2);
        actions.addView(statusView,new LinearLayout.LayoutParams(0,dp(35),4.2f));
        translateButton=button(actions,"↻",.8f,31,controlColor,ink,()->{if(prefs.contextual()&&draftCursor==draft.length())scheduleCorrection(true,false,true);else requestTranslation(false);});translateButton.setContentDescription("Çevir");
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
        if(suggestionsArea==null)return;
        handler.removeCallbacks(suggestionTask);suggestionGeneration++;
        if(suggestionFuture!=null)suggestionFuture.cancel(true);
        // Short coalescing window, lookup is never on the touch/UI thread.
        handler.postDelayed(suggestionTask,35);
    }
    private String previousWord(){
        String before=panel?draft.substring(0,draftCursor):normalBefore.toString();
        int end=before.length()-currentWord().length();
        while(end>0&&Character.isWhitespace(before.charAt(end-1)))end--;
        return KeyboardLogic.wordBefore(before,end);
    }
    private void updateSuggestions(){
        if(suggestionsArea==null)return;
        boolean visible=prefs.suggestions()&&!protectedField&&!emoji&&symbols==0;
        suggestionsArea.setVisibility(visible?View.VISIBLE:View.GONE);
        if(!visible||!shown)return;
        final String word=currentWord(),language=typingLang(),previous=previousWord();
        final long ticket=suggestionGeneration;
        suggestionFuture=suggestionWorker.submit(()->{
            List<String> items=word.isEmpty()?KeyboardLogic.nextWords(previous,language):KeyboardLogic.suggestions(word,language);
            if(Thread.currentThread().isInterrupted())return;
            handler.post(()->{
                if(!shown||protectedField||emoji||symbols!=0||ticket!=suggestionGeneration||!word.equals(currentWord())||!language.equals(typingLang()))return;
                shownSuggestionWord=word;shownSuggestionLang=language;shownSuggestionBefore=previous;
                for(int i=0;i<3;i++){
                    String value=i<items.size()?items.get(i):"";
                    suggestionValues[i]=value;String label=value;
                    if(items.isEmpty()&&i==1)label=panel?(reverse?"ES → TR":"TR → ES"):"QWERTY · "+language;
                    TextView t=suggestionCells[i];
                    if(t!=null){if(!label.contentEquals(t.getText()))t.setText(label);t.setTextColor(value.isEmpty()?muted:ink);t.setEnabled(!value.isEmpty());}
                }
            });
        });
    }
    private String currentWord(){
        if(protectedField)return "";
        if(panel)return KeyboardLogic.wordBefore(draft.toString(),draftCursor);
        return KeyboardLogic.wordBefore(normalBefore.toString(),normalBefore.length());
    }
    private void chooseSuggestion(String suggestion){
        String word=currentWord();
        if(!word.equals(shownSuggestionWord)||!typingLang().equals(shownSuggestionLang)||!previousWord().equals(shownSuggestionBefore))return;
        if(word.isEmpty()){type(suggestion+" ");return;}
        boolean applied=false;
        if(panel){
            if(draft.length()-word.length()+suggestion.length()+1>MAX_LENGTH)return;
            draft.replace(draftCursor-word.length(),draftCursor,suggestion+" ");draftCursor+=suggestion.length()+1-word.length();changed();applied=true;
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic==null)return;
            CharSequence before=ic.getTextBeforeCursor(word.length(),0);
            if(before==null||!before.toString().equals(word)||hasSelection(ic))return;
            ic.beginBatchEdit();try{if(ic.deleteSurroundingText(word.length(),0)){
                if(ic.commitText(suggestion+" ",1)){recordNormalReplace(word.length(),suggestion+" ");applied=true;}
                else ic.commitText(word,1);
            }}finally{ic.endBatchEdit();}
        }
        if(applied){
            learnExplicit(word,suggestion);invalidateCorrection();originalWords.clear();wordTaps.clear();pendingTap=deletedTap=null;
            scheduleCorrection(false,false);
        }
        shift=false;renderSuggestions();buildKeys();
    }
    private void buildKeys(){
        if(keyArea==null)return;
        if(fastKeyboard==null){
            fastKeyboard=new FastKeyboardView(this,new FastKeyboardView.Listener(){
                @Override public void feedback(){keyFeedback();}
                @Override public void sample(FastKeyboardView.TouchSample sample){pendingTap=sample;}
                @Override public void key(String value){handleKey(value,false);}
                @Override public void held(String value){handleKey(value,true);}
                @Override public void glide(String path,String fallback){
                    String word=KeyboardLogic.swipeCandidate(path,typingLang());
                    if(word.isEmpty()){handleKey(fallback,false);return;}
                    if(caps)word=word.toUpperCase(Locale.ENGLISH);
                    else if(shift)word=word.substring(0,1).toUpperCase(Locale.ENGLISH)+word.substring(1);
                    type(word+" ");
                }
                @Override public void moveCursor(int steps){LingoKeyboardService.this.moveCursor(steps);}
            });
            keyArea.addView(fastKeyboard,new LinearLayout.LayoutParams(-1,-2));
        }
        fastKeyboard.configure(emoji?3:symbols,shift,caps,prefs.numberRow(),keyHeight()+4,typingLang(),
            prefs.previews(),prefs.glide(),protectedField,panel,prefs.holdMs(),background,keyColor,controlColor,ink,muted,accent,accentInk);
        int[] holds=new int[6];for(int i=0;i<6;i++)holds[i]=prefs.holdFor("icsuog".substring(i,i+1));
        fastKeyboard.setAdaptive(profileStore.data().touch(isWide()),prefs.adaptive()&&!protectedField,holds,false);
        // Suggestions remain a stable 36dp even when the word is empty.
        updateSuggestionsVisibility();
    }
    private void updateSuggestionsVisibility(){
        if(suggestionsArea!=null)suggestionsArea.setVisibility(prefs.suggestions()&&!protectedField&&!emoji&&symbols==0?View.VISIBLE:View.GONE);
    }
    private void handleKey(String value,boolean held){
        if(!shown||value==null||value.isEmpty())return;
        switch(value){
            case FastKeyboardView.SHIFT:
                if(held&&symbols==0&&!emoji){caps=true;shift=true;buildKeys();}else shiftKey();
                return;
            case FastKeyboardView.DELETE:backspace();return;
            case FastKeyboardView.SPACE:space();return;
            case FastKeyboardView.ENTER:enter();return;
            case FastKeyboardView.MODE:
                if(emoji||symbols>0){emoji=false;symbols=0;}else symbols=1;buildKeys();renderSuggestions();return;
            default:
                String text=value;
                if(!held&&!emoji&&symbols==0&&(shift||caps))text=value.toUpperCase(Locale.ENGLISH);
                type(text);
        }
    }
    private TextView button(LinearLayout row,String label,float weight,int height,int color,int fg,Runnable call){
        TextView t=Ui.button(this,label,height<=38?13:21,color,fg);
        t.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(height),weight);lp.setMargins(dp(1.5f),dp(2),dp(1.5f),dp(2));row.addView(t,lp);
        t.setOnClickListener(v->{keyFeedback();call.run();});return t;
    }
    private void keyFeedback(){
        View v=fastKeyboard!=null?fastKeyboard:root;
        if(v!=null&&prefs.vibration())v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if(prefs.sound()){AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);if(audio!=null)audio.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD,.35f);}
    }
    private void cancelTouches(){if(fastKeyboard!=null)fastKeyboard.cancelAllTouches();}
    private void clearNormalContext(){
        handler.removeCallbacks(contextTask);handler.removeCallbacks(suggestionTask);suggestionGeneration++;if(suggestionFuture!=null)suggestionFuture.cancel(true);
        shownSuggestionWord=shownSuggestionLang=shownSuggestionBefore="";for(int i=0;i<3;i++){suggestionValues[i]="";if(suggestionCells[i]!=null)suggestionCells[i].setText("");}
        normalBefore.setLength(0);normalOwnCursors.clear();normalCaret=-1;normalKnown=false;clearCorrectionState(true);
    }
    private void resetNormalContext(EditorInfo info){
        clearNormalContext();normalCaret=info==null?-1:info.initialSelEnd;
        if(protectedField||info==null)return;
        if(android.os.Build.VERSION.SDK_INT>=30){
            CharSequence before=info.getInitialTextBeforeCursor(192,0);
            if(before!=null){normalBefore.append(before);trimNormal();normalKnown=true;}
        }
        if(!normalKnown)scheduleContextSync();
    }
    private void scheduleContextSync(){handler.removeCallbacks(contextTask);handler.postDelayed(contextTask,150);}
    private void syncNormalContext(){
        if(!shown||panel||protectedField)return;
        if(SystemClock.uptimeMillis()-lastTypedAt<150){scheduleContextSync();return;}
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        CharSequence before=ic.getTextBeforeCursor(Math.max(192,ownedTail.length()),0);
        if(before!=null){
            if(!before.toString().endsWith(ownedTail.toString()))clearCorrectionState(true);
            normalBefore.setLength(0);normalBefore.append(before);trimNormal();normalKnown=true;normalCaret=selectionEnd;normalOwnCursors.clear();
        }
        boolean old=shift;autoShift();if(old!=shift)buildKeys();renderSuggestions();
    }
    private void trimNormal(){if(normalBefore.length()>256)normalBefore.delete(0,normalBefore.length()-256);}
    private boolean selectedNormal(){return selectionStart>=0&&selectionEnd>=0&&selectionStart!=selectionEnd;}
    private void recordNormalReplace(int removed,String inserted){
        lastTypedAt=SystemClock.uptimeMillis();handler.removeCallbacks(contextTask);
        if(protectedField)return;
        int selection=selectedNormal()?Math.abs(selectionEnd-selectionStart):0;
        if(selection>0){normalBefore.setLength(0);normalKnown=false;normalCaret=Math.min(selectionStart,selectionEnd);clearCorrectionState(true);}
        if(removed>ownedTail.length()){ownedTail.setLength(0);originalWords.clear();}
        else if(removed>0)ownedTail.delete(ownedTail.length()-removed,ownedTail.length());
        ownedTail.append(inserted);
        if(ownedTail.length()>1536){int cut=ownedTail.length()-1536;while(cut<ownedTail.length()&&Character.isLetter(ownedTail.charAt(cut)))cut++;ownedTail.delete(0,cut);originalWords.clear();undo=null;updateUndo();}
        int cut=Math.max(0,normalBefore.length()-removed);
        normalBefore.delete(cut,normalBefore.length());normalBefore.append(inserted);trimNormal();
        if(normalCaret<0)normalCaret=selectionEnd;
        if(normalCaret>=0){
            normalCaret=Math.max(0,normalCaret-removed)+inserted.length();
            normalOwnCursors.addLast(normalCaret);while(normalOwnCursors.size()>64)normalOwnCursors.removeFirst();
            selectionStart=selectionEnd=normalCaret;
        }
    }
    private void normalCommit(String text){
        InputConnection ic=getCurrentInputConnection();if(ic!=null&&ic.commitText(text,1))recordNormalReplace(0,text);
    }
    private void moveCursor(int steps){
        lastSpace=0;clearCorrectionState(!panel);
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
        else{if(!normalKnown&&normalBefore.length()==0){shift=false;return;}before=normalBefore.toString();}
        shift=KeyboardLogic.sentenceStart(before);
    }
    private void type(String value){
        lastSpace=0;
        if(panel&&draftCursor!=draft.length())clearCorrectionState(false);
        if(value.length()==1&&!Character.isLetter(value.charAt(0)))learnConfirmedWord();
        trackTyped(value);
        if(panel&&!protectedField){
            if(draft.length()+value.length()>MAX_LENGTH){notice="En fazla 4.000 karakter.";renderPanel();return;}
            draft.insert(draftCursor,value);draftCursor+=value.length();changed();
        }else normalCommit(value);
        boolean old=shift;if(!caps&&symbols==0&&!emoji){shift=false;if(value.equals(".")||value.equals("!")||value.equals("?"))autoShift();}
        if(old!=shift)buildKeys();renderSuggestions();
        if(!value.isEmpty()&&!Character.isLetter(value.codePointBefore(value.length())))scheduleCorrection(".!?\n".indexOf(value.charAt(value.length()-1))>=0,false);
        else if(!protectedField&&prefs.contextual()){
            handler.removeCallbacks(idleCorrection);handler.postDelayed(idleCorrection,140);
        }
    }
    private void space(){
        learnConfirmedWord();wordTaps.clear();pendingTap=deletedTap=null;
        long now=SystemClock.uptimeMillis();boolean doubleTap=prefs.doubleSpace()&&now-lastSpace<650;
        if(panel){
            if(doubleTap&&draftCursor>=2&&draft.charAt(draftCursor-1)==' '&&Character.isLetterOrDigit(draft.codePointBefore(draftCursor-1))){
                draft.replace(draftCursor-1,draftCursor,". ");draftCursor++;changed();
            }else{
                if(draft.length()>=MAX_LENGTH)return;correctDraftWord();draft.insert(draftCursor," ");draftCursor++;changed();
            }
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic==null)return;
            String before=normalBefore.toString();
            if(doubleTap&&!selectedNormal()&&before.length()>=2&&before.endsWith(" ")&&Character.isLetterOrDigit(before.codePointBefore(before.length()-1))){
                // The rare rewrite is verified against the app, not every regular space.
                CharSequence check=ic.getTextBeforeCursor(2,0);
                if(check!=null&&check.length()==2&&check.charAt(1)==' '&&Character.isLetterOrDigit(check.charAt(0))){
                    ic.beginBatchEdit();try{if(ic.deleteSurroundingText(1,0)&&ic.commitText(". ",1))recordNormalReplace(1,". ");}finally{ic.endBatchEdit();}
                }else normalCommit(" ");
            }else{
                if(prefs.autoCorrect()&&!prefs.contextual()&&!protectedField){
                    String word=currentWord(),fixed=KeyboardLogic.correction(word,typingLang());
                    if(!word.isEmpty()&&!fixed.equals(word)&&!selectedNormal()){
                        CharSequence check=ic.getTextBeforeCursor(word.length(),0);
                        if(check!=null&&check.toString().equals(word)){
                            ic.beginBatchEdit();try{if(ic.deleteSurroundingText(word.length(),0)&&ic.commitText(fixed,1))recordNormalReplace(word.length(),fixed);}finally{ic.endBatchEdit();}
                        }
                    }
                }
                normalCommit(" ");
            }
        }
        lastSpace=doubleTap?0:now;boolean old=shift;autoShift();if(old!=shift)buildKeys();renderSuggestions();scheduleCorrection(doubleTap,false);
    }
    private void correctDraftWord(){
        if(!prefs.autoCorrect()||prefs.contextual())return;String word=currentWord(),fixed=KeyboardLogic.correction(word,typingLang());
        if(!word.isEmpty()&&!fixed.equals(word)&&draft.length()-word.length()+fixed.length()+1<=MAX_LENGTH){draft.replace(draftCursor-word.length(),draftCursor,fixed);draftCursor+=fixed.length()-word.length();}
    }
    private void backspace(){
        lastSpace=0;invalidateCorrection();originalWords.clear();undo=null;updateUndo();
        pendingTap=null;deletedTap=wordTaps.isEmpty()?null:wordTaps.remove(wordTaps.size()-1);deletedAt=SystemClock.uptimeMillis();
        if(panel&&!protectedField){
            if(draftCursor>0){int start=KeyboardLogic.previousCodePoint(draft.toString(),draftCursor);draft.delete(start,draftCursor);draftCursor=start;changed();}
        }else{
            InputConnection ic=getCurrentInputConnection();if(ic!=null){
                if(selectedNormal()){
                    if(ic.commitText("",1))recordNormalReplace(0,"");
                }else{
                    int remove=normalBefore.length()>0?Character.charCount(normalBefore.codePointBefore(normalBefore.length())):1;
                    if(ic.deleteSurroundingTextInCodePoints(1,0))recordNormalReplace(remove,"");
                }
            }
        }
        boolean old=shift;autoShift();if(old!=shift)buildKeys();renderSuggestions();
    }
    private void enter(){
        lastSpace=0;learnConfirmedWord();wordTaps.clear();pendingTap=deletedTap=null;
        if(panel&&!protectedField){finishOrInsert();return;}
        if(prefs.contextual()&&!protectedField&&!selectedNormal()&&ownedTail.length()>=3){scheduleCorrection(true,false,false,true);return;}
        performNormalEnter();
    }
    private void performNormalEnter(){
        if(!sendDefaultEditorAction(true))normalCommit("\n");
        else{normalBefore.setLength(0);normalKnown=false;scheduleContextSync();}
        clearCorrectionState(true);autoShift();buildKeys();renderSuggestions();
    }
    private void paste(){
        if(protectedField)return;clearCorrectionState(true);
        if(!panel){InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.performContextMenuAction(android.R.id.paste);return;}
        try{
            ClipboardManager cb=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip=cb.getPrimaryClip();if(clip==null||clip.getItemCount()==0){notice="Pano boş.";renderPanel();return;}
            CharSequence s=clip.getItemAt(0).getText();if(s==null){notice="Panoda düz metin bulunamadı.";renderPanel();return;}
            if(s.length()+draft.length()>MAX_LENGTH){notice="Metin 4.000 karakteri aşamaz.";renderPanel();return;}
            draft.insert(draftCursor,s);draftCursor+=s.length();changed();renderSuggestions();
        }catch(Exception e){notice="Panoya erişilemedi.";renderPanel();}
    }
    private boolean isWide(){return getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;}
    private void updateUndo(){
        if(undoButton!=null){undoButton.setEnabled(undo!=null&&!protectedField);undoButton.setAlpha(undoButton.isEnabled()?1f:.35f);}
    }
    private void invalidateCorrection(){
        handler.removeCallbacks(idleCorrection);correctionEpoch++;if(correctionFuture!=null){correctionFuture.cancel(true);correctionFuture=null;}
    }
    private void clearCorrectionState(boolean clearOwned){
        invalidateCorrection();originalWords.clear();sessionRejected.clear();undo=null;wordTaps.clear();pendingTap=deletedTap=null;
        if(clearOwned)ownedTail.setLength(0);updateUndo();
    }
    private boolean canLearn(){return !protectedField&&prefs.learning()&&profileStore.ready();}
    private static String pairKey(String from,String to,String lang){return lang+"\u0001"+from+"\u0001"+to;}
    private void learnExplicit(String from,String to){
        if(!canLearn()||from.equals(to)||ContextCorrector.blocked(to))return;
        profileStore.data().react(from,to,typingLang(),true);
        String a=KeyboardLogic.fold(from),b=KeyboardLogic.fold(to);
        if(a.length()==b.length()&&a.length()==wordTaps.size()){
            int diff=-1;for(int i=0;i<a.length();i++)if(a.charAt(i)!=b.charAt(i)){if(diff>=0){diff=-2;break;}diff=i;}
            if(diff>=0&&WordLexicon.neighbor(a.charAt(diff),b.charAt(diff))&&fastKeyboard!=null){
                fastKeyboard.learn(wordTaps.get(diff),String.valueOf(b.charAt(diff)),profileStore.data().touch(isWide()));
            }
        }
        profileStore.changed();
    }
    private void learnConfirmedWord(){
        if(!canLearn()||fastKeyboard==null||wordTaps.size()<3)return;
        String word=currentWord();WordLexicon lex=WordLexicon.get(typingLang());
        if(lex==null||!lex.contains(word)||ContextCorrector.blocked(word))return;
        String folded=KeyboardLogic.fold(word);if(folded.length()!=wordTaps.size())return;
        TouchModel model=profileStore.data().touch(isWide());boolean learned=false;
        for(int i=0;i<folded.length();i++){
            FastKeyboardView.TouchSample sample=wordTaps.get(i);String expected=String.valueOf(folded.charAt(i));
            if(sample!=null&&expected.equals(KeyboardLogic.fold(sample.assigned))&&fastKeyboard.learn(sample,expected,model,false))learned=true;
        }
        if(learned)profileStore.changed();
    }
    private void trackTyped(String value){
        if(protectedField){wordTaps.clear();pendingTap=deletedTap=null;return;}
        boolean letter=value.length()==1&&Character.isLetter(value.charAt(0));
        if(letter){
            String expected=KeyboardLogic.fold(value);
            if(deletedTap!=null&&canLearn()&&SystemClock.uptimeMillis()-deletedAt<1400&&expected.length()==1
                &&deletedTap.assigned.length()==1&&WordLexicon.neighbor(deletedTap.assigned.charAt(0),expected.charAt(0))
                &&!deletedTap.assigned.equals(expected)&&fastKeyboard!=null){
                if(fastKeyboard.learn(deletedTap,expected,profileStore.data().touch(isWide())))profileStore.changed();
            }
            wordTaps.add(pendingTap);if(wordTaps.size()>32)wordTaps.clear();
        }else wordTaps.clear();
        pendingTap=deletedTap=null;
    }
    private String correctionInput(){return panel?draft.substring(0,draftCursor):ownedTail.toString();}
    private void scheduleCorrection(boolean includeLast,boolean finish){scheduleCorrection(includeLast,finish,false);}
    private void scheduleCorrection(boolean includeLast,boolean finish,boolean manual){scheduleCorrection(includeLast,finish,manual,false);}
    private void scheduleCorrection(boolean includeLast,boolean finish,boolean manual,boolean normalEnter){
        if(!shown||protectedField||!prefs.contextual()||(!panel&&selectedNormal())||(panel&&draftCursor!=draft.length())){
            if(finish&&panel)finishOrInsertDirect();else if(manual&&panel)requestTranslation(false);else if(normalEnter&&!panel)performNormalEnter();return;
        }
        String snapshot=correctionInput();
        if(snapshot.length()<3){if(finish&&panel)finishOrInsertDirect();else if(manual&&panel)requestTranslation(false);else if(normalEnter&&!panel)performNormalEnter();return;}
        invalidateCorrection();final long ticket=correctionEpoch;final boolean wasPanel=panel;
        final String lang=typingLang();final int level=prefs.sensitivity();final Map<Integer,String> prior=new HashMap<>(originalWords);
        final Set<String> rejected=new HashSet<>(sessionRejected);final LearningProfile data=profileStore.data();final boolean personal=prefs.learning();
        correctionFuture=correctionWorker.submit(()->{
            ContextCorrector.Result revised=ContextCorrector.revise(snapshot,lang,level,includeLast,prior,(a,b,l)->
                rejected.contains(pairKey(a,b,l))?-9:personal?data.weight(a,b,l):0);
            if(Thread.currentThread().isInterrupted())return;
            handler.post(()->{
                if(ticket!=correctionEpoch||!shown||protectedField||panel!=wasPanel||!lang.equals(typingLang())||(panel&&draftCursor!=draft.length()))return;
                correctionFuture=null;String now=correctionInput();
                if(!now.startsWith(snapshot))return;
                if((finish||manual||normalEnter)&&!now.equals(snapshot))return; // do not finish an edited message
                if(!revised.changes.isEmpty()){
                    String suffix=now.substring(snapshot.length()),target=revised.text+suffix;
                    if(replaceCorrection(now,target)){
                        originalWords.clear();
                        if(correctionInput().equals(target)){originalWords.putAll(revised.originals);undo=new UndoChange(now,target,lang,panel,revised.changes);}
                        else undo=null;
                        updateUndo();
                    }else{
                        if(!panel){clearCorrectionState(true);normalKnown=false;scheduleContextSync();}
                        if(normalEnter||finish||manual)return;
                    }
                }else{originalWords.clear();originalWords.putAll(revised.originals);}
                if(finish&&panel)finishOrInsertDirect();else if(manual&&panel)requestTranslation(false);else if(normalEnter&&!panel)performNormalEnter();
            });
        });
    }
    /** Only an exact IME-owned suffix can be rewritten, never arbitrary editor contents. */
    private boolean replaceCorrection(String before,String after){
        if(before.equals(after))return true;
        if(panel){
            if(draftCursor!=draft.length()||!draft.toString().equals(before)||after.length()>MAX_LENGTH)return false;
            draft.setLength(0);draft.append(after);draftCursor=draft.length();changed();return true;
        }
        if(selectedNormal()||!ownedTail.toString().equals(before))return false;
        InputConnection ic=getCurrentInputConnection();if(ic==null||hasSelection(ic))return false;
        CharSequence actual=ic.getTextBeforeCursor(before.length(),0);if(actual==null||!actual.toString().equals(before))return false;
        int prefix=0;while(prefix<before.length()&&prefix<after.length()&&before.charAt(prefix)==after.charAt(prefix))prefix++;
        String oldSuffix=before.substring(prefix),newSuffix=after.substring(prefix);
        ic.beginBatchEdit();
        try{
            if(!oldSuffix.isEmpty()&&!ic.deleteSurroundingText(oldSuffix.length(),0))return false;
            if(!newSuffix.isEmpty()&&!ic.commitText(newSuffix,1)){if(!oldSuffix.isEmpty())ic.commitText(oldSuffix,1);return false;}
            recordNormalReplace(oldSuffix.length(),newSuffix);renderSuggestions();return true;
        }finally{ic.endBatchEdit();}
    }
    private void undoCorrection(){
        UndoChange u=undo;if(u==null||protectedField||u.panel!=panel)return;
        invalidateCorrection();String text=correctionInput();
        if(!text.startsWith(u.after)){undo=null;updateUndo();return;}
        String target=u.before+text.substring(u.after.length());
        if(replaceCorrection(text,target)){
            for(ContextCorrector.Change c:u.changes){
                sessionRejected.add(pairKey(c.original,c.after,u.lang));
                if(canLearn())profileStore.data().react(c.original,c.after,u.lang,false);
            }
            if(canLearn())profileStore.changed();
            originalWords.clear();undo=null;updateUndo();wordTaps.clear();pendingTap=deletedTap=null;
        }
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
        clearCorrectionState(true);invalidateRequest();pendingSince=0;requestText="";draft.setLength(0);draftCursor=0;result="";translatedDraft="";lastApplied="";notice="";liveBlocked=blocked;lastSpace=0;
    }
    private void resetSession(){resetTranslationDraft(false);panel=false;anchor=-1;expectedCursor=-1;shift=false;caps=false;lastShift=0;}
    private void abandonLive(String why){
        resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;notice=why;renderPanel();renderSuggestions();
    }
    private void requestTranslation(boolean finish){
        if(!shown||protectedField||!panel||liveBlocked||draft.toString().trim().isEmpty())return;
        boolean live=prefs.live();
        if(live&&selectionStart>=0&&selectionEnd>=0&&selectionStart!=selectionEnd){abandonLive("Seçim değişti. Eski çeviri korundu.");return;}
        if(active!=null){if(finish)finishAfterResponse=true;return;}
        handler.removeCallbacks(autoTranslate);pendingSince=0;generation++;finishAfterResponse=finish;
        notice="DeepL çeviriyor…";renderPanel();
        final long ticket=generation;final String text=draft.toString();requestText=text;
        final boolean direction=reverse;final String s=prefs.speaker(),r=prefs.recipient(),tone=prefs.tone();final boolean rules=prefs.instructions();final String custom=prefs.prompt();
        active=executor.submit(()->{
            String output="",message="";
            try{output=DeepLClient.translate(prefs.getKey(),text,direction,s,r,tone,rules,custom);message="DeepL · hazır";}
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
                    if(latest&&finishRequested){finishAfterResponse=false;finishOrInsertDirect();return;}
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
        if(prefs.contextual()&&!protectedField&&draftCursor==draft.length()){scheduleCorrection(true,true);return;}
        finishOrInsertDirect();
    }
    private void finishOrInsertDirect(){
        if(draft.toString().trim().isEmpty())return;
        if(!translatedDraft.equals(draft.toString())||result.isEmpty()){requestTranslation(true);return;}
        if(!prefs.live()){
            InputConnection ic=getCurrentInputConnection();if(ic==null||!ic.commitText(result,1)){notice="Metin eklenemedi.";renderPanel();return;}
        }else if(!validOwnedSuffix()){abandonLive("İmleç değişti. Eski çeviri korundu.");return;}
        resetTranslationDraft(false);anchor=selectionEnd;expectedCursor=selectionEnd;notice="Hazır · yeni mesaj yaz";autoShift();buildKeys();renderPanel();renderSuggestions();
    }
}
