package br.app.guardasenhas.autofill

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.security.MessageDigest
import java.util.Base64

private val BROWSERS = setOf(
    "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
    "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
    "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
    "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.vivaldi.browser",
    "com.duckduckgo.mobile.android",
)
private val STORES = setOf("com.android.vending", "com.sec.android.app.samsungapps")

fun requester(context: Context, packageName: String, host: String?, scheme: String?): Requester {
    val packages = context.packageManager
    val app = try {
        packages.getApplicationInfo(packageName, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
    return Requester(
        packageName = packageName,
        label = app?.let { packages.getApplicationLabel(it).toString() } ?: packageName,
        certificates = if (app == null) emptySet() else certificates(packages, packageName),
        host = host?.ifEmpty { null },
        hostIsTrusted = app != null && scheme != "http" && isBrowser(packages, app),
    )
}

/** Só o nome não basta: um APK avulso poderia usar o nome de um navegador que não está no aparelho. */
private fun isBrowser(packages: PackageManager, app: ApplicationInfo): Boolean =
    app.packageName in BROWSERS && (
        app.flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
            packages.getInstallSourceInfo(app.packageName).installingPackageName in STORES
        )

private fun certificates(packages: PackageManager, packageName: String): Set<String> {
    val signing = packages.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        ?: return emptySet()
    // Com vários signatários não há histórico; com um só, o histórico inclui as chaves trocadas.
    val signatures = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
    return signatures.orEmpty().map {
        Base64.getUrlEncoder().encodeToString(MessageDigest.getInstance("SHA-512").digest(it.toByteArray()))
    }.toSet()
}
