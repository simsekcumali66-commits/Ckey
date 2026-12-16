# LingoKeys – Android çeviri klavyesi

Sürüm 0.1.0 • Yerel Android InputMethodService • Java 17 • Android 8.0+

Kendi DeepL API anahtarını kullanarak Türkçe ve İspanyolca arasında mesaj çevirir. Varsayılan konuşmacı **erkek**, muhatap **kadın** ve konuşma biçimi **samimi**. Gboard'dan bağımsız, özgün bir Android klavyesidir; Google veya DeepL'in resmî uygulaması değildir.

## İlk sürüm

- Türkçe Q, sayılar, noktalama, büyük harf, silme ve boşluk.
- Çeviri panelinde Türkçe → İspanyolca ve İspanyolca → Türkçe. Ters yönde İspanyolca harf düzeni ve sembol ekranında aksanlı harfler bulunur.
- Konuşan kişi / muhatap cinsiyeti: erkek, kadın veya belirtme. Seçimler cihazda kalıcıdır.
- DeepL API'ye cinsiyet bağlamı, isteğe bağlı doğrudan özel talimatlar ve resmiyet tercihi.
- Varsayılan: metni yaz, Çevir'e bas, sonucu kontrol et, Ekle'ye bas. Mesaj kendiliğinden gönderilmez.
- Ayarlardan etkinleştirilen 1,2 saniye gecikmeli otomatik önizleme (her ara istek kotayı tüketebilir).
- Şifre alanlarında, özel öğrenmesiz alanlarda ve metin dışı alanlarda çeviri kapalıdır.
- API anahtarı Android Keystore AES/GCM ile şifrelenir ve yerel olarak saklanır. Düz metin anahtarı veya çeviri geçmişi kaydedilmez.
- DeepL Free anahtarları (:fx son eki) için api-free.deepl.com, diğer anahtarlar için api.deepl.com. HTTPS dışına veya başka alan adlarına gönderim yapılmaz.

## 1. APK oluşturma

**Android SDK bu kodun hazırlandığı ortamda bulunmadığından APK derlenmedi.** Kaynak kodun Android cihazda çalışması veya gerçek DeepL çağrısı henüz test edilmedi.

### Android Studio (Windows/macOS/Linux)

1. ZIP'i çıkar.
2. Android Studio kur. Android SDK Manager'da Android 15 (API 35) platformunu ve Build Tools 35.0.0 paketini kur.
3. Android Studio'da **Open** ile `LingoKeys` klasörünü aç.
4. Gradle JVM olarak JDK 17 seç; Gradle sürümü 8.9, Android Gradle Plugin 8.7.3. İlk bağımlılık senkronizasyonu için internete ihtiyaç vardır.
5. Android Studio Gradle wrapper oluşturmayı teklif ederse 8.9'u seç. Bu kaynak pakete wrapper JAR dosyası dahil edilmemiştir. Alternatif olarak yerel Gradle 8.9 ile proje dizininde `gradle wrapper --gradle-version 8.9` komutunu çalıştır.
6. **Build → Generate App Bundles or APKs → Generate APKs** ya da terminalden `gradle :app:assembleDebug` çalıştır.
7. APK yolu: `app/build/outputs/apk/debug/app-debug.apk`.

### Bilgisayarsız derleme (GitHub Actions)

Bu proje `.github/workflows/android.yml` içerir. Yeni bir **özel** GitHub deposuna *LingoKeys klasörünün içeriğini* yükle (workflow dahil). GitHub Actions etkinse workflow derlemeyi çalıştırır. Actions → Android debug APK → başarılı çalışma → Artifacts → LingoKeys-debug. ZIP'i indirip içindeki APK'yı telefonuna kur. Bu workflow bu ortamda çalıştırılmadı.

## 2. Telefon kurulumu

1. APK'yı kur ve LingoKeys uygulamasını aç. Kendi derlediğin debug APK'yı kurabilmek için Android'in ilgili dosya yöneticisine geçici yükleme izni gerekebilir.
2. **Android klavye ayarlarını aç** → LingoKeys'i etkinleştir.
3. **LingoKeys klavyesini seç** → LingoKeys.
4. DeepL'den API erişimi edin: https://www.deepl.com/pro-api
5. API anahtarını LingoKeys ayarlarına gir. Anahtarı bir sohbete veya herkese açık depoya yapıştırma.
6. **Ayarları kaydet**. İstersen **Bağlantıyı test et** ile örnek “Merhaba” metnini gönder.
7. WhatsApp'ta yazma alanını aç. Klavyede **Çeviri** → Türkçe yaz → **Çevir** → **Ekle**.
8. API planı özel talimatları reddederse, LingoKeys ayarlarında **DeepL özel talimatları** seçeneğini kapatıp yeniden dene. Cinsiyet bağlamı yine gönderilir.

API erişimi DeepL'in kendi planına tabidir; uygulama içine ortak bir anahtar eklenmedi. Çeviri ve test istekleri DeepL kotasını tüketir. Mevcut bir DeepL normal uygulama aboneliği API anahtarını otomatik olarak sağlamayabilir.

## 3. Test senaryoları

Gerçek cihaz ve geçerli API anahtarı olduğunda aşağıdaki kontroller yapılmalıdır:

| Türkçe | Beklenen örnek (erkek → kadın) |
|---|---|
| Yorgunum. | Estoy cansado. |
| Çok güzelsin. | Eres muy guapa. |
| Tanıştığıma memnun oldum. | Encantado de conocerte. |
| Yorgun musun? | ¿Estás cansada? |
| Çok mutluyum, sen nasılsın? | Estoy muy contento, ¿cómo estás? |

Bunlar **hedef çeviri örnekleri**, API'den elde edilmiş sonuçlar değildir. Ben/karşıdaki kişi tercihlerinin değiştirilmesi, ters yön, uzun metin, çevrimdışı hata, geçersiz anahtar ve özel talimatın kapatılması ayrıca denenmeli. Çeviri yaparken başka bir uygulamanın metin alanına geçildiğinde eski çeviri yerleştirilmemeli. Şifre alanlarında Çeviri düğmesi kullanılamamalı.

## 4. Henüz olmayan özellikler

Klavye ilk MVP sürümüdür. Gboard seviyesinde otomatik düzeltme, kelime tahmini, kaydırarak yazma, emoji paneli, gelişmiş imleç düzenleme, titreşim ve çoklu dil sözlükleri yoktur. DeepL'in cinsiyet uyumu yüzde yüz garanti edilemez; önizlemeyi kontrol etmek gerekir. Diğer çeviri motorları henüz eklenmedi. Kaynak kod için Android Studio derleme ve cihaz testi ilk sonraki adımdır.

## Teknik kaynaklar

- Android IME: https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method
- DeepL çeviri API: https://developers.deepl.com/api-reference/translate/request-translation
- Cinsiyet bağlamı: https://developers.deepl.com/docs/learning-how-tos/examples-and-guides/how-to-use-context-parameter
- Özel talimatlar: https://developers.deepl.com/docs/customize/custom-instructions
