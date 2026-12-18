package com.atlasnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WetMoveTest {
    @Test fun overlappingInkStillPublishesEveryMoveWithoutRedrawingTheCanvas() {
        var published = 0
        var renders = 0
        repeat(1000) {
            publishWetMove({ published++ }, { true }, { renders++ })
        }
        assertEquals(1000, published)
        assertEquals(0, renders)
    }

    @Test fun canvasRendersOnlyForMovesPublishedToItEvenWhenTheLayerChanges() {
        var front = false
        val renders = mutableListOf<Int>()
        listOf(false, true, true, false, false).forEachIndexed { index, next ->
            publishWetMove({ front = next }, { front }, { renders.add(index) })
        }
        assertEquals(listOf(0, 3, 4), renders)
    }
}
