package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object AppShareHelper {

    private const val PKG_WHATSAPP = "com.whatsapp"
    private const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    private fun buildInviteText(
        displayName: String,
        deviceId: String,
        localIp: String
    ): String = buildString {
        appendLine("Hey! Use BaatCheet with me for chat, photos, videos & calls — works BOTH online and without internet (Wi-Fi Direct / LAN).")
        appendLine()
        appendLine("Add me on BaatCheet:")
        appendLine("Name: $displayName")
        if (deviceId.isNotBlank()) appendLine("Device ID: $deviceId")
        if (localIp.isNotBlank() && !localIp.startsWith("Offline")) {
            appendLine("Local P2P IP: $localIp:45888")
        }
    }.trim()

    fun findWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        return listOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS).firstOrNull { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    fun shareAppInvite(
        context: Context,
        displayName: String,
        deviceId: String,
        localIp: String
    ) {
        val text = buildInviteText(displayName, deviceId, localIp)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Join me on BaatCheet")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, "Share BaatCheet Invite").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    /**
     * Shares BaatCheet invite text directly to WhatsApp (or WhatsApp Business),
     * returning true if opened in WhatsApp or false if it fell back to the system share sheet.
     */
    fun shareInviteOnWhatsApp(
        context: Context,
        displayName: String,
        deviceId: String,
        localIp: String
    ): Boolean {
        val text = buildInviteText(displayName, deviceId, localIp)
        val waPackage = findWhatsAppPackage(context)
        if (waPackage != null) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage(waPackage)
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) {
                return true
            }
        }
        shareAppInvite(context, displayName, deviceId, localIp)
        return false
    }

    suspend fun shareAppApkOffline(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val contentUri = prepareApkShareUri(context)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "BaatCheet APK (Offline Installer)")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Install BaatCheet to chat, send photos/videos, and call online or without internet!"
                )
                clipData = ClipData.newUri(context.contentResolver, "BaatCheet.apk", contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Share BaatCheet App (APK)").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
        }
    }

    /**
     * Shares the BaatCheet.apk file directly via WhatsApp (or WhatsApp Business).
     * Returns Result containing true if opened in WhatsApp, false if it fell back to the share sheet.
     */
    suspend fun shareApkOnWhatsApp(
        context: Context,
        displayName: String,
        deviceId: String,
        localIp: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val contentUri = prepareApkShareUri(context)
            val caption = "Install BaatCheet APK (chat, photos, videos & calls online or offline)!\n\n" +
                buildInviteText(displayName, deviceId, localIp)
            val waPackage = findWhatsAppPackage(context)

            withContext(Dispatchers.Main) {
                if (waPackage != null) {
                    val waIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        setPackage(waPackage)
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        putExtra(Intent.EXTRA_TEXT, caption)
                        clipData = ClipData.newUri(context.contentResolver, "BaatCheet.apk", contentUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (runCatching { context.startActivity(waIntent) }.isSuccess) {
                        return@withContext true
                    }
                }

                val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.android.package-archive"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_TEXT, caption)
                    clipData = ClipData.newUri(context.contentResolver, "BaatCheet.apk", contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(fallbackIntent, "Share BaatCheet APK").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                false
            }
        }
    }

    private fun prepareApkShareUri(context: Context): android.net.Uri {
        val sourceApk = File(context.applicationInfo.sourceDir)
        if (!sourceApk.exists()) error("App installer package not accessible")

        val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
        val destApk = File(shareDir, "BaatCheet.apk")
        sourceApk.inputStream().use { input ->
            destApk.outputStream().use { output -> input.copyTo(output) }
        }

        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, destApk)
    }
}
