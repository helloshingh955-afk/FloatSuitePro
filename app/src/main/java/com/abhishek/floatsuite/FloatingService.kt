package com.abhishek.floatsuite

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.*
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*

class FloatingService : Service() {

    companion object {
        const val ACTION_SYNC = "com.abhishek.floatsuite.SYNC"
        const val ACTION_TOGGLE_ANNOT = "com.abhishek.floatsuite.TOGGLE_ANNOT"
        const val ACTION_TOGGLE_GOOGLE = "com.abhishek.floatsuite.TOGGLE_GOOGLE"
        const val ACTION_TOGGLE_NOTES = "com.abhishek.floatsuite.TOGGLE_NOTES"
        const val ACTION_TOGGLE_CALC = "com.abhishek.floatsuite.TOGGLE_CALC"
        const val ACTION_STOP = "com.abhishek.floatsuite.STOP"
        private const val CH_ID = "floatsuite_channel"
    }

    private lateinit var wm: WindowManager
    private var dockView: View? = null

    private var annotCanvas: AnnotationCanvasView? = null
    private var annotCanvasParams: WindowManager.LayoutParams? = null
    private var annotBarView: View? = null
    private var bottomLockView: View? = null
    private var isLocked = false

    private var googleWin: View? = null
    private var notesWin: View? = null
    private var calcWin: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundCompat()
        buildSideDock()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ID, "FloatSuite Active", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, CH_ID)
            .setContentTitle("FloatSuite Pro Active")
            .setContentText("Floating dock & tools ready")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(101, notif)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SYNC -> syncModules()
            ACTION_TOGGLE_ANNOT -> if (annotCanvas == null) openAnnotation() else closeAnnotation()
            ACTION_TOGGLE_GOOGLE -> if (googleWin == null) openGoogleWindow() else closeGoogleWindow()
            ACTION_TOGGLE_NOTES -> if (notesWin == null) openNotesWindow() else closeNotesWindow()
            ACTION_TOGGLE_CALC -> if (calcWin == null) openCalcWindow() else closeCalcWindow()
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            else -> syncModules()
        }
        return START_STICKY
    }

    private fun syncModules() {
        dockView?.let { safeRemove(it); dockView = null }
        buildSideDock()

        if (AppPrefs.isFloatOn(this)) {
            if (annotCanvas == null) openAnnotation()
        } else {
            closeAnnotation()
        }

        if (AppPrefs.isCalcOn(this)) {
            if (calcWin == null) openCalcWindow()
        } else {
            closeCalcWindow()
        }
    }

    private fun overlayParams(w: Int, h: Int, focusable: Boolean = false): WindowManager.LayoutParams {
        val flags = if (focusable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        return WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
    }

    private fun getWindowDimensions(): Pair<Int, Int> {
        val dm = resources.displayMetrics
        return when (AppPrefs.getWindowSize(this)) {
            0 -> Pair((dm.widthPixels * 0.94f).toInt(), (dm.heightPixels * 0.78f).toInt()) // Full
            2 -> Pair((dm.widthPixels * 0.75f).toInt(), (dm.heightPixels * 0.40f).toInt()) // Compact
            else -> Pair((dm.widthPixels * 0.88f).toInt(), (dm.heightPixels * 0.56f).toInt()) // Half
        }
    }

    private fun makeRoundedBg(color: Int, radius: Float = 24f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }
    }

    private fun makeDragHandle(targetView: View, params: WindowManager.LayoutParams): View {
        val handleContainer = FrameLayout(this).apply {
            setPadding(0, 14, 0, 14)
        }
        val pill = View(this).apply {
            background = makeRoundedBg(Color.parseColor("#94A3B8"), 12f)
            layoutParams = FrameLayout.LayoutParams(120, 10, Gravity.CENTER)
        }
        handleContainer.addView(pill)

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        handleContainer.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = e.rawX
                    touchY = e.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (e.rawX - touchX).toInt()
                    params.y = initY + (e.rawY - touchY).toInt()
                    try { wm.updateViewLayout(targetView, params) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }
        return handleContainer
    }

    // 1. RIGHT-EDGE SIDE DOCK (G, N, L, X)
    private fun buildSideDock() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        fun addTab(letter: String, bgHex: String, textHex: String, onClick: () -> Unit) {
            val tv = TextView(this).apply {
                text = letter
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(textHex))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadii = floatArrayOf(16f, 16f, 0f, 0f, 0f, 0f, 16f, 16f)
                }
                val lp = LinearLayout.LayoutParams(62, 86)
                lp.setMargins(0, 4, 0, 4)
                layoutParams = lp
                setOnClickListener { onClick() }
            }
            col.addView(tv)
        }

        if (AppPrefs.isGoogleOn(this)) {
            addTab("G", "#2563EB", "#FFFFFF") {
                if (googleWin == null) openGoogleWindow() else closeGoogleWindow()
            }
        }
        if (AppPrefs.isNotesOn(this)) {
            addTab("N", "#F8FAFC", "#0F172A") {
                if (notesWin == null) openNotesWindow() else closeNotesWindow()
            }
        }
        if (AppPrefs.isLensOn(this)) {
            addTab("L", "#EA580C", "#FFFFFF") {
                val i = Intent(this, ScreenCaptureActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(i)
            }
        }
        addTab("✖", "#1E293B", "#F87171") {
            AppPrefs.setFloatOn(this, false)
            AppPrefs.setCalcOn(this, false)
            stopSelf()
        }

        val p = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 0
            y = -80
        }
        dockView = col
        wm.addView(col, p)
    }

    // 2. FLOATING ANNOTATION WINDOW + TOP BAR + BOTTOM LOCK
    private fun openAnnotation() {
        isLocked = false
        val canvas = AnnotationCanvasView(this)
        val cp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, false)
        annotCanvas = canvas
        annotCanvasParams = cp
        wm.addView(canvas, cp)

        // Top Floating Annotation Bar
        val barRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(Color.parseColor("#EEFFFFFF"), 32f)
            setPadding(16, 4, 16, 12)
            elevation = 10f
        }
        val barParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 110
        }
        barRoot.addView(makeDragHandle(barRoot, barParams))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun iconBtn(symbol: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = symbol
                textSize = 18f
                gravity = Gravity.CENTER
                setPadding(14, 8, 14, 8)
                setOnClickListener { onClick() }
            }
        }

        row.addView(iconBtn("⚫") { canvas.isEraser = false; canvas.currentColor = Color.parseColor("#111827") })
        row.addView(iconBtn("🔵") { canvas.isEraser = false; canvas.currentColor = Color.parseColor("#2563EB") })
        row.addView(iconBtn("🔴") { canvas.isEraser = false; canvas.currentColor = Color.parseColor("#DC2626") })
        row.addView(iconBtn("🧽") { canvas.isEraser = true })
        row.addView(iconBtn("🗑️") { canvas.clearAll() })
        row.addView(iconBtn("👁️") { canvas.hideAnnotations = !canvas.hideAnnotations })
        row.addView(iconBtn("✖️") {
            AppPrefs.setFloatOn(this, false)
            closeAnnotation()
        })

        barRoot.addView(row)

        // Opacity Slider
        val slider = SeekBar(this).apply {
            max = 200
            progress = AppPrefs.getSheetOpacity(this@FloatingService)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    canvas.sheetAlpha = p
                    AppPrefs.setSheetOpacity(this@FloatingService, p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        barRoot.addView(slider)

        annotBarView = barRoot
        wm.addView(barRoot, barParams)

        // Bottom Lock + Eye Pill (Niche ki or)
        val lockPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedBg(Color.parseColor("#DD0F172A"), 40f)
            setPadding(18, 10, 18, 10)
            gravity = Gravity.CENTER_VERTICAL
        }

        val eyeQuick = TextView(this).apply {
            text = "👁️"
            textSize = 20f
            setPadding(12, 4, 16, 4)
            setOnClickListener {
                canvas.hideAnnotations = !canvas.hideAnnotations
            }
        }

        val lockBtn = TextView(this).apply {
            text = "🔓"
            textSize = 20f
            setPadding(12, 4, 12, 4)
        }

        lockBtn.setOnClickListener {
            isLocked = !isLocked
            lockBtn.text = if (isLocked) "🔒" else "🔓"
            cp.flags = if (isLocked) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            try { wm.updateViewLayout(canvas, cp) } catch (_: Exception) {}

            annotBarView?.visibility = if (isLocked) View.GONE else View.VISIBLE
            if (AppPrefs.isAutoHideOnLock(this)) {
                canvas.hideAnnotations = isLocked
            }
        }

        lockPill.addView(eyeQuick)
        lockPill.addView(lockBtn)

        val lockParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 28
            y = 90
        }
        bottomLockView = lockPill
        wm.addView(lockPill, lockParams)
    }

    private fun closeAnnotation() {
        annotCanvas?.let { safeRemove(it); annotCanvas = null }
        annotBarView?.let { safeRemove(it); annotBarView = null }
        bottomLockView?.let { safeRemove(it); bottomLockView = null }
    }

    // 3. FLOATING GOOGLE WINDOW
    private fun openGoogleWindow() {
        val (w, h) = getWindowDimensions()
        val p = overlayParams(w, h, true).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(Color.parseColor("#0F172A"), 28f)
            setPadding(14, 4, 14, 14)
            elevation = 14f
        }
        root.addView(makeDragHandle(root, p))

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "🌐 Google"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(this).apply {
            text = "✖️"
            textSize = 16f
            setPadding(16, 6, 8, 6)
            setOnClickListener { closeGoogleWindow() }
        }
        header.addView(title)
        header.addView(closeBtn)
        root.addView(header)

        // Opacity Slider
        val opSlider = SeekBar(this).apply {
            max = 80
            progress = 80
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, prog: Int, f: Boolean) {
                    root.alpha = (prog + 20) / 100f
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(opSlider)

        // Search bar + Copy + Go
        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl("https://www.google.com")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 8)
        }
        val searchInput = EditText(this).apply {
            hint = "Search Google..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(16, 10, 16, 10)
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val copyBtn = TextView(this).apply {
            text = "📋"
            textSize = 17f
            setPadding(14, 10, 14, 10)
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("URL", webView.url ?: searchInput.text.toString()))
                Toast.makeText(this@FloatingService, "Copied!", Toast.LENGTH_SHORT).show()
            }
        }
        val goBtn = TextView(this).apply {
            text = "🔍"
            textSize = 17f
            setPadding(14, 10, 14, 10)
            setOnClickListener {
                val q = searchInput.text.toString().trim()
                if (q.isNotEmpty()) {
                    val url = if (q.startsWith("http")) q else "https://www.google.com/search?q=${android.net.Uri.encode(q)}"
                    webView.loadUrl(url)
                }
            }
        }
        searchRow.addView(searchInput)
        searchRow.addView(copyBtn)
        searchRow.addView(goBtn)
        root.addView(searchRow)
        root.addView(webView)

        googleWin = root
        wm.addView(root, p)
    }

    private fun closeGoogleWindow() {
        googleWin?.let { safeRemove(it); googleWin = null }
    }

    // 4. FLOATING NOTES WINDOW
    private fun openNotesWindow() {
        val (w, h) = getWindowDimensions()
        val p = overlayParams(w, h, true).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 180
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(AppPrefs.getNotesBgColor(this@FloatingService), 28f)
            setPadding(16, 4, 16, 16)
            elevation = 14f
        }
        root.addView(makeDragHandle(root, p))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val folderInput = EditText(this).apply {
            setText("General")
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 13f
            background = null
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(this).apply {
            text = "✖️"
            textSize = 16f
            setPadding(16, 6, 8, 6)
            setOnClickListener { closeNotesWindow() }
        }
        header.addView(folderInput)
        header.addView(closeBtn)
        root.addView(header)

        val noteEdit = EditText(this).apply {
            hint = "Write quick note..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            textSize = AppPrefs.getNotesFontSize(this@FloatingService)
            background = null
            gravity = Gravity.TOP or Gravity.START
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(noteEdit)

        val saveBtn = Button(this).apply {
            text = "💾 Save Note"
            setBackgroundColor(Color.parseColor("#2563EB"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val txt = noteEdit.text.toString().trim()
                if (txt.isNotEmpty()) {
                    val list = AppPrefs.loadNotes(this@FloatingService)
                    list.add(0, NoteItem(System.currentTimeMillis().toString(), folderInput.text.toString().ifBlank { "General" }, txt))
                    AppPrefs.saveNotes(this@FloatingService, list)
                    noteEdit.setText("")
                    Toast.makeText(this@FloatingService, "Saved to ${folderInput.text}!", Toast.LENGTH_SHORT).show()
                }
            }
        }
        root.addView(saveBtn)

        notesWin = root
        wm.addView(root, p)
    }

    private fun closeNotesWindow() {
        notesWin?.let { safeRemove(it); notesWin = null }
    }

    // 5. FLOATING CALCULATOR WORKSHEET WINDOW
    private fun openCalcWindow() {
        val (w, h) = getWindowDimensions()
        val p = overlayParams(w, h, true).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 160
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(Color.parseColor("#1E1E24"), 28f)
            setPadding(10, 4, 10, 10)
            elevation = 14f
        }
        root.addView(makeDragHandle(root, p))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 0, 10, 4)
        }
        val title = TextView(this).apply {
            text = "🧮 Worksheet Calculator"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(this).apply {
            text = "✖️"
            textSize = 16f
            setPadding(12, 4, 4, 4)
            setOnClickListener {
                AppPrefs.setCalcOn(this@FloatingService, false)
                closeCalcWindow()
            }
        }
        header.addView(title)
        header.addView(closeBtn)
        root.addView(header)

        val calcView = TapeCalculatorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(calcView)

        calcWin = root
        wm.addView(root, p)
    }

    private fun closeCalcWindow() {
        calcWin?.let { safeRemove(it); calcWin = null }
    }

    private fun safeRemove(v: View) {
        try { wm.removeView(v) } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        dockView?.let { safeRemove(it) }
        closeAnnotation()
        closeGoogleWindow()
        closeNotesWindow()
        closeCalcWindow()
    }
}
