package com.feniks.tv

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var info: TextView
    private lateinit var sniffer: WebView
    private var player: ExoPlayer? = null

    private var channels: MutableList<Channel> = mutableListOf()
    private var index = 0

    @Volatile private var session = 0
    @Volatile private var sniffing = false
    private var triedSniff = false

    private val handler = Handler(Looper.getMainLooper())
    private val hideInfo = Runnable { info.visibility = View.GONE }
    private var digits = ""
    private val jumpToDigits = Runnable {
        val n = digits.toIntOrNull()
        digits = ""
        if (n != null && n in 1..channels.size) {
            index = n - 1
            play()
        } else {
            showInfo("Kanal yok", 2000)
        }
    }

    // Reklam / izleme sunucularından gelen .m3u8'leri yayın sanmamak için
    private val adWords = listOf(
        "doubleclick", "googlesyndication", "googleads", "imasdk", "dai.google",
        "adservice", "/ads/", "/ad/", "vast", "vmap", "preroll", "advert",
        "spotx", "teads", "adform", "smartadserver", "reklam"
    )

    // Sayfadaki oynatıcıyı sessizce başlatmaya çalışan küçük betik
    private val pokeJs = """
        (function(){
          try{
            document.querySelectorAll('video,audio').forEach(function(v){v.muted=true;v.volume=0;try{v.play()}catch(e){}});
            var sel=['.vjs-big-play-button','.jw-icon-display','.plyr__control--overlaid','.play-button','.btn-play','[aria-label*="Oynat"]','[aria-label*="Play"]','.fp-play','.player-poster'];
            for(var i=0;i<sel.length;i++){var b=document.querySelector(sel[i]); if(b){b.click();}}
          }catch(e){}
        })();
    """.trimIndent()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        playerView = findViewById(R.id.playerView)
        info = findViewById(R.id.info)
        sniffer = findViewById(R.id.sniffer)
        setupSniffer()

        channels = ChannelStore.load(this)
        index = intent.getIntExtra("index", 0).coerceIn(0, maxOf(0, channels.size - 1))
    }

    override fun onStart() {
        super.onStart()
        if (channels.isNotEmpty()) play()
    }

    override fun onStop() {
        super.onStop()
        session++
        stopSniff()
        releasePlayer()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        sniffer.destroy()
        super.onDestroy()
    }

    // ---------------- Oynatma ----------------

    private fun play() {
        session++
        stopSniff()
        triedSniff = false
        val ch = channels[index]
        showInfo("${index + 1}   ${ch.name}", 0)
        if (ch.stream.isNotBlank()) startStream(ch.stream, ch.referer) else sniff()
    }

    private fun startStream(url: String, referer: String) {
        releasePlayer()
        val headers = HashMap<String, String>()
        if (referer.isNotBlank()) {
            headers["Referer"] = referer
            originOf(referer)?.let { headers["Origin"] = it }
        }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ChannelStore.UA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)
            .setDefaultRequestProperties(headers)

        val p = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()

        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    handler.removeCallbacks(hideInfo)
                    handler.postDelayed(hideInfo, 3000)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player?.seekToDefaultPosition()
                    player?.prepare()
                    return
                }
                onStreamFailed()
            }
        })

        val builder = MediaItem.Builder().setUri(url)
        if (url.contains(".m3u8", ignoreCase = true)) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        p.setMediaItem(builder.build())
        p.playWhenReady = true
        p.prepare()
        playerView.player = p
        player = p
    }

    private fun onStreamFailed() {
        releasePlayer()
        if (!triedSniff) {
            showInfo("${channels[index].name}\nResmi siteden güncel yayın aranıyor…", 0)
            sniff()
        } else {
            showInfo("${channels[index].name}\nYayın açılamadı. Uzun basıp adresi düzenleyebilirsiniz.", 0)
        }
    }

    private fun releasePlayer() {
        playerView.player = null
        player?.release()
        player = null
    }

    // ---------------- Resmi sayfadan yayın bulma ----------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupSniffer() {
        sniffer.isFocusable = false
        sniffer.isFocusableInTouchMode = false
        sniffer.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            userAgentString = ChannelStore.UA
            loadWithOverviewMode = true
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        sniffer.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url.toString()
                if (sniffing && u.contains(".m3u8", ignoreCase = true) && !isAd(u)) {
                    val ref = request.requestHeaders["Referer"] ?: request.requestHeaders["referer"] ?: ""
                    val my = session
                    handler.post { if (sniffing && my == session) onFound(u, ref) }
                }
                return null
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (sniffing) view.evaluateJavascript(pokeJs, null)
            }
        }
    }

    private fun sniff() {
        triedSniff = true
        val ch = channels[index]
        if (ch.page.isBlank()) {
            showInfo("${ch.name}\nYayın bulunamadı (resmi sayfa adresi yok).", 0)
            return
        }
        releasePlayer()
        sniffing = true
        val my = session
        sniffer.loadUrl(ch.page)

        // Oynatıcıyı tetiklemek için birkaç kez dokun
        for (i in 1..12) {
            handler.postDelayed({
                if (sniffing && my == session) sniffer.evaluateJavascript(pokeJs, null)
            }, i * 2500L)
        }
        // Zaman aşımı
        handler.postDelayed({
            if (sniffing && my == session) {
                stopSniff()
                showInfo("${ch.name}\nResmi sitede yayın bulunamadı.", 0)
            }
        }, 35000)
    }

    private fun onFound(url: String, referer: String) {
        val ch = channels[index]
        stopSniff()
        ch.stream = url
        ch.referer = referer.ifBlank { ch.page }
        ChannelStore.save(this, channels)
        showInfo("${index + 1}   ${ch.name}", 0)
        startStream(ch.stream, ch.referer)
    }

    private fun stopSniff() {
        sniffing = false
        sniffer.stopLoading()
        sniffer.loadUrl("about:blank")
    }

    private fun isAd(u: String): Boolean {
        val l = u.lowercase()
        return adWords.any { l.contains(it) }
    }

    private fun originOf(url: String): String? {
        val uri = Uri.parse(url)
        val scheme = uri.scheme ?: return null
        val host = uri.host ?: return null
        return "$scheme://$host"
    }

    // ---------------- Kumanda ----------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) {
            return when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> true
                else -> super.dispatchKeyEvent(event)
            }
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { change(-1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { change(+1); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                showInfo("${index + 1}   ${channels[index].name}", 3000); return true
            }
        }
        if (event.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
            digits += (event.keyCode - KeyEvent.KEYCODE_0).toString()
            showInfo(digits, 0)
            handler.removeCallbacks(jumpToDigits)
            handler.postDelayed(jumpToDigits, 1500)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun change(delta: Int) {
        if (channels.isEmpty()) return
        index = (index + delta + channels.size) % channels.size
        play()
    }

    private fun showInfo(text: String, autoHideMs: Long) {
        handler.removeCallbacks(hideInfo)
        info.text = text
        info.visibility = View.VISIBLE
        if (autoHideMs > 0) handler.postDelayed(hideInfo, autoHideMs)
    }
}
