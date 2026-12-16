package com.lingokeys.keyboard;

import java.util.ArrayList;
import java.util.List;

/** DeepL accepts up to ten instructions, each at most 300 characters. */
final class PromptRules {
    static final int MAX_USER_RULES=7,MAX_RULE_LENGTH=300;
    static List<String> parse(String prompt){
        List<String> out=new ArrayList<>();
        for(String raw:prompt.split("\\R")){
            String line=raw.trim();if(line.isEmpty())continue;
            if(line.codePointCount(0,line.length())>MAX_RULE_LENGTH)throw new IllegalArgumentException("Her prompt satırı en fazla 300 karakter olabilir.");
            if(out.size()>=MAX_USER_RULES)throw new IllegalArgumentException("En fazla 7 prompt satırı ekleyebilirsin.");
            out.add(line);
        }
        return out;
    }
    static List<String> combine(boolean reverse,String speaker,String recipient,boolean enabled,String prompt){
        List<String> rules=new ArrayList<>();
        if(!enabled)return rules;
        if(!reverse){
            if(!speaker.equals("unspecified"))rules.add("Use "+(speaker.equals("male")?"masculine":"feminine")+" grammatical forms when the speaker refers to themself.");
            if(!recipient.equals("unspecified"))rules.add("Use "+(recipient.equals("male")?"masculine":"feminine")+" grammatical forms when addressing or referring to the recipient.");
        }
        rules.add("Preserve the original meaning. Do not add commentary or information.");
        rules.addAll(parse(prompt));
        return rules;
    }
}
