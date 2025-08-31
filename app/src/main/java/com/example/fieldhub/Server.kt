package com.example.fieldhub

import android.util.Log
import com.google.gson.Gson
import fi.iki.elonen.NanoHTTPD
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class Server(
    private val db: AppDb,
    private val onNew: (Measurement) -> Unit,
    private val hotspotIpProvider: () -> String
) : NanoHTTPD(8080) {

    private val gson = Gson()
    private val seenNonces = ConcurrentHashMap.newKeySet<String>()
    private val psk = "change-this-demo-key-32B".toByteArray() // SAME on laptop

    private fun hmac(bytes: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(psk, "HmacSHA256"))
        return mac.doFinal(bytes).joinToString("") { "%02x".format(it) }
    }

    override fun serve(session: IHTTPSession): Response {
        return try {
            if (session.method == Method.GET && session.uri == "/healthz") {
                return newFixedLengthResponse(Response.Status.OK, "text/plain",
                    "OK on http://${hotspotIpProvider()}:8080")
            }

            if (session.method != Method.POST || session.uri != "/ingest") {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found")
            }

            val files = HashMap<String, String>()
            session.parseBody(files)
            val body = (files["postData"] ?: "").toByteArray()
            val sentMac = session.headers["x-mac"] ?: ""

            if (hmac(body) != sentMac.lowercase()) {
                return newFixedLengthResponse(Response.Status.UNAUTHORIZED, "application/json",
                    """{"ok":false,"err":"auth"}""")
            }

            val msg = gson.fromJson(String(body), VitalMsg::class.java)
            val now = System.currentTimeMillis()
            if (kotlin.math.abs(now - msg.tsSend) > 2 * 60_000) {
                return newFixedLengthResponse(Response.Status.BAD_REQUEST, "application/json",
                    """{"ok":false,"err":"stale"}""")
            }
            if (!seenNonces.add(msg.nonce)) {
                return newFixedLengthResponse(Response.Status.CONFLICT, "application/json",
                    """{"ok":false,"err":"replay"}""")
            }

            val tsUtc = java.time.Instant.parse(msg.timestamp).toEpochMilli()
            val m = Measurement(
                personId = msg.personId,
                tsUtc = tsUtc,
                sys = msg.bp.sys,
                dia = msg.bp.dia,
                pulse = msg.pulse,
                source = msg.source,
                nonce = msg.nonce
            )

            // for simplicity in a demo we allow main-thread DB writes:
            val id = db.dao().insertMeasurement(m)
            if (id > 0) {
                val saved = m.copy(id = id)
                db.dao().insertDerived(derive(saved))
                onNew(saved)
            }

            newFixedLengthResponse(Response.Status.OK, "application/json", """{"ok":true}""")
        } catch (t: Throwable) {
            Log.e("Server", "error", t)
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "application/json",
                """{"ok":false,"err":"server"}""")
        }
    }
}
