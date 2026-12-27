package com.euthopiar.data.vpn

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri

/**
 * Lantern's own app (https://github.com/KRAN-K/lantern). It does not let other apps connect or disconnect it, so 2%TV opens it for
 * that, and reads from Android whether a VPN is carrying 2%TV's traffic.
 */
object LanternVpn {
    const val PACKAGE = "org.getlantern.lantern"

    private fun launcher(context: Context): Intent? = context.packageManager.run {
        getLeanbackLaunchIntentForPackage(PACKAGE) ?: getLaunchIntentForPackage(PACKAGE)
    }

    fun isInstalled(context: Context): Boolean = launcher(context) != null

    /** Opens the app, or its store page when it is not installed. False when neither can open. */
    fun open(context: Context): Boolean {
        val choices = listOfNotNull(
            launcher(context),
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://lantern.io/download"))
        )
        return choices.any {
            try {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    /** Whether this app's traffic goes through a VPN, whichever app runs it. */
    fun isAnyVpnOn(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }.getOrDefault(false)
}
