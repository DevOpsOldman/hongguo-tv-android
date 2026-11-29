package com.yellowcow.hongguotv.update

object VersionComparator {
    /**
     * @return >0 if [remote] is newer than [local], 0 if equal, <0 if remote is older.
     */
    fun compare(local: String, remote: String): Int {
        val a = parse(local)
        val b = parse(remote)
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return y.compareTo(x)
        }
        return 0
    }

    fun isNewer(local: String, remote: String): Boolean = compare(local, remote) > 0

    private fun parse(raw: String): List<Int> {
        val s = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (s.isEmpty()) return listOf(0)
        return s.split('.', '_').map { part ->
            part.filter { it.isDigit() }.toIntOrNull() ?: 0
        }
    }
}
