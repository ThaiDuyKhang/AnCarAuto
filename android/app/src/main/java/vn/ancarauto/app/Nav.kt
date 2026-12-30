package vn.ancarauto.app

import androidx.compose.runtime.mutableStateListOf

sealed interface Screen {
    data object Home : Screen
    data object Live : Screen
    data object Library : Screen
    data object Settings : Screen
    data object Player : Screen
    data object Car : Screen
    data object Search : Screen
    data object Sources : Screen
    data object Login : Screen
    data object Account : Screen
    data class EditSource(val id: String?) : Screen
    data class Movies(val group: String?) : Screen
}

object Nav {
    val tabs = listOf(Screen.Home, Screen.Live, Screen.Library, Screen.Settings)
    private val stack = mutableStateListOf<Screen>(Screen.Home)
    val top: Screen get() = stack.last()
    val canBack get() = stack.size > 1

    fun go(s: Screen) {
        if (s in tabs) { stack.clear(); stack.add(Screen.Home); if (s != Screen.Home) stack.add(s) }
        else if (top != s) stack.add(s)
    }
    fun back() { if (canBack) stack.removeAt(stack.lastIndex) }
    fun reset() { stack.clear(); stack.add(Screen.Home) }

    fun play(c: Channel, list: List<Channel>) {
        Playback.play(c, list)
        if (top != Screen.Car && top != Screen.Player) go(Screen.Player)
    }
}
