package com.lingokeys.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Preferences are device-local. API credentials are encrypted by Android Keystore. */
final class Prefs {
    private static final String ALIAS="lingokeys_deepl_v1";
    private final SharedPreferences prefs;
    Prefs(Context c) { prefs=c.getSharedPreferences("lingokeys_settings",Context.MODE_PRIVATE); }
    String speaker(){ return prefs.getString("speaker","male"); }
    String recipient(){ return prefs.getString("recipient","female"); }
    String tone(){ return prefs.getString("tone","casual"); }
    boolean live(){ return prefs.getBoolean("live_v2",true); }
    boolean vibration(){ return prefs.getBoolean("vibration",true); }
    boolean sound(){ return prefs.getBoolean("key_sound",false); }
    boolean previews(){ return prefs.getBoolean("key_previews",true); }
    boolean suggestions(){ return prefs.getBoolean("suggestions",true); }
    boolean autoCaps(){ return prefs.getBoolean("auto_caps",true); }
    boolean doubleSpace(){ return prefs.getBoolean("double_space",true); }
    boolean numberRow(){ return prefs.getBoolean("number_row",false); }
    boolean dark(){ return prefs.getBoolean("dark_keyboard",false); }
    boolean glide(){return prefs.getBoolean("glide_v3",false);}
    boolean autoCorrect(){ return prefs.getBoolean("auto_correct",false); }
    String typingLanguage(){return prefs.getString("typing_language","TR");}
    void typingLanguage(String value){prefs.edit().putString("typing_language",value).apply();}
    void saveTyping(boolean vibration,boolean sound,boolean previews,boolean suggestions,boolean autoCaps,
            boolean doubleSpace,boolean numberRow,boolean dark,boolean autoCorrect,boolean glide){
        prefs.edit().putBoolean("vibration",vibration).putBoolean("key_sound",sound).putBoolean("key_previews",previews)
            .putBoolean("suggestions",suggestions).putBoolean("auto_caps",autoCaps).putBoolean("double_space",doubleSpace)
            .putBoolean("number_row",numberRow).putBoolean("dark_keyboard",dark).putBoolean("auto_correct",autoCorrect).putBoolean("glide_v3",glide).apply();
    }
    int holdMs(){return Math.max(50,Math.min(500,prefs.getInt("hold_ms",100)));}
    boolean adaptive(){return prefs.getBoolean("adaptive_v5",true);}
    boolean learning(){return prefs.getBoolean("learning_v5",true);}
    boolean contextual(){return prefs.getBoolean("context_v5",true);}
    int sensitivity(){return Math.max(0,Math.min(2,prefs.getInt("sensitivity_v5",1)));}
    int holdFor(String key){return Math.max(50,Math.min(500,prefs.getInt("hold_v5_"+key,"i".equals(key)?Math.max(holdMs(),170):holdMs())));}
    void saveLearning(boolean adaptive,boolean learning,boolean contextual,int sensitivity,int[] delays){
        SharedPreferences.Editor e=prefs.edit().putBoolean("adaptive_v5",adaptive).putBoolean("learning_v5",learning).putBoolean("context_v5",contextual).putInt("sensitivity_v5",sensitivity);
        String keys="icsuog";for(int i=0;i<keys.length();i++)e.putInt("hold_v5_"+keys.charAt(i),delays[i]);e.apply();
    }
    String prompt(){return prefs.getString("custom_prompt","");}
    void savePrompt(String value,int holdMs){prefs.edit().putString("custom_prompt",value).putInt("hold_ms",holdMs).apply();}
    boolean instructions(){ return prefs.getBoolean("instructions",true); }
    void speaker(String value){ prefs.edit().putString("speaker",value).apply(); }
    void recipient(String value){ prefs.edit().putString("recipient",value).apply(); }
    void save(String speaker,String recipient,String tone,boolean live,boolean instructions){
        prefs.edit().putString("speaker",speaker).putString("recipient",recipient)
                .putString("tone",tone).putBoolean("live_v2",live).putBoolean("instructions",instructions).apply();
    }
    boolean hasKey(){return prefs.contains("key_data") && prefs.contains("key_iv");}
    private SecretKey secret(boolean create) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        java.security.Key key=store.getKey(ALIAS,null);
        if(key instanceof SecretKey) return (SecretKey)key;
        if(!create) throw new IllegalStateException("API anahtarı yeniden girilmeli.");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    synchronized void setKey(String key) throws Exception {
        if(key.isEmpty()){clearKey();return;}
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,secret(true));
        String data=Base64.encodeToString(c.doFinal(key.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
        String iv=Base64.encodeToString(c.getIV(),Base64.NO_WRAP);
        if(!prefs.edit().putString("key_data",data).putString("key_iv",iv).commit())
            throw new IllegalStateException("API anahtarı kaydedilemedi.");
    }
    synchronized String getKey() throws Exception {
        if(!hasKey()) return "";
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,secret(false),new GCMParameterSpec(128,Base64.decode(prefs.getString("key_iv",""),Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(prefs.getString("key_data",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }
    synchronized void clearKey(){ prefs.edit().remove("key_data").remove("key_iv").apply(); }
}
