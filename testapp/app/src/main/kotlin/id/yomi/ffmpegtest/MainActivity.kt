package id.yomi.ffmpegtest

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.TreeMap
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private data class Track(val index: Int, val type: String, val codec: String, val lang: String)
    private data class TsPlan(val files: List<File>, val missing: List<Long>, val error: String?)

    private val baseDir: File by lazy { File(Environment.getExternalStorageDirectory(), "YomiTest") }
    private val outDir: File by lazy { File(baseDir, "out") }
    private val bg = Executors.newSingleThreadExecutor()
    private val fullLog = StringBuilder()

    @Volatile
    private var running = false

    @Volatile
    private var cancelRequested = false
    private var menu = 1

    private val videoExt = setOf("mp4", "mkv", "mov", "webm", "m4v", "ts")
    private val audioExt = setOf("m4a", "aac", "mp3", "ogg", "opus", "flac", "wav", "mka", "ac3")
    private val subExt = setOf("srt", "ass", "ssa", "vtt")
    private val containers = listOf("mp4", "mkv", "ts")
    private val tsNameRegex = Regex("^(.*?)(\\d+)(\\D*)\\.ts$", RegexOption.IGNORE_CASE)

    private var videoFiles: List<File> = emptyList()
    private var audioFiles: List<File> = emptyList()
    private var subFiles: List<File> = emptyList()
    private var tsFiles: List<File> = emptyList()

    @Volatile
    private var tracks: List<Track> = emptyList()
    private var extFormats: List<String> = emptyList()

    private lateinit var tvPerm: TextView
    private lateinit var btnPerm: Button
    private lateinit var tvFolder: TextView
    private lateinit var spVideo: Spinner
    private lateinit var spAudio: Spinner
    private lateinit var spSub1: Spinner
    private lateinit var spSub2: Spinner
    private lateinit var spContainer: Spinner
    private lateinit var spTsFirst: Spinner
    private lateinit var spTsLast: Spinner
    private lateinit var spTrack: Spinner
    private lateinit var spExtFmt: Spinner
    private lateinit var cbKeepAudio: CheckBox
    private lateinit var cbBsf: CheckBox
    private lateinit var cbIgnoreGap: CheckBox
    private lateinit var rowVideo: View
    private lateinit var rowAudio: View
    private lateinit var rowSub1: View
    private lateinit var rowSub2: View
    private lateinit var rowContainer: View
    private lateinit var rowTsFirst: View
    private lateinit var rowTsLast: View
    private lateinit var rowTrack: View
    private lateinit var rowExtFmt: View
    private lateinit var tvTsInfo: TextView
    private lateinit var btnReadTracks: Button
    private lateinit var btnRun: Button
    private lateinit var btnCancel: Button
    private lateinit var progress: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView

    // ---------- UI ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(t: String): TextView = TextView(this).apply {
        text = t
        setPadding(0, dp(10), 0, dp(2))
        setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(t: String, onClick: () -> Unit): Button = Button(this).apply {
        text = t
        setOnClickListener { onClick() }
    }

    private fun labeled(title: String, v: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title))
        addView(v)
    }

    private fun show(v: View, on: Boolean) {
        v.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun onSelected(action: (Int) -> Unit): AdapterView.OnItemSelectedListener =
        object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                action(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(28))
        }

        root.addView(TextView(this).apply {
            text = "Yomi FFmpegKitNext - APK uji v0.2"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
        })

        tvPerm = TextView(this)
        btnPerm = button("Beri izin akses semua file") { requestStoragePermission() }
        tvFolder = TextView(this)
        root.addView(tvPerm)
        root.addView(btnPerm)
        root.addView(tvFolder)
        root.addView(button("Refresh daftar file") { refreshAll() })
        root.addView(button("Buat file contoh (video, audio, sub, ts, segmen)") { generateSamples() })
        root.addView(button("Buat video 10 menit (untuk tes batal)") { generateLong() })

        root.addView(label("Menu"))
        val group = RadioGroup(this)
        val titles = listOf(
            "1. Mux video + sub",
            "2. Mux video + sub + audio",
            "3. Ganti format video (remux)",
            "4. Gabung segmen .ts jadi video",
            "5. Ekstrak audio / subtitle"
        )
        val ids = ArrayList<Int>()
        for (t in titles) {
            val rb = RadioButton(this)
            rb.text = t
            rb.id = View.generateViewId()
            ids.add(rb.id)
            group.addView(rb)
        }
        root.addView(group)

        spVideo = Spinner(this)
        spAudio = Spinner(this)
        spSub1 = Spinner(this)
        spSub2 = Spinner(this)
        spContainer = Spinner(this)
        spTsFirst = Spinner(this)
        spTsLast = Spinner(this)
        spTrack = Spinner(this)
        spExtFmt = Spinner(this)
        spContainer.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, containers)

        rowVideo = labeled("Video sumber", spVideo)
        rowTsFirst = labeled("Segmen pertama (.ts)", spTsFirst)
        rowTsLast = labeled("Segmen terakhir (.ts)", spTsLast)
        tvTsInfo = TextView(this)
        cbIgnoreGap = CheckBox(this)
        cbIgnoreGap.text = "Abaikan segmen hilang"
        rowAudio = labeled("Audio terpisah", spAudio)
        rowSub1 = labeled("Subtitle 1", spSub1)
        rowSub2 = labeled("Subtitle 2 (opsional)", spSub2)
        rowTrack = labeled("Track audio / subtitle", spTrack)
        btnReadTracks = button("Baca track video terpilih") { readTracks() }
        rowExtFmt = labeled("Format keluaran ekstrak", spExtFmt)
        rowContainer = labeled("Format keluaran", spContainer)
        cbKeepAudio = CheckBox(this)
        cbKeepAudio.text = "Ikut audio bawaan video (menu 2)"
        cbBsf = CheckBox(this)
        cbBsf.text = "Paksa -bsf:a aac_adtstoasc (menu 4, mp4)"

        root.addView(rowVideo)
        root.addView(rowTsFirst)
        root.addView(rowTsLast)
        root.addView(tvTsInfo)
        root.addView(cbIgnoreGap)
        root.addView(rowAudio)
        root.addView(rowSub1)
        root.addView(rowSub2)
        root.addView(rowTrack)
        root.addView(btnReadTracks)
        root.addView(rowExtFmt)
        root.addView(rowContainer)
        root.addView(cbKeepAudio)
        root.addView(cbBsf)

        spTsFirst.onItemSelectedListener = onSelected { updateTsInfo() }
        spTsLast.onItemSelectedListener = onSelected { updateTsInfo() }
        spTrack.onItemSelectedListener = onSelected { pos -> updateExtFormats(pos) }

        btnRun = button("JALANKAN") { runSelected() }
        btnCancel = button("BATAL") { cancelRun() }
        btnCancel.isEnabled = false
        root.addView(btnRun)
        root.addView(btnCancel)
        root.addView(button("Info media (video terpilih)") { infoSelected() })
        root.addView(button("Info build (-version, -buildconf)") { infoBuild() })
        root.addView(button("Cek komponen (muxer, demuxer, protokol)") { infoComponents() })

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        tvStatus = TextView(this)
        root.addView(progress)
        root.addView(tvStatus)
        root.addView(button("Salin log") { copyLog() })

        tvLog = TextView(this)
        tvLog.typeface = Typeface.MONOSPACE
        tvLog.textSize = 11f
        tvLog.setTextIsSelectable(true)
        root.addView(tvLog)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        group.setOnCheckedChangeListener { _, checkedId ->
            menu = ids.indexOf(checkedId) + 1
            updateVisibility()
        }
        (group.getChildAt(0) as RadioButton).isChecked = true
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    private fun updateVisibility() {
        show(rowVideo, menu != 4)
        show(rowAudio, menu == 2)
        show(cbKeepAudio, menu == 2)
        show(rowSub1, menu == 1 || menu == 2)
        show(rowSub2, menu == 1 || menu == 2)
        show(rowContainer, menu in 1..4)
        show(rowTsFirst, menu == 4)
        show(rowTsLast, menu == 4)
        show(tvTsInfo, menu == 4)
        show(cbIgnoreGap, menu == 4)
        show(cbBsf, menu == 4)
        show(rowTrack, menu == 5)
        show(btnReadTracks, menu == 5)
        show(rowExtFmt, menu == 5)
    }

    // ---------- izin dan daftar file ----------

    private fun hasStoragePermission(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ), 1
            )
        }
    }

    private fun refreshAll() {
        val ok = hasStoragePermission()
        tvPerm.text = if (ok) "Izin akses file: OK" else "Izin akses file: BELUM. Tekan tombol, aktifkan, lalu kembali ke app."
        show(btnPerm, !ok)
        refreshFiles()
        updateVisibility()
    }

    private fun fillSpinner(sp: Spinner, items: List<String>, selectLast: Boolean = false) {
        val prev = sp.selectedItem?.toString()
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        val i = if (prev != null) items.indexOf(prev) else -1
        if (i >= 0) {
            sp.setSelection(i)
        } else if (selectLast && items.isNotEmpty()) {
            sp.setSelection(items.size - 1)
        }
    }

    private fun rel(f: File): String = f.relativeTo(baseDir).path

    private fun tsSortKey(f: File): Triple<String, String, Long> {
        val m = tsNameRegex.matchEntire(f.name)
        return if (m != null) {
            Triple(f.parent ?: "", m.groupValues[1].lowercase(), m.groupValues[2].toLongOrNull() ?: Long.MAX_VALUE)
        } else {
            Triple(f.parent ?: "", f.name.lowercase(), -1L)
        }
    }

    private fun listTsFiles(): List<File> {
        val result = ArrayList<File>()
        baseDir.listFiles()?.forEach { f ->
            if (f.isFile && f.extension.equals("ts", true)) {
                result.add(f)
            } else if (f.isDirectory && f.name != "out") {
                f.listFiles()?.forEach { g ->
                    if (g.isFile && g.extension.equals("ts", true)) result.add(g)
                }
            }
        }
        return result.sortedWith(
            compareBy<File>({ tsSortKey(it).first }, { tsSortKey(it).second }, { tsSortKey(it).third })
        )
    }

    private fun refreshFiles() {
        if (hasStoragePermission()) {
            baseDir.mkdirs()
            outDir.mkdirs()
            val top = baseDir.listFiles()?.filter { it.isFile } ?: emptyList()
            val outs = outDir.listFiles()?.filter { it.isFile && !it.name.startsWith("_") } ?: emptyList()
            val all = (top + outs).sortedBy { rel(it).lowercase() }
            videoFiles = all.filter { it.extension.lowercase() in videoExt }
            audioFiles = all.filter { it.extension.lowercase() in audioExt }
            subFiles = all.filter { it.extension.lowercase() in subExt }
            tsFiles = listTsFiles()
        } else {
            videoFiles = emptyList()
            audioFiles = emptyList()
            subFiles = emptyList()
            tsFiles = emptyList()
        }
        fillSpinner(spVideo, videoFiles.map { rel(it) })
        fillSpinner(spAudio, audioFiles.map { rel(it) })
        fillSpinner(spSub1, listOf("(tidak ada)") + subFiles.map { rel(it) })
        fillSpinner(spSub2, listOf("(tidak ada)") + subFiles.map { rel(it) })
        fillSpinner(spTsFirst, tsFiles.map { rel(it) })
        fillSpinner(spTsLast, tsFiles.map { rel(it) }, true)
        tvFolder.text = "Folder: ${baseDir.absolutePath}\n" +
            "Video/ts: ${videoFiles.size}, audio: ${audioFiles.size}, sub: ${subFiles.size}, segmen ts: ${tsFiles.size}\n" +
            "Hasil di: ${outDir.absolutePath}"
        updateTsInfo()
    }

    private fun selSub(sp: Spinner): File? = subFiles.getOrNull(sp.selectedItemPosition - 1)

    // ---------- rencana segmen TS ----------

    private fun planTs(first: File?, last: File?): TsPlan {
        fun err(m: String) = TsPlan(emptyList(), emptyList(), m)
        if (first == null || last == null) return err("Pilih segmen pertama dan terakhir.")
        if (first.parentFile?.absolutePath != last.parentFile?.absolutePath) {
            return err("Segmen pertama dan terakhir harus di folder yang sama.")
        }
        val m1 = tsNameRegex.matchEntire(first.name)
        val m2 = tsNameRegex.matchEntire(last.name)
        if (m1 == null || m2 == null) return err("Nama file harus mengandung nomor urut, contoh seg_001.ts.")
        val prefix = m1.groupValues[1]
        val suffix = m1.groupValues[3]
        if (m2.groupValues[1] != prefix || m2.groupValues[3] != suffix) {
            return err("Pola nama segmen pertama dan terakhir berbeda.")
        }
        val n1 = m1.groupValues[2].toLongOrNull() ?: return err("Nomor segmen terlalu besar.")
        val n2 = m2.groupValues[2].toLongOrNull() ?: return err("Nomor segmen terlalu besar.")
        val lo = minOf(n1, n2)
        val hi = maxOf(n1, n2)
        if (hi - lo > 200000L) return err("Rentang segmen terlalu besar.")
        val byNum = TreeMap<Long, File>()
        first.parentFile?.listFiles()?.forEach { f ->
            val m = tsNameRegex.matchEntire(f.name)
            if (m != null && m.groupValues[1] == prefix && m.groupValues[3] == suffix) {
                val n = m.groupValues[2].toLongOrNull()
                if (n != null && n >= lo && n <= hi) byNum[n] = f
            }
        }
        val missing = (lo..hi).filter { !byNum.containsKey(it) }
        return TsPlan(byNum.values.toList(), missing, null)
    }

    private fun updateTsInfo() {
        if (!::tvTsInfo.isInitialized) return
        val plan = planTs(
            tsFiles.getOrNull(spTsFirst.selectedItemPosition),
            tsFiles.getOrNull(spTsLast.selectedItemPosition)
        )
        val err = plan.error
        if (err != null) {
            tvTsInfo.text = err
            return
        }
        val mb = plan.files.sumOf { it.length() } / 1048576L
        var t = "Akan digabung: ${plan.files.size} segmen ($mb MB)"
        if (plan.missing.isNotEmpty()) {
            t += "\nPERINGATAN: ${plan.missing.size} nomor hilang, contoh: ${plan.missing.take(5)}"
        }
        tvTsInfo.text = t
    }

    private fun mergeSegments(files: List<File>, dest: File): Boolean {
        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        val buf = ByteArray(1 shl 20)
        var done = 0
        try {
            FileOutputStream(dest).use { os ->
                for (f in files) {
                    if (cancelRequested) {
                        log("Dibatalkan saat menggabung segmen.")
                        return false
                    }
                    FileInputStream(f).use { ins ->
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                        }
                    }
                    done++
                    if (done % 10 == 0 || done == files.size) {
                        val pct = done * 100 / files.size
                        runOnUiThread {
                            progress.progress = pct
                            tvStatus.text = "Menggabung segmen $done/${files.size}"
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            log("Gagal menggabung segmen: $t")
            return false
        }
        log("Gabungan selesai: ${dest.length()} byte dari ${files.size} segmen.")
        return true
    }

    // ---------- track (menu 5) ----------

    private fun updateExtFormats(pos: Int) {
        val t = tracks.getOrNull(pos)
        val items: List<String>
        val def: String
        if (t == null) {
            items = listOf("-")
            def = "-"
        } else if (t.type == "audio") {
            items = listOf("m4a", "mka")
            def = if (t.codec in setOf("aac", "mp3", "ac3", "eac3", "alac")) "m4a" else "mka"
        } else {
            items = listOf("srt", "vtt", "ass")
            def = when (t.codec) {
                "ass", "ssa" -> "ass"
                "webvtt" -> "vtt"
                else -> "srt"
            }
        }
        extFormats = items
        spExtFmt.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        spExtFmt.setSelection(items.indexOf(def).coerceAtLeast(0))
    }

    private fun readTracks() {
        val video = videoFiles.getOrNull(spVideo.selectedItemPosition)
        runBg("Membaca track...") {
            if (video == null) {
                log("Pilih video dulu.")
                return@runBg
            }
            val info = FFprobeKit.getMediaInformation(video.absolutePath).getMediaInformation()
            if (info == null) {
                log("getMediaInformation mengembalikan null.")
                return@runBg
            }
            val list = ArrayList<Track>()
            val langRe = Regex("language\"?\\s*[:=]\\s*\"?([A-Za-z-]+)")
            info.getStreams()?.forEach { s ->
                val type = s.getType() ?: ""
                if (type == "audio" || type == "subtitle") {
                    val idx = s.getIndex()?.toInt() ?: return@forEach
                    val tagStr = s.getTags()?.toString() ?: ""
                    val lang = langRe.find(tagStr)?.groupValues?.get(1) ?: ""
                    list.add(Track(idx, type, s.getCodec() ?: "", lang))
                }
            }
            tracks = list
            log("Track audio/subtitle ditemukan: ${list.size}")
            for (t in list) log("  #${t.index} ${t.type} ${t.codec} [${t.lang}]")
            runOnUiThread {
                spTrack.adapter = ArrayAdapter(
                    this,
                    android.R.layout.simple_spinner_dropdown_item,
                    list.map { "#${it.index} ${it.type} ${it.codec} [${it.lang}]" }
                )
                updateExtFormats(0)
            }
        }
    }

    // ---------- log ----------

    private fun resetLog() {
        synchronized(fullLog) { fullLog.setLength(0) }
        runOnUiThread { tvLog.text = "" }
    }

    private fun log(msg: String?) {
        val m = msg ?: ""
        val shown: String
        synchronized(fullLog) {
            fullLog.append(m)
            if (!m.endsWith("\n")) fullLog.append('\n')
            shown = if (fullLog.length > 6000) fullLog.substring(fullLog.length - 6000) else fullLog.toString()
        }
        runOnUiThread { tvLog.text = shown }
    }

    private fun saveLog() {
        try {
            outDir.mkdirs()
            val text = synchronized(fullLog) { fullLog.toString() }
            File(outDir, "last-log.txt").writeText(text)
        } catch (t: Throwable) {
            // abaikan
        }
    }

    private fun copyLog() {
        val text = synchronized(fullLog) { fullLog.toString() }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("log", text))
        tvStatus.text = "Log disalin (${text.length} karakter)"
    }

    // ---------- state berjalan ----------

    private fun setRunningUi(on: Boolean) {
        btnRun.isEnabled = !on
        btnCancel.isEnabled = on
        if (on) progress.progress = 0
    }

    private fun finishRun() {
        running = false
        saveLog()
        runOnUiThread {
            setRunningUi(false)
            tvStatus.text = "Selesai. Log tersimpan: ${File(outDir, "last-log.txt").absolutePath}"
            if (hasStoragePermission()) refreshFiles()
        }
    }

    private fun runBg(title: String, block: () -> Unit) {
        if (running) {
            log("Masih ada proses berjalan.")
            return
        }
        running = true
        resetLog()
        runOnUiThread {
            setRunningUi(true)
            btnCancel.isEnabled = false
            tvStatus.text = title
        }
        bg.execute {
            try {
                block()
            } catch (t: Throwable) {
                log("ERROR: $t\n${t.stackTraceToString()}")
            }
            finishRun()
        }
    }

    private fun fail(msg: String) {
        resetLog()
        log(msg)
    }

    // ---------- ffprobe ----------

    private fun durationSec(path: String): Double? = try {
        FFprobeKit.getMediaInformation(path).getMediaInformation()?.getDuration()?.toDoubleOrNull()
    } catch (t: Throwable) {
        null
    }

    private fun mediaInfoText(path: String): String {
        val sb = StringBuilder()
        val session = FFprobeKit.getMediaInformation(path)
        val info = session.getMediaInformation()
        sb.append("--- media info: $path\n")
        if (info == null) {
            sb.append("getMediaInformation mengembalikan null\n")
            return sb.toString()
        }
        sb.append("durasi (detik): ${info.getDuration()}\n")
        info.getStreams()?.forEach { s ->
            sb.append("  stream #${s.getIndex()} tipe=${s.getType()} codec=${s.getCodec()} tags=${s.getTags()}\n")
        }
        return sb.toString()
    }

    // ---------- ffmpeg ----------

    private fun startFfmpeg(
        args: List<String>,
        out: File,
        durProvider: () -> Double?,
        prepare: (() -> Boolean)? = null,
        cleanup: (() -> Unit)? = null
    ) {
        if (running) {
            log("Masih ada proses berjalan.")
            return
        }
        running = true
        cancelRequested = false
        resetLog()
        runOnUiThread {
            setRunningUi(true)
            tvStatus.text = "Memulai..."
        }
        log("CMD: ffmpeg " + args.joinToString(" ") { if (it.contains(' ')) "\"$it\"" else it })
        val done: () -> Unit = {
            try {
                cleanup?.invoke()
            } catch (t: Throwable) {
                log("Error saat pembersihan: $t")
            }
            finishRun()
        }
        bg.execute {
            try {
                if (prepare != null && !prepare()) {
                    log("Persiapan gagal atau dibatalkan.")
                    done()
                    return@execute
                }
                val dur = durProvider()
                log("Durasi acuan (detik): $dur")
                FFmpegKit.executeWithArgumentsAsync(
                    args.toTypedArray(),
                    { session ->
                        try {
                            val rc = session.getReturnCode()
                            val ok = rc != null && ReturnCode.isSuccess(rc)
                            val cancelled = rc != null && ReturnCode.isCancel(rc)
                            log("=== Selesai: returnCode=$rc sukses=$ok batal=$cancelled ===")
                            if (!ok) {
                                val exists = out.exists()
                                log("File keluaran ada sebelum dibersihkan: $exists (${if (exists) out.length() else 0} byte)")
                                if (exists) log("Hapus file keluaran: ${out.delete()}")
                            } else {
                                log("Ukuran keluaran: ${out.length()} byte -> ${out.absolutePath}")
                                log(mediaInfoText(out.absolutePath))
                                val e = out.extension.lowercase()
                                if (e == "srt" || e == "vtt" || e == "ass") {
                                    log("--- isi awal ${out.name} ---")
                                    log(out.readLines().take(15).joinToString("\n"))
                                }
                            }
                        } catch (t: Throwable) {
                            log("Error di callback selesai: $t")
                        }
                        done()
                    },
                    { l -> log(l.message) },
                    { st ->
                        val d = dur
                        if (d != null && d > 0.0) {
                            val pct = ((st.time.toDouble() / 1000.0) / d * 100.0).coerceIn(0.0, 100.0).toInt()
                            runOnUiThread {
                                progress.progress = pct
                                tvStatus.text = "Proses... $pct%"
                            }
                        } else {
                            runOnUiThread { tvStatus.text = "Proses... time=${st.time}" }
                        }
                    }
                )
            } catch (t: Throwable) {
                log("ERROR memulai ffmpeg: $t\n${t.stackTraceToString()}")
                done()
            }
        }
    }

    private fun cancelRun() {
        cancelRequested = true
        try {
            FFmpegKit.cancel()
            log("Perintah batal dikirim.")
        } catch (t: Throwable) {
            log("Gagal membatalkan: $t")
        }
    }

    private fun runSelected() {
        if (!hasStoragePermission()) {
            fail("Izin akses file belum diberikan.")
            return
        }
        val container = containers[spContainer.selectedItemPosition.coerceIn(0, containers.size - 1)]
        if (menu == 4) {
            runTs(container)
            return
        }
        val video = videoFiles.getOrNull(spVideo.selectedItemPosition)
        if (video == null) {
            fail("Pilih video dulu (taruh file di ${baseDir.absolutePath}).")
            return
        }
        if (menu == 5) {
            runExtract(video)
            return
        }

        val subs = listOfNotNull(selSub(spSub1), selSub(spSub2))
        val args = ArrayList<String>()
        args += listOf("-y", "-hide_banner")
        val ext = container

        when (menu) {
            1 -> {
                if (subs.isEmpty()) {
                    fail("Menu 1 butuh minimal satu subtitle.")
                    return
                }
                if (container == "ts") {
                    fail("Menu 1: pilih format mp4 atau mkv.")
                    return
                }
                args += listOf("-i", video.absolutePath)
                for (s in subs) args += listOf("-i", s.absolutePath)
                args += listOf("-map", "0:v", "-map", "0:a?")
                for (i in subs.indices) args += listOf("-map", "${i + 1}:0")
                args += listOf("-c", "copy")
                if (container == "mp4") args += listOf("-c:s", "mov_text")
            }
            2 -> {
                val audio = audioFiles.getOrNull(spAudio.selectedItemPosition)
                if (audio == null) {
                    fail("Menu 2 butuh file audio.")
                    return
                }
                if (container == "ts") {
                    fail("Menu 2: pilih format mp4 atau mkv.")
                    return
                }
                args += listOf("-i", video.absolutePath, "-i", audio.absolutePath)
                for (s in subs) args += listOf("-i", s.absolutePath)
                args += listOf("-map", "0:v")
                if (cbKeepAudio.isChecked) args += listOf("-map", "0:a?")
                args += listOf("-map", "1:a:0")
                for (i in subs.indices) args += listOf("-map", "${i + 2}:0")
                args += listOf("-c", "copy")
                if (container == "mp4") args += listOf("-c:s", "mov_text")
            }
            3 -> {
                args += listOf("-i", video.absolutePath)
                when (container) {
                    "mp4" -> args += listOf("-map", "0:v", "-map", "0:a?", "-map", "0:s?", "-c", "copy", "-c:s", "mov_text")
                    "mkv" -> args += listOf("-map", "0", "-c", "copy")
                    else -> args += listOf("-map", "0:v", "-map", "0:a?", "-c", "copy")
                }
            }
            else -> {
                fail("Pilih menu dulu.")
                return
            }
        }

        if (ext == "mp4") args += listOf("-movflags", "+faststart")
        outDir.mkdirs()
        val out = File(outDir, "${video.nameWithoutExtension}_m$menu.$ext")
        args += out.absolutePath
        startFfmpeg(args, out, { durationSec(video.absolutePath) })
    }

    private fun runTs(container: String) {
        if (container == "ts") {
            fail("Menu 4: pilih format mp4 atau mkv.")
            return
        }
        val plan = planTs(
            tsFiles.getOrNull(spTsFirst.selectedItemPosition),
            tsFiles.getOrNull(spTsLast.selectedItemPosition)
        )
        val err = plan.error
        if (err != null) {
            fail(err)
            return
        }
        if (plan.missing.isNotEmpty() && !cbIgnoreGap.isChecked) {
            fail(
                "Ada ${plan.missing.size} nomor segmen hilang (contoh: ${plan.missing.take(10)}). " +
                    "Unduh ulang segmen itu, atau centang 'Abaikan segmen hilang'."
            )
            return
        }
        outDir.mkdirs()
        val total = plan.files.sumOf { it.length() }
        val need = total * 2L + 50L * 1048576L
        val free = outDir.usableSpace
        if (free < need) {
            fail("Ruang tidak cukup: butuh sekitar ${need / 1048576L} MB, tersedia ${free / 1048576L} MB.")
            return
        }
        val first = plan.files.first()
        val tmp = File(outDir, "_gabungan_tmp.ts")
        val prefix = (tsNameRegex.matchEntire(first.name)?.groupValues?.get(1) ?: "").trim('_', '-', '.', ' ')
        val folderName = if (first.parentFile?.absolutePath == baseDir.absolutePath) "" else (first.parentFile?.name ?: "")
        val base = listOf(folderName, prefix).filter { it.isNotBlank() }.joinToString("_").ifBlank { "segmen" }
        val out = File(outDir, "${base}_m4.$container")

        val args = ArrayList<String>()
        args += listOf("-y", "-hide_banner", "-i", tmp.absolutePath, "-map", "0:v", "-map", "0:a?", "-c", "copy")
        if (container == "mp4") {
            if (cbBsf.isChecked) args += listOf("-bsf:a", "aac_adtstoasc")
            args += listOf("-movflags", "+faststart")
        }
        args += out.absolutePath

        val files = plan.files
        startFfmpeg(
            args, out,
            { durationSec(tmp.absolutePath) },
            prepare = {
                log("Menggabung ${files.size} segmen (${total / 1048576L} MB)...")
                mergeSegments(files, tmp)
            },
            cleanup = {
                if (tmp.exists()) log("Hapus file sementara: ${tmp.delete()}")
            }
        )
    }

    private fun runExtract(video: File) {
        val t = tracks.getOrNull(spTrack.selectedItemPosition)
        if (t == null) {
            fail("Tekan 'Baca track video terpilih' dulu, lalu pilih track.")
            return
        }
        val fmt = extFormats.getOrNull(spExtFmt.selectedItemPosition) ?: ""
        val lang = if (t.lang.isBlank()) "" else "_${t.lang}"
        outDir.mkdirs()
        val args = ArrayList<String>()
        args += listOf("-y", "-hide_banner", "-i", video.absolutePath, "-map", "0:${t.index}")
        val out = File(outDir, "${video.nameWithoutExtension}_trk${t.index}$lang.$fmt")

        if (t.type == "audio") {
            args += listOf("-vn", "-sn", "-c:a", "copy")
            if (fmt == "m4a") {
                args += listOf("-f", "mp4")
            } else if (fmt == "mka") {
                args += listOf("-f", "matroska")
            } else {
                fail("Pilih format keluaran audio (m4a atau mka).")
                return
            }
        } else if (t.type == "subtitle") {
            val enc = when (fmt) {
                "srt" -> "subrip"
                "vtt" -> "webvtt"
                "ass" -> "ass"
                else -> ""
            }
            if (enc.isEmpty()) {
                fail("Pilih format keluaran subtitle (srt, vtt, atau ass).")
                return
            }
            args += listOf("-vn", "-an", "-c:s", enc)
        } else {
            fail("Tipe track tidak didukung: ${t.type}")
            return
        }
        args += out.absolutePath
        startFfmpeg(args, out, { durationSec(video.absolutePath) })
    }

    // ---------- tombol info ----------

    private fun infoSelected() {
        val video = videoFiles.getOrNull(spVideo.selectedItemPosition)
        runBg("Membaca info media...") {
            if (video == null) {
                log("Pilih video dulu.")
            } else {
                log(mediaInfoText(video.absolutePath))
            }
        }
    }

    private fun infoBuild() {
        runBg("Info build...") {
            try {
                for (a in listOf(listOf("-version"), listOf("-buildconf"))) {
                    val s = FFmpegKit.executeWithArguments(a.toTypedArray())
                    log("=== ffmpeg ${a.joinToString(" ")} ===\n${s.getOutput()}")
                }
            } catch (t: Throwable) {
                log("GAGAL memuat/menjalankan library: $t\n${t.stackTraceToString()}")
            }
        }
    }

    private fun infoComponents() {
        runBg("Cek komponen...") {
            val flags = listOf("-muxers", "-demuxers", "-encoders", "-bsfs", "-protocols")
            val texts = HashMap<String, String>()
            val all = StringBuilder()
            for (f in flags) {
                val s = FFmpegKit.executeWithArguments(arrayOf("-hide_banner", f))
                val t = s.getOutput().toString()
                texts[f] = t
                all.append("##### ").append(f).append('\n').append(t).append('\n')
            }
            outDir.mkdirs()
            File(outDir, "komponen.txt").writeText(all.toString())
            val need = listOf(
                "-muxers" to listOf("mp4", "matroska", "mpegts", "segment", "srt", "webvtt", "ass"),
                "-demuxers" to listOf("mpegts", "hls", "mov", "matroska", "srt", "webvtt", "ass"),
                "-encoders" to listOf("mov_text", "subrip", "webvtt", "ass"),
                "-protocols" to listOf("file", "ffkitsaf"),
                "-bsfs" to listOf("aac_adtstoasc")
            )
            for ((flag, names) in need) {
                val t = texts[flag] ?: ""
                for (n in names) {
                    val re = Regex("(^|[\\s,])" + Regex.escape(n) + "([\\s,]|$)", RegexOption.MULTILINE)
                    val mark = if (re.containsMatchIn(t)) "OK   " else "GAGAL"
                    log("$mark $flag $n")
                }
            }
            log("Daftar lengkap: ${File(outDir, "komponen.txt").absolutePath}")
        }
    }

    // ---------- pembuat file contoh ----------

    private fun generateSamples() {
        if (!hasStoragePermission()) {
            fail("Izin akses file belum diberikan.")
            return
        }
        runBg("Membuat file contoh...") {
            baseDir.mkdirs()
            outDir.mkdirs()
            File(baseDir, "contoh.srt").writeText(
                "1\n00:00:01,000 --> 00:00:03,000\nHalo dari SRT\n\n2\n00:00:04,000 --> 00:00:06,000\nBaris kedua SRT\n"
            )
            File(baseDir, "contoh.vtt").writeText(
                "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHalo dari VTT\n\n00:00:04.000 --> 00:00:06.000\nBaris kedua VTT\n"
            )
            val ass = listOf(
                "[Script Info]",
                "ScriptType: v4.00+",
                "PlayResX: 640",
                "PlayResY: 360",
                "",
                "[V4+ Styles]",
                "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding",
                "Style: Default,Arial,24,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,0,2,10,10,10,1",
                "",
                "[Events]",
                "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text",
                "Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,Halo dari ASS",
                "Dialogue: 0,0:00:04.00,0:00:06.00,Default,,0,0,0,,Baris kedua ASS",
                ""
            ).joinToString("\n")
            File(baseDir, "contoh.ass").writeText(ass)
            log("Subtitle contoh (srt, vtt, ass) ditulis.")

            val segDir = File(baseDir, "segcontoh")
            segDir.mkdirs()
            val mp4 = File(baseDir, "contoh.mp4").absolutePath
            val m4a = File(baseDir, "contoh_audio.m4a").absolutePath
            val ts = File(baseDir, "contoh.ts").absolutePath
            val segPattern = File(segDir, "seg_%03d.ts").absolutePath
            val steps = listOf(
                listOf(
                    "-y", "-hide_banner",
                    "-f", "lavfi", "-i", "testsrc=size=640x360:rate=25",
                    "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100",
                    "-t", "10", "-c:v", "mpeg4", "-q:v", "5", "-pix_fmt", "yuv420p",
                    "-c:a", "aac", mp4
                ),
                listOf(
                    "-y", "-hide_banner",
                    "-f", "lavfi", "-i", "sine=frequency=330:sample_rate=44100:duration=10",
                    "-c:a", "aac", m4a
                ),
                listOf("-y", "-hide_banner", "-i", mp4, "-c", "copy", ts),
                listOf(
                    "-y", "-hide_banner", "-i", mp4, "-c", "copy",
                    "-f", "segment", "-segment_time", "2", "-segment_format", "mpegts",
                    segPattern
                )
            )
            for (s in steps) {
                val sess = FFmpegKit.executeWithArguments(s.toTypedArray())
                val rc = sess.getReturnCode()
                val ok = rc != null && ReturnCode.isSuccess(rc)
                log("langkah -> ${s.last()} sukses=$ok")
                if (!ok) log(sess.getOutput().toString().takeLast(1500))
            }
            val n = segDir.listFiles()?.size ?: 0
            log("Jumlah segmen contoh di ${segDir.name}: $n")
        }
    }

    private fun generateLong() {
        if (!hasStoragePermission()) {
            fail("Izin akses file belum diberikan.")
            return
        }
        baseDir.mkdirs()
        val out = File(baseDir, "panjang.mp4")
        val args = listOf(
            "-y", "-hide_banner",
            "-f", "lavfi", "-i", "testsrc2=size=1920x1080:rate=30",
            "-t", "600", "-c:v", "mpeg4", "-q:v", "2", "-pix_fmt", "yuv420p",
            out.absolutePath
        )
        startFfmpeg(args, out, { 600.0 })
    }
}