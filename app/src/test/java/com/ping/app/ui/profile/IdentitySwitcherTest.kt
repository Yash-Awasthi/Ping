package com.ping.app.ui.profile

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.data.Identity
import com.ping.app.data.IdentityBook
import com.ping.app.ui.theme.PingTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The switcher a swap depends on: the selected card, add, rename and a guarded delete. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class IdentitySwitcherTest {
    @get:Rule
    val compose = createComposeRule()

    private val personal = Identity(id = "p", label = "personal", displayName = "Ada")
    private val work = Identity(id = "w", label = "work", displayName = "Ada at work")

    private fun show(
        book: IdentityBook,
        onSelect: (String) -> Unit = {},
        onDelete: (String) -> Unit = {},
    ) {
        compose.setContent {
            PingTheme {
                IdentitySwitcher(
                    book = book,
                    onSelect = onSelect,
                    onAdd = {},
                    onRename = { _, _ -> },
                    onDelete = onDelete,
                )
            }
        }
    }

    @Test
    fun `every card is a chip and tapping one selects it`() {
        val picked = mutableListOf<String>()
        show(IdentityBook(listOf(personal, work), activeId = personal.id), onSelect = { picked += it })

        compose.onNodeWithText("personal").assertExists()
        compose.onNodeWithText("work").performClick()

        assertEquals(listOf(work.id), picked)
    }

    @Test
    fun `the last card cannot be deleted`() {
        show(IdentityBook(listOf(personal), activeId = personal.id))

        compose.onNodeWithContentDescription("Delete").assertIsNotEnabled()
    }

    @Test
    fun `delete is enabled once a second card exists`() {
        show(IdentityBook(listOf(personal, work), activeId = personal.id))

        compose.onNodeWithContentDescription("Delete").assertIsEnabled()
    }

    @Test
    fun `an empty card says so`() {
        val blank = Identity(id = "b", label = "travel")
        show(IdentityBook(listOf(blank), activeId = blank.id))

        compose.onNodeWithText("This card is empty. Fill it in and save before you swap as it.").assertExists()
    }
}
