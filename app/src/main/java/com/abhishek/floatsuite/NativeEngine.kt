package com.abhishek.floatsuite

object NativeEngine {
    init {
        System.loadLibrary("floatsuite")
    }

    external fun evaluateWorksheet(inputText: String): String
    external fun hitTestStroke(points: FloatArray, tx: Float, ty: Float, radius: Float): Boolean
}
