package dev.skydive.agent.util

import android.util.Log

object AgentLog {
    private const val TAG = "Skydive"

    fun warn(message: String, error: Throwable? = null) {
        val safe = SecretRedactor.redact(message)
        if (error == null) {
            Log.w(TAG, safe)
        } else {
            Log.w(TAG, safe, error)
        }
    }
}
