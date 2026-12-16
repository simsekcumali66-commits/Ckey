package com.lingokeys.keyboard;

import java.io.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** No message strings are serialized. Feedback is a salted digest of a correction pair. */
final class LearningProfile {
    private TouchModel portrait=new TouchModel(),landscape=new TouchModel();
    private byte[] salt=new byte[24];
    private final Map<String,Integer> feedback=new HashMap<>();
    private long accepted,rejected;
    LearningProfile(){new SecureRandom().nextBytes(salt);}
    synchronized TouchModel touch(boolean wide){return wide?landscape:portrait;}
    synchronized void setTouch(boolean wide,TouchModel model){if(wide)landscape=model.copy();else portrait=model.copy();}
    private String digest(String from,String to,String lang){
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");d.update(salt);
            d.update((lang+"\u0001"+from.toLowerCase(java.util.Locale.ROOT)+"\u0001"+to.toLowerCase(java.util.Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
            StringBuilder h=new StringBuilder();for(byte b:d.digest()){int n=b&255;h.append(Character.forDigit(n>>>4,16)).append(Character.forDigit(n&15,16));}return h.toString();
        }catch(java.security.GeneralSecurityException e){throw new IllegalStateException(e);}
    }
    synchronized int weight(String from,String to,String lang){return feedback.isEmpty()?0:feedback.getOrDefault(digest(from,to,lang),0);}
    synchronized void react(String from,String to,String lang,boolean yes){
        if(from.isEmpty()||to.isEmpty()||from.length()>32||to.length()>32||from.equals(to))return;
        String key=digest(from,to,lang);
        if(feedback.size()>=512&&!feedback.containsKey(key))feedback.remove(feedback.keySet().iterator().next());
        int value=feedback.getOrDefault(key,0)+(yes?1:-3);
        feedback.put(key,Math.max(-9,Math.min(6,value)));
        if(yes)accepted++;else rejected++;
    }
    synchronized long accepted(){return accepted;}
    synchronized long rejected(){return rejected;}
    synchronized byte[] encode()throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(0x4c4b3501);out.write(salt);portrait.write(out);landscape.write(out);
            out.writeLong(accepted);out.writeLong(rejected);out.writeInt(feedback.size());
            for(Map.Entry<String,Integer> e:feedback.entrySet()){out.writeUTF(e.getKey());out.writeInt(e.getValue());}
        }return bytes.toByteArray();
    }
    static LearningProfile decode(byte[] bytes)throws IOException{
        LearningProfile p=new LearningProfile();
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=0x4c4b3501)throw new IOException("invalid profile");
            in.readFully(p.salt);p.portrait=TouchModel.read(in);p.landscape=TouchModel.read(in);
            p.accepted=Math.max(0,in.readLong());p.rejected=Math.max(0,in.readLong());
            int n=in.readInt();if(n<0||n>512)throw new IOException("invalid feedback");
            for(int i=0;i<n;i++){String s=in.readUTF();int v=in.readInt();if(!s.matches("[0-9a-f]{64}"))throw new IOException("invalid digest");p.feedback.put(s,Math.max(-9,Math.min(6,v)));}
        }return p;
    }
}
