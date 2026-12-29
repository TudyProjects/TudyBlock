# TudyBlock

Paper 26.4.1 için asenkron SQLite destekli oyuncu engelleme eklentisi. Engellenen oyuncuların genel sohbet mesajlarını, özel mesajlarını (`/msg`, `/r`) ve TPA isteklerini gizler.

## Öne Çıkan Özellikler

- Engellenen oyuncunun genel sohbet mesajlarını tamamen gizleme
- Özel mesaj (`/msg`, `/tell`, `/w`, `/r`) gönderimini engelleme
- `TudyTpa` entegrasyonu ile engellenen oyuncudan gelen TPA / TPAHere isteklerini engelleme
- Tıklanabilir `[Kaldır]` butonlu engelli listesi (`/block liste`)
- Asenkron SQLite veri tabanı ve esnek `messages.yml` desteği

## Komutlar

| Komut | Türkçe Alias | Açıklama |
| :--- | :--- | :--- |
| `/block <oyuncu>` | `/engelle, /ignore, /sustur` | Oyuncuyu engeller veya zaten engelliyse engelini kaldırır |
| `/block liste` | `/engelle liste` | Engellediğin oyuncuların listesini gösterir |
| `/unblock <oyuncu>` | `/engelkaldir` | Belirtilen oyuncunun engelini kaldırır |
| `/tudyblock reload` | `—` | Yapılandırma ve mesaj dosyalarını yeniler |

## Yetkiler (Permissions)

| Yetki | Varsayılan | Açıklama |
| :--- | :---: | :--- |
| `tudyblock.admin` | `op` | Eklenti yapılandırmasını yenileme yetkisi |
| `tudyblock.exempt` | `false` | Diğer oyuncular tarafından engellenmekten muafiyet |

## Kurulum

1. En güncel `TudyBlock-1.0.jar` dosyasını sunucunuzun `plugins/` klasörüne atın.
2. Sunucuyu başlatın; `plugins/TudyBlock/` altında yapılandırma ve SQLite veritabanı otomatik oluşturulur.

---
**Geliştirici:** `tudy314` · **Seri:** [TudyProjects](https://github.com/TudyProjects)
