package com.osudroid.ui.storyboard

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.storyboard.StoryboardTriggerGroup

/**
 * Plays the trigger groups (`T`) of a storyboard's sprites as what they wait for happens, as osu!lazer's
 * `StoryboardTriggerController`: `Passing` and `Failing` as the player starts passing or failing, `HitObjectHit` as an
 * object is hit, and `HitSound…` as an object plays hit samples matching it. A trigger plays the commands of its group
 * from the time it happens, as kept transforms, on the sprites shown while it's active.
 */
class StoryboardTriggerController(private val storyboard: DrawableStoryboard) {

    // The hit sample triggers by name, read once.
    private val hitSampleTriggers = HashMap<String, HitSampleTrigger?>()

    /**
     * The player started passing, or failing.
     */
    fun onPassingChanged(isPassing: Boolean) {
        val name = if (isPassing) PASSING else FAILING
        play { it.triggerName == name }
    }

    /**
     * An object was hit.
     */
    fun onHitObjectHit() {
        play { it.triggerName == HIT_OBJECT_HIT }
    }

    /**
     * An object played [samples].
     */
    fun onHitSamplesPlayed(samples: List<BankHitSampleInfo>) {
        play { group ->
            val trigger = hitSampleTriggers.getOrPut(group.triggerName) { HitSampleTrigger.parse(group.triggerName) }
            trigger != null && trigger.matches(samples)
        }
    }

    private inline fun play(predicate: (StoryboardTriggerGroup) -> Boolean) {
        val time = storyboard.timing.time * 1000.0

        for (layer in storyboard.layers) {
            layer.forEachShown { sprite ->
                val groups = sprite.element?.triggerGroups ?: return@forEachShown
                for (i in groups.indices) {
                    val group = groups[i]
                    if (group.isActiveAt(time) && predicate(group)) {
                        sprite.applyTriggeredCommands(group, time)
                    }
                }
            }
        }
    }

    /**
     * A `HitSound` trigger: `HitSound[bank][bank][Whistle|Clap|Finish][suffix]`, as osu!lazer's
     * `HitSampleTriggerDefinition`.
     */
    internal class HitSampleTrigger(
        val normalBank: SampleBank?,
        val additionBank: SampleBank?,
        val additionName: String?,
        val suffix: String?
    ) {

        /**
         * Whether [samples], those an object played, match.
         */
        fun matches(samples: List<BankHitSampleInfo>): Boolean {
            // The addition named must be among the samples, one of which must be of the addition bank.
            var foundAddition = additionName == null
            var additionBankCorrect = additionBank == null

            for (sample in samples) {
                if (sample.name == BankHitSampleInfo.HIT_NORMAL) {
                    if (normalBank != null && sample.bank != normalBank) {
                        return false
                    }
                } else {
                    if (additionName != null && sample.name == additionName) {
                        foundAddition = true
                    }
                    if (additionBank != null && sample.bank == additionBank) {
                        additionBankCorrect = true
                    }
                }

                if (suffix != null && suffix != sample.suffix) {
                    return false
                }
            }

            return foundAddition && additionBankCorrect
        }

        companion object {

            private val REGEX = Regex(
                "^HitSound(?<bank1>All|Normal|Soft|Drum)?(?<bank2>All|Normal|Soft|Drum)?(?<name>Whistle|Clap|Finish)?(?<suffix>\\d+)?$",
                RegexOption.IGNORE_CASE
            )

            /**
             * The trigger [name] is, null when it's no `HitSound` trigger.
             */
            fun parse(name: String): HitSampleTrigger? {
                val match = REGEX.matchEntire(name) ?: return null

                val bank1 = match.groups["bank1"]?.value
                val bank2 = match.groups["bank2"]?.value
                val additionName = match.groups["name"]?.value

                // A single bank before an addition is the addition's, as osu!stable reads it.
                val bank1IsAddition = bank1 != null && bank2 == null && additionName != null

                return HitSampleTrigger(
                    normalBank = bank(if (bank1IsAddition) bank2 else bank1),
                    additionBank = bank(if (bank1IsAddition) bank1 else bank2),
                    additionName = when (additionName?.lowercase()) {
                        "whistle" -> BankHitSampleInfo.HIT_WHISTLE
                        "clap" -> BankHitSampleInfo.HIT_CLAP
                        "finish" -> BankHitSampleInfo.HIT_FINISH
                        else -> null
                    },
                    suffix = match.groups["suffix"]?.value
                )
            }

            // "All" is no filter.
            private fun bank(name: String?) = when (name?.lowercase()) {
                "normal" -> SampleBank.Normal
                "soft" -> SampleBank.Soft
                "drum" -> SampleBank.Drum
                else -> null
            }
        }
    }

    private companion object {
        const val PASSING = "Passing"
        const val FAILING = "Failing"
        const val HIT_OBJECT_HIT = "HitObjectHit"
    }
}

/**
 * The suffix of a sample's file, its custom sample bank from the second on, as osu!lazer's `LegacyHitSampleInfo`.
 */
internal val BankHitSampleInfo.suffix: String?
    get() = if (customSampleBank > 1) customSampleBank.toString() else null
