package com.abhishek.floatsuite

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class TapeCalculatorView(
    context: Context,
    private val onRequestFocus: (() -> Unit)? = null
) : LinearLayout(context) {

    private var pages = AppPrefs.loadCalcPages(context)
    private var currentPageIndex = pages.lastIndex.coerceAtLeast(0)

    private val pageLabel = TextView(context)
    private val lineNumView = TextView(context)
    private val editor = EditText(context)
    private val resultView = TextView(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#1E1E24"))
        setPadding(16, 12, 16, 12)

        // Top toolbar: Page switcher, New Page, Copy All
        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 10)
        }

        val btnPrev = makeSmallBtn("◀") {
            if (currentPageIndex > 0) {
                saveCurrent()
                currentPageIndex--
                loadCurrent()
            }
        }
        val btnNext = makeSmallBtn("▶") {
            if (currentPageIndex < pages.lastIndex) {
                saveCurrent()
                currentPageIndex++
                loadCurrent()
            }
        }

        pageLabel.apply {
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(12, 0, 12, 0)
        }

        val spacer = Space(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
        }

        val btnNewPage = makeSmallBtn("📄+") {
            saveCurrent()
            pages.add("")
            currentPageIndex = pages.lastIndex
            AppPrefs.saveCalcPages(context, pages)
            loadCurrent()
            Toast.makeText(context, "New Page #${currentPageIndex + 1}", Toast.LENGTH_SHORT).show()
        }

        val btnCopy = makeSmallBtn("📋") {
            val exprLines = editor.text.toString().split("\n")
            val resLines = resultView.text.toString().split("\n")
            val sb = StringBuilder()
            for (i in exprLines.indices) {
                val e = exprLines[i]
                val r = if (i < resLines.size) resLines[i] else ""
                if (r.isNotBlank()) sb.append("$e  =  $r\n") else sb.append("$e\n")
            }
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("CalcWorksheet", sb.toString().trimEnd()))
            Toast.makeText(context, "Worksheet copied!", Toast.LENGTH_SHORT).show()
        }

        topBar.addView(btnPrev)
        topBar.addView(pageLabel)
        topBar.addView(btnNext)
        topBar.addView(spacer)
        topBar.addView(btnNewPage)
        topBar.addView(btnCopy)
        addView(topBar)

        // Hint bar
        val hintBar = TextView(context).apply {
            text = "e.g. 45*46  |  A 5+6  |  #1st+3rd  |  #1to5 add"
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(4, 0, 4, 8)
        }
        addView(hintBar)

        // Scrollable 3-column worksheet (Line# | Input | Live Result)
        val scroll = ScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
        }

        val rowContainer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        lineNumView.apply {
            setTextColor(Color.parseColor("#64748B"))
            textSize = 15f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.END
            setPadding(4, 8, 10, 8)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
        }

        editor.apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#475569"))
            hint = "45*46\nA 5+6\n#1st+2nd"
            textSize = 15f
            typeface = Typeface.MONOSPACE
            background = null
            gravity = Gravity.TOP or Gravity.START
            setPadding(4, 8, 8, 8)
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.4f)
            setOnTouchListener { _, _ ->
                onRequestFocus?.invoke()
                false
            }
        }

        resultView.apply {
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.TOP or Gravity.END
            setPadding(8, 8, 6, 8)
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }

        rowContainer.addView(lineNumView)
        rowContainer.addView(editor)
        rowContainer.addView(resultView)
        scroll.addView(rowContainer)
        addView(scroll)

        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                recalculate()
            }
        })

        loadCurrent()
    }

    private fun makeSmallBtn(label: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#334155"))
            setPadding(18, 8, 18, 8)
            val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            lp.setMargins(6, 0, 6, 0)
            layoutParams = lp
            setOnClickListener { onClick() }
        }
    }

    private fun saveCurrent() {
        if (currentPageIndex in pages.indices) {
            pages[currentPageIndex] = editor.text.toString()
            AppPrefs.saveCalcPages(context, pages)
        }
    }

    private fun loadCurrent() {
        pageLabel.text = "Page ${currentPageIndex + 1}/${pages.size}"
        editor.setText(pages[currentPageIndex])
        editor.setSelection(editor.text.length)
        recalculate()
    }

    private fun recalculate() {
        val text = editor.text.toString()
        val lineCount = text.count { it == '\n' } + 1
        val nums = StringBuilder()
        for (i in 1..lineCount) {
            if (i > 1) nums.append("\n")
            nums.append(i)
        }
        lineNumView.text = nums.toString()
        resultView.text = NativeEngine.evaluateWorksheet(text)
        pages[currentPageIndex] = text
        AppPrefs.saveCalcPages(context, pages)
    }
}
