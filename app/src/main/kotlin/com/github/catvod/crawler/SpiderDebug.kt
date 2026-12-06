package com.github.catvod.crawler

import android.util.Log

/** Logging hook the spider jars call. */
object SpiderDebug {
    @JvmStatic
    fun log(t: Throwable?) {
        if (t != null) Log.d("Spider", t.message ?: t.toString())
    }

    @JvmStatic
    fun log(msg: String?) {
        if (msg != null) Log.d("Spider", msg)
    }
}
