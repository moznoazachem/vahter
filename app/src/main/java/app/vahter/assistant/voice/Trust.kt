package app.vahter.assistant.voice

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import app.vahter.assistant.BuildConfig
import java.security.MessageDigest

/**
 * Кому Вахтёр доверяет голос и модель: приложениям с той же подписью и тем, чей сертификат (SHA-256) перечислен при сборке
 * в vahter.trusted.certs (local.properties) — на случай, когда Писарь из Google Play: там подписывает Google своим ключом.
 * Зеркало share/Trust.kt в Гига Писаре.
 */
object Trust {
    private val listed: Set<String> by lazy {
        BuildConfig.TRUSTED_CERTS.split(',').map { it.replace(":", "").trim().lowercase() }.filter { it.length == 64 }.toSet()
    }

    fun packageTrusted(ctx: Context, pkg: String): Boolean {
        val pm = ctx.packageManager
        if (pkg == ctx.packageName) return true
        if (pm.checkSignatures(ctx.packageName, pkg) == PackageManager.SIGNATURE_MATCH) return true
        if (listed.isEmpty()) return false
        return certificates(pm, pkg).any { it in listed }
    }

    /** Все пакеты за uid должны быть доверенными: общий uid не должен впустить чужого. */
    fun uidTrusted(ctx: Context, uid: Int): Boolean {
        if (uid == Process.myUid()) return true
        val pkgs = ctx.packageManager.getPackagesForUid(uid) ?: return false
        return pkgs.isNotEmpty() && pkgs.all { packageTrusted(ctx, it) }
    }

    private fun certificates(pm: PackageManager, pkg: String): List<String> = try {
        val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        val raw = when {
            info == null -> emptyArray()
            info.hasMultipleSigners() -> info.apkContentsSigners
            else -> info.signingCertificateHistory?.takeLast(1)?.toTypedArray() ?: emptyArray()
        }
        raw.map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }
    } catch (_: Exception) { emptyList() }
}
