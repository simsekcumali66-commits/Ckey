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
    boolean live(){ return prefs.getBoolean("live",false); }
    boolean instructions(){ return prefs.getBoolean("instructions",true); }
    void speaker(String value){ prefs.edit().putString("speaker",value).apply(); }
    void recipient(String value){ prefs.edit().putString("recipient",value).apply(); }
    void save(String speaker,String recipient,String tone,boolean live,boolean instructions){
        prefs.edit().putString("speaker",speaker).putString("recipient",recipient)
                .putString("tone",tone).putBoolean("live",live).putBoolean("instructions",instructions).apply();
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
