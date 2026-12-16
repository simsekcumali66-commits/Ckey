package com.lingokeys.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Android Keystore encrypted aggregate learning state; disk operations run off the UI thread. */
final class ProfileStore {
    private static final String ALIAS="lingokeys_learning_v5";
    private static ProfileStore instance;
    private final SharedPreferences prefs;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private volatile LearningProfile profile=new LearningProfile();
    private volatile boolean ready=false,failed=false;
    private ScheduledFuture<?> pending;
    private volatile int epoch;
    static synchronized ProfileStore get(Context c){
        if(instance==null)instance=new ProfileStore(c.getApplicationContext());return instance;
    }
    private ProfileStore(Context c){
        prefs=c.getSharedPreferences("lingokeys_learning_encrypted",Context.MODE_PRIVATE);
        worker.execute(()->{
            int version=epoch;
            try{
                LearningProfile loaded=null;
                String payload=prefs.getString("blob",null),iv=prefs.getString("iv",null);
                if(payload!=null&&iv!=null){
                    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));
                    loaded=LearningProfile.decode(cipher.doFinal(Base64.decode(payload,Base64.NO_WRAP)));
                }
                synchronized(this){if(epoch==version&&loaded!=null)profile=loaded;}
            }catch(Exception ignored){failed=true;}
            finally{ready=true;}
        });
    }
    boolean ready(){return ready;}
    boolean failed(){return failed;}
    LearningProfile data(){return profile;}
    private SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        java.security.Key k=ks.getKey(ALIAS,null);if(k instanceof SecretKey)return (SecretKey)k;
        if(!create)throw new IllegalStateException("learning key missing");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setRandomizedEncryptionRequired(true).build());return g.generateKey();
    }
    synchronized void changed(){
        if(!ready)return;
        if(pending!=null)pending.cancel(false);
        final int version=epoch;final LearningProfile current=profile;
        pending=worker.schedule(()->{
            try{
                if(version!=epoch)return;
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
                String data=Base64.encodeToString(cipher.doFinal(current.encode()),Base64.NO_WRAP);
                String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
                synchronized(this){if(version==epoch){if(!prefs.edit().putString("blob",data).putString("iv",iv).commit())throw new IllegalStateException("save failed");failed=false;}}
            }catch(Exception ignored){failed=true;}
        },500,TimeUnit.MILLISECONDS);
    }
    synchronized void reset(){
        epoch++;profile=new LearningProfile();failed=false;
        if(pending!=null)pending.cancel(false);
        worker.execute(()->{synchronized(this){if(!prefs.edit().clear().commit())failed=true;}});
    }
}
