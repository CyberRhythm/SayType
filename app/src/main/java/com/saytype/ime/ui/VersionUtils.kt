package com.saytype.ime.ui

object VersionUtils {
    fun isNewerVersion(remoteTag: String, localVersion: String): Boolean {
        val cleanRemote = remoteTag.trim().trimStart('v', 'V')
        val cleanLocal = localVersion.trim().trimStart('v', 'V')
        if (cleanRemote.isEmpty()) return false

        val remoteParts = cleanRemote.split(".").mapNotNull {
            it.takeWhile { ch -> ch.isDigit() }.toIntOrNull()
        }
        val localParts = cleanLocal.split(".").mapNotNull {
            it.takeWhile { ch -> ch.isDigit() }.toIntOrNull()
        }
        if (remoteParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}