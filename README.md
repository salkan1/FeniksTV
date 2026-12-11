# Feniks TV – Android TV (Xiaomi Mi Box / Mi TV) için reklamsız canlı TV

Kanallar resmi kaynaklardan (TRT, kanalların kendi CDN'leri ve resmi canlı yayın sayfaları) açılır.
Yayın doğrudan ExoPlayer ile oynatıldığı için sitelerdeki reklam ön-gösterimleri ve pop-up'lar yoktur.

## Nasıl çalışır
- Her kanalın bir **resmi canlı yayın sayfası** ve bir **.m3u8 yayın adresi** vardır.
- Yayın adresi boşsa ya da süresi dolmuşsa (token değişmişse), uygulama resmi sayfayı arka planda
  görünmez bir tarayıcıda açar, sayfanın çağırdığı gerçek yayın adresini yakalar, kaydeder ve oynatır.
  Yani linkler değişse bile kendini onarır.

## Kumanda
- Listede: OK = izle, **OK'ye basılı tut** veya **Menü** = düzenle / taşı / sil / sıfırla
- İzlerken: Yukarı / Aşağı = kanal değiştir, OK = kanal adını göster, rakam tuşları = kanala git, Geri = liste

## APK'yı alma (GitHub ile – bilgisayara bir şey kurmadan)
1. GitHub Desktop → File → Add Local Repository → bu klasör → "Publish repository" (Private seçebilirsin).
2. GitHub'da depo sayfasında **Actions** sekmesi → "APK Derle" birkaç dakikada biter.
3. APK hazır: `https://github.com/<kullanıcı>/<depo>/releases/download/latest/FeniksTV.apk`
   (Depo private ise bu link sadece giriş yapmışken çalışır; o zaman Actions → son çalışma → FeniksTV-apk zip'inden indir.)

## Alternatif: Android Studio
Klasörü Android Studio ile aç → Build → Build APK(s). Çıktı: `app/build/outputs/apk/`.

## TV'ye kurulum (Xiaomi)
1. Ayarlar → Cihaz Tercihleri → Güvenlik ve Kısıtlamalar → **Bilinmeyen kaynaklar** → yükleyeceğin uygulamaya izin ver.
2. Play Store'dan **Downloader** (AFTVnews) kur → APK linkini yaz → indir → yükle.
   Ya da APK'yı USB belleğe atıp dosya yöneticisiyle aç.

## Not
Bazı kanallar (ör. CNN Türk, Habertürk, tv100, Show TV, Star TV) ilk açılışta yayın adresini
resmi siteden bulur; bu 5–15 sn sürebilir, sonra kaydedilir ve hızlı açılır.
Kanalların web siteleri yapı değiştirirse ilgili kanalda "Düzenle" ile sayfa adresini güncelleyin.
