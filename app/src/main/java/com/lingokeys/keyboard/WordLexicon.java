package com.lingokeys.keyboard;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Immutable ranked offline word list; never learns from text typed by the user. */
final class WordLexicon {
    private static final Map<String,WordLexicon> ACTIVE=new java.util.concurrent.ConcurrentHashMap<>();
    static void install(String lang,WordLexicon value){ACTIVE.put(lang,value);}
    static WordLexicon get(String lang){return ACTIVE.get(lang);}
    static final class Entry {
        final String word,fold;final double penalty;final long count;final int mask;
        Entry(String word,long count){this.word=word;this.fold=KeyboardLogic.fold(word);this.count=count;this.mask=mask(fold);this.penalty=Math.max(0,Math.log10(6000000.0/Math.max(1,count)))*.12;}
    }
    private final List<Entry> entries;
    private final Map<String,List<Entry>> prefixes;
    private final Map<String,Entry> exact;
    private final Map<String,List<Entry>> folded;
    private final List<List<Entry>> byLength;
    private WordLexicon(List<Entry> words){
        words.sort((a,b)->Long.compare(b.count,a.count));
        entries=Collections.unmodifiableList(words);prefixes=new HashMap<>();exact=new HashMap<>();folded=new HashMap<>();byLength=new ArrayList<>();
        for(int i=0;i<27;i++)byLength.add(new ArrayList<>());
        for(Entry e:words){
            exact.putIfAbsent(e.word,e);folded.computeIfAbsent(e.fold,k->new ArrayList<>()).add(e);if(e.fold.length()<byLength.size())byLength.get(e.fold.length()).add(e);
            for(int n=1;n<=Math.min(5,e.fold.length());n++){
                String prefix=e.fold.substring(0,n);
                List<Entry> list=prefixes.computeIfAbsent(prefix,k->new ArrayList<>());
                if(list.size()<48)list.add(e);
            }
        }
    }
    static WordLexicon read(Reader source)throws IOException{return readAll(Collections.singletonList(source));}
    static WordLexicon readAll(List<? extends Reader> sources)throws IOException{
        Map<String,Long> unique=new LinkedHashMap<>();
        try{
            for(Reader source:sources){
                try(BufferedReader in=new BufferedReader(source)){
                    String line;
                    while((line=in.readLine())!=null){
                        int space=line.lastIndexOf(' ');if(space<=0)continue;
                        try{unique.merge(line.substring(0,space),Long.parseLong(line.substring(space+1)),Math::max);}
                        catch(NumberFormatException ignored){}
                    }
                }
            }
        }finally{for(Reader source:sources)try{source.close();}catch(IOException ignored){}}
        List<Entry> words=new ArrayList<>(unique.size());
        for(Map.Entry<String,Long> e:unique.entrySet())words.add(new Entry(e.getKey(),e.getValue()));
        return new WordLexicon(words);
    }
    private static int mask(String s){int m=0;for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c>='a'&&c<='z')m|=1<<(c-'a');}return m;}
    int size(){return entries.size();}
    private static double[] position(char c){
        String[] rows={"qwertyuiop","asdfghjkl","zxcvbnm"};
        for(int r=0;r<rows.length;r++){int x=rows[r].indexOf(c);if(x>=0)return new double[]{x+(r==0?0:r==1?.5:1.5),r};}
        return null;
    }
    private static final boolean[][] NEAR=new boolean[26][26];
    static{for(char a='a';a<='z';a++)for(char b='a';b<='z';b++){
        double[] p=position(a),q=position(b);
        NEAR[a-'a'][b-'a']=p!=null&&q!=null&&Math.abs(p[0]-q[0])<=1.25&&Math.abs(p[1]-q[1])<=1;
    }}
    static boolean neighbor(char a,char b){return a>='a'&&a<='z'&&b>='a'&&b<='z'&&NEAR[a-'a'][b-'a'];}
    // Weighted Damerau distance: adjacent substitutions and reversed taps are cheaper.
    static int distance(String a,String b){return new DistanceWorkspace(Math.max(a.length(),b.length())+1).distance(a,b);}
    // Reuse rows for all candidate comparisons; avoids tens of thousands of short-lived arrays.
    private static final class DistanceWorkspace {
        int[] prev2,prev,cur;
        DistanceWorkspace(int size){prev2=new int[size];prev=new int[size];cur=new int[size];}
        int distance(String a,String b){
            int n=b.length();for(int j=0;j<=n;j++)prev[j]=j*10;
            for(int i=1;i<=a.length();i++){
                cur[0]=i*10;char x=a.charAt(i-1);
                for(int j=1;j<=n;j++){
                    char y=b.charAt(j-1);int cost=x==y?0:neighbor(x,y)?5:13;
                    int v=Math.min(prev[j]+10,Math.min(cur[j-1]+10,prev[j-1]+cost));
                    if(i>1&&j>1&&x==b.charAt(j-2)&&a.charAt(i-2)==y)v=Math.min(v,prev2[j-2]+6);
                    cur[j]=v;
                }
                int[] swap=prev2;prev2=prev;prev=cur;cur=swap;
            }
            return prev[n];
        }
    }
    private void add(Map<String,Double> ranked,Entry e,double score,String typed){
        if(e.word.equals(typed.toLowerCase(Locale.ROOT)))return;
        String c=KeyboardLogic.matchCase(typed,e.word);
        ranked.merge(c,score+e.penalty,Math::min);
    }
    boolean contains(String typed){return exact.containsKey(typed.toLowerCase(Locale.ROOT));}
    // Turkish is productive: a valid possessive or tense form can be absent from
    // a frequency list. Treat clear stem + common suffix forms conservatively.
    boolean likelyTurkishInflection(String typed){
        String lower=typed.toLowerCase(Locale.ROOT);
        for(String suffix:new String[]{"larım","lerim","larımın","lerimin","larıma","lerime","larımıza","lerimize","larımız","lerimiz","larımdan","lerimden","ımda","imde","umda","ümde","ımdan","imden","umdan","ümden","ıma","ime","uma","üme","ımın","imin","umun","ümün","dım","dim","dum","düm","tım","tim","tum","tüm","dık","dik","duk","dük","tık","tik","tuk","tük","mışım","mişim","muşum","müşüm","mışsın","mişsin","muşsun","müşsün","yorum","yorsun","yoruz","yorsunuz","acak","ecek","acağım","eceğim","larına","lerine","larında","lerinde","lardan","lerden","lar","ler","ma","me","mı","mi","mu","mü","na","ne","nda","nde","ndan","nden"}){
            int stem=lower.length()-suffix.length();
            if(stem>=4&&lower.endsWith(suffix)&&exact.containsKey(lower.substring(0,stem)))return true;
        }
        return false;
    }
    static final class Spell {
        final String word;final int distance;final double frequencyPenalty;
        Spell(String word,int distance,double frequencyPenalty){this.word=word;this.distance=distance;this.frequencyPenalty=frequencyPenalty;}
    }
    /** Cheap, deliberately narrow alternatives for existing dictionary words. */
    List<Spell> nearKnown(String typed){
        String q=KeyboardLogic.fold(typed);List<Spell> out=new ArrayList<>();
        if(q.length()<3||q.length()>26)return out;
        Set<String> forms=new java.util.HashSet<>();forms.add(q);
        char[] chars=q.toCharArray();
        for(int i=0;i<chars.length;i++){
            char old=chars[i];
            for(char c='a';c<='z';c++)if(c!=old&&neighbor(old,c)){chars[i]=c;forms.add(new String(chars));}
            chars[i]=old;
            if(i+1<chars.length){
                char next=chars[i+1];chars[i]=next;chars[i+1]=old;forms.add(new String(chars));chars[i]=old;chars[i+1]=next;
            }
        }
        for(String form:forms){
            List<Entry> group=folded.get(form);if(group==null)continue;
            for(Entry e:group)if(!e.word.equals(typed.toLowerCase(Locale.ROOT)))out.add(new Spell(KeyboardLogic.matchCase(typed,e.word),distance(q,e.fold),e.penalty));
        }
        out.sort((a,b)->Double.compare(a.distance/10.0+a.frequencyPenalty,b.distance/10.0+b.frequencyPenalty));
        return out.size()>24?new ArrayList<>(out.subList(0,24)):out;
    }
    List<Spell> spelling(String typed,int maxCost){
        String q=KeyboardLogic.fold(typed);if(q.length()<3||q.length()>26)return Collections.emptyList();
        List<Spell> out=new ArrayList<>();
        int bits=mask(q),spread=maxCost/10,maxDiff=2*(maxCost/5),min=Math.max(1,q.length()-spread),max=Math.min(26,q.length()+spread);
        String lower=typed.toLowerCase(Locale.ROOT);DistanceWorkspace work=new DistanceWorkspace(27);
        for(int len=min;len<=max;len++)for(Entry e:byLength.get(len)){
            if(Thread.currentThread().isInterrupted())return Collections.emptyList();
            if(e.word.equals(lower)||Integer.bitCount(bits^e.mask)>maxDiff)continue;
            int d=work.distance(q,e.fold);
            if(d<=maxCost)out.add(new Spell(KeyboardLogic.matchCase(typed,e.word),d,e.penalty));
        }
        out.sort((a,b)->Double.compare(a.distance/10.0+a.frequencyPenalty,b.distance/10.0+b.frequencyPenalty));
        return out.size()>24?new ArrayList<>(out.subList(0,24)):out;
    }
    List<String> candidates(String typed){
        String q=KeyboardLogic.fold(typed);String lower=typed.toLowerCase(Locale.ROOT);
        if(q.isEmpty()||q.length()>26)return Collections.emptyList();
        Map<String,Double> ranked=new LinkedHashMap<>();
        boolean valid=exact.containsKey(lower);
        List<Entry> prefix=q.length()>5?entries:prefixes.get(q);
        if(prefix!=null)for(Entry e:prefix)if(e.fold.startsWith(q)){
            double score=e.fold.equals(q)?0.05:.95+Math.min(12,e.fold.length()-q.length())*.04;
            add(ranked,e,score,typed);
        }
        if(!valid&&q.length()>=3){
            for(Spell e:spelling(typed,q.length()>=6?20:13)){
                if(Thread.currentThread().isInterrupted())return Collections.emptyList();
                ranked.merge(e.word,e.distance/10.0+.12+e.frequencyPenalty,Math::min);
            }
        }
        List<Map.Entry<String,Double>> sorted=new ArrayList<>(ranked.entrySet());
        sorted.sort((a,b)->Double.compare(a.getValue(),b.getValue()));
        List<String> out=new ArrayList<>();
        for(Map.Entry<String,Double> e:sorted){out.add(e.getKey());if(out.size()==3)break;}
        return out;
    }
}
