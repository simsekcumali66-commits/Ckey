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

/** Immutable ranked offline word list; never learns from text typed by the user. */
final class WordLexicon {
    private static final Map<String,WordLexicon> ACTIVE=new java.util.concurrent.ConcurrentHashMap<>();
    static void install(String lang,WordLexicon value){ACTIVE.put(lang,value);}
    static WordLexicon get(String lang){return ACTIVE.get(lang);}
    static final class Entry {
        final String word,fold;final double penalty;
        Entry(String word,long count){this.word=word;this.fold=KeyboardLogic.fold(word);this.penalty=Math.max(0,Math.log10(6000000.0/Math.max(1,count)))*.12;}
    }
    private final List<Entry> entries;
    private final Map<String,List<Entry>> prefixes;
    private final Map<String,Entry> exact;
    private WordLexicon(List<Entry> words){
        entries=Collections.unmodifiableList(words);prefixes=new HashMap<>();exact=new HashMap<>();
        for(Entry e:words){
            exact.putIfAbsent(e.word,e);
            for(int n=1;n<=Math.min(5,e.fold.length());n++){
                String prefix=e.fold.substring(0,n);
                List<Entry> list=prefixes.computeIfAbsent(prefix,k->new ArrayList<>());
                if(list.size()<48)list.add(e);
            }
        }
    }
    static WordLexicon read(Reader source)throws IOException{
        List<Entry> words=new ArrayList<>();
        try(BufferedReader in=new BufferedReader(source)){
            String line;
            while((line=in.readLine())!=null){
                int space=line.lastIndexOf(' ');if(space<=0)continue;
                try{words.add(new Entry(line.substring(0,space),Long.parseLong(line.substring(space+1))));}
                catch(NumberFormatException ignored){}
            }
        }
        return new WordLexicon(words);
    }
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
    static int distance(String a,String b){
        int n=b.length();int[] prev2=new int[n+1],prev=new int[n+1],cur=new int[n+1];
        for(int j=0;j<=n;j++)prev[j]=j*10;
        for(int i=1;i<=a.length();i++){
            cur[0]=i*10;
            for(int j=1;j<=n;j++){
                char x=a.charAt(i-1),y=b.charAt(j-1);
                int cost=x==y?0:neighbor(x,y)?5:13;
                cur[j]=Math.min(prev[j]+10,Math.min(cur[j-1]+10,prev[j-1]+cost));
                if(i>1&&j>1&&x==b.charAt(j-2)&&a.charAt(i-2)==y)cur[j]=Math.min(cur[j],prev2[j-2]+6);
            }
            int[] swap=prev2;prev2=prev;prev=cur;cur=swap;
        }
        return prev[n];
    }
    private void add(Map<String,Double> ranked,Entry e,double score,String typed){
        if(e.word.equals(typed.toLowerCase(Locale.ROOT)))return;
        String c=KeyboardLogic.matchCase(typed,e.word);
        ranked.merge(c,score+e.penalty,Math::min);
    }
    boolean contains(String typed){return exact.containsKey(typed.toLowerCase(Locale.ROOT));}
    static final class Spell {
        final String word;final int distance;final double frequencyPenalty;
        Spell(String word,int distance,double frequencyPenalty){this.word=word;this.distance=distance;this.frequencyPenalty=frequencyPenalty;}
    }
    List<Spell> spelling(String typed,int maxCost){
        String q=KeyboardLogic.fold(typed);if(q.length()<3||q.length()>26)return Collections.emptyList();
        List<Spell> out=new ArrayList<>();
        for(Entry e:entries){
            if(Thread.currentThread().isInterrupted())return Collections.emptyList();
            if(Math.abs(e.fold.length()-q.length())>maxCost/10||e.word.equals(typed.toLowerCase(Locale.ROOT)))continue;
            int d=distance(q,e.fold);
            if(d<=maxCost)out.add(new Spell(KeyboardLogic.matchCase(typed,e.word),d,e.penalty));
        }
        out.sort((a,b)->Double.compare(a.distance/10.0+a.frequencyPenalty,b.distance/10.0+b.frequencyPenalty));
        return out.size()>18?new ArrayList<>(out.subList(0,18)):out;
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
            for(Entry e:entries){
                if(Thread.currentThread().isInterrupted())return Collections.emptyList();
                if(Math.abs(e.fold.length()-q.length())>2||e.fold.startsWith(q))continue;
                int d=distance(q,e.fold),limit=q.length()>=6?20:13;
                if(d<=limit)add(ranked,e,d/10.0+.12,typed);
            }
        }
        List<Map.Entry<String,Double>> sorted=new ArrayList<>(ranked.entrySet());
        sorted.sort((a,b)->Double.compare(a.getValue(),b.getValue()));
        List<String> out=new ArrayList<>();
        for(Map.Entry<String,Double> e:sorted){out.add(e.getKey());if(out.size()==3)break;}
        return out;
    }
}
