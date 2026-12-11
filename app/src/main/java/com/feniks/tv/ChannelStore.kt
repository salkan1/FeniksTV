package com.feniks.tv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bir kanal:
 *  name    : Ekranda görünen ad
 *  page    : Kanalın RESMİ canlı yayın sayfası (yayın adresi bulunamazsa buradan otomatik bulunur)
 *  stream  : Doğrudan .m3u8 yayın adresi (boşsa veya çalışmazsa resmi sayfadan yeniden bulunur)
 *  referer : Bazı yayınların istediği Referer başlığı (genelde otomatik dolar)
 */
data class Channel(
    var name: String,
    var page: String,
    var stream: String,
    var referer: String = ""
)

object ChannelStore {
    private const val PREF = "feniks_tv"
    private const val KEY = "channels"

    const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    fun defaults(): MutableList<Channel> = mutableListOf(
        Channel("TRT 1", "https://www.tabii.com/tr/watch/live/trt1", "https://tv-trt1.medya.trt.com.tr/master.m3u8"),
        Channel("TV8", "https://www.tv8.com.tr/canli-yayin", "https://tv8.daioncdn.net/tv8/tv8.m3u8?app=7ddc255a-ef47-4e81-ab14-c0e5f2949788&ce=3"),
        Channel("NOW", "https://www.nowtv.com.tr/canli-yayin", "https://uycyyuuzyh.turknet.ercdn.net/nphindgytw/nowtv/nowtv.m3u8"),
        Channel("CNN Türk", "https://www.cnnturk.com/canli-yayin", ""),
        Channel("Habertürk", "https://www.haberturk.com/canliyayin", ""),
        Channel("tv100", "https://www.tv100.com/canli-yayin", ""),
        Channel("TRT Haber", "https://www.trthaber.com/canli-yayin-izle.html", "https://tv-trthaber.medya.trt.com.tr/master.m3u8"),
        Channel("NTV", "https://www.ntv.com.tr/canli-yayin/ntv", "https://dogus.daioncdn.net/ntv/ntv.m3u8?app=ntv_web"),
        Channel("Show TV", "https://www.showtv.com.tr/canli-yayin", ""),
        Channel("Kanal D", "https://www.kanald.com.tr/canli-yayin", "https://demiroren.daioncdn.net/kanald/kanald.m3u8?app=kanald_web&ce=3"),
        Channel("ATV", "https://www.atv.com.tr/canli-yayin", "https://rnttwmjcin.turknet.ercdn.net/lcpmvefbyo/atv/atv_1080p.m3u8"),
        Channel("Star TV", "https://www.startv.com.tr/canli-yayin", "")
    )

    fun load(ctx: Context): MutableList<Channel> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return defaults()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Channel(
                    o.optString("name"),
                    o.optString("page"),
                    o.optString("stream"),
                    o.optString("referer")
                )
            }
        } catch (e: Exception) {
            defaults()
        }
    }

    fun save(ctx: Context, list: List<Channel>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("name", c.name)
                    .put("page", c.page)
                    .put("stream", c.stream)
                    .put("referer", c.referer)
            )
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Basit M3U ayrıştırıcı: #EXTINF satırındaki adı ve sonraki adres satırını alır. */
    fun parseM3u(text: String): List<Channel> {
        val out = mutableListOf<Channel>()
        var name: String? = null
        var ref = ""
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    name = line.substringAfterLast(",").trim().ifBlank { "Kanal" }
                    ref = ""
                }
                line.startsWith("#EXTVLCOPT:http-referrer=", ignoreCase = true) ->
                    ref = line.substringAfter("=").trim()
                line.isNotEmpty() && !line.startsWith("#") -> {
                    out.add(Channel(name ?: "Kanal ${out.size + 1}", "", line, ref))
                    name = null
                    ref = ""
                }
            }
        }
        return out
    }
}
