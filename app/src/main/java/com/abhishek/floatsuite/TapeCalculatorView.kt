package com.abhishek.floatsuite

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class TapeCalculatorView(
    context: Context,
    private val onRequestFocus: (() -> Unit)? = null
) : LinearLayout(context) {

    private var pages = AppPrefs.loadCalcPages(context)
    private var currentPageIndex = pages.lastIndex.coerceAtLeast(0)
    private var isFormatting = false

    private val pageLabel = TextView(context)
    private val lineNumView = TextView(context)
    private val editor = EditText(context)
    private val resultView = TextView(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#1E1E24"))
        setPadding(10, 4, 10, 6)

        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 4)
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
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(6, 0, 6, 0)
        }

        val spacer = Space(context).apply {
            layoutParams = LayoutParams(0, 1, 1f)
        }

        val btnMidText = makeSmallBtn("@") {
            val pos = editor.selectionStart.coerceAtLeast(0)
            editor.text.insert(pos, "@")
        }

        val btnNewPage = makeSmallBtn("📄+") {
            saveCurrent()
            pages.add("")
            currentPageIndex = pages.lastIndex
            AppPrefs.saveCalcPages(context, pages)
            loadCurrent()
            Toast.makeText(context, "Page #${currentPageIndex + 1}", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(context, "Copied!", Toast.LENGTH_SHORT).show()
        }

        topBar.addView(btnPrev)
        topBar.addView(pageLabel)
        topBar.addView(btnNext)
        topBar.addView(spacer)
        topBar.addView(btnMidText)
        topBar.addView(btnNewPage)
        topBar.addView(btnCopy)
        addView(topBar)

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
            textSize = 14f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.END
            setPadding(2, 4, 8, 4)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
        }

        editor.apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#475569"))
            hint = "23%100 @ritik\n[67+53]d2"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            background = null
            gravity = Gravity.TOP or Gravity.START
            setPadding(2, 4, 6, 4)
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1.55f)
            setOnTouchListener { _, _ ->
                onRequestFocus?.invoke()
                false
            }
        }

        resultView.apply {
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.TOP or Gravity.END
            setPadding(6, 4, 4, 4)
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 0.85f)
        }

        rowContainer.addView(lineNumView)
        rowContainer.addView(editor)
        rowContainer.addView(resultView)
        scroll.addView(rowContainer)
        addView(scroll)

        editor.addTextChangedListener(object : TextWatcher {
            private var insertedAt = false
            private var atIdx = -1

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isFormatting && count == 1 && s != null && start < s.length && s[start] == '@') {
                    insertedAt = true
                    atIdx = start
                } else {
                    insertedAt = false
                }
            }

            override fun afterTextChanged(s: Editable?) {
                if (isFormatting || s == null) return
                isFormatting = true

                // Auto-push @name to the middle column (~12 chars from line start)
                if (insertedAt && atIdx >= 0 && atIdx < s.length) {
                    val lineStart = s.lastIndexOf('\n', atIdx - 1) + 1
                    val col = atIdx - lineStart
                    if (col in 1..11) {
                        val padCount = 12 - col
                        val spaces = " ".repeat(padCount)
                        s.insert(atIdx, spaces)
                    }
                    insertedAt = false
                }

                applyTextColorSpans(s)
                isFormatting = false
                recalculate()
            }
        })

        loadCurrent()
    }

    private fun applyTextColorSpans(s: Editable) {
        val oldSpans = s.getSpans(0, s.length, ForegroundColorSpan::class.java)
        for (sp in oldSpans) s.removeSpan(sp)

        val textColor = Color.parseColor("#FBBF24") // Warm Gold for text & @names
        val str = s.toString()
        var i = 0
        while (i < str.length) {
            if (str[i] == '@') {
                val end = str.indexOf('\n', i).let { if (it == -1) str.length else it }
                s.setSpan(ForegroundColorSpan(textColor), i, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                i = end
            } else if (str[i].isLetter()) {
                val start = i
                while (i < str.length && str[i].isLetter()) i++
                val word = str.substring(start, i)
                // Don't color single 'd'/'D' or 'x'/'X' math operators
                if (!(word.length == 1 && (word[0] == 'd' || word[0] == 'D' || word[0] == 'x' || word[0] == 'X'))) {
                    s.setSpan(ForegroundColorSpan(textColor), start, i, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } else {
                i++
            }
        }
    }

    private fun makeSmallBtn(label: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#334155"))
            setPadding(12, 4, 12, 4)
            val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            lp.setMargins(4, 0, 4, 0)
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
        isFormatting = true
        pageLabel.text = "${currentPageIndex + 1}/${pages.size}"
        editor.setText(pages[currentPageIndex])
        applyTextColorSpans(editor.text)
        editor.setSelection(editor.text.length)
        isFormatting = false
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
