package io.github.jnesew.prss.ui

internal class RefreshState {
    var pending = false
        private set
    var message = ""
        private set
    var changed: (() -> Unit)? = null
    private var request = 0

    fun run(replace: Boolean = false, start: ((String) -> Unit) -> Unit) {
        if (pending && !replace) return
        val id = ++request
        pending = true
        message = ""
        changed?.invoke()
        start { result ->
            if (id == request) {
                pending = false
                message = result
                changed?.invoke()
            }
        }
    }
}
