package com.example.minimaltv.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusPositionTest {
    @Test fun restoresSameChannelAfterReordering() {
        assertEquals(2, rowIndex("b", listOf("a", "c", "b"), 1))
    }

    @Test fun movesToNearestRowWhenFavoriteDisappears() {
        assertEquals(1, rowIndex("removed", listOf("a", "b"), 2))
    }

    @Test fun initialSelectionAndEmptyListAreSafe() {
        assertEquals(0, rowIndex(null, listOf("a"), -1))
        assertEquals(-1, rowIndex("removed", emptyList()))
    }
}
