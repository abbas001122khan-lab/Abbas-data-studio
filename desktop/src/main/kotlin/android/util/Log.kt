package android.util

/**
 * Lightweight JVM shim for core engines shared between :app and :desktop.
 */
object Log {
    @JvmStatic
    fun d(tag: String, msg: String): Int = 0

    @JvmStatic
    fun i(tag: String, msg: String): Int = 0

    @JvmStatic
    fun w(tag: String, msg: String, tr: Throwable? = null): Int {
        if (tr != null) System.err.println("[$tag] WARN: $msg (${tr.message})")
        return 0
    }

    @JvmStatic
    fun e(tag: String, msg: String, tr: Throwable? = null): Int {
        System.err.println("[$tag] ERROR: $msg" + (tr?.let { " (${it.message})" } ?: ""))
        return 0
    }
}
