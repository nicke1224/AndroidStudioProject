package com.example.fieldhub

import android.annotation.SuppressLint
import android.net.wifi.WifiManager
import android.os.Bundle
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.viewinterop.AndroidView
import androidx.room.Room
import com.example.fieldhub.ui.theme.FieldHubTheme
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private lateinit var db: AppDb
    private lateinit var server: Server

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 1) DB (demo shortcut: main-thread queries to keep code short)
        db = Room.databaseBuilder(this, AppDb::class.java, "hub.db")
            .allowMainThreadQueries()
            .build()

        // 2) Create and configure the WebView up front (so we can pass it into Compose)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.domStorageEnabled = true
            loadUrl("file:///android_asset/web/index.html")
            keepScreenOn = true
        }

        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                super.onPageFinished(v, url)
                val bridge = """
            (function(){
              // Android will call window.onNativeReading(m)
              window.onNativeReading = function(m){
                // If your app defined a global function, call it
                if (typeof window.updateDashboard === 'function') { window.updateDashboard(m); return; }
                // Otherwise, broadcast an event your app can listen for anywhere
                window.dispatchEvent(new CustomEvent('fieldhub:reading', { detail: m }));
              };
              window.setListeningAddress = function(s){
                var el = document.getElementById('listening-address'); if (el) el.textContent = s;
                console.log(s);
              };
            })();
        """.trimIndent()
                v.evaluateJavascript(bridge, null)

                // Optional: show reachable IPs in your header
                val ips = serverIps()  // (helper from earlier)
                v.evaluateJavascript("window.setListeningAddress('Listening on :8080 • IPs: $ips • POST /ingest')", null)
            }
        }

        // 3) Start the tiny HTTP server (receives POST /ingest)
        val ipProvider = { hotspotIp() }
        server = Server(
            db = db,
            onNew = { m -> pushToPage(m) },
            hotspotIpProvider = ipProvider
        )
        server.start()

        // 4) Compose UI that hosts the WebView
        setContent {
            FieldHubTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    AndroidView(
                        modifier = Modifier.padding(innerPadding).fillMaxSize(),
                        factory = { web } // reuse the WebView we created
                    )
                }
            }
        }

        // Tell the page where we’re listening (shows in the header)
        web.post {
            web.evaluateJavascript(
                "window.setListeningAddress('Listening on http://${ipProvider()}:8080  •  POST /ingest')",
                null
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { server.stop() } catch (_: Throwable) {}
        try { web.destroy() } catch (_: Throwable) {}
    }

    /** Push a new measurement into the page’s JS handler */
    private fun pushToPage(m: Measurement) {
        val obj = JSONObject().apply {
            put("personId", m.personId)
            put("sys", m.sys)
            put("dia", m.dia)
            put("pulse", m.pulse)
            put("tsUtc", m.tsUtc)
        }
        web.post {
            web.evaluateJavascript("window.onNativeReading(${obj});", null)
        }
    }

    /** Guess the hotspot IP; many Androids use 192.168.43.1 as AP gateway */
    private fun hotspotIp(): String {
        return try {
            val wm = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wm.connectionInfo.ipAddress
            if (ip == 0) "192.168.43.1" else String.format(
                "%d.%d.%d.%d",
                (ip and 0xff), (ip shr 8 and 0xff), (ip shr 16 and 0xff), (ip shr 24 and 0xff)
            )
        } catch (_: Throwable) {
            "192.168.43.1"
        }
    }
}

private fun serverIps(): String {
    return try {
        val ips = mutableListOf<String>()
        val ifaces = java.net.NetworkInterface.getNetworkInterfaces()
        for (ni in ifaces) {
            if (!ni.isUp || ni.isLoopback) continue
            val addrs = ni.inetAddresses
            for (addr in addrs) {
                if (!addr.isLoopbackAddress && addr is java.net.Inet4Address) {
                    ips.add(addr.hostAddress)
                }
            }
        }
        if (ips.isEmpty()) "127.0.0.1" else ips.joinToString(" · ")
    } catch (_: Throwable) {
        "127.0.0.1"
    }
}


/* (Optional) Keep a preview so your Compose setup still works in Studio. */
@Preview(showBackground = true)
@Composable
fun PlaceholderPreview() {
    FieldHubTheme { /* UI is a WebView at runtime */ }
}
