package com.euthopiar.data.vpn

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.euthopiar.core.network.DohDns
import com.euthopiar.core.p2p.P2pStreamingEngine

internal object VpnSideEffects {
    private val main = Handler(Looper.getMainLooper())
    private var webBlocked = false

    fun toast(context: Context, message: String) {
        main.post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }

    /** Web pages and torrents make their own connections, so they are stopped here. */
    fun gate(@Suppress("UNUSED_PARAMETER") context: Context, closed: Boolean) {
        // Connections opened before the change are not reused after it.
        DohDns.defaultPool.evictAll()
        if (closed) runCatching { P2pStreamingEngine.stopStream() }
        main.post {
            if (closed == webBlocked) return@post
            runCatching {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return@runCatching
                val control = ProxyController.getInstance()
                if (closed) {
                    control.setProxyOverride(ProxyConfig.Builder().addProxyRule("127.0.0.1:1").build(), Runnable::run) {}
                } else {
                    control.clearProxyOverride(Runnable::run) {}
                }
                webBlocked = closed
            }
        }
    }
}
