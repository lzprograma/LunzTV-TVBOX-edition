/*
 * LunzTV local activation gate.
 *
 * The four-digit code is a lightweight, offline activation mechanism. It is not a
 * tamper-resistant commercial licensing service: the client must know the code to validate it.
 */
package app.opentv.core

import android.content.Context

object LicenseManager {
    // Replace this value before distributing a build to a wider audience.
    const val ACTIVATION_CODE = "6841"

    private const val PREFS_NAME = "lunztv_license"
    private const val KEY_ACTIVATED = "activated"

    fun isActivated(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ACTIVATED, false)

    fun activate(context: Context, submittedCode: String): Boolean {
        if (submittedCode.trim() != ACTIVATION_CODE) return false
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVATED, true)
            .apply()
        return true
    }
}
