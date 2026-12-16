package com.lingokeys.keyboard;

import java.util.Arrays;

/** Standalone JVM regression check for the offline keyboard logic. */
public final class KeyboardLogicCheck {
    private static int checks=0;
    private static void check(boolean pass,String message){if(!pass)throw new AssertionError(message);checks++;}
    public static void main(String[] args){
        check(KeyboardLogic.QWERTY.length==3,"three letter rows");
        check(KeyboardLogic.QWERTY[0].length==10&&KeyboardLogic.QWERTY[1].length==9&&KeyboardLogic.QWERTY[2].length==7,"English QWERTY 10/9/7");
        check(String.join("",KeyboardLogic.QWERTY[0]).equals("qwertyuiop"),"standard first row");
        check(Arrays.asList(KeyboardLogic.alternatives("i")).contains("ı"),"Turkish dotless i");
        check(Arrays.asList(KeyboardLogic.alternatives("n")).contains("ñ"),"Spanish enye");
        check(Arrays.asList(KeyboardLogic.alternatives("c")).contains("ç"),"Turkish c cedilla");
        check(KeyboardLogic.correction("cok","TR").equals("çok"),"accent restoration");
        check(KeyboardLogic.correction("teh","EN").equals("the"),"English typo");
        check(KeyboardLogic.suggestions("guz","TR").contains("güzel"),"accent matched Turkish suggestion");
        check(KeyboardLogic.suggestions("grac","ES").contains("gracias"),"Spanish suggestion");
        check(KeyboardLogic.wordBefore("hola 😀 merha",13).equals("merha"),"word extraction");
        check(KeyboardLogic.sentenceStart("Hola. "),"sentence capitalization");
        check(!KeyboardLogic.sentenceStart("Hola "),"no capital in same sentence");
        check(KeyboardLogic.swipeCandidate("merhaba","TR").equals("merhaba"),"Turkish glide candidate");
        check(KeyboardLogic.swipeCandidate("hola","ES").equals("hola"),"Spanish glide candidate");
        check(KeyboardLogic.swipeCandidate("xyz","TR").isEmpty(),"unknown glide ignored");
        check(KeyboardLogic.ownsSuffix("prefix Hola","Hola",false,11,11),"owns exact suffix");
        check(!KeyboardLogic.ownsSuffix("prefix Hello","Hola",false,12,12),"do not replace changed suffix");
        check(!KeyboardLogic.ownsSuffix("prefix Hola","Hola",true,11,11),"do not replace active selection");
        check(!KeyboardLogic.ownsSuffix("prefix Hola","Hola",false,11,4),"do not replace when cursor moved");
        check(KeyboardLogic.previousCodePoint("a😀",3)==1,"emoji deletion moves by code point");
        check(KeyboardLogic.nextCodePoint("a😀",1)==3,"emoji cursor moves by code point");
        String[] base={"i","c","s","u","o","g"},alt={"ı","ç","ş","ü","ö","ğ"};
        for(int i=0;i<base.length;i++)check(KeyboardLogic.holdCharacter(base[i],"TR").equals(alt[i]),"direct Turkish hold "+base[i]);
        check(KeyboardLogic.holdCharacter("n","ES").equals("ñ"),"Spanish hold");
        check(KeyboardLogic.holdCharacter("i","ES").equals("í"),"Spanish i hold");
        float[] ten={1,1,1,1,1,1,1,1,1,1},nine={1,1,1,1,1,1,1,1,1};
        float[] edges=KeyboardLogic.rowHitEdges(400,ten,false);
        check(edges.length==11&&edges[0]==0&&edges[10]==400,"full width first row");
        for(int i=1;i<edges.length;i++)check(edges[i]-edges[i-1]==40,"first row no dead gaps");
        edges=KeyboardLogic.rowHitEdges(400,nine,true);
        check(edges[0]==0&&edges[1]==60&&edges[8]==340&&edges[9]==400,"short row owns both side gutters");
        KeyboardLogic.TapOrder<Integer> queue=new KeyboardLogic.TapOrder<>();
        StringBuilder emitted=new StringBuilder();boolean[] ready={false,true};
        queue.add(0);queue.add(1);queue.drain(i->ready[i],emitted::append);
        check(emitted.length()==0,"overlapping thumbs wait for earlier down");
        ready[0]=true;queue.drain(i->ready[i],emitted::append);
        check(emitted.toString().equals("01"),"opposite lift order remains down order");
        emitted.setLength(0);
        for(int i=0;i<100;i++){queue.add(7);queue.drain(n->true,emitted::append);}
        check(emitted.length()==100&&emitted.toString().chars().allMatch(c->c=='7'),"100 consecutive same-key taps not deduplicated");
        System.out.println("PASS: "+checks+" keyboard logic checks");
    }
}
