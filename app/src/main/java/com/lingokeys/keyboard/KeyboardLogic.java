package com.lingokeys.keyboard;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;

/** Pure, offline keyboard helpers. No app text or dictionary history is saved. */
final class KeyboardLogic {
    static final String[][] QWERTY={
        {"q","w","e","r","t","y","u","i","o","p"},
        {"a","s","d","f","g","h","j","k","l"},
        {"z","x","c","v","b","n","m"}
    };
    static final String[][] SYMBOLS={
        {"1","2","3","4","5","6","7","8","9","0"},
        {"@","#","$","%","&","-","+","(",")"},
        {"*","\"","'","!","?",":",";"}
    };
    static final String[][] SYMBOLS_MORE={
        {"~","`","|","•","√","π","÷","×","¶","∆"},
        {"£","€","¥","₺","¢","^","=","{","}"},
        {"[","]","\\","/","_","<",">"}
    };
    static final String[][] EMOJI={
        {"😀","😃","😊","😂","🥰","😍","😘","🙂","😉","🙃"},
        {"❤️","🩷","💙","🔥","✨","👍","🙏","🥹","😅"},
        {"😎","🤔","😢","😭","😴","🎉","👏"}
    };
    private static final Map<String,String> ALTS=pairs(
        "q","1","w","2","e","3 é è ê ë",
        "r","4","t","5","y","6",
        "u","7 ü ú ù û","i","8 ı í ì î ï",
        "o","9 ö ó ò ô õ","p","0",
        "a","á à â ä ã å","s","ş ß",
        "g","ğ","c","ç","n","ñ",
        "l","ł","z","ž",".","? ! , : ; … ¿ ¡",
        ",","' \" - / @");
    private static final String[] TR=("merhaba nasılsın iyiyim teşekkür ederim günaydın iyi geceler selam " +
        "görüşürüz görüşmek bugün yarın dün şimdi sonra önce neden nasıl nerede ne zaman evet hayır tamam " +
        "olur olabilir istiyorum istemiyorum biliyorum bilmiyorum düşünüyorum düşünüyor musun mısın misin " +
        "güzel güzelsin çok gerçekten seni seviyorum özledim mutluyum yorgunum tatlı harika mükemmel " +
        "tanıştığıma memnun oldum arkadaş arkadaşım ben sen biz siz onlar bana sana bizim sizin " +
        "geliyorum gidiyorum geldim gittim konuşalım konuşmak mesaj fotoğraf gönderir misin ne yapıyorsun " +
        "yapıyorum çalışıyorum sevindim üzgünüm kusura bakma lütfen rica ederim çay kahve benimle " +
        "birlikte buluşalım görüşelim gece gündüz akşam sabah nasıldı yaşındasın yaşında yaşındayım " +
        "henüz biraz daha fazla az değil hiçbir her şey bir şey şeyi için çünkü ama ve veya ile " +
        "bence sence hangi kadar var yok olacak olduğun olduğumu gördüm bakıyorum " +
        "aşk aşkım canım hayatım kalbim gülüşün gülümseme gözlerin güzelim yakışıklı mutluluk " +
        "hissediyorum hissettim hayat işte böyle öyle şunu bunu senden benden " +
        "doğru yanlış önemli kesinlikle tabii tabi elbette hoş hoşça kal hoşgeldin " +
        "seviyorum seviyorsun seviyor sevdim özlüyorum istiyorsun istemiyorsun düşünüyorum " +
        "gün güzelce görüşmek üzere mesajını okudum yazıyorum yazdım okuyorum anladım anlamadım").split(" ");
    private static final String[] EN=("hello hi hey how are you I am good fine thanks thank please yes no okay " +
        "what where when why which know think like love miss want need today tomorrow yesterday good morning " +
        "night evening beautiful tired happy sorry message talk about very really nice see later soon " +
        "can could would should will have has had do does did done the and a an is it we they this " +
        "that there here to for from with without because but not my your our their me us him her " +
        "going coming working home friend wonderful great perfect absolutely maybe sure alright").split(" ");
    private static final String[] ES=("hola buenos buenas días noches tardes cómo estás estoy bien gracias " +
        "muchas qué dónde cuándo por qué porque sí no vale bueno buena genial encantado encantada " +
        "cansado cansada contento contenta feliz bonita guapa guapo hermosa hermoso muy mucho mucha " +
        "te quiero amo extraño echo menos yo tú él ella nosotros contigo conmigo mañana hoy ayer " +
        "ahora después antes también nada todo nunca siempre hablar mensaje dime sabes quieres quiero " +
        "puedo puedes quiero quisiera conocer conocerte bonito linda lindo eres soy vamos vamos a " +
        "amigo amiga cariño amor corazón por favor perdón siento hasta luego nos vemos").split(" ");
    private static final Map<String,String> TR_FIX=pairs(
        "cok","çok","guzel","güzel","guzelsin","güzelsin",
        "nasilsin","nasılsın","gunaydin","günaydın","bugun","bugün","gun","gün","dun","dün","yarin","yarın",
        "tesekkur","teşekkür","tesekkurler","teşekkürler",
        "goruşuruz","görüşürüz","gorusuruz","görüşürüz",
        "ozledim","özledim","yorgunum","yorgunum",
        "mutluyum","mutluyum","degil","değil",
        "simdi","şimdi","sonra","sonra",
        "lutfen","lütfen","nasil","nasıl",
        "uzgunum","üzgünüm","hos","hoş",
        "arkadas","arkadaş","dusunuyorum","düşünüyorum",
        "askim","aşkım","hersey","her şey");
    private static final Map<String,String> EN_FIX=pairs("teh","the","adn","and","recieve","receive","youre","you're","dont","don't","im","I'm");
    private static Map<String,String> pairs(String... items){Map<String,String> map=new HashMap<>();for(int i=0;i<items.length;i+=2)map.put(items[i],items[i+1]);return map;}
    /** Full-width cell edges, including the visual half-key gutters of short rows. */
    static float[] rowHitEdges(float width,float[] weights,boolean centered){
        float total=0;for(float weight:weights)total+=weight;
        float unit=width/(total+(centered?1:0)),pos=centered?unit*.5f:0;
        float[] edges=new float[weights.length+1];
        for(int i=0;i<weights.length;i++){pos+=unit*weights[i];edges[i+1]=i==weights.length-1?width:pos;}
        return edges;
    }
    /** Preserves press order even when two fingers lift in the opposite order. */
    static final class TapOrder<T>{
        private final java.util.ArrayDeque<T> queue=new java.util.ArrayDeque<>();
        void add(T tap){queue.addLast(tap);}
        void clear(){queue.clear();}
        void drain(java.util.function.Predicate<T> ready,java.util.function.Consumer<T> emit){
            while(!queue.isEmpty()&&ready.test(queue.peekFirst()))emit.accept(queue.removeFirst());
        }
    }
    /** Direct hold accents. Turkish-oriented layout is the default, Spanish mode uses Spanish accents. */
    static String holdCharacter(String key,String lang){
        if("ES".equals(lang)){
            switch(key){case "a":return "á";case "e":return "é";case "i":return "í";case "o":return "ó";case "u":return "ú";case "n":return "ñ";}
        }
        switch(key){
            case "i":return "ı";case "c":return "ç";case "s":return "ş";case "u":return "ü";case "o":return "ö";case "g":return "ğ";
            case "q":return "1";case "w":return "2";case "e":return "3";case "r":return "4";case "t":return "5";case "y":return "6";case "p":return "0";case "n":return "ñ";case "a":return "á";
            default:return "";
        }
    }
    static int accentHoldMs(String key,String lang,int preferred){
        if("TR".equals(lang)||"EN".equals(lang)){
            if("icsuog".contains(key)&&key.length()==1)return Math.max(50,Math.min(500,preferred));
        }else if("aeioun".contains(key)&&key.length()==1)return Math.max(50,Math.min(500,preferred));
        return 350;
    }
    static String holdOutput(String key,String lang,boolean uppercase){
        if(uppercase&&"i".equals(key)&&!"ES".equals(lang))return "i";
        String alt=holdCharacter(key,lang);
        return uppercase?alt.toUpperCase("TR".equals(lang)?new Locale("tr","TR"):Locale.ENGLISH):alt;
    }
    /** Recent IME callbacks may arrive late or repeat; still verify actual text before edits. */
    static boolean ownsCursorUpdate(int predicted,int start,int end,boolean recent,boolean previouslyExpected,boolean hasOwnedText){
        return start>=0&&start==end&&(end==predicted||recent&&(previouslyExpected||predicted<0&&hasOwnedText));
    }
    static boolean holdReached(long down,long now,int threshold,boolean moved,boolean overlap){
        return !moved&&!overlap&&now-down>=threshold;
    }
    /** Only retarget a tap that began near a border and ended clearly inside a neighboring key. */
    static boolean retarget(float downDistance,float releaseOldDistance,float releaseNewDistance,float travel){
        return downDistance>=.32f&&releaseNewDistance+.23f<releaseOldDistance&&releaseNewDistance<=.45f&&travel<=.85f;
    }
    static String[] alternatives(String lower){String x=ALTS.get(lower);return x==null?new String[0]:x.split(" ");}
    static String fold(String text){
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT).replace('ı','i'),Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","");
    }
    static String wordBefore(String text,int end){
        end=Math.min(end,text.length());int start=end;
        while(start>0){int cp=text.codePointBefore(start);if(!Character.isLetter(cp)&&cp!='\'')break;start-=Character.charCount(cp);}
        return text.substring(start,end);
    }
    static boolean sentenceStart(String before){
        String s=before.trim();
        return s.isEmpty()||s.endsWith(".")||s.endsWith("!")||s.endsWith("?")||before.endsWith("\n");
    }
    static String correction(String typed,String lang){
        String fix=("TR".equals(lang)?TR_FIX:"EN".equals(lang)?EN_FIX:Collections.<String,String>emptyMap()).get(typed.toLowerCase(Locale.ROOT));
        return fix==null?typed:matchCase(typed,fix);
    }
    static String matchCase(String typed,String result){
        if(typed.isEmpty()||result.isEmpty())return result;
        if(typed.length()>1&&typed.equals(typed.toUpperCase(Locale.ROOT)))return result.toUpperCase(Locale.ROOT);
        if(Character.isUpperCase(typed.codePointAt(0)))return result.substring(0,1).toUpperCase(Locale.ROOT)+result.substring(1);
        return result;
    }
    static List<String> suggestions(String typed,String lang){
        if(typed.isEmpty())return Collections.emptyList();
        String query=fold(typed);
        LinkedHashSet<String> suggestions=new LinkedHashSet<>();suggestions.add(typed);
        String fix=correction(typed,lang);if(!fix.equals(typed))suggestions.add(fix);
        WordLexicon lexicon=WordLexicon.get(lang);
        if(lexicon!=null){
            for(String entry:lexicon.candidates(typed)){suggestions.add(entry);if(suggestions.size()==3)break;}
        }
        String[] candidates="TR".equals(lang)?TR:"ES".equals(lang)?ES:EN;
        for(int pass=0;pass<2&&suggestions.size()<3;pass++){
            for(String item:candidates){
                String normalized=fold(item);
                if((pass==0?normalized.equals(query):normalized.startsWith(query))&&!item.equalsIgnoreCase(typed)){
                    suggestions.add(matchCase(typed,item));if(suggestions.size()==3)break;
                }
            }
        }
        ArrayList<String> safe=new ArrayList<>(suggestions);safe.removeIf(ContextCorrector::blocked);return safe;
    }
    static List<String> nextWords(String previous,String lang){
        String p=fold(previous);
        String choices="";
        if("TR".equals(lang)){
            switch(p){case "cok":choices="güzel iyi teşekkür";break;case "iyi":choices="geceler günler misin";break;case "seni":choices="seviyorum özledim görmek";break;case "ne":choices="yapıyorsun zaman kadar";break;case "ben":choices="de iyiyim sana";break;case "tesekkur":choices="ederim ederiz ettim";break;case "nasil":choices="gidiyor oldu yani";break;case "bir":choices="şey gün daha";break;case "her":choices="şey zaman gün";break;case "daha":choices="sonra önce iyi";break;case "kusura":choices="bakma bakmayın bakmasın";break;}
        }else if("ES".equals(lang)){
            switch(p){case "buenos":choices="días amigos";break;case "buenas":choices="noches tardes";break;case "te":choices="quiero amo extraño";break;case "muchas":choices="gracias cosas";break;case "como":choices="estás te va";break;}
        }else{
            switch(p){case "good":choices="morning night luck";break;case "thank":choices="you him her";break;case "i":choices="am love think";break;case "how":choices="are is about";break;}
        }
        return choices.isEmpty()?Collections.emptyList():java.util.Arrays.asList(choices.split(" "));
    }
    static String swipeCandidate(String trace,String lang){
        String path=fold(trace);if(path.length()<3)return "";
        String[] dictionary="TR".equals(lang)?TR:"ES".equals(lang)?ES:EN;
        String winner="";double best=Double.POSITIVE_INFINITY;
        for(String word:dictionary){
            String candidate=fold(word);if(candidate.length()<3||candidate.charAt(0)!=path.charAt(0)||candidate.charAt(candidate.length()-1)!=path.charAt(path.length()-1))continue;
            // Match the ordered letters of a candidate against a path that may cross extra keys.
            int[] dp=new int[path.length()+1];
            for(int j=0;j<=path.length();j++)dp[j]=j;
            for(int i=1;i<=candidate.length();i++){
                int prev=dp[0];dp[0]=i*3;
                for(int j=1;j<=path.length();j++){
                    int old=dp[j];int substitution=prev+(candidate.charAt(i-1)==path.charAt(j-1)?0:4);
                    dp[j]=Math.min(substitution,Math.min(old+3,dp[j-1]+1));prev=old;
                }
            }
            double score=(double)dp[path.length()]/candidate.length();
            if(score<best){best=score;winner=word;}
        }
        return best<=1.30?winner:"";
    }
    static boolean ownsSuffix(String beforeCursor,String applied,boolean hasSelection,int actualCursor,int expectedCursor){
        return !hasSelection&&(expectedCursor<0||actualCursor<0||actualCursor==expectedCursor)
            &&(applied.isEmpty()||beforeCursor!=null&&beforeCursor.endsWith(applied));
    }
    static int previousCodePoint(String text,int cursor){return cursor<=0?0:text.offsetByCodePoints(cursor,-1);}
    static int nextCodePoint(String text,int cursor){return cursor>=text.length()?text.length():text.offsetByCodePoints(cursor,1);}
}
