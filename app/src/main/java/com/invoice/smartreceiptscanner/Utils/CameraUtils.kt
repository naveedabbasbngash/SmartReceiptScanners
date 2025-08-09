package com.invoice.smartreceiptscanner.util

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object CameraUtils {
    fun createImageUri(context: Context): Uri {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            .format(System.currentTimeMillis())

        // Use the app-specific external Pictures directory
        val imagesDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: throw IllegalStateException("No external files dir")

        if (!imagesDir.exists()) imagesDir.mkdirs()

        // Temp file ensures unique name and correct suffix
        val photo = File.createTempFile("IMG_${ts}_", ".jpg", imagesDir)

        // Authority MUST match provider in AndroidManifest
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, photo)
    }
}
