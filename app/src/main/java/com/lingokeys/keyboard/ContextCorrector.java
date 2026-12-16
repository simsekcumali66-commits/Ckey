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
    private static boolean paired(String a,String b,String lang){Set<String> set=PAIRS.get(lang);return !a.isEmpty()&&!b.isEmpty()&&set!=null&&set.contains(a+" "+b);}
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
        int start,end;String text,fold;
        Token(int start,int end,String text){this.start=start;this.end=end;this.text=text;this.fold=KeyboardLogic.fold(text);}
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
    private static final int MAX_WORDS=80, BEAM=48;
    private static final class Option {
        final String word,fold;final double emission;
        Option(String word,double emission){this.word=word;this.fold=KeyboardLogic.fold(word);this.emission=emission;}
    }
    private static final class State {
        final Option[] words;final double cost;
        State(Option[] words,double cost){this.words=words;this.cost=cost;}
    }
    private static boolean boundary(String s){return s.matches("(?s).*[.!?\n].*");}
    private static double pairBonus(String a,String b,String lang,SentenceLanguageModel model){
        return (paired(a,b,lang)?.62:0)+.42*model.bigram(a,b);
    }
    // Whole sentence score: local phrases, three-word sequences, and strongest nonlocal
    // associations. Even a later word >5 positions away can change an earlier choice.
    private static double increment(Option[] words,int i,Option word,String lang,SentenceLanguageModel model){
        String w=word.fold,left=i==0?"^":words[i-1].fold,prev=i<2?"^":words[i-2].fold;
        double score=word.emission-pairBonus(left,w,lang,model);
        if(i>0)score-=.32*model.trigram(prev,left,w);
        double a=0,b=0,c=0;
        Set<String> seen=new HashSet<>();
        for(int j=i-2;j>=0;j--){
            String other=words[j].fold;if(!seen.add(other))continue;
            double link=model.association(other,w)*(i-j<=14?1:.75);
            if(link>a){c=b;b=a;a=link;}else if(link>b){c=b;b=link;}else if(link>c)c=link;
        }
        return score-.24*(a+b*.75+c*.5);
    }
    private static double ending(Option[] words,String lang,SentenceLanguageModel model){
        int n=words.length;if(n==0)return 0;
        String a=words[n-1].fold,b=n<2?"^":words[n-2].fold;
        return -pairBonus(a,"$",lang,model)-.32*model.trigram(b,a,"$");
    }
    private static double completeScore(Option[] words,String lang,SentenceLanguageModel model,boolean finish){
        double score=0;for(int i=0;i<words.length;i++)score+=increment(words,i,words[i],lang,model);
        return score+(finish?ending(words,lang,model):0);
    }
    private static double localEvidence(String candidate,List<Token> tokens,int i,int first,int end,String lang,SentenceLanguageModel model){
        String w=KeyboardLogic.fold(candidate),left=i>first?tokens.get(i-1).fold:"^",right=i+1<end?tokens.get(i+1).fold:"";
        double value=pairBonus(left,w,lang,model)+pairBonus(w,right,lang,model)+.32*model.trigram(left,w,right);
        double a=0,b=0,c=0;Set<String> seen=new HashSet<>();
        for(int j=first;j<end;j++)if(Math.abs(j-i)>1){
            String other=tokens.get(j).fold;if(!seen.add(other))continue;
            double x=model.association(w,other)*(Math.abs(j-i)<=14?1:.75);
            if(x>a){c=b;b=a;a=x;}else if(x>b){c=b;b=x;}else if(x>c)c=x;
        }
        return value+.24*(a+b*.75+c*.5);
    }
    private static void add(Map<String,Option> options,String word,double cost){
        Option before=options.get(word);if(before==null||cost<before.emission)options.put(word,new Option(word,cost));
    }
    private static List<Option> options(String input,List<Token> tokens,int i,int first,int end,boolean eligible,String lang,int sensitivity,Map<Integer,String> prior,Feedback feedback,SentenceLanguageModel model){
        Token t=tokens.get(i);String current=t.text,original=prior.getOrDefault(t.start,current);
        WordLexicon lex=WordLexicon.get(lang);
        if(!eligible||lex==null||!safeToken(input,t)||blocked(original))return Collections.singletonList(new Option(current,0));
        boolean known=lex.contains(original)||("TR".equals(lang)&&lex.likelyTurkishInflection(original));int n=KeyboardLogic.fold(original).length();
        int cap=sensitivity==0?5:sensitivity==1?(n>=7?17:10):(n>=7?22:15);
        double limit=sensitivity==0?.78:sensitivity==1?(n>=7?1.75:1.25):(n>=7?2.15:1.60);
        Map<String,Option> all=new LinkedHashMap<>();add(all,original,known?0:limit+.24);
        String explicit=KeyboardLogic.correction(original,lang);
        if(!explicit.equals(original)&&!blocked(explicit)&&feedback.weight(original,explicit,lang)>-2){
            // Keep the established unambiguous accent/spelling normalization.
            if(known)all.put(original,new Option(original,1.05));
            add(all,explicit,.02);
        }
        List<WordLexicon.Spell> spells=known?lex.nearKnown(original):lex.spelling(original,Math.max(cap,10));
        double base=known?localEvidence(original,tokens,i,first,end,lang,model):0;
        for(WordLexicon.Spell s:spells){
            if(blocked(s.word))continue;
            int w=feedback.weight(original,s.word,lang);if(w<=-2)continue;
            double evidence=localEvidence(s.word,tokens,i,first,end,lang,model);
            if(known&&(s.distance>6||evidence-base<(sensitivity==2?1.80:2.60)))continue;
            if(s.distance>cap&&evidence<.6&&w<2)continue;
            if(s.distance>=10&&s.word.length()<4&&evidence==0&&w<2)continue;
            double cost=s.distance/10.0+s.frequencyPenalty-.12*Math.max(0,w)+(known?(sensitivity==2?1.75:2.25):0);
            if(!known&&cost>limit+.25&&evidence<.5)continue;
            add(all,s.word,cost);
        }
        if(!all.containsKey(current)&&feedback.weight(original,current,lang)>-2)
            add(all,current,original.equals(current)?(known?0:limit+.24):WordLexicon.distance(KeyboardLogic.fold(original),KeyboardLogic.fold(current))/10.0+.55);
        // Retain spelling-cost leaders and context leaders, not merely most frequent words.
        List<Option> ranked=new ArrayList<>(all.values());
        ranked.sort(Comparator.comparingDouble(o->o.emission-localEvidence(o.word,tokens,i,first,end,lang,model)));
        LinkedHashMap<String,Option> keep=new LinkedHashMap<>();
        for(Option o:ranked){if(keep.size()>=7)break;keep.put(o.word,o);}
        if(all.containsKey(original))keep.put(original,all.get(original));
        if(all.containsKey(current))keep.put(current,all.get(current));
        return new ArrayList<>(keep.values());
    }
    static Result revise(String input,String lang,int sensitivity,boolean includeLast,Map<Integer,String> prior,Feedback feedback){
        List<Token> tokens=new ArrayList<>();Matcher m=WORD.matcher(input);
        while(m.find())tokens.add(new Token(m.start(),m.end(),m.group()));
        int end=tokens.size();if(end==0)return new Result(input,Collections.emptyMap(),Collections.emptyList());
        int first=end-1;
        while(first>0&&end-first<MAX_WORDS&&!boundary(input.substring(tokens.get(first-1).end,tokens.get(first).start)))first--;
        boolean finish=includeLast||boundary(input.substring(tokens.get(end-1).end));
        SentenceLanguageModel model=SentenceLanguageModel.get(lang);
        List<List<Option>> lattice=new ArrayList<>();
        for(int i=first;i<end;i++){
            if(Thread.currentThread().isInterrupted())return new Result(input,prior,Collections.emptyList());
            Token t=tokens.get(i);
            boolean eligible=includeLast||i<end-1||t.end<input.length();
            lattice.add(options(input,tokens,i,first,end,eligible,lang,sensitivity,prior,feedback,model));
        }
        List<State> beam=new ArrayList<>();beam.add(new State(new Option[0],0));
        for(int i=0;i<lattice.size();i++){
            if(Thread.currentThread().isInterrupted())return new Result(input,prior,Collections.emptyList());
            List<State> next=new ArrayList<>();
            for(State state:beam)for(Option option:lattice.get(i)){
                Option[] words=Arrays.copyOf(state.words,i+1);words[i]=option;
                double cost=state.cost+increment(words,i,option,lang,model);
                if(i==lattice.size()-1&&finish)cost+=ending(words,lang,model);
                next.add(new State(words,cost));
            }
            next.sort(Comparator.comparingDouble(s->s.cost));
            beam=new ArrayList<>(next.subList(0,Math.min(BEAM,next.size())));
        }
        State winner=beam.get(0);
        List<Change> changes=new ArrayList<>();Map<Integer,String> kept=new HashMap<>();
        for(int i=first;i<end;i++){
            Token t=tokens.get(i);String original=prior.getOrDefault(t.start,t.text);
            int k=i-first;Option selected=winner.words[k];String replacement=selected.word;
            if(!replacement.equals(t.text)){
                // Check full-sentence competitors, including a counterfactual single
                // replacement that may have been pruned from the beam earlier.
                double alternative=Double.POSITIVE_INFINITY;
                for(State s:beam)if(!s.words[k].fold.equals(selected.fold))alternative=Math.min(alternative,s.cost);
                for(Option o:lattice.get(k))if(!o.word.equals(selected.word)){
                    Option[] other=winner.words.clone();other[k]=o;
                    if(!o.fold.equals(selected.fold)||o.word.equals(t.text))
                        alternative=Math.min(alternative,completeScore(other,lang,model,finish));
                }
                boolean known=WordLexicon.get(lang)!=null&&(WordLexicon.get(lang).contains(original)||("TR".equals(lang)&&WordLexicon.get(lang).likelyTurkishInflection(original)));
                double margin=known?(sensitivity==2?.65:.85):sensitivity==0?.30:sensitivity==1?(original.length()>=7?.13:.17):.07;
                if(alternative-winner.cost<margin)replacement=t.text;
            }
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
