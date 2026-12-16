package com.lingokeys.keyboard;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Immutable public-corpus statistics; no personal text is used for training. */
final class SentenceLanguageModel {
    private static final Map<String,SentenceLanguageModel> ACTIVE=new ConcurrentHashMap<>();
    private static final SentenceLanguageModel EMPTY=new SentenceLanguageModel();
    private final Map<String,Float> pairs=new HashMap<>(),triples=new HashMap<>(),links=new HashMap<>();
    static void install(String lang,SentenceLanguageModel model){ACTIVE.put(lang,model);}
    static SentenceLanguageModel get(String lang){return ACTIVE.getOrDefault(lang,EMPTY);}
    static SentenceLanguageModel read(Reader source)throws IOException{
        SentenceLanguageModel model=new SentenceLanguageModel();
        try(BufferedReader in=new BufferedReader(source)){
            String line;while((line=in.readLine())!=null){
                String[] a=line.split("\t");if(a.length<4)continue;
                try{
                    float value=Integer.parseInt(a[a.length-1])/100f;
                    if(value<=0||value>5)continue;
                    if(a[0].equals("B")&&a.length==4)model.pairs.put(key(a[1],a[2]),value);
                    else if(a[0].equals("T")&&a.length==5)model.triples.put(key(a[1],a[2])+"\t"+a[3],value);
                    else if(a[0].equals("C")&&a.length==4)model.links.put(ordered(a[1],a[2]),value);
                }catch(NumberFormatException ignored){}
            }
        }
        return model;
    }
    private static String key(String a,String b){return a+"\t"+b;}
    private static String ordered(String a,String b){return a.compareTo(b)<=0?key(a,b):key(b,a);}
    int size(){return pairs.size()+triples.size()+links.size();}
    float bigram(String a,String b){return pairs.getOrDefault(key(a,b),0f);}
    float trigram(String a,String b,String c){return triples.getOrDefault(key(a,b)+"\t"+c,0f);}
    float association(String a,String b){return a.equals(b)?0:links.getOrDefault(ordered(a,b),0f);}
}
