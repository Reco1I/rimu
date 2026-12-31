package com.osudroid.update

/**
 * A version of the game, such as `2026.1231.0`: the year, the month and day, and a number. Its parts are compared as
 * numbers, the missing ones being 0.
 */
class GameVersion private constructor(private val parts: List<Int>) : Comparable<GameVersion> {

    override fun compareTo(other: GameVersion): Int {
        for (i in 0 until maxOf(parts.size, other.parts.size)) {
            val difference = parts.getOrElse(i) { 0 }.compareTo(other.parts.getOrElse(i) { 0 })
            if (difference != 0) {
                return difference
            }
        }
        return 0
    }

    override fun equals(other: Any?) = other is GameVersion && compareTo(other) == 0

    override fun hashCode() = parts.dropLastWhile { it == 0 }.hashCode()

    override fun toString() = parts.joinToString(".")


    companion object {

        private val format = Regex("""v?(\d+(?:\.\d+)+)""")

        /**
         * The version [name] is, with or without a `v` before it as releases may be tagged, or null when it isn't one,
         * e.g. the `desktop` of a development build.
         */
        fun parse(name: String): GameVersion? {
            val parts = format.matchEntire(name.trim())?.groupValues?.get(1)?.split('.') ?: return null
            return GameVersion(parts.map { it.toIntOrNull() ?: return null })
        }
    }
}
