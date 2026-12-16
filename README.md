# LingoKeys — Android DeepL çeviri klavyesi

**v0.5.1 • English QWERTY • Android 8+ • DeepL API**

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
- Yerel TR/EN/ES sıklık sözlükleri (yaklaşık 56 bin kelime), komşu tuş/eksik harf/tap sırası önerileri, tercihe bağlı basit yazım düzeltme.
- Deneysel sözlük tabanlı kaydırma varsayılan olarak kapalıdır; kapsam sınırlıdır.
- Emoji paneli, kullanıcı isteğiyle panodan yapıştırma, klavye değiştirme ve ayarlar.

Öneri motoru sabit çevrimdışı sözlük ve yakın tuşlara dayalıdır; kişisel öğrenme veya mesaj geçmişi yoktur. Gboard'un geniş sözlüğü, özel algoritmaları ve tam özellik seti değildir. Dikte, tam emoji/sticker arşivi ve cihazlar arası öğrenme henüz yoktur. Cinsiyet uyumu DeepL yanıtına bağlıdır.

## Derleme ve doğrulama

Android Studio: JDK 17, Android SDK 35, Gradle 8.9. `gradle :app:assembleDebug`.
GitHub Actions: Android debug APK workflow; yerel mantık kontrolleri, APK derlemesi, imza doğrulaması, paket bilgileri, SHA-256. Çıktı `app/build/outputs/apk/debug/app-debug.apk`.

```sh
javac -d /tmp/lingokeys-check app/src/main/java/com/lingokeys/keyboard/{KeyboardLogic,WordLexicon,PromptRules,TouchModel,LearningProfile,ContextCorrector}.java tools/KeyboardLogicCheck.java
java -cp /tmp/lingokeys-check com.lingokeys.keyboard.KeyboardLogicCheck
```

**Test imzası:** GitHub-hosted geçici debug imzası ilk sürümle farklı olabilir. Android güncellemeyi imza uyuşmazlığıyla reddederse önceki sürümü kaldırıp v0.5.1'ı kur; API anahtarı ve ayarlar yeniden girilir. Kişisel üretim imzası sonraki sürümler için ayrıca kurulmalıdır; anahtarlar herkese açık depoya konulmamalıdır.

Gerçek telefonda test: normal yazma, basılı tutma, büyük harf, öneri, imleç kaydırma; ardından canlı çeviri panelinde Türkçe metni yazarken seçili mesaj alanının güncellenmesi, metnin iki kez eklenmemesi, uygulama/imleç değişince eski cevabın kullanılmaması, internet yokken metnin korunması ve karşılık beklenirken mesaj göndermeme. API anahtarı olan cihazda “Yorgunum” → “Estoy cansado”, “Çok güzelsin” → “Eres muy guapa” gibi örnekleri doğrula.

## Sözlük verileri

Hermit Dave / FrequencyWords (OpenSubtitles 2018) verilerinden seçilen ve filtrelenen TR/EN/ES listeleri CC BY-SA 4.0 lisansı ile dağıtılır. Kaynak ve lisans: app/src/main/assets/lexicon/NOTICE.txt. Özel prompt yalnızca kullanıcı ayarı olarak cihazda saklanır ve özel talimatlar açıkken DeepL çeviri isteğine eklenir. Yazılan mesajlar sözlüğe eklenmez.

## v0.5.0: kişisel dokunma ve çevrimdışı düzeltme

