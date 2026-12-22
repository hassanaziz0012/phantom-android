package me.hassandev.phantom.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeavingTextTest {
    @Test fun namesEverythingThatWouldBeLost() {
        assertFalse("lost" in leavingText(0, 0))
        assertTrue(leavingText(0, 1).endsWith("This will be lost: 1 post draft you haven't saved."))
        assertTrue(leavingText(2, 3).endsWith("2 edits that haven't been sent and 3 post drafts you haven't saved."))
    }
}
