package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LibraryKind
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions

/** Whether the main shell last showed Music as its home; each platform's shell keeps it up to date. */
object MusicHomeState {
    var onMainShell: Boolean = false
}

/**
 * The app's navigation stack, shared by Android and iOS. The route values are the common [Route]s; only what a route
 * shows is platform-specific. Keeping the stack operations here gives both shells the same push / pop / return rules.
 */
@Stable
class AppRouteStack internal constructor(initial: SnapshotStateList<NavKey>? = null) {
    internal val navStack: SnapshotStateList<NavKey> = initial ?: navBackStackOf(Route.Main)

    /** The stack handed to miuix-nav's NavDisplay. */
    val backStack: SnapshotStateList<NavKey> get() = navStack

    val size: Int get() = navStack.size

    /** The route on top (always a [Route] in this app). */
    val current: Route? get() = navStack.lastOrNull() as? Route

    val playerOpen: Boolean get() = current is Route.Player

    fun contains(route: Route): Boolean = route in navStack

    /**
     * Pushes [route]; a route already on the stack is not added twice. The player can lie under another page (the
     * artist page opened from it), so asking for the player again returns to it instead of doing nothing.
     */
    fun open(route: Route) {
        if (route == Route.Player) openOrReturn(route) else if (route !in navStack) navStack.add(route)
    }

    /** Pops the top page; false when only [Route.Main] is left. */
    fun pop(): Boolean {
        if (navStack.size <= 1) return false
        navStack.removeAt(navStack.lastIndex)
        return true
    }

    /** Pops everything above [route]; does nothing when it is not on the stack. */
    fun popTo(route: Route) {
        val index = navStack.indexOf(route)
        if (index >= 0) while (navStack.size - 1 > index) navStack.removeAt(navStack.lastIndex)
    }

    /** Pops back to [route] when it is already open, otherwise pushes it (the Android/iOS "open or return" rule). */
    fun openOrReturn(route: Route) {
        val index = navStack.indexOf(route)
        if (index >= 0) {
            while (navStack.size - 1 > index) navStack.removeAt(navStack.lastIndex)
        } else {
            navStack.add(route)
        }
    }

    /** Removes [route] wherever it is (used when the player page is replaced rather than returned to). */
    fun remove(route: Route) {
        val index = navStack.indexOf(route)
        if (index >= 0) navStack.removeAt(index)
    }

    /**
     * The floating bar's home button: back to the music home. That is the music page already on the stack, else the
     * main shell when it is showing Music as its home, else a newly opened music page.
     */
    fun returnToMusicHome() {
        val index = navStack.indexOfLast { it is Route.Library && it.kind == LibraryKind.Music && it.folderPath == null }
        if (index >= 0) {
            while (navStack.size - 1 > index) navStack.removeAt(navStack.lastIndex)
        } else {
            clearToMain()
            if (!MusicHomeState.onMainShell) navStack.add(Route.Library(LibraryKind.Music))
        }
    }

    /** Pops pages above the topmost one matching [predicate]. */
    fun popToLast(predicate: (Route) -> Boolean) {
        val index = navStack.indexOfLast { it is Route && predicate(it) }
        if (index >= 0) while (navStack.size - 1 > index) navStack.removeAt(navStack.lastIndex)
    }

    /** Back to the tabbed shell. */
    fun clearToMain() {
        while (navStack.size > 1) navStack.removeAt(navStack.lastIndex)
    }

    /** Pops the topmost page when it matches [predicate]. */
    fun popIf(predicate: (Route) -> Boolean): Boolean {
        val top = current ?: return false
        if (!predicate(top)) return false
        return pop()
    }
}

@Composable
fun rememberAppRouteStack(): AppRouteStack {
    // Persists the stack across Activity / view-controller recreation and process death. The saver needs every
    // route to be @Serializable; see Route.kt.
    val saved = rememberNavBackStack<Route>(Route.Main)
    return remember(saved) {
        // Pages whose content only lives in memory (or behind the biometric prompt) cannot be restored safely.
        saved.removeAll { it is Route.Private || it is Route.ImageViewer }
        if (saved.firstOrNull() != Route.Main) {
            val existing = saved.indexOf(Route.Main)
            if (existing >= 0) {
                while (saved.lastIndex > existing) saved.removeAt(saved.lastIndex)
                while (saved.size > 1) saved.removeAt(0)
            } else {
                saved.add(0, Route.Main)
            }
        }
        // Duplicate routes at the root (older saved data) would give two entries the same content key.
        while (saved.drop(1).any { it == Route.Main }) saved.removeAt(saved.lastIndexOf(Route.Main))
        AppRouteStack(saved)
    }
}

/** The default page transition, keeping two layers below the top composed (shared by both platforms). */
val KeepPagesBelowTransition: NavTransition = object : NavTransition by NavTransitions.MiuixDefault {
    override val opaqueDepth: Float = 2f
}

/**
 * The player page: expands out of the tapped card / cover and shrinks back into it on every way out (close button,
 * drag down, system back). Without a source (opened from the notification or another app) miuix falls back to its
 * default page transition.
 */
val PlayerRouteTransition: NavTransition = NavTransitions.Expansion

/**
 * State of the shell's search overlay: which tab's scope is being searched, which library kind (for a page set as
 * the app's Home) and whether the overlay is open.
 */
@Stable
class ShellSearchState {
    var expanded by mutableStateOf(false)
        private set
    var target by mutableStateOf(Destination.Home)
        private set
    var kind by mutableStateOf<LibraryKind?>(null)
        private set

    val targetIndex: Int get() = target.ordinal
    val kindName: String? get() = kind?.name

    fun open(target: Destination, kind: LibraryKind?) {
        this.target = target
        this.kind = kind
        expanded = true
    }

    fun close() {
        expanded = false
    }

    internal fun restore(expanded: Boolean, target: Destination, kind: LibraryKind?) {
        this.expanded = expanded
        this.target = target
        this.kind = kind
    }
}

@Composable
fun rememberShellSearchState(): ShellSearchState {
    val saver = Saver<ShellSearchState, List<String>>(
        save = {
            listOf(
                if (it.expanded) "1" else "0",
                it.target.ordinal.toString(),
                it.kind?.name.orEmpty(),
            )
        },
        restore = { saved ->
            ShellSearchState().also { state ->
                state.restore(
                    expanded = saved.getOrNull(0) == "1",
                    target = saved.getOrNull(1)?.toIntOrNull()?.let { Destination.entries.getOrNull(it) } ?: Destination.Home,
                    kind = saved.getOrNull(2)?.let { name -> LibraryKind.entries.firstOrNull { it.name == name } },
                )
            }
        },
    )
    val state = rememberSaveable(saver = saver) { ShellSearchState() }
    return state
}
