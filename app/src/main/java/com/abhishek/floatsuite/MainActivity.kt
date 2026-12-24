package com.abhishek.floatsuite

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class MainActivity : AppCompatActivity() {

    private lateinit var mainContainer: LinearLayout
    private lateinit var contentHolder: FrameLayout
    private var showingCalcPage = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        mainContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
        }

        // Top App Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(36, 36, 36, 30)
        }

        val titleTv = TextView(this).apply {
            text = "FloatSuite Pro"
            textSize = 20f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val calcToggleBtn = TextView(this).apply {
            text = "🧮"
            textSize = 22f
            setPadding(20, 8, 20, 8)
            setOnClickListener {
                showingCalcPage = !showingCalcPage
                renderBody()
            }
        }

        val permMenuBtn = TextView(this).apply {
            text = "☰"
            textSize = 22f
            setTextColor(Color.WHITE)
            setPadding(16, 8, 8, 8)
            setOnClickListener { showPermissionsDialog() }
        }

        topBar.addView(titleTv)
        topBar.addView(calcToggleBtn)
        topBar.addView(permMenuBtn)
        mainContainer.addView(topBar)

        contentHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        mainContainer.addView(contentHolder)
        setContentView(mainContainer)

        renderBody()
    }

    private fun renderBody() {
        contentHolder.removeAllViews()
        if (showingCalcPage) {
            contentHolder.addView(TapeCalculatorView(this))
            return
        }

        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 40)
        }

        // 5 Module Rows
        col.addView(makeModuleRow("1. Floating Window", AppPrefs.isFloatOn(this), { showAnnotationSettings() }) { on ->
            AppPrefs.setFloatOn(this, on)
            syncService()
        })
        col.addView(makeModuleRow("2. Google Window", AppPrefs.isGoogleOn(this), null) { on ->
            AppPrefs.setGoogleOn(this, on)
            syncService()
        })
        col.addView(makeModuleRow("3. Notes Window", AppPrefs.isNotesOn(this), { showNotesSettings() }) { on ->
            AppPrefs.setNotesOn(this, on)
            syncService()
        })
        col.addView(makeModuleRow("4. Lens Window", AppPrefs.isLensOn(this), null) { on ->
            AppPrefs.setLensOn(this, on)
            syncService()
        })
        col.addView(makeModuleRow("5. Calculator Window", AppPrefs.isCalcOn(this), null) { on ->
            AppPrefs.setCalcOn(this, on)
            syncService()
        })

        // Window Size Preset Bar (Full / Half / Compact)
        val sizeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 28, 8, 20)
        }
        val sizeLabel = TextView(this).apply {
            text = "Window Size:"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        sizeRow.addView(sizeLabel)

        val names = listOf("Full", "Half", "Compact")
        val currentSize = AppPrefs.getWindowSize(this)
        names.forEachIndexed { idx, name ->
            val chip = TextView(this).apply {
                text = name
                textSize = 13f
                setTextColor(if (idx == currentSize) Color.WHITE else Color.parseColor("#94A3B8"))
                setBackgroundColor(if (idx == currentSize) Color.parseColor("#2563EB") else Color.parseColor("#1E293B"))
                setPadding(24, 12, 24, 12)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(8, 0, 0, 0)
                layoutParams = lp
                setOnClickListener {
                    AppPrefs.setWindowSize(this@MainActivity, idx)
                    renderBody()
                }
            }
            sizeRow.addView(chip)
        }
        col.addView(sizeRow)

        // Start / Refresh Dock Button
        val startBtn = Button(this).apply {
            text = "▶ Start / Refresh Floating Dock"
            setBackgroundColor(Color.parseColor("#2563EB"))
            setTextColor(Color.WHITE)
            setOnClickListener { syncService() }
        }
        col.addView(startBtn)

        // In-App Calculator Quick Button
        val openCalcBtn = Button(this).apply {
            text = "🧮 Open Worksheet Calculator (In-App)"
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.WHITE)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 16, 0, 24)
            layoutParams = lp
            setOnClickListener {
                showingCalcPage = true
                renderBody()
            }
        }
        col.addView(openCalcBtn)

        // Saved Notes Folders Section
        val folderHeader = TextView(this).apply {
            text = "📁 Saved Notes Folders"
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(4, 12, 4, 12)
        }
        col.addView(folderHeader)

        val notes = AppPrefs.loadNotes(this).filter { !it.isDeleted }
        if (notes.isEmpty()) {
            col.addView(TextView(this).apply {
                text = "Abhi koi note save nahi hai. Floating 'N' tab se note likhein."
                setTextColor(Color.parseColor("#64748B"))
                textSize = 13f
                setPadding(4, 4, 4, 12)
            })
        } else {
            val grouped = notes.groupBy { it.folder }
            grouped.forEach { (folder, items) ->
                val card = TextView(this).apply {
                    text = "📂 $folder (${items.size} notes)"
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    setBackgroundColor(Color.parseColor("#1E293B"))
                    setPadding(24, 22, 24, 22)
                    val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.setMargins(0, 6, 0, 6)
                    layoutParams = lp
                    setOnClickListener { showFolderNotesDialog(folder) }
                }
                col.addView(card)
            }
        }

        scroll.addView(col)
        contentHolder.addView(scroll)
    }

    private fun makeModuleRow(
        title: String,
        checked: Boolean,
        onSettings: (() -> Unit)?,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 20, 24, 20)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 8, 0, 8)
            layoutParams = lp
        }

        val menuIcon = TextView(this).apply {
            text = if (onSettings != null) "☰" else "•"
            textSize = 18f
            setTextColor(if (onSettings != null) Color.parseColor("#38BDF8") else Color.parseColor("#475569"))
            setPadding(0, 0, 24, 0)
            if (onSettings != null) setOnClickListener { onSettings() }
        }

        val tv = TextView(this).apply {
            text = title
            textSize = 15f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val sw = SwitchCompat(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
        }

        row.addView(menuIcon)
        row.addView(tv)
        row.addView(sw)
        return row
    }

    private fun syncService() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Pehle Overlay permission allow karein!", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val i = Intent(this, FloatingService::class.java).apply { action = FloatingService.ACTION_SYNC }
        startForegroundService(i)
    }

    private fun showPermissionsDialog() {
        val overlayOk = if (Settings.canDrawOverlays(this)) "✅ Allowed" else "❌ Needed"
        AlertDialog.Builder(this)
            .setTitle("Permissions")
            .setMessage("Display Over Other Apps: $overlayOk\n\nScreen Capture (Lens): Automatic prompt on 'L' tap.")
            .setPositiveButton("Open Overlay Settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showAnnotationSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        fun addSeek(label: String, maxVal: Int, initVal: Int, onSet: (Int) -> Unit) {
            val tv = TextView(this).apply { text = "$label: $initVal" }
            val sb = SeekBar(this).apply {
                max = maxVal
                progress = initVal
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                        tv.text = "$label: $p"
                        onSet(p)
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            box.addView(tv)
            box.addView(sb)
        }

        addSeek("1a. Pen Width", 40, AppPrefs.getPenWidth(this).toInt()) { AppPrefs.setPenWidth(this, it.coerceAtLeast(1).toFloat()) }
        addSeek("1b. Pen Wetness (Alpha)", 255, AppPrefs.getPenWetness(this)) { AppPrefs.setPenWetness(this, it.coerceAtLeast(30)) }
        addSeek("1c. Eraser Size", 100, AppPrefs.getEraserSize(this).toInt()) { AppPrefs.setEraserSize(this, it.coerceAtLeast(10).toFloat()) }
        addSeek("1d. Default Sheet Opacity", 200, AppPrefs.getSheetOpacity(this)) { AppPrefs.setSheetOpacity(this, it) }

        val autoHideCb = CheckBox(this).apply {
            text = "Auto-hide annotation on Lock (uncheck = Manual Eye)"
            isChecked = AppPrefs.isAutoHideOnLock(this@MainActivity)
            setOnCheckedChangeListener { _, checked -> AppPrefs.setAutoHideOnLock(this@MainActivity, checked) }
        }
        box.addView(autoHideCb)

        AlertDialog.Builder(this)
            .setTitle("Floating Annotation Settings")
            .setView(box)
            .setPositiveButton("Done", null)
            .show()
    }

    private fun showNotesSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }
        val tv = TextView(this).apply { text = "Notes Font Size: ${AppPrefs.getNotesFontSize(this@MainActivity).toInt()}" }
        val sb = SeekBar(this).apply {
            max = 30
            progress = AppPrefs.getNotesFontSize(this@MainActivity).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    val v = p.coerceAtLeast(10)
                    tv.text = "Notes Font Size: $v"
                    AppPrefs.setNotesFontSize(this@MainActivity, v.toFloat())
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        box.addView(tv)
        box.addView(sb)

        val colors = mapOf("Dark Slate" to 0xFF1E293B.toInt(), "Midnight" to 0xFF0F172A.toInt(), "Deep Green" to 0xFF14332B.toInt(), "Warm Brown" to 0xFF2D221B.toInt())
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 16, 0, 16) }
        colors.forEach { (name, colInt) ->
            val b = Button(this).apply {
                text = name.take(4)
                setBackgroundColor(colInt)
                setTextColor(Color.WHITE)
                setOnClickListener {
                    AppPrefs.setNotesBgColor(this@MainActivity, colInt)
                    Toast.makeText(this@MainActivity, "Colour: $name", Toast.LENGTH_SHORT).show()
                }
            }
            colorRow.addView(b)
        }
        box.addView(colorRow)

        AlertDialog.Builder(this)
            .setTitle("Notes Settings")
            .setView(box)
            .setNeutralButton("🗑️ Recycle Bin") { _, _ -> showRecycleBinDialog() }
            .setPositiveButton("Done", null)
            .show()
    }

    private fun showFolderNotesDialog(folder: String) {
        val all = AppPrefs.loadNotes(this)
        val filtered = all.filter { !it.isDeleted && it.folder == folder }
        val items = filtered.map { it.content.take(80) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("📂 $folder (Tap to Move to Bin)")
            .setItems(items) { _, idx ->
                val target = filtered[idx]
                all.find { it.id == target.id }?.isDeleted = true
                AppPrefs.saveNotes(this, all)
                renderBody()
                Toast.makeText(this, "Moved to Recycle Bin", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showRecycleBinDialog() {
        val all = AppPrefs.loadNotes(this)
        val deleted = all.filter { it.isDeleted }
        if (deleted.isEmpty()) {
            Toast.makeText(this, "Recycle Bin khali hai", Toast.LENGTH_SHORT).show()
            return
        }
        val items = deleted.map { "[${it.folder}] ${it.content.take(60)}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("🗑️ Recycle Bin (Tap to Restore)")
            .setItems(items) { _, idx ->
                val target = deleted[idx]
                all.find { it.id == target.id }?.isDeleted = false
                AppPrefs.saveNotes(this, all)
                renderBody()
                Toast.makeText(this, "Note Restored!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Empty Bin") { _, _ ->
                AppPrefs.saveNotes(this, all.filter { !it.isDeleted })
                Toast.makeText(this, "Bin Emptied", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Close", null)
            .show()
    }
}
