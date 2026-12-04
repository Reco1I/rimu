package com.osudroid.skinning

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinElementsTest {

    // Every texture and sound the default skin has is one the game reads.
    @Test
    fun testTheDefaultSkinsAssetsAreListed() {
        val assets = File("assets")

        File(assets, "gfx").listFiles()!!.forEach { file ->
            assertTrue("gfx/${file.name}", SkinElements.isSkinFile(file.name))
        }

        File(assets, "sfx").listFiles()!!.forEach { file ->
            assertTrue("sfx/${file.name}", SkinElements.isSkinFile(file.name))
        }
    }
}
