package io.github.jnesew.prss.data

import android.database.Cursor
import java.security.MessageDigest

internal fun Cursor.intValue(column: String): Int =
    getColumnIndexOrThrow(column).let { if (isNull(it)) 0 else getInt(it) }

internal fun Cursor.longValue(column: String): Long =
    getColumnIndexOrThrow(column).let {
        if (isNull(it)) 0L else getLong(it)
    }

internal fun Cursor.stringValue(column: String): String =
    getColumnIndexOrThrow(column).let {
        if (isNull(it)) "" else getString(it).orEmpty()
    }

internal fun sha256(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(
        ""
    ) {
        "%02x".format(it)
    }
