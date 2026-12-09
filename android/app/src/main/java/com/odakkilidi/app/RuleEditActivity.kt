package com.odakkilidi.app

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Bir kuralı ekleme / düzenleme ekranı. */
class RuleEditActivity : Activity() {

    private var index = -1
    private lateinit var base: Config
    private var oldRule: Rule? = null

    private var kind = KIND_RUTIN
    private val days = BooleanArray(7) { true }
    private val ranges = mutableListOf<IntArray>() // [başlangıç, bitiş] dakika
    private lateinit var picker: TargetPicker

    private lateinit var nameEdit: EditText
    private lateinit var kindRow: LinearLayout
    private lateinit var kindNote: TextView
    private lateinit var daysRow: LinearLayout
    private lateinit var rangesBox: LinearLayout
    private lateinit var rangesSection: LinearLayout
    private lateinit var limitSection: LinearLayout
    private lateinit var limitLabel: android.widget.TextView
    private lateinit var daysNote: android.widget.TextView
    private var limitMin = 60
    private lateinit var kindRow2: LinearLayout
    private lateinit var pickerSection: LinearLayout
    private lateinit var wordsSection: LinearLayout
    private lateinit var wordsEdit: EditText

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        index = intent.getIntExtra("index", -1)
        base = Store.editable(this)
        oldRule = base.rules.getOrNull(index)

        val r = oldRule
        if (r != null) {
            kind = r.kind
            for (i in 0 until 7) days[i] = r.days[i]
            r.ranges.forEach { ranges.add(intArrayOf(it.start, it.end)) }
            if (r.limit > 0) limitMin = r.limit
            if (r.kind == KIND_LIMIT && ranges.isEmpty()) ranges.add(intArrayOf(9 * 60, 12 * 60))
        } else {
            ranges.add(intArrayOf(9 * 60, 12 * 60))
        }
        picker = TargetPicker(this, r?.apps ?: emptySet(), r?.sites ?: emptySet())

        val root = Ui.page(this)
        root.addView(Ui.topBar(this, if (oldRule == null) "Yeni kural" else "Kuralı düzenle"))

        // --- Ad ---
        root.addView(Ui.header(this, "✏️ Kural adı"))
        nameEdit = EditText(this).apply {
            hint = "örn. Sabah rutini, Matematik çalışma"
            setText(r?.name ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        Ui.styleField(this, nameEdit)
        root.addView(nameEdit)

        // --- Tür ---
        root.addView(Ui.header(this, "Tür"))
        kindRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(kindRow)
        kindRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(kindRow2)
        kindNote = Ui.note(this, "")
        root.addView(kindNote)

        // --- Günler ---
        root.addView(Ui.header(this, "📆 Günler"))
        daysNote = Ui.note(this, "")
        root.addView(daysNote)
        daysRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(daysRow)
        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quick.addView(Ui.chip(this, "Her gün") { for (i in 0 until 7) days[i] = true; renderDays() })
        quick.addView(Ui.chip(this, "Hafta içi") { for (i in 0 until 7) days[i] = i < 5; renderDays() })
        quick.addView(Ui.chip(this, "Hafta sonu") { for (i in 0 until 7) days[i] = i >= 5; renderDays() })
        root.addView(quick)

        // --- Saatler (rutin / ders) ---
        rangesSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(rangesSection)
        rangesSection.addView(Ui.header(this, "⏰ Saatler"))
        rangesSection.addView(Ui.note(this, "Saate dokunarak seç. Başlangıç ile bitiş aynıysa tüm gün. Bitiş başlangıçtan küçükse gece yarısını aşar (23:00 → 07:00)."))
        rangesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rangesSection.addView(rangesBox)
        rangesSection.addView(Ui.button(this, "+  Saat aralığı ekle") {
            val last = ranges.lastOrNull()
            val s = if (last != null) last[1] else 9 * 60
            ranges.add(intArrayOf(s, (s + 60) % 1440))
            renderRanges()
        })

        // --- Günlük süre (limit) ---
        limitSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(limitSection)
        limitSection.addView(Ui.header(this, "⏳ Günlük kullanım süresi"))
        limitSection.addView(Ui.note(this, "Seçtiklerinde bugün toplam bu kadar süre geçince gece 00:00'a kadar kilitlenir. Birden fazla şey seçersen süre ortak sayılır (örn. Instagram + TikTok toplam 1 saat)."))
        val adj = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            background = Ui.rounded(this@RuleEditActivity, Ui.SURFACE, 18, Ui.BORDER)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = Ui.lp(this@RuleEditActivity, 4)
        }
        adj.addView(Ui.chip(this, "−  5 dk") { limitMin = maxOf(5, limitMin - 5); renderLimit() })
        limitLabel = android.widget.TextView(this).apply {
            textSize = 26f
            gravity = android.view.Gravity.CENTER
            setTextColor(Ui.TEXT)
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.6f)
        }
        adj.addView(limitLabel)
        adj.addView(Ui.chip(this, "+  5 dk") { limitMin = minOf(16 * 60, limitMin + 5); renderLimit() })
        limitSection.addView(adj)
        val q1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val q2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((txt, m) in listOf("15 dk" to 15, "30 dk" to 30, "45 dk" to 45, "1 sa" to 60)) q1.addView(Ui.chip(this, txt) { limitMin = m; renderLimit() })
        for ((txt, m) in listOf("1,5 sa" to 90, "2 sa" to 120, "3 sa" to 180, "4 sa" to 240)) q2.addView(Ui.chip(this, txt) { limitMin = m; renderLimit() })
        limitSection.addView(q1)
        limitSection.addView(q2)

