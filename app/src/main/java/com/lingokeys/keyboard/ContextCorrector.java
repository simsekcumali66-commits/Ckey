package com.lingokeys.keyboard;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offline conservative contextual spelling model. No cloud calls; not a generative language model. */
final class ContextCorrector {
    interface Feedback {int weight(String from,String to,String lang);}
    private static final Pattern WORD=Pattern.compile("[\\p{L}]+(?:['’][\\p{L}]+)*");
    private static final Set<String> BLOCK=new HashSet<>(Arrays.asList(
        "am","amcik","aminakoyayim","sik","sikerim","siktir","siktim","yarrak","yarak","orospu","pic","fuck","fucking","shit","bitch","cunt","pussy","dick","puta","mierda","joder","coño"));
    // Small fixed phrase model, deliberately independent of any user's messages.
    private static final Map<String,Set<String>> PAIRS=new HashMap<>();
    static{
        pairs("TR","iyi günler|iyi geceler|iyi misin|çok güzel|çok iyi|çok teşekkür|teşekkür ederim|merhaba nasılsın|ne zaman|ne kadar|ne yapıyorsun|ben de|ben iyiyim|seni seviyorum|seni özledim|bir şey|bir gün|bir daha|her şey|her zaman|daha sonra|daha önce|bugün hava|yarın sabah|sabah erken|akşam eve|eve geldim|eve döndüm|kahve içtim|kahve içmek|toplantım var|mesaj yazıyorum|mesaj gönderdim|görüşmek üzere|kendine iyi|iyi bak|nasıl gidiyor|nasıl oldu|kolay gelsin|kusura bakma|rica ederim|çok mutluyum|çok yorgunum|çok özledim|güzel bir|birlikte gidelim|şu an|biraz daha|bana söyle|sana söylemek|anlamak istiyorum|yazmak istiyorum|dinlemek istiyorum|dinlenmek istiyorum|gitmek istiyorum|gelmek istiyorum|var mı|olur mu|biliyor musun|istiyor musun|güzel olmuş|çok sağol|sağ ol|hoş geldin|test ediyorum|test ettim|tekrar test|tuşa basıyorum|tuşuna basıyorum|tuşuna basmak|kelimeyi yazdıktan|kelimeyi yazmak|kelimeyi yaz|kelimeyi düzelt|kelimeyi düzeltmek|yazdıktan sonra|bitirdikten sonra|düzelttikten sonra|hata yapıyorum|şimdi yazıyorum");
        pairs("EN","good morning|good night|thank you|how are|are you|i am|i love|i miss|love you|miss you|see you|see later|have a|a good|want to|going to|nice to|very good|really good|let me|of course|do you|can you|would you");
        pairs("ES","buenos días|buenas noches|buenas tardes|muchas gracias|cómo estás|te quiero|te amo|te extraño|por favor|de nada|hasta luego|nos vemos|muy bien|muy bonito|qué tal|yo también|quiero verte|estoy bien|un día");
    }
    private static void pairs(String lang,String text){Set<String> p=new HashSet<>();for(String s:text.split("\\|"))p.add(KeyboardLogic.fold(s));PAIRS.put(lang,p);}
    private static boolean paired(String a,String b,String lang){Set<String> set=PAIRS.get(lang);return !a.isEmpty()&&!b.isEmpty()&&set!=null&&set.contains(KeyboardLogic.fold(a)+" "+KeyboardLogic.fold(b));}
    private static double context(String candidate,String left,String right,String lang){
        return (paired(left,candidate,lang)?0.62:0)+(paired(candidate,right,lang)?0.62:0);
    }
    static boolean blocked(String candidate){
        String fold=KeyboardLogic.fold(candidate);
        if(BLOCK.contains(fold))return true;
        for(String prefix:new String[]{"yarrak","yarak","orospu","siktir","amcik","fuck","bitch","cunt","mierda"})if(fold.startsWith(prefix))return true;
        return false;
    }
    static final class Change {
        final int start,end;final String original,before,after;
        Change(int start,int end,String original,String before,String after){this.start=start;this.end=end;this.original=original;this.before=before;this.after=after;}
    }
    static final class Result {
        final String text;final Map<Integer,String> originals;final List<Change> changes;
        Result(String text,Map<Integer,String> originals,List<Change> changes){this.text=text;this.originals=originals;this.changes=changes;}
    }
    private static final class Token{
        int start,end;String text;
        Token(int start,int end,String text){this.start=start;this.end=end;this.text=text;}
    }
    private static boolean safeToken(String source,Token t){
        if(t.text.length()<3||t.text.length()>26||t.text.indexOf('\'')>=0||t.text.indexOf('’')>=0||t.text.equals(t.text.toUpperCase(Locale.ROOT)))return false;
        // Names in the middle of a sentence, URLs, handles, identifiers and digits are not rewritten.
        if(Character.isUpperCase(t.text.charAt(0))&&t.start>0){
            int left=t.start-1;while(left>=0&&Character.isWhitespace(source.charAt(left)))left--;
            if(left>=0&&".!?".indexOf(source.charAt(left))<0)return false;
        }
        int left=t.start,right=t.end;
        while(left>0&&!Character.isWhitespace(source.charAt(left-1)))left--;
        while(right<source.length()&&!Character.isWhitespace(source.charAt(right)))right++;
        String group=source.substring(left,right);
        if(group.contains("@")||group.contains("://")||group.contains("/")||group.matches("(?i).*\\p{L}\\.\\p{L}.*"))return false;
        for(int i:t.start==0?new int[]{t.end}:new int[]{t.start-1,t.end}){
            if(i<0||i>=source.length())continue;char c=source.charAt(i);
            if("@#/_-".indexOf(c)>=0||Character.isDigit(c))return false;
            if(c=='.'&&i+1<source.length()&&Character.isLetterOrDigit(source.charAt(i+1)))return false;
        }
        return true;
    }
    private static String best(String original,String current,String left,String right,String lang,int sensitivity,Feedback feedback){
        if(blocked(original))return current;
        WordLexicon lex=WordLexicon.get(lang);if(lex==null)return current;
        String explicit=KeyboardLogic.correction(original,lang);
        if(!explicit.equals(original)&&!blocked(explicit)){
            if(feedback.weight(original,explicit,lang)<=-2)return current;
            return explicit;
        }
        if(lex.contains(original)&&original.equals(current))return current;
        int n=KeyboardLogic.fold(original).length();
        int cap=sensitivity==0?5:sensitivity==1?(n>=7?17:10):(n>=7?22:15);
        if(n>=5&&!right.isEmpty())cap=Math.max(cap,sensitivity==0?5:10);
        List<WordLexicon.Spell> list=lex.spelling(original,Math.max(cap,10));
        String winner=current;double best=Double.POSITIVE_INFINITY,runner=Double.POSITIVE_INFINITY;
        for(WordLexicon.Spell s:list){
            if(blocked(s.word)||s.word.equalsIgnoreCase(original)&&!KeyboardLogic.fold(s.word).equals(KeyboardLogic.fold(original)))continue;
            int weight=feedback.weight(original,s.word,lang);if(weight<=-2)continue;
            double boost=context(s.word,left,right,lang);
            if(s.distance>cap&&boost<.6&&weight<2)continue;
            if(s.distance>=10&&s.word.length()<4&&boost==0&&weight<2)continue;
            double score=s.distance/10.0+s.frequencyPenalty-boost-.12*Math.max(0,weight);
            if(score<best){runner=best;best=score;winner=s.word;}
            else if(score<runner)runner=score;
        }
        double limit=sensitivity==0?.78:sensitivity==1?(n>=7?1.75:1.25):(n>=7?2.15:1.60);
        double margin=sensitivity==0?.33:sensitivity==1?(n>=7?.14:.20):.09;
        if(!winner.equals(current)&&best<=limit&&runner-best>=margin)return winner;
        return current;
    }
    static Result revise(String input,String lang,int sensitivity,boolean includeLast,Map<Integer,String> prior,Feedback feedback){
        List<Token> tokens=new ArrayList<>();Matcher m=WORD.matcher(input);
        while(m.find())tokens.add(new Token(m.start(),m.end(),m.group()));
        int end=tokens.size();
        if(!includeLast&&end>0&&tokens.get(end-1).end==input.length())end--;
        int first=Math.max(0,end-5);
        if(includeLast&&end>0){
            first=end-1;
            while(first>0&&end-first<60&&!input.substring(tokens.get(first-1).end,tokens.get(first).start).matches("(?s).*[.!?\n].*"))first--;
        }
        List<Change> changes=new ArrayList<>();
        Map<Integer,String> kept=new HashMap<>();
        for(int i=first;i<end;i++){
            if(Thread.currentThread().isInterrupted())return new Result(input,prior,Collections.emptyList());
            Token t=tokens.get(i);if(!safeToken(input,t))continue;
            String original=prior.getOrDefault(t.start,t.text);
            String left=i>0?tokens.get(i-1).text:"",right=i+1<end?tokens.get(i+1).text:"";
            if(i>0&&input.substring(tokens.get(i-1).end,t.start).matches("(?s).*[.!?\\n].*"))left="";
            if(i+1<end&&input.substring(t.end,tokens.get(i+1).start).matches("(?s).*[.!?\\n].*"))right="";
            String replacement=best(original,t.text,left,right,lang,sensitivity,feedback);
            if(!replacement.equals(t.text))changes.add(new Change(t.start,t.end,original,t.text,replacement));
            if(!original.equals(replacement))kept.put(t.start,original);
        }
        if(changes.isEmpty())return new Result(input,kept,changes);
        StringBuilder revised=new StringBuilder(input);
        for(int i=changes.size()-1;i>=0;i--){Change c=changes.get(i);revised.replace(c.start,c.end,c.after);}
        Map<Integer,String> shifted=new HashMap<>();
        for(Map.Entry<Integer,String> e:kept.entrySet()){
            int offset=e.getKey();for(Change c:changes)if(c.start<e.getKey())offset+=c.after.length()-c.before.length();
            shifted.put(offset,e.getValue());
        }
        return new Result(revised.toString(),shifted,changes);
    }
}
