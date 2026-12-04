package com.osudroid.skinning

import com.osudroid.skinning.config.FontsConfiguration

/**
 * Everything the game can read from a skin: the names of its textures and sounds, its fonts and its
 * configuration. [SkinTextures] and [SkinSounds] look names up from these lists, and importing a skin
 * (or a beatmap skin) keeps only the files they match, see [isSkinFile].
 *
 * A name the game looks up that isn't listed here would be dropped from imported skins, so a new one
 * goes here first.
 */
object SkinElements {

    /**
     * The textures gameplay shows, loaded while a play loads, see [SkinTextures.preloadGameplay].
     */
    val GAMEPLAY_TEXTURES = listOf(
        "hitcircle", "hitcircleoverlay", "approachcircle",
        "sliderstartcircle", "sliderstartcircleoverlay", "sliderendcircle", "sliderendcircleoverlay",
        "reversearrow", "sliderscorepoint", "lighting",
        "spinner-background", "spinner-circle", "spinner-metre", "spinner-approachcircle", "spinner-spin",
        "spinner-clear", "spinner-top", "spinner-bottom", "spinner-glow", "spinner-middle", "spinner-middle2",
        "spinner-osu", "cursor", "cursormiddle", "cursortrail",
        "scorebar-bg", "scorebar-marker", "scorebar-ki", "scorebar-kidanger", "scorebar-kidanger2",
        "particle50", "particle100", "particle300", "sliderpoint10", "sliderpoint30",
        // Shown by breaks and the leaderboard while playing.
        "section-pass", "section-fail", "play-warningarrow", "back-arrow"
    )

    /**
     * The animated textures gameplay shows, as frames (`name-0`, `name0`...) or a single image.
     */
    val GAMEPLAY_ANIMATIONS = listOf(
        "sliderb", "sliderfollowcircle", "followpoint", "scorebar-colour",
        "hit0", "hit50", "hit100", "hit100k", "hit300", "hit300k", "hit300g"
    )

    /**
     * The textures shown outside of gameplay's objects: the menus, the pause, fail, break and skip
     * screens, the HUD and the slider ball's extras.
     */
    val OTHER_TEXTURES = listOf(
        "menu-background", "menu-button-background", "fail-background",
        "pause-overlay", "pause-back", "pause-continue", "pause-retry", "pause-save-replay",
        "play-skip", "star", "emptyavatar", "offline-avatar", "flashlight_cursor",
        "sliderb-nd", "sliderb-spec", "spinner-rpm"
    )

    /**
     * Prefixes of textures whose names the game builds, e.g. a mod's icon (`selection-mod-hidden`).
     */
    val TEXTURE_PREFIXES = listOf("selection-mod-")

    /**
     * The glyphs of a skin font, after its prefix and a `-` (`default-0`, `score-comma`...).
     */
    val FONT_GLYPHS = (0..9).map { it.toString() } + listOf("comma", "dot", "percent", "x")

    /**
     * The sounds the game plays from a skin.
     */
    val SOUNDS = listOf(
        "applause", "check-off", "check-on", "click-short", "click-short-confirm", "combobreak",
        "failsound", "heartbeat", "menuback", "menuclick", "menuhit", "sectionfail", "sectionpass",
        "seeya", "spinnerbonus", "spinnerspin", "welcome", "welcome_piano",
        "nightcore-clap", "nightcore-finish", "nightcore-hat", "nightcore-kick"
    ) + HIT_SAMPLE_BANKS.flatMap { bank -> HIT_SAMPLE_NAMES.map { "$bank-$it" } }

    /**
     * The configuration files of a skin.
     */
    val CONFIGURATION_FILES = listOf("skin.ini", "skin.json")

    val TEXTURE_EXTENSIONS = listOf("png", "jpg", "jpeg")

    val SOUND_EXTENSIONS = listOf("wav", "mp3", "ogg")

    private const val HD_SUFFIX = "@2x"

    private val HIT_SAMPLE_BANKS get() = listOf("normal", "soft", "drum")

    private val HIT_SAMPLE_NAMES
        get() = listOf("hitnormal", "hitclap", "hitwhistle", "hitfinish", "slidertick", "sliderslide", "sliderwhistle")

    // A hit sound with its sample index, as beatmaps name custom ones (normal-hitclap2).
    private val INDEXED_HIT_SAMPLE = Regex("(normal|soft|drum)-(hitnormal|hitclap|hitwhistle|hitfinish|slidertick|sliderslide|sliderwhistle)\\d*")

    private val textures: Set<String> = (GAMEPLAY_TEXTURES + GAMEPLAY_ANIMATIONS + OTHER_TEXTURES).toSet()

    private val animations: Set<String> = GAMEPLAY_ANIMATIONS.toSet()

    private val sounds: Set<String> = SOUNDS.toSet()


    /**
     * Whether [name] (without extension nor `@2x`) is a texture the game reads from a skin whose
     * fonts are [fonts]: listed, an animation's frame, a built name or a font's glyph.
     */
    fun isTexture(name: String, fonts: FontsConfiguration = FontsConfiguration()): Boolean {
        val lower = name.lowercase()

        if (lower in textures || TEXTURE_PREFIXES.any { lower.startsWith(it) }) {
            return true
        }

        // An animation's frame: its name, an optional '-' and the frame's index.
        val base = lower.trimEnd { it.isDigit() }
        if (base.length < lower.length && (base in animations || base.removeSuffix("-") in animations)) {
            return true
        }

        return isFontGlyph(lower, fonts)
    }

    /**
     * Whether [name] (without extension) is a sound the game reads from a skin: listed, or a hit sound
     * with its sample index.
     */
    fun isSound(name: String): Boolean {
        val lower = name.lowercase()
        return lower in sounds || INDEXED_HIT_SAMPLE.matches(lower)
    }

    /**
     * Whether the file at [path] in a skin, relative to its root with `/` between folders, is one the
     * game reads from a skin whose fonts are [fonts]. Fonts can be in a folder (`fonts/default-0.png`
     * with the prefix `fonts/default`); everything else is at the root.
     */
    fun isSkinFile(path: String, fonts: FontsConfiguration = FontsConfiguration()): Boolean {
        val normalized = path.replace('\\', '/').trimStart('/')
        val lower = normalized.lowercase()

        if (lower in CONFIGURATION_FILES) {
            return true
        }

        val extension = lower.substringAfterLast('.', "")
        val name = normalized.substringBeforeLast('.')

        return when (extension) {
            in TEXTURE_EXTENSIONS -> {
                val textureName = name.removeSuffix(HD_SUFFIX)
                if ('/' in textureName) isFontGlyph(textureName.lowercase(), fonts) else isTexture(textureName, fonts)
            }

            in SOUND_EXTENSIONS -> '/' !in name && isSound(name)
            else -> false
        }
    }

    // Whether the lowercase name is a glyph of one of the skin's fonts, or of the default skin's.
    private fun isFontGlyph(name: String, fonts: FontsConfiguration): Boolean {
        val glyph = name.substringAfterLast('-', "")
        if (glyph !in FONT_GLYPHS) {
            return false
        }

        val prefix = name.substring(0, name.length - glyph.length - 1)
        val default = FontsConfiguration()

        return listOf(fonts.hitCirclePrefix, fonts.scorePrefix, fonts.comboPrefix, default.hitCirclePrefix, default.scorePrefix)
            .any { it.replace('\\', '/').trimStart('/').lowercase() == prefix || it.replace("\\", "").lowercase() == prefix }
    }
}