        // --- Hedefler ---
        pickerSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(pickerSection)
        picker.addTo(pickerSection)

        // --- Yasaklı kelimeler ---
        wordsSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(wordsSection)
        wordsSection.addView(Ui.header(this, "🔤 Yasaklı kelimeler"))
        wordsSection.addView(Ui.note(this, "Her satıra bir kelime ya da kelime grubu. Google'da bu kelimelerle arama yapınca ya da adresinde bu kelime geçen bir siteye girince sayfa kapanır (Chrome, Samsung Internet, Edge, Brave, Firefox, Opera).\n\nKelime TEK BAŞINA geçtiğinde yakalanır: \"bet\" yazarsan \"alfabet\" engellenmez. Büyük/küçük harf fark etmez."))
        wordsEdit = EditText(this).apply {
            hint = "örnek kelime\nbaşka bir kelime"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 4
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setText((r?.words ?: emptySet()).sorted().joinToString("\n"))
        }
        Ui.styleField(this, wordsEdit)
        wordsEdit.gravity = android.view.Gravity.TOP or android.view.Gravity.START
        wordsSection.addView(wordsEdit)

        // --- Butonlar ---
        root.addView(Ui.button(this, "Kaydet", primary = true) { save() })
        if (oldRule != null) root.addView(Ui.button(this, "🗑️ Kuralı sil") { delete() })
        root.addView(Ui.button(this, "Vazgeç") { finish() })

