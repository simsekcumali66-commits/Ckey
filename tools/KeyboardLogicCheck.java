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
        System.out.println("PASS: "+checks+" keyboard logic checks");
    }
}
