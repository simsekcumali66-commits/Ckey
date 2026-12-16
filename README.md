# LingoKeys — Android DeepL çeviri klavyesi

**v0.4.0 • English QWERTY • Android 8+ • DeepL API**

Bağımsız Android IME; Gboard veya DeepL'in resmi ürünü değildir. v0.4.0 özel çeviri promptu, ayarlanabilir aksan süresi ve çevrimdışı komşu tuş önerileri ekler. v0.3.0 tek yüzeyli çoklu dokunma motoru, boşluksuz hitbox, sabit satır yüksekliği ve menüsüz Türkçe uzun basma ekler. Önceki sürümle gelen özgün açık/koyu arayüz, standart İngilizce QWERTY (10/9/7 harf), gerçek zamanlı çeviri ve yazma araçları eklendi.

## Kullanım

1. APK'yı yükle, LingoKeys'i etkinleştir ve klavye olarak seç.
2. Ayarlardan kişisel DeepL API anahtarını gir, kaydet. API anahtarı depoya veya uygulama paketine gömülmez.
3. Mesaj yazarken klavye üzerindeki **DeepL** düğmesine dokun. Varsayılan çeviri yönü TR → ES, konuşmacı erkek, muhatap kadın, samimi dil.
4. Türkçe yaz. Yaklaşık 500 ms'lik duraklamada veya kesintisiz yazarken en geç yaklaşık 1,5 saniye sonra DeepL'e çeviri isteği gönderilir; başarılı cevap mesaj alanına eklenir (ağ gecikmesi ve devam eden istekler süreyi uzatabilir). Yeni cevap yalnızca bu oturumun daha önce eklediği çevirinin yerine yazılır. API gecikmesi bağlantıya göre değişebilir.
5. Bitti/✓, son çeviriyi tamamlar ve klavye alanını yeni mesaj için hazırlar. Mesaj kendiliğinden gönderilmez.
6. Canlı çeviri ayarlardan kapatılabilir; bu durumda ↻ ile çevir, Ekle ile metni yerleştir.

Canlı çeviri ağ bağlantısı ve DeepL kotası kullanır. Her ara çeviri ayrı bir istek olabilir. İmleç başka konuma taşınırsa veya uygulama metni değiştirirse önceki metni değiştirmeyi bırakır. Şifre, kişiselleştirme kapalı alanlar ve metin dışı alanlarda canlı çeviri ve öneriler kapalıdır. Metin geçmişi tutulmaz; API anahtarı Android Keystore'da AES/GCM ile korunur.

## Yazma deneyimi

- İngilizce QWERTY harf düzeni, isteğe bağlı sayı satırı ve iki sembol sayfası.
- Varsayılan 100 ms (50–500 ms ayarlanabilir) uzun basma: i→ı, I→i, c→ç, s→ş, u→ü, o→ö, g→ğ (TR modunda); menü açmadan karakter yazılır. ES modunda İspanyolca aksanlar.
- Açık/koyu tema, titreşim, tuş sesi, harf önizlemesi.
- Shift, çift dokunmayla Caps Lock, otomatik büyük harf, çift boşlukla nokta.
- Basılı tutarak hızlı silme; boşluk tuşu üzerinde sürükleyerek imleç hareketi.
- Yerel TR/EN/ES sıklık sözlükleri (yaklaşık 13 bin kelime), komşu tuş/eksik harf/tap sırası önerileri, tercihe bağlı basit yazım düzeltme.
- Deneysel sözlük tabanlı kaydırma varsayılan olarak kapalıdır; kapsam sınırlıdır.
- Emoji paneli, kullanıcı isteğiyle panodan yapıştırma, klavye değiştirme ve ayarlar.

Öneri motoru sabit çevrimdışı sözlük ve yakın tuşlara dayalıdır; kişisel öğrenme veya mesaj geçmişi yoktur. Gboard'un geniş sözlüğü, özel algoritmaları ve tam özellik seti değildir. Dikte, tam emoji/sticker arşivi ve cihazlar arası öğrenme henüz yoktur. Cinsiyet uyumu DeepL yanıtına bağlıdır.

## Derleme ve doğrulama

Android Studio: JDK 17, Android SDK 35, Gradle 8.9. `gradle :app:assembleDebug`.
GitHub Actions: Android debug APK workflow; yerel mantık kontrolleri, APK derlemesi, imza doğrulaması, paket bilgileri, SHA-256. Çıktı `app/build/outputs/apk/debug/app-debug.apk`.

```sh
javac -d /tmp/lingokeys-check app/src/main/java/com/lingokeys/keyboard/{KeyboardLogic,WordLexicon,PromptRules}.java tools/KeyboardLogicCheck.java
java -cp /tmp/lingokeys-check com.lingokeys.keyboard.KeyboardLogicCheck
```

**Test imzası:** GitHub-hosted geçici debug imzası ilk sürümle farklı olabilir. Android güncellemeyi imza uyuşmazlığıyla reddederse önceki sürümü kaldırıp v0.4.0'ı kur; API anahtarı ve ayarlar yeniden girilir. Kişisel üretim imzası sonraki sürümler için ayrıca kurulmalıdır; anahtarlar herkese açık depoya konulmamalıdır.

Gerçek telefonda test: normal yazma, basılı tutma, büyük harf, öneri, imleç kaydırma; ardından canlı çeviri panelinde Türkçe metni yazarken seçili mesaj alanının güncellenmesi, metnin iki kez eklenmemesi, uygulama/imleç değişince eski cevabın kullanılmaması, internet yokken metnin korunması ve karşılık beklenirken mesaj göndermeme. API anahtarı olan cihazda “Yorgunum” → “Estoy cansado”, “Çok güzelsin” → “Eres muy guapa” gibi örnekleri doğrula.

## Sözlük verileri

Hermit Dave / FrequencyWords (OpenSubtitles 2018) verilerinden seçilen ve filtrelenen TR/EN/ES listeleri CC BY-SA 4.0 lisansı ile dağıtılır. Kaynak ve lisans: app/src/main/assets/lexicon/NOTICE.txt. Özel prompt yalnızca kullanıcı ayarı olarak cihazda saklanır ve özel talimatlar açıkken DeepL çeviri isteğine eklenir. Yazılan mesajlar sözlüğe eklenmez.
