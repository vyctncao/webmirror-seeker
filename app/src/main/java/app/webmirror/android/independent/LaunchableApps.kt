package app.webmirror.android.independent

import android.content.Context
import android.content.Intent

/** Deliberately conservative: no full installed-package inventory, permissions or content access. */
data class LaunchableApp(val label: String, val component: String)
object LaunchableApps {
    private val sensitive = Regex("terminal|termux|shell|adb|shizuku|wallet|bank|authenticat|password|keystore|seed|crypto|solana|phantom|solflare|backpack|metamask|ledger|trezor|finance|payment|paypal|venmo|cashapp|settings", RegexOption.IGNORE_CASE)
    fun list(context: Context): List<LaunchableApp> = context.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
    ).mapNotNull {
        val a=it.activityInfo
        val label=it.loadLabel(context.packageManager).toString()
        if(!a.exported || !a.enabled || a.packageName==context.packageName || sensitive.containsMatchIn(a.packageName+" "+label)) null
        else LaunchableApp(label, android.content.ComponentName(a.packageName,a.name).flattenToString())
    }.distinctBy { it.component }.sortedBy { it.label.lowercase() }
}
