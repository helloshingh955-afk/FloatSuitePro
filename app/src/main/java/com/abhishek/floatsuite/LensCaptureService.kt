package com.abhishek.floatsuite

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

class LensCaptureService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("lens_cap", "Lens Screen Capture", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, "lens_cap")
            .setContentTitle("Capturing screen for Google Lens...")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(202, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(202, notif)
        }

        val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = intent?.getParcelableExtra<Intent>("data")
        if (resultCode != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        Handler(Looper.getMainLooper()).postDelayed({
            captureAndSendToLens(resultCode, data)
        }, 350)

        return START_NOT_STICKY
    }

    private fun captureAndSendToLens(resultCode: Int, data: Intent) {
        try {
            val dm = resources.displayMetrics
            val w = dm.widthPixels
            val h = dm.heightPixels
            val density = dm.densityDpi

            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data) ?: run { stopSelf(); return }

            val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
            val vDisplay = mp.createVirtualDisplay(
                "LensCapture", w, h, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, null
            )

            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    val img = reader.acquireLatestImage()
                    if (img != null) {
                        val plane = img.planes[0]
                        val buf = plane.buffer
                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride
                        val rowPadding = rowStride - pixelStride * w
                        val bmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
                        bmp.copyPixelsFromBuffer(buf)
                        val cropped = Bitmap.createBitmap(bmp, 0, 0, w, h)
                        img.close()

                        val outFile = File(cacheDir, "lens_snap.png")
                        FileOutputStream(outFile).use { cropped.compress(Bitmap.CompressFormat.PNG, 95, it) }
                        bmp.recycle()
                        cropped.recycle()

                        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
                        val lensIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            setPackage("com.google.ar.lens")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        try {
                            startActivity(lensIntent)
                        } catch (_: Exception) {
                            // Fallback to Google App / chooser
                            val fallback = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            startActivity(Intent.createChooser(fallback, "Open with Google Lens").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                } finally {
                    vDisplay.release()
                    reader.close()
                    mp.stop()
                    stopSelf()
                }
            }, 250)
        } catch (_: Exception) {
            stopSelf()
        }
    }
}
