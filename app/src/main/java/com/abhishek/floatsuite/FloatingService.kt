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
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.*
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FloatingService : Service() {

    companion object {
        const val ACTION_SYNC = "com.abhishek.floatsuite.SYNC"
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
    private var googleUnlockPill: View? = null

    private var notesWin: View? = null
    private var notesUnlockPill: View? = null
    private var activeNoteEdit: EditText? = null
    private var activeNoteId: String = ""
    private var activeNoteFolder: String = "Note"

    private var calcWin: View? = null
    private var calcUnlockPill: View? = null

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
        if (!AppPrefs.isFloatOn(this)) closeAnnotation()
        if (!AppPrefs.isGoogleOn(this)) closeGoogleWindow()
        if (!AppPrefs.isNotesOn(this)) closeNotesWindow()
        if (!AppPrefs.isCalcOn(this)) closeCalcWindow()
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
            0 -> Pair((dm.widthPixels * 0.94f).toInt(), (dm.heightPixels * 0.78f).toInt())
            2 -> Pair((dm.widthPixels * 0.75f).toInt(), (dm.heightPixels * 0.40f).toInt())
            else -> Pair((dm.widthPixels * 0.88f).toInt(), (dm.heightPixels * 0.56f).toInt())
        }
    }

    private fun makeRoundedBg(color: Int, radius: Float = 20f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }
    }

    private fun makeSlimDragHandle(targetView: View, params: WindowManager.LayoutParams): View {
        val handleContainer = FrameLayout(this).apply {
            setPadding(0, 5, 0, 5)
        }
        val pill = View(this).apply {
            background = makeRoundedBg(Color.parseColor("#94A3B8"), 8f)
            layoutParams = FrameLayout.LayoutParams(90, 6, Gravity.CENTER)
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

    // Bottom 0.3cm (3mm) max thickness opacity slider (0% to 100%)
    private fun makeBottomOpacitySlider(targetView: View): SeekBar {
        val max3mmPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_MM, 3f, resources.displayMetrics
        ).toInt().coerceAtLeast(10)

        return SeekBar(this).apply {
            max = 100
            progress = 100
            setPadding(8, 0, 8, 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, max3mmPx).apply {
                topMargin = 4
            }
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#38BDF8"))
                setSize(max3mmPx, max3mmPx)
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) {
                    targetView.alpha = p / 100f
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
    }

    // 1.25x larger bottom unlock pill
    private fun lockWindow(
        targetView: View,
        targetParams: WindowManager.LayoutParams,
        badge: String,
        yOffset: Int,
        onPillCreated: (View) -> Unit,
        onUnlocked: () -> Unit
    ) {
        targetParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        try { wm.updateViewLayout(targetView, targetParams) } catch (_: Exception) {}

        val pill = TextView(this).apply {
            text = "🔒 $badge"
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = makeRoundedBg(Color.parseColor("#DD0F172A"), 34f)
            setPadding(22, 13, 22, 13)
            elevation = 16f
        }
        val pillParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 24
            y = yOffset
        }

        pill.setOnClickListener {
            targetParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            try { wm.updateViewLayout(targetView, targetParams) } catch (_: Exception) {}
            safeRemove(pill)
            onUnlocked()
        }

        onPillCreated(pill)
        wm.addView(pill, pillParams)
    }

    // 1. RIGHT-EDGE DOCK
    private fun buildSideDock() {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        fun addTab(letter: String, bgHex: String, textHex: String, onClick: () -> Unit) {
            val tv = TextView(this).apply {
                text = letter
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor(textHex))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadii = floatArrayOf(12f, 12f, 0f, 0f, 0f, 0f, 12f, 12f)
                }
                val lp = LinearLayout.LayoutParams(38, 74)
                lp.setMargins(0, 3, 0, 3)
                layoutParams = lp
                setOnClickListener { onClick() }
            }
            col.addView(tv)
        }

        if (AppPrefs.isFloatOn(this)) {
            addTab("F", "#10B981", "#FFFFFF") {
                if (annotCanvas == null) openAnnotation() else closeAnnotation()
            }
        }
        if (AppPrefs.isGoogleOn(this)) {
            addTab("G", "#2563EB", "#FFFFFF") {
                if (googleWin == null) openGoogleWindow() else closeGoogleWindow()
            }
        }
        if (AppPrefs.isNotesOn(this)) {
            addTab("N", "#F8FAFC", "#0F172A") {
                toggleNotesMinimize()
            }
        }
        if (AppPrefs.isLensOn(this)) {
            addTab("L", "#EA580C", "#FFFFFF") {
                if (LensCaptureService.isProjectionReady) {
                    val svc = Intent(this, LensCaptureService::class.java).apply {
                        action = LensCaptureService.ACTION_CAPTURE_NOW
                    }
                    startForegroundService(svc)
                } else {
                    val i = Intent(this, ScreenCaptureActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(i)
                }
            }
        }
        if (AppPrefs.isCalcOn(this)) {
            addTab("C", "#8B5CF6", "#FFFFFF") {
                if (calcWin == null) openCalcWindow() else closeCalcWindow()
            }
        }
        addTab("✖", "#1E293B", "#F87171") {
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

    // 2. FLOATING ANNOTATION (1.25x larger bottom Lock button)
    private fun openAnnotation() {
        isLocked = false
        val canvas = AnnotationCanvasView(this)
        val cp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, false)
        annotCanvas = canvas
        annotCanvasParams = cp
        wm.addView(canvas, cp)

        val barRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(Color.parseColor("#EEFFFFFF"), 20f)
            setPadding(8, 2, 8, 4)
            elevation = 8f
        }
        val barParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 95
        }
        barRoot.addView(makeSlimDragHandle(barRoot, barParams))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun iconBtn(symbol: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = symbol
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(8, 4, 8, 4)
                setOnClickListener { onClick() }
            }
        }

        row.addView(iconBtn("⚫") { canvas.isEraser = false; canvas.currentColor = Color.parseColor("#111827") })
        row.addView(iconBtn("🔵") { canvas.isEraser = false; canvas.currentColor = Color.parseColor("#2563EB") })
        row.addView(iconBtn("🔴") { canvas.isEraser = false; canvas.currentColor = Color.parseColor("#DC2626") })
        row.addView(iconBtn("🧽") { canvas.isEraser = true })
        row.addView(iconBtn("🗑️") { canvas.clearAll() })
        row.addView(iconBtn("👁️") { canvas.hideAnnotations = !canvas.hideAnnotations })
        row.addView(iconBtn("✖️") { closeAnnotation() })
        barRoot.addView(row)

        val slider = SeekBar(this).apply {
            max = 200
            progress = AppPrefs.getSheetOpacity(this@FloatingService)
            scaleY = 0.7f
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

        val lockPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedBg(Color.parseColor("#DD0F172A"), 34f)
            setPadding(15, 8, 15, 8)
            gravity = Gravity.CENTER_VERTICAL
        }

        val eyeQuick = TextView(this).apply {
            text = "👁️"
            textSize = 17f
            setPadding(10, 3, 12, 3)
            setOnClickListener { canvas.hideAnnotations = !canvas.hideAnnotations }
        }

        val lockBtn = TextView(this).apply {
            text = "🔓"
            textSize = 19f
            setPadding(10, 3, 10, 3)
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
            x = 24
            y = 80
        }
        bottomLockView = lockPill
        wm.addView(lockPill, lockParams)
    }

    private fun closeAnnotation() {
        annotCanvas?.let { safeRemove(it); annotCanvas = null }
        annotBarView?.let { safeRemove(it); annotBarView = null }
        bottomLockView?.let { safeRemove(it); bottomLockView = null }
    }

    // 3. GOOGLE WINDOW (Bottom 0.3cm 0%-100% opacity slider + 1.25x Lock button)
    private fun openGoogleWindow() {
        val (w, h) = getWindowDimensions()
        val p = overlayParams(w, h, true).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 120
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(Color.parseColor("#0F172A"), 20f)
            setPadding(8, 2, 8, 6)
            elevation = 14f
        }
        root.addView(makeSlimDragHandle(root, p))

        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            isLongClickable = true
            webViewClient = WebViewClient()
            loadUrl("https://www.google.com/webhp?udm=14")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 2, 0, 4)
        }
        val searchInput = EditText(this).apply {
            hint = "Search Google (All)..."
            textSize = 12f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(12, 6, 12, 6)
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val goBtn = TextView(this).apply {
            text = "🔍"
            textSize = 14f
            setPadding(8, 4, 8, 4)
            setOnClickListener {
                val q = searchInput.text.toString().trim()
                if (q.isNotEmpty()) {
                    val url = if (q.startsWith("http")) q else "https://www.google.com/search?q=${android.net.Uri.encode(q)}&udm=14"
                    webView.loadUrl(url)
                }
            }
        }
        val copyBtn = TextView(this).apply {
            text = "📋"
            textSize = 14f
            setPadding(6, 4, 6, 4)
            setOnClickListener {
                webView.evaluateJavascript("window.getSelection().toString()") { selected ->
                    val cleaned = selected?.trim('"')?.replace("\\n", "\n") ?: ""
                    val toCopy = if (cleaned.isNotBlank()) cleaned else (webView.url ?: searchInput.text.toString())
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("GoogleText", toCopy))
                    Toast.makeText(this@FloatingService, "Copied!", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val lockBtn = TextView(this).apply {
            text = "🔓"
            textSize = 17.5f
            setPadding(8, 4, 8, 4)
            setOnClickListener {
                if (googleUnlockPill == null) {
                    lockWindow(root, p, "G", 160, { googleUnlockPill = it }, { googleUnlockPill = null })
                }
            }
        }
        val closeBtn = TextView(this).apply {
            text = "✖️"
            textSize = 13f
            setPadding(6, 4, 4, 4)
            setOnClickListener { closeGoogleWindow() }
        }

        searchRow.addView(searchInput)
        searchRow.addView(goBtn)
        searchRow.addView(copyBtn)
        searchRow.addView(lockBtn)
        searchRow.addView(closeBtn)
        root.addView(searchRow)
        root.addView(webView)
        root.addView(makeBottomOpacitySlider(root))

        googleWin = root
        wm.addView(root, p)
    }

    private fun closeGoogleWindow() {
        googleUnlockPill?.let { safeRemove(it); googleUnlockPill = null }
        googleWin?.let { safeRemove(it); googleWin = null }
    }

    // 4. NOTES WINDOW (1.25x Lock button)
    private fun startNewNoteSession() {
        val now = System.currentTimeMillis()
        activeNoteId = now.toString()
        val timeStamp = SimpleDateFormat("ddMMM_HHmmss", Locale.getDefault()).format(Date(now))
        activeNoteFolder = "Note_$timeStamp"
    }

    private fun toggleNotesMinimize() {
        val win = notesWin
        if (win == null) {
            openNotesWindow()
        } else if (win.visibility == View.VISIBLE) {
            activeNoteEdit?.clearFocus()
            win.visibility = View.GONE
            notesUnlockPill?.visibility = View.GONE
        } else {
            win.visibility = View.VISIBLE
            notesUnlockPill?.visibility = View.VISIBLE
        }
    }

    private fun openNotesWindow() {
        val dm = resources.displayMetrics
        val w = (dm.widthPixels * 0.88f).toInt()
        val p = overlayParams(w, WindowManager.LayoutParams.WRAP_CONTENT, true).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        startNewNoteSession()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(AppPrefs.getNotesBgColor(this@FloatingService), 20f)
            setPadding(12, 2, 12, 8)
            elevation = 14f
        }
        root.addView(makeSlimDragHandle(root, p))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val noteEdit = EditText(this).apply {
            hint = "Write a note..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            textSize = AppPrefs.getNotesFontSize(this@FloatingService)
            background = null
            minLines = 1
            maxLines = 5
            isVerticalScrollBarEnabled = true
            gravity = Gravity.TOP or Gravity.START
            setPadding(4, 4, 6, 4)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        noteEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val txt = s?.toString()?.trim() ?: ""
                if (txt.isNotEmpty()) {
                    AppPrefs.upsertNoteHistory(this@FloatingService, activeNoteId, activeNoteFolder, txt)
                } else {
                    startNewNoteSession()
                }
            }
        })
        activeNoteEdit = noteEdit

        val copyBtn = TextView(this).apply {
            text = "📋"
            textSize = 14f
            setPadding(6, 4, 6, 4)
            setOnClickListener {
                val txt = noteEdit.text.toString()
                if (txt.isNotEmpty()) {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("NoteText", txt))
                    Toast.makeText(this@FloatingService, "Copied!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val lockBtn = TextView(this).apply {
            text = "🔓"
            textSize = 17.5f
            setPadding(8, 4, 8, 4)
            setOnClickListener {
                if (notesUnlockPill == null) {
                    lockWindow(root, p, "N", 240, { notesUnlockPill = it }, { notesUnlockPill = null })
                }
            }
        }

        val closeBtn = TextView(this).apply {
            text = "✖️"
            textSize = 13f
            setPadding(6, 4, 4, 4)
            setOnClickListener { closeNotesWindow() }
        }

        row.addView(noteEdit)
        row.addView(copyBtn)
        row.addView(lockBtn)
        row.addView(closeBtn)
        root.addView(row)

        notesWin = root
        wm.addView(root, p)
    }

    private fun closeNotesWindow() {
        activeNoteEdit = null
        notesUnlockPill?.let { safeRemove(it); notesUnlockPill = null }
        notesWin?.let { safeRemove(it); notesWin = null }
    }

    // 5. FLOATING CALCULATOR WINDOW (Bottom 0.3cm 0%-100% opacity slider + 1.25x Lock button)
    private fun openCalcWindow() {
        val (w, h) = getWindowDimensions()
        val p = overlayParams(w, h, true).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(Color.parseColor("#1E1E24"), 20f)
            setPadding(6, 2, 6, 6)
            elevation = 14f
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val handle = makeSlimDragHandle(root, p).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val lockBtn = TextView(this).apply {
            text = "🔓"
            textSize = 16.5f
            setPadding(10, 3, 10, 3)
            setOnClickListener {
                if (calcUnlockPill == null) {
                    lockWindow(root, p, "C", 320, { calcUnlockPill = it }, { calcUnlockPill = null })
                }
            }
        }
        val closeBtn = TextView(this).apply {
            text = "✖️"
            textSize = 13f
            setPadding(8, 2, 6, 2)
            setOnClickListener { closeCalcWindow() }
        }
        topRow.addView(handle)
        topRow.addView(lockBtn)
        topRow.addView(closeBtn)
        root.addView(topRow)

        val calcView = TapeCalculatorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(calcView)
        root.addView(makeBottomOpacitySlider(root))

        calcWin = root
        wm.addView(root, p)
    }

    private fun closeCalcWindow() {
        calcUnlockPill?.let { safeRemove(it); calcUnlockPill = null }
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
