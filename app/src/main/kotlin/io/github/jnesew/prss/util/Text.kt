package io.github.jnesew.prss.util

object Text {
    fun isBlank(value: String?): Boolean = value == null || value.trim { it <= ' ' }.isEmpty()
}
