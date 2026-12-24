package com.rosenii.player

/** One file or address another app handed over; [mime] is what its provider says it is (null when unknown). */
data class ExternalItem(val uri: String, val title: String?, val mime: String?)

/** What another app opened with / shared to this one: one item, or several (they play as a queue). */
data class ExternalOpen(val items: List<ExternalItem>)
