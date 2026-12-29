package com.osudroid.mods

import com.osudroid.mods.implementations.ModCustomSpeed
import com.osudroid.mods.implementations.ModDifficultyAdjust
import com.osudroid.mods.implementations.ModDoubleTime
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.implementations.ModReallyEasy
import com.osudroid.mods.implementations.ModReplayV6
import org.junit.Assert
import org.junit.Test

class ModHashMapTest {
    /**
     * A [Mod] that is incompatible with [ModHidden], while [ModHidden] is compatible with it.
     */
    private class OneWayIncompatibleMod : Mod() {
        override val name = "One Way Incompatible"
        override val acronym = "OW"
        override val description = "Test mod"
        override val type = ModType.Fun

        override fun isCompatibleWith(other: Mod) = other !is ModHidden && super.isCompatibleWith(other)
    }

    @Test
    fun `Test insert mod by type`() {
        val map = ModHashMap()
        map.put(ModReallyEasy::class)

        Assert.assertTrue(map.ofType<ModReallyEasy>() is ModReallyEasy)
    }

    @Test
    fun `Test insert mod by value`() {
        val map = ModHashMap()
        map.put(ModReallyEasy())

        Assert.assertTrue(map.ofType<ModReallyEasy>() is ModReallyEasy)
    }

    @Test
    fun `Test incompatible mod removal`() {
        val map = ModHashMap()
        map.put(ModReallyEasy())
        map.put(ModHardRock())

        Assert.assertEquals(2, map.size)

        map.put(ModDifficultyAdjust(1f, 1f, 1f, 1f))

        Assert.assertEquals(1, map.size)
    }

    @Test
    fun `Test incompatible mod removal when only the existing mod declares incompatibility`() {
        val map = ModHashMap()
        map.put(OneWayIncompatibleMod())

        Assert.assertTrue(ModHidden().isCompatibleWith(OneWayIncompatibleMod()))

        map.put(ModHidden())

        Assert.assertEquals(1, map.size)
        Assert.assertTrue(ModHidden::class in map)
    }

    @Test
    fun `Test incompatible mod removal when only the inserted mod declares incompatibility`() {
        val map = ModHashMap()
        map.put(ModHidden())
        map.put(OneWayIncompatibleMod())

        Assert.assertEquals(1, map.size)
        Assert.assertTrue(OneWayIncompatibleMod::class in map)
    }

    @Test
    fun `Test display mod string conversion with non-user playable`() {
        ModHashMap().apply {
            put(ModHidden())
            put(ModHardRock())
            put(ModDoubleTime())
            put(ModReplayV6())

            Assert.assertEquals("HR,HD,DT,RV6", toDisplayModString())
        }
    }

    @Test
    fun `Test display mod string conversion without non-user playable`() {
        ModHashMap().apply {
            put(ModHidden())
            put(ModHardRock())
            put(ModDoubleTime())
            put(ModReplayV6())

            Assert.assertEquals("HR,HD,DT", toDisplayModString(false))
        }
    }

    @Test
    fun `Test same type mod contains`() {
        val firstMod = ModCustomSpeed(1.25f)
        val secondMod = ModCustomSpeed(1.2f)

        ModHashMap().apply {
            put(firstMod)

            Assert.assertTrue(firstMod::class in this)
            Assert.assertTrue(firstMod in this)

            Assert.assertTrue(secondMod::class in this)
            Assert.assertFalse(secondMod in this)
        }
    }

    @Test
    fun `Test same type mod removal`() {
        val firstMod = ModCustomSpeed(1.25f)
        val secondMod = ModCustomSpeed(1.2f)

        ModHashMap().apply {
            put(firstMod)

            Assert.assertTrue(firstMod in this)
            Assert.assertNull(remove(secondMod))
            Assert.assertNotNull(remove(firstMod))
        }
    }

    @Test
    fun `Test version changes with the mods`() {
        val map = ModHashMap()
        var version = map.version

        fun assertChanged(changed: Boolean) {
            Assert.assertEquals(changed, map.version != version)
            version = map.version
        }

        map.put(ModHidden())
        assertChanged(true)

        map.remove(ModHardRock::class)
        assertChanged(false)

        map.remove(ModHidden::class)
        assertChanged(true)

        map.put(ModDoubleTime())
        map.clear()
        assertChanged(true)
    }

}