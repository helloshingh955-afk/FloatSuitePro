package com.abhishek.floatsuite

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

class AnnotationCanvasView(context: Context) : View(context) {

    data class Stroke(
        val path: Path,
        val points: MutableList<Float>,
        val color: Int,
        val width: Float,
        val alpha: Int
    )

    private val strokes = mutableListOf<Stroke>()
    private var currentStroke: Stroke? = null
    private var lastX = 0f
    private var lastY = 0f

    var currentColor: Int = Color.parseColor("#111827")
    var isEraser: Boolean = false
    var hideAnnotations: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var sheetAlpha: Int = AppPrefs.getSheetOpacity(context)
        set(value) {
            field = value.coerceIn(0, 220)
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun clearAll() {
        strokes.clear()
        currentStroke = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sheetAlpha > 0) {
            canvas.drawColor(Color.argb(sheetAlpha, 255, 255, 255))
        }
        if (hideAnnotations) return

        for (s in strokes) {
            paint.color = s.color
            paint.alpha = s.alpha
            paint.strokeWidth = s.width
            canvas.drawPath(s.path, paint)
        }
        currentStroke?.let { s ->
            paint.color = s.color
            paint.alpha = s.alpha
            paint.strokeWidth = s.width
            canvas.drawPath(s.path, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        if (isEraser) {
            val eraserR = AppPrefs.getEraserSize(context)
            val iter = strokes.iterator()
            var removed = false
            while (iter.hasNext()) {
                val st = iter.next()
                if (NativeEngine.hitTestStroke(st.points.toFloatArray(), x, y, eraserR)) {
                    iter.remove()
                    removed = true
                }
            }
            if (removed) invalidate()
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val p = Path().apply { moveTo(x, y) }
                currentStroke = Stroke(
                    path = p,
                    points = mutableListOf(x, y),
                    color = currentColor,
                    width = AppPrefs.getPenWidth(context),
                    alpha = AppPrefs.getPenWetness(context)
                )
                lastX = x
                lastY = y
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                currentStroke?.let { st ->
                    val midX = (lastX + x) * 0.5f
                    val midY = (lastY + y) * 0.5f
                    st.path.quadTo(lastX, lastY, midX, midY)
                    st.points.add(x)
                    st.points.add(y)
                    lastX = x
                    lastY = y
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                currentStroke?.let {
                    it.path.lineTo(x, y)
                    strokes.add(it)
                }
                currentStroke = null
                invalidate()
            }
        }
        return true
    }
}
