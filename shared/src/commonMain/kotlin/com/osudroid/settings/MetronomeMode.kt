package com.osudroid.settings

/**
 * When the metronome plays in gameplay, the player's choice ([OsuSettings.MetronomeSwitch]).
 */
enum class MetronomeMode {

    /** Never, unless a mod makes it part of the mod itself (Muted's own metronome). */
    Off,

    /** When a mod of the play asks for it (Nightcore's beat). */
    WithMods,

    /** Always. */
    Always;

    companion object {

        /**
         * The mode stored as [value], its ordinal as a string, as the setting always stored it.
         */
        fun parse(value: String) = entries.getOrNull(value.toIntOrNull() ?: -1) ?: WithMods
    }
}
