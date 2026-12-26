package dev.galeria.feature.files

import android.content.Context
import androidx.core.content.edit
import dev.galeria.core.model.files.Pin

class PinStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("zona_segura", Context.MODE_PRIVATE)

    val exists get() = prefs.contains(HASH)
    val phoneRecovery get() = prefs.getBoolean(RECOVERY, false)

    fun set(pin: String, phoneRecovery: Boolean) = prefs.edit(commit = true) {
        putString(HASH, Pin.hash(pin)); putBoolean(RECOVERY, phoneRecovery); remove(FAILURES); remove(UNTIL)
    }

    fun secondsToWait(): Long = ((prefs.getLong(UNTIL, 0) - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)

    /** Los fallos se guardan para que cerrar la app no los borre. */
    fun check(pin: String): Boolean {
        if (secondsToWait() > 0) return false
        val ok = Pin.matches(pin, prefs.getString(HASH, null) ?: return false)
        prefs.edit(commit = true) {
            if (ok) { remove(FAILURES); remove(UNTIL) } else {
                val failures = prefs.getInt(FAILURES, 0) + 1
                putInt(FAILURES, failures)
                putLong(UNTIL, System.currentTimeMillis() + Pin.waitSeconds(failures) * 1000)
            }
        }
        return ok
    }

    private companion object { const val HASH = "pin"; const val RECOVERY = "recuperar"; const val FAILURES = "fallos"; const val UNTIL = "hasta" }
}
