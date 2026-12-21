package com.rosenii.player.ui

import android.content.SharedPreferences
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.library.LibraryKind

// Android's pre-:shared code still stores its preferences as SharedPreferences; these overloads let it use the
// shared HomePages model without touching every call site. The model and the navigation-bar long press live in
// commonMain so iOS uses exactly the same logic.

fun HomePages.Companion.read(prefs: SharedPreferences): HomePages = read(SharedPreferencesStore(prefs))

fun HomePages.write(prefs: SharedPreferences) = write(SharedPreferencesStore(prefs))

/** Type inference helper for call sites that pass a nullable current page. */
fun homePagesOf(pages: List<LibraryKind>, current: LibraryKind?): HomePages = HomePages(pages, current)