- Ayarlar → Kişisel yazma motoru → Dokunma kalibrasyonu: gösterilen sabit örnek metni doğal hızda yaz. İlk tur harf merkezlerini öğrenir, ayrı doğrulama turu aynı dokunuşlarda eski ve yeni alanların hata oranını karşılaştırır. İstersen sonucu kaydet. Dikey/yatay profiller ayrıdır; tuş çizimleri değişmez.
- M/silme sınırı, sağ/alt kenar başlangıç bias'ı, sınırlı (en çok yaklaşık 0,32 tuş genişliği ve 0,30 satır yüksekliği) adaptif merkezler, gerçek dokunuşla öğrenme. Silme merkezine dokunmak silme olarak kalır.
- Altı Türkçe aksan için ayrı 50–500 ms uzun basma ayarı; i için 170 ms, diğerleri varsayılan 100 ms.
- Çevrimdışı sıklık sözlüğü, yakın tuş/düzenleme mesafesi ve küçük sabit sözcük çifti modeli: boşlukta son 5 tamamlanmış kelime, cümle sonu/çeviriyi bitirme sırasında son cümle (normal girişte yalnızca klavyenin mevcut oturuma ait son 240 karakteri, en fazla 60 kelime) kontrol edilir. Bu tam kapsamlı bir üretken dil modeli değildir; bilinmeyen/kararsız sözcükler korunur.
- Düzeltme hassasiyeti, geri alma (↶) ve kişisel tercihler. Öğrenme öneri çubuğunu etkilemez; öneri çubuğunda temel küfür filtresi vardır ve bilerek yazılan metin değiştirilmez. Filtre kapsamlı bir içerik sınıflandırıcısı değildir.
- Öğrenilen harf merkezi istatistikleri ve tuzlu düzeltme çifti özetleri, Android Keystore AES-GCM ile yerelde saklanır. Ham dokunma listesi ve sohbet geçmişi diske yazılmaz; korumalı alanlarda öğrenme ve düzeltme kapalıdır. Ayarlardan profil sıfırlanabilir. Derleme testleri fiziksel cihaz ölçümü değildir; gerçek kalibrasyon sonuçları telefonda doğrulanmalıdır.

## v0.5.1: düzeltme kapsamı ve silme tuşu

Türkçe sözlük yaklaşık 49.239 farklı kelimeye genişletildi (İngilizce ve İspanyolca dahil yaklaşık 56.194). Corpus listesi parçaları ve sık çekimli ek formlar uygulama içinde çevrimdışı yüklenir. Sözlükteki komşu tuş tabanlı mesafe araması çalışma dizilerini yeniden kullanır; düzeltme işlemleri arka planda kalır. Uzun kelimelerde birden çok yakın tuş hatasını düzeltebilen eşiğe geçildi. Önceki tamamlanmış kelimeler, sonraki kelime henüz bitmemişken kısa bir yazma duraklamasında da kontrol edilir; uygulamanın mevcut metnini değiştirmeden önce IME'nin eklediği tam son ek doğrulanır.

Silme tuşunun hiçbir sabit dokunma alanı M'ye aktarılmaz. Yalnızca iki alan arasındaki belirgin, kısa ve karşı tarafa geçen parmak hareketi ilk seçimi değiştirebilir; silme merkezindeki basışlar silme olarak kalır.

## 0.6.0 — Sentence-level correction
The Turkish offline model jointly ranks competing spellings using the current
sentence, rather than independent words or a five-word window. The beam search
uses adjacent pairs, triples and non-adjacent word associations. A later word can
revise an earlier automatic choice; original spellings are retained in the
current editing session for this purpose. Unfinished words are context only.
Known words are changed conservatively; exact editor ownership and undo rejection
remain enforced. Evaluates up to 80 words and 1,536 IME-owned characters in the
normal editor. English and Spanish retain lightweight phrase scoring, not the
trained Turkish model. This is a compact statistical model, not an LLM.

Model: 18,408 public Turkish sentences from
[UD Turkish BOUN](https://github.com/UniversalDependencies/UD_Turkish-BOUN) and
[UD Turkish Kenet](https://github.com/UniversalDependencies/UD_Turkish-Kenet).
The derived model is CC BY-SA 4.0; see
[model attribution](app/src/main/assets/context/NOTICE.txt).
No private user message is used to build the corpus or sent out for correction.