        renderKind()
        renderDays()
        renderRanges()
        renderLimit()
    }

    private fun renderLimit() {
        limitLabel.text = Rules.fmtDuration(limitMin)
    }

    // ---------------- Bölümler ----------------

    private fun renderKind() {
        kindRow.removeAllViews()
        kindRow2.removeAllViews()
        kindRow.addView(Ui.toggle(this, "📅 Rutin", kind == KIND_RUTIN) { kind = KIND_RUTIN; renderKind() })
        kindRow.addView(Ui.toggle(this, "📚 Ders", kind == KIND_DERS) { kind = KIND_DERS; renderKind() })
        kindRow2.addView(Ui.toggle(this, "⏳ Limit", kind == KIND_LIMIT) { kind = KIND_LIMIT; renderKind() })
        kindRow2.addView(Ui.toggle(this, "🔤 Kelime", kind == KIND_WORDS) {
            kind = KIND_WORDS
            // Yeni kuralda varsayılan: her gün, tüm gün
            if (oldRule == null && ranges.size == 1 && ranges[0][0] == 9 * 60 && ranges[0][1] == 12 * 60) {
                ranges[0][0] = 0; ranges[0][1] = 0
                for (i in 0 until 7) days[i] = true
                renderDays(); renderRanges()
            }
            renderKind()
        })
        kindNote.text = when (kind) {
            KIND_RUTIN -> "Seçtiğin gün ve saatlerde her hafta otomatik kilitlenir."
            KIND_DERS -> "Haftalık sabit ders saatlerin (örn. hafta içi 14:00–17:00). Anlık ders için ana ekrandaki \"Ders çalışmaya başla\" butonunu kullan."
            KIND_WORDS -> "Yasaklı kelimeler: seçtiğin saatlerde (her zaman için: her gün, 00:00 → 00:00) bu kelimelerin geçtiği aramalar ve sayfalar kapanır."
            else -> "Günlük kullanım limiti: seçtiklerine günde en fazla belirlediğin süre kadar girebilirsin."
        }
        val isWords = kind == KIND_WORDS
        pickerSection.visibility = if (isWords) View.GONE else View.VISIBLE
        wordsSection.visibility = if (isWords) View.VISIBLE else View.GONE
        val isLimit = kind == KIND_LIMIT
        rangesSection.visibility = if (isLimit) View.GONE else View.VISIBLE
        limitSection.visibility = if (isLimit) View.VISIBLE else View.GONE
        daysNote.text = if (isLimit) "Limitin geçerli olduğu günler (seçilmeyen günlerde sınırsız)." else "Kuralın geçerli olduğu günler."
    }

    private fun renderDays() {
        daysRow.removeAllViews()
        for (i in 0 until 7) {
            daysRow.addView(Ui.toggle(this, Rules.DAY_NAMES[i], days[i], small = true) {
                days[i] = !days[i]
                renderDays()
            })
        }
    }

    private fun renderRanges() {
        rangesBox.removeAllViews()
        if (ranges.isEmpty()) {
            rangesBox.addView(Ui.note(this, "Saat aralığı ekle."))
        }
        ranges.forEachIndexed { i, rg ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = Ui.lp(this@RuleEditActivity, 6)
            }
            row.addView(timeButton(rg[0]) { m -> rg[0] = m; renderRanges() })
            row.addView(TextView(this).apply {
                text = "→"
                textSize = 18f
                setTextColor(Ui.MUTED)
                setPadding(dp(10), 0, dp(10), 0)
            })
            row.addView(timeButton(rg[1]) { m -> rg[1] = m; renderRanges() })
            row.addView(TextView(this).apply {
                text = if (rg[0] == rg[1]) "tüm gün" else Rules.fmtDuration(Rules.rangeLen(Range(rg[0], rg[1])))
                textSize = 13f
                setTextColor(Ui.MUTED)
                setPadding(dp(10), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "✕"
                textSize = 18f
                setTextColor(Ui.RED)
                setPadding(dp(14), dp(8), dp(6), dp(8))
                setOnClickListener { ranges.removeAt(i); renderRanges() }
            })
            rangesBox.addView(row)
        }
    }

    private fun timeButton(m: Int, onPick: (Int) -> Unit) = Ui.timeBox(this, Rules.fmt(m)) {
        TimePickerDialog(this, { _, h, min -> onPick(h * 60 + min) }, m / 60, m % 60, true).show()
    }

    // ---------------- Kaydet / Sil ----------------

    private fun save() {
        val isLimit = kind == KIND_LIMIT
        val name = nameEdit.text.toString().trim().ifEmpty {
            when (kind) { KIND_DERS -> "Ders"; KIND_LIMIT -> "Günlük limit"; KIND_WORDS -> "Yasaklı kelimeler"; else -> "Rutin" }
        }
        if (isLimit && days.none { it }) {
            alert("Gün eksik", "Limitin geçerli olacağı en az bir gün seç.")
            return
        }
        if (!isLimit && ranges.isEmpty()) {
            alert("Saat eksik", "En az bir saat aralığı ekle. (Anlık ders için ana ekrandaki \"Ders çalışmaya başla\" butonunu kullan.)")
            return
        }
        if (!isLimit && days.none { it }) {
            alert("Gün eksik", "En az bir gün seç.")
            return
        }
        val isWords = kind == KIND_WORDS
        val apps = if (isWords) emptySet() else picker.apps()
        val sites = if (isWords) emptySet() else picker.sites()
        val words = if (isWords) Rules.parseWords(wordsEdit.text.toString()) else emptySet()
        if (isWords && words.isEmpty()) {
            alert("Kelime yok", "En az bir yasaklı kelime yaz.")
            return
        }
        if (!isWords && apps.isEmpty() && sites.isEmpty()) {
            alert("Hedef yok", "En az bir favori, uygulama ya da site seç.")
            return
        }
        val rule = Rule(
            id = oldRule?.id ?: Rules.newId(),
            name = name,
            kind = kind,
            days = days.toList(),
            ranges = if (isLimit) emptyList() else ranges.map { Range(it[0], it[1]) },
            apps = apps,
            sites = sites,
            limit = if (isLimit) limitMin else 0,
            words = words
        )
        val list = base.rules.toMutableList()
        if (index in list.indices) list[index] = rule else list.add(rule)
        showResult(Store.save(this, Config(list)))
    }

    private fun delete() {
        AlertDialog.Builder(this)
            .setTitle("Kural silinsin mi?")
            .setMessage("Silmek kısıtlamayı azalttığı için ertesi gün geçerli olur (kural henüz hiç geçerli olmadıysa hemen silinir).")
            .setPositiveButton("Sil") { _, _ ->
                val list = base.rules.toMutableList()
                if (index in list.indices) list.removeAt(index)
                showResult(Store.save(this, Config(list)))
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun showResult(immediate: Boolean) {
        val (t, msg) = if (immediate)
            "Kaydedildi ✅" to "Değişiklik hemen geçerli oldu."
        else
            "Yarın geçerli olacak ⏳" to "Bu değişiklik kısıtlamayı azalttığı için ${Store.tomorrow()} tarihinde (gece 00:00'dan sonra) geçerli olacak. Bugün eski kurallar devam ediyor."
        AlertDialog.Builder(this)
            .setTitle(t)
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("Tamam") { _, _ -> finish() }
            .show()
    }

    private fun alert(t: String, msg: String) {
        AlertDialog.Builder(this).setTitle(t).setMessage(msg).setPositiveButton("Tamam", null).show()
    }
}
