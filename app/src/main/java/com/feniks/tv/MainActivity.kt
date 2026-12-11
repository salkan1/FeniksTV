package com.feniks.tv

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

class MainActivity : AppCompatActivity() {

    private var channels: MutableList<Channel> = mutableListOf()
    private lateinit var list: RecyclerView
    private val adapter = ChannelAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        channels = ChannelStore.load(this)
        list = findViewById(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<Button>(R.id.btnAdd).setOnClickListener { editDialog(null) }
        findViewById<Button>(R.id.btnImport).setOnClickListener { importDialog() }
        findViewById<Button>(R.id.btnReset).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Varsayılan liste")
                .setMessage("Kanal listesi ilk haline dönsün mü? Yaptığınız değişiklikler silinir.")
                .setPositiveButton("Evet") { _, _ ->
                    channels = ChannelStore.defaults()
                    persist()
                }
                .setNegativeButton("Hayır", null)
                .show()
        }

        list.post { focusItem(0) }
    }

    override fun onResume() {
        super.onResume()
        // Oynatıcı yeni yayın adresi bulmuş olabilir, listeyi tazele
        channels = ChannelStore.load(this)
        adapter.notifyDataSetChanged()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_MENU) {
            val v = list.focusedChild
            if (v != null) {
                val pos = list.getChildAdapterPosition(v)
                if (pos >= 0) {
                    options(pos)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun persist() {
        ChannelStore.save(this, channels)
        adapter.notifyDataSetChanged()
    }

    private fun focusItem(pos: Int) {
        if (pos < 0 || pos >= channels.size) return
        list.scrollToPosition(pos)
        list.post { list.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus() }
    }

    private fun open(pos: Int) {
        if (pos < 0 || pos >= channels.size) return
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("index", pos))
    }

    private fun options(pos: Int) {
        if (pos < 0 || pos >= channels.size) return
        val items = arrayOf(
            "İzle",
            "Düzenle",
            "Yukarı taşı",
            "Aşağı taşı",
            "Yayın adresini sıfırla (resmi siteden yeniden bul)",
            "Sil"
        )
        AlertDialog.Builder(this)
            .setTitle(channels[pos].name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> open(pos)
                    1 -> editDialog(pos)
                    2 -> if (pos > 0) {
                        Collections.swap(channels, pos, pos - 1); persist(); focusItem(pos - 1)
                    }
                    3 -> if (pos < channels.size - 1) {
                        Collections.swap(channels, pos, pos + 1); persist(); focusItem(pos + 1)
                    }
                    4 -> {
                        channels[pos].stream = ""; channels[pos].referer = ""; persist()
                        Toast.makeText(this, "Sıfırlandı. Açınca resmi siteden yeniden bulunacak.", Toast.LENGTH_LONG).show()
                    }
                    5 -> AlertDialog.Builder(this)
                        .setMessage("${channels[pos].name} silinsin mi?")
                        .setPositiveButton("Sil") { _, _ ->
                            channels.removeAt(pos); persist(); focusItem(minOf(pos, channels.size - 1))
                        }
                        .setNegativeButton("Vazgeç", null)
                        .show()
                }
            }
            .show()
    }

    private fun editDialog(pos: Int?) {
        val ch = if (pos != null) channels[pos] else Channel("", "", "", "")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }

        fun field(label: String, value: String, uri: Boolean): EditText {
            box.addView(TextView(this).apply { text = label; textSize = 13f })
            val e = EditText(this).apply {
                setText(value)
                isSingleLine = true
                inputType = if (uri) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                else InputType.TYPE_CLASS_TEXT
            }
            box.addView(e)
            return e
        }

        val name = field("Kanal adı", ch.name, false)
        val page = field("Resmi canlı yayın sayfası (https://...)", ch.page, true)
        val stream = field("Yayın adresi .m3u8 (boş bırakırsanız otomatik bulunur)", ch.stream, true)
        val ref = field("Referer (isteğe bağlı)", ch.referer, true)

        AlertDialog.Builder(this)
            .setTitle(if (pos == null) "Kanal ekle" else "Kanalı düzenle")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Kaydet") { _, _ ->
                val n = name.text.toString().trim()
                val p = page.text.toString().trim()
                val s = stream.text.toString().trim()
                if (n.isEmpty() || (p.isEmpty() && s.isEmpty())) {
                    Toast.makeText(this, "Ad ve en az bir adres (sayfa veya .m3u8) gerekli.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val c = Channel(n, p, s, ref.text.toString().trim())
                if (pos == null) channels.add(c) else channels[pos] = c
                persist()
                focusItem(pos ?: (channels.size - 1))
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun importDialog() {
        val input = EditText(this).apply {
            hint = "https://.../liste.m3u"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val wrap = LinearLayout(this).apply { setPadding(48, 24, 48, 0); addView(input) }
        AlertDialog.Builder(this)
            .setTitle("M3U listesinden kanal ekle")
            .setView(wrap)
            .setPositiveButton("İçe aktar") { _, _ -> importFrom(input.text.toString().trim()) }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun importFrom(url: String) {
        if (url.isEmpty()) return
        Toast.makeText(this, "Liste indiriliyor…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", ChannelStore.UA)
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val found = ChannelStore.parseM3u(text)
                runOnUiThread {
                    channels.addAll(found)
                    persist()
                    Toast.makeText(this, "${found.size} kanal eklendi.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Liste alınamadı: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    inner class ChannelAdapter : RecyclerView.Adapter<ChannelAdapter.VH>() {
        inner class VH(val text: TextView) : RecyclerView.ViewHolder(text)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false) as TextView)

        override fun getItemCount(): Int = channels.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.text.text = "${position + 1}.   ${channels[position].name}"
            holder.text.setOnClickListener { open(holder.bindingAdapterPosition) }
            holder.text.setOnLongClickListener { options(holder.bindingAdapterPosition); true }
        }
    }
}
