package com.lingokeys.keyboard;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;

/** No analytics, logging, or background translation. Calls are made only by the active translation panel. */
final class DeepLClient {
    static final class ApiException extends IOException {
        final int status;
        ApiException(int status,String message){super(message);this.status=status;}
    }
    static JSONObject body(String text,boolean reverse,String speaker,String recipient,String tone,boolean instructions) throws Exception {
        JSONObject j=new JSONObject();
        j.put("text",new JSONArray().put(text));
        j.put("source_lang",reverse?"ES":"TR"); j.put("target_lang",reverse?"TR":"ES");
        if(!reverse){
            // Context is descriptive source-language content, not an imperative prompt.
            String who=speaker.equals("male")?"erkek":speaker.equals("female")?"kadın":"kişi";
            String other=recipient.equals("male")?"erkek":recipient.equals("female")?"kadın":"kişi";
            if(!speaker.equals("unspecified") && !recipient.equals("unspecified"))
                j.put("context","Bu mesajı bir "+who+" yazıyor. Mesajı okuyan ve hitap edilen kişi bir "+other+".");
            else if(!speaker.equals("unspecified")) j.put("context","Bu mesajı yazan kişi bir "+who+".");
            else if(!recipient.equals("unspecified")) j.put("context","Bu mesajın hitap ettiği kişi bir "+other+".");
            if(tone.equals("casual")) j.put("formality","prefer_less");
            else if(tone.equals("formal")) j.put("formality","prefer_more");
            if(instructions){
                JSONArray rules=new JSONArray();
                if(!speaker.equals("unspecified")) rules.put("Use "+(speaker.equals("male")?"masculine":"feminine")+" grammatical forms when the speaker refers to themself.");
                if(!recipient.equals("unspecified")) rules.put("Use "+(recipient.equals("male")?"masculine":"feminine")+" grammatical forms when addressing or referring to the recipient.");
                rules.put("Preserve the original meaning. Do not add commentary or information.");
                j.put("custom_instructions",rules);
            }
        }
        return j;
    }
    static String translate(String apiKey,String text,boolean reverse,String speaker,String recipient,String tone,boolean instructions) throws Exception {
        if(apiKey.isEmpty()) throw new IllegalArgumentException("Önce ayarlardan DeepL API anahtarını gir.");
        if(text.trim().isEmpty()) throw new IllegalArgumentException("Çevrilecek metni yaz.");
        if(text.length()>4000) throw new IllegalArgumentException("Metin 4.000 karakteri aşamaz.");
        String host=apiKey.endsWith(":fx")?"api-free.deepl.com":"api.deepl.com";
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://"+host+"/v2/translate").openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000); c.setReadTimeout(18000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Authorization","DeepL-Auth-Key "+apiKey);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            byte[] data=body(text,reverse,speaker,recipient,tone,instructions).toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            int status=c.getResponseCode();
            if(status!=200) throw new ApiException(status,errorMessage(status,instructions));
            try(InputStream input=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n,total=0;
                while((n=input.read(buffer))!=-1){total+=n;if(total>256000)throw new IOException("Çeviri yanıtı çok büyük.");out.write(buffer,0,n);}
                return new JSONObject(out.toString("UTF-8")).getJSONArray("translations").getJSONObject(0).getString("text");
            }
        } finally {c.disconnect();}
    }
    static String errorMessage(int status, boolean instructions){
        switch(status){
            case 400: return instructions?"DeepL talebi kabul etmedi. Ayarlardan özel talimatları kapatıp yeniden dene.":"DeepL bu çeviri talebini kabul etmedi.";
            case 401: case 403: return "API anahtarını/planını kontrol et. Özel talimat açıksa kapatıp yeniden dene.";
            case 429: return "Çok fazla istek gönderildi. Biraz bekleyip tekrar dene.";
            case 456: return "DeepL çeviri kotası doldu.";
            default: return "DeepL bağlantı hatası ("+status+"). Tekrar dene.";
        }
    }
}
