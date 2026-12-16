package com.lingokeys.keyboard;

import java.util.Arrays;

/** Standalone JVM regression check for the offline keyboard logic. */
public final class KeyboardLogicCheck {
    private static int checks=0;
    private static void check(boolean pass,String message){if(!pass)throw new AssertionError(message);checks++;}
    public static void main(String[] args)throws Exception{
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
        check(!KeyboardLogic.holdReached(0,99,100,false,false),"99ms remains normal tap");
        check(KeyboardLogic.holdReached(0,100,100,false,false),"100ms triggers hold");
        check(!KeyboardLogic.holdReached(0,120,100,false,true),"overlap prevents false hold");
        check(!KeyboardLogic.holdReached(0,120,100,true,false),"movement prevents false hold");
        check(KeyboardLogic.accentHoldMs("s","TR",100)==100,"100ms Turkish hold");
        check(KeyboardLogic.accentHoldMs("s","TR",10)==50,"minimum hold");
        check(KeyboardLogic.accentHoldMs("s","TR",999)==500,"maximum hold");
        check(KeyboardLogic.accentHoldMs("q","TR",100)==350,"number alternate has slower hold");
        check(KeyboardLogic.holdOutput("i","TR",true).equals("i"),"uppercase I held writes lowercase i");
        check(KeyboardLogic.holdOutput("i","TR",false).equals("ı"),"lowercase i held writes dotless i");
        check(KeyboardLogic.holdOutput("s","TR",true).equals("Ş"),"shifted Turkish accent");
        check(KeyboardLogic.retarget(.48f,.70f,.20f,.44f),"near-border release retargets");
        check(!KeyboardLogic.retarget(.05f,.8f,.1f,.8f),"center tap is not stolen");
        check(!KeyboardLogic.retarget(.46f,.49f,.40f,.25f),"ambiguous release stays on original key");
        check(!KeyboardLogic.retarget(.50f,1.9f,.1f,1.4f),"long swipe is not a tap correction");
        check(WordLexicon.neighbor('a','s'),"adjacent key recognition");
        check(WordLexicon.neighbor('u','j'),"staggered row recognition");
        check(WordLexicon.distance("merhabs","merhaba")==5,"one neighbor typo");
        check(WordLexicon.distance("promt","prompt")==10,"missing letter");
        check(WordLexicon.distance("por","pro")==6,"transposition");
        for(String lang:new String[]{"TR","EN","ES"}){
            java.nio.file.Path directory=java.nio.file.Path.of("app/src/main/assets/lexicon");
            String lower=lang.toLowerCase(java.util.Locale.ROOT);
            java.util.List<java.io.Reader> readers=new java.util.ArrayList<>();
            try(var files=java.nio.file.Files.list(directory)){
                for(java.nio.file.Path path:files.sorted().toList()){
                    String name=path.getFileName().toString();
                    if(name.equals(lower+".txt")||name.startsWith(lower+"_")&&name.endsWith(".txt"))readers.add(java.nio.file.Files.newBufferedReader(path));
                }
            }
            WordLexicon lexicon=WordLexicon.readAll(readers);
            check(lexicon.size()>("TR".equals(lang)?48000:3000),"loaded "+lang+" dictionary");
            WordLexicon.install(lang,lexicon);
        }
        System.out.println("TR near miss: "+KeyboardLogic.suggestions("merhabs","TR"));
        System.out.println("TR missing: "+KeyboardLogic.suggestions("yapiyorjm","TR"));
        check(KeyboardLogic.suggestions("merhabs","TR").contains("merhaba"),"neighbor-key correction suggested");
        check(KeyboardLogic.suggestions("hatala","TR").size()>1,"long prefix suggestions");
        check(KeyboardLogic.nextWords("çok","TR").contains("güzel"),"stateless next-word prediction");
        check(PromptRules.combine(false,"male","female",true,"Use natural language.\nUse tú.").size()==5,"gender plus custom instructions");
        check(PromptRules.combine(true,"male","female",true,"Use natural language.").size()==2,"reverse translation prompt");
        check(PromptRules.combine(false,"male","female",false,"Keep a casual tone.").isEmpty(),"disabled prompt not sent");
        check(PromptRules.parse("  a  \n\n b ").equals(Arrays.asList("a","b")),"trim blank prompt lines");
        try{PromptRules.parse("x".repeat(301));throw new AssertionError("long prompt accepted");}catch(IllegalArgumentException expected){checks++;}
        try{PromptRules.parse("x\n".repeat(8));throw new AssertionError("too many prompt lines accepted");}catch(IllegalArgumentException expected){checks++;}
        // v0.5: calibration, bounded shifts, private feedback serialization and contextual correction.
        TouchModel touch=new TouchModel();float initial=touch.score("a",.55f,.15f);
        for(int i=0;i<30;i++)check(touch.learn("a",.55f,.15f),"guided sample "+i);
        check(touch.score("a",.55f,.15f)<initial,"known-target calibration improves score");
        check(!touch.learn("a",2f,0),"outlier touch rejected");
        check(!touch.learn("a",Float.NaN,0),"non-finite touch rejected");
        check(!TouchModel.crossMDelete(.08f,.08f),"stationary delete edge tap stays delete");
        check(!TouchModel.crossMDelete(.08f,-.10f),"ambiguous crossing stays initial key");
        check(TouchModel.crossMDelete(.08f,-.36f),"clear left slide resolves to M");
        check(TouchModel.crossMDelete(-.08f,.36f),"clear right slide resolves to delete");
        check(!TouchModel.crossMDelete(.50f,-.36f),"delete center is never stolen");
        check(KeyboardLogic.ownsCursorUpdate(15,12,12,true,true,true),"duplicate IME callback doesn't discard recent correction context");
        check(!KeyboardLogic.ownsCursorUpdate(15,12,12,false,true,true),"later external cursor move is not accepted");
        check(!KeyboardLogic.ownsCursorUpdate(15,12,14,true,true,true),"selected range not owned");
        check(KeyboardLogic.ownsCursorUpdate(-1,12,12,true,false,true),"unknown editor caret initialized from first own event");
        LearningProfile personal=new LearningProfile();
        personal.setTouch(false,touch);
        check(personal.touch(false).samples()>0&&personal.touch(true).samples()==0,"orientations separate");
        personal.react("mqtest","test","TR",true);
        personal.react("mqtest","test","TR",false);
        check(personal.weight("mqtest","test","TR")==-2,"rejected correction receives negative weight");
        byte[] serialized=personal.encode();
        check(!new String(serialized,java.nio.charset.StandardCharsets.ISO_8859_1).contains("mqtest"),"no raw correction pair serialized");
        LearningProfile restored=LearningProfile.decode(serialized);
        check(restored.weight("mqtest","test","TR")==-2&&restored.touch(false).samples()==touch.samples(),"learning roundtrip");
        try(java.io.Reader model=new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(java.nio.file.Files.newInputStream(java.nio.file.Path.of("app/src/main/assets/context/tr.tsv.gz"))),java.nio.charset.StandardCharsets.UTF_8)){
            SentenceLanguageModel.install("TR",SentenceLanguageModel.read(model));
        }
        check(SentenceLanguageModel.get("TR").size()==23834,"public corpus sentence model loaded");
        ContextCorrector.Feedback noFeedback=(a,b,l)->0;
        check(ContextCorrector.revise("merhabs ", "TR",1,false,java.util.Map.of(),noFeedback).text.equals("merhaba "),"adjacent typo automatic correction");
        check(ContextCorrector.revise("bugun cok guzel bir gun ", "TR",1,false,java.util.Map.of(),noFeedback).text.equals("bugün çok güzel bir gün "),"accent restoration and sentence context");
        check(ContextCorrector.revise("merhabs","TR",1,false,java.util.Map.of(),noFeedback).text.equals("merhabs"),"unfinished word not corrected");
        check(ContextCorrector.revise("merhabs","TR",1,true,java.util.Map.of(),noFeedback).text.equals("merhaba"),"explicit sentence finish checks final word");
        check(ContextCorrector.revise("merhabs bir iki üç dört beş altı ","TR",1,false,java.util.Map.of(),noFeedback).text.startsWith("merhaba"),"whole current sentence revisits older words");
        check(ContextCorrector.revise("merhabs bir iki üç dört beş altı.","TR",1,true,java.util.Map.of(),noFeedback).text.startsWith("merhaba"),"sentence boundary checks entire recent sentence");
        check(ContextCorrector.revise("teşekkue ederim ","TR",1,false,java.util.Map.of(),noFeedback).text.equals("teşekkür ederim "),"right-side phrase context");
        check(ContextCorrector.revise("merhabs ","TR",1,false,java.util.Map.of(),(a,b,l)->-9).text.equals("merhabs "),"rejected correction not repeated");
        check(ContextCorrector.revise("Ben Adana'ya gittim.","TR",1,true,java.util.Map.of(),noFeedback).text.equals("Ben Adana'ya gittim."),"proper name and apostrophe preserved");
        check(ContextCorrector.revise("abc@merhabs.com ","TR",1,true,java.util.Map.of(),noFeedback).text.equals("abc@merhabs.com "),"email protected from correction");
        check(ContextCorrector.revise("http://merhabs.com ","TR",1,true,java.util.Map.of(),noFeedback).text.equals("http://merhabs.com "),"URL protected from correction");
        check(ContextCorrector.revise("yarrak ","TR",1,true,java.util.Map.of(),noFeedback).text.equals("yarrak "),"deliberate profanity preserved");
        WordLexicon.install("TEST",WordLexicon.read(new java.io.StringReader("gun 6000000\ngul 6000000\nbir 6000000\nsessiz 6000000\nsonra 6000000\nbaska 6000000\nyine 6000000\ntakvim 6000000\nbahce 6000000\n")));
        SentenceLanguageModel.install("TEST",SentenceLanguageModel.read(new java.io.StringReader("C\tgun\ttakvim\t250\nC\tbahce\tgul\t250\n")));
        String longPrefix="gum bir sessiz sonra baska yine ";
        ContextCorrector.Result dated=ContextCorrector.revise(longPrefix+"takvim ", "TEST",1,false,java.util.Map.of(),noFeedback);
        check(dated.text.startsWith("gun "), "distant sentence context selects date candidate");
        ContextCorrector.Result garden=ContextCorrector.revise(longPrefix+"bahce", "TEST",1,false,java.util.Map.of(),noFeedback);
        check(garden.text.startsWith("gul ")&&garden.text.endsWith("bahce"), "distant unfinished word changes earlier candidate without rewriting current word");
        ContextCorrector.Result reselected=ContextCorrector.revise(dated.text.replace("takvim ","bahce "), "TEST",1,false,dated.originals,noFeedback);
        check(reselected.text.startsWith("gul "), "original typo retained for later re-selection");
        check(ContextCorrector.revise("Bugün hava çok güzel olduğu için arkadaşımla beraber sahilde yürüyüşe çıktım ve eve döndüğümde yarın yapacağım önemli toplantı için notlarıma göz gezdirdim ", "TR",1,false,java.util.Map.of(),noFeedback).text.equals("Bugün hava çok güzel olduğu için arkadaşımla beraber sahilde yürüyüşe çıktım ve eve döndüğümde yarın yapacağım önemli toplantı için notlarıma göz gezdirdim "), "valid sentence is preserved in balanced mode");
        SentenceLanguageModel.install("TEST",SentenceLanguageModel.read(new java.io.StringReader("C\tgun\ttakvim\t180\nC\tbahce\tgul\t250\nC\tgul\tsessiz\t20\n")));
        ContextCorrector.Result earlier=ContextCorrector.revise(longPrefix+"takvim ", "TEST",1,false,java.util.Map.of(),noFeedback);
        check(earlier.text.startsWith("gun "), "initial evidence makes a correction");
        ContextCorrector.Result appended=ContextCorrector.revise(earlier.text+"bahce bahce ", "TEST",1,false,earlier.originals,noFeedback);
        check(appended.text.startsWith("gul "), "newly appended context revisits already corrected distant word");
        check(ContextCorrector.revise("merhabs. Bir iki üç ", "TR",1,false,java.util.Map.of(),noFeedback).text.startsWith("merhabs."), "previous sentence left untouched");
        check(KeyboardLogic.suggestions("ya","TR").stream().noneMatch(ContextCorrector::blocked),"suggestions exclude blocked candidate words");
        check(KeyboardLogic.suggestions("ya","TR").equals(KeyboardLogic.suggestions("ya","TR")),"public suggestions independent of learning data");
        check(WordLexicon.get("TR").contains("kelimeyi")&&WordLexicon.get("TR").contains("basıyorum")&&WordLexicon.get("TR").contains("yazdıktan"),"inflected Turkish forms present");
        check(ContextCorrector.revise("test edigorhm ama ","TR",1,false,java.util.Map.of(),noFeedback).text.equals("test ediyorum ama "),"two nearby-key errors corrected inside sentence");
        check(ContextCorrector.revise("kelimegi yszdiktsn sonra ","TR",1,false,java.util.Map.of(),noFeedback).text.equals("kelimeyi yazdıktan sonra "),"long inflected forms corrected");
        check(ContextCorrector.revise("tuşuna basitorhm ","TR",1,false,java.util.Map.of(),noFeedback).text.equals("tuşuna basıyorum "),"multiple errors in conjugated verb corrected");
        check(ContextCorrector.revise("test edigorhm şimdi başka kelime","TR",1,false,java.util.Map.of(),noFeedback).text.equals("test ediyorum şimdi başka kelime"),"earlier error corrected before unfinished fifth word");
        check(ContextCorrector.revise("test edigorhm ama ","TR",1,false,java.util.Map.of(),(a,b,l)->-9).text.equals("test edigorhm ama "),"undo rejection still respected with stronger correction");
        System.out.println("PASS: "+checks+" keyboard logic checks");
    }
}
