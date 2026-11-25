package com.ping.app.ui.contacts

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ping.app.data.ContactRepository
import com.ping.app.data.decodeBackup
import com.ping.app.data.encodeBackup
import com.ping.app.model.Contact
import com.ping.app.ui.screenshots.FakeContactDao
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/**
 * The restore path at the level the user meets it: a file arrives through a content resolver, the
 * passphrase is typed into a dialog, and the screen either says how many cards it read or why it
 * could not. The important half is what it does *not* do — a wrong passphrase or a damaged file must
 * leave the address book exactly as it was. The codec's own behaviour is [com.ping.app.data.decodeBackup]'s
 * test; this one is about the order of "read the file" and "write the rows".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ContactsViewModelRestoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dao = FakeContactDao(listOf(Contact(id = "keep", displayName = "Keep", phone = "111")))
    private val viewModel = ContactsViewModel(ContactRepository(dao), context)

    private val uri: Uri = Uri.parse("content://com.ping.test/backup")

    private val cards =
        listOf(
            Contact(id = "a", displayName = "Ada", phone = "555"),
            Contact(displayName = "Bo", phone = "556"),
        )

    private fun offer(bytes: ByteArray) {
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))
    }

    /** Subscribes before the action runs, so a shared flow's emission cannot be missed. */
    private fun <T> firstOf(
        flow: Flow<T>,
        action: () -> Unit,
    ): T =
        runBlocking {
            withTimeout(20_000) {
                val waiting = async(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { flow.first() }
                action()
                waiting.await()
            }
        }

    private fun count() = runBlocking { dao.count() }

    @Test
    fun aWrongPassphraseWritesNothingAndAsksAgain() {
        offer(encodeBackup(cards, "correct horse".toCharArray()))

        val (asked, wrong) = firstOf(viewModel.locked) { viewModel.restore(uri, "guess".toCharArray()) }

        assertEquals(uri, asked)
        assertTrue("a rejected passphrase has to say it was wrong", wrong)
        assertEquals("a failed restore must not touch the address book", 1, count())
    }

    @Test
    fun aMissingPassphraseOnASealedFileIsNotReportedAsWrong() {
        offer(encodeBackup(cards, "correct horse".toCharArray()))

        val (_, wrong) = firstOf(viewModel.locked) { viewModel.restore(uri) }

        assertEquals("no passphrase at all is a question, not a rejection", false, wrong)
        assertEquals(1, count())
    }

    @Test
    fun aDamagedSealedFileAsksForThePassphraseAgainAndWritesNothing() {
        val sealed = encodeBackup(cards, "correct horse".toCharArray())
        sealed[sealed.size - 1] = (sealed[sealed.size - 1].toInt() xor 0x40).toByte()
        offer(sealed)

        // GCM cannot tell a damaged ciphertext from a wrong key, so the honest answer is to ask again
        // rather than claim the file is corrupt. What matters is that nothing is written.
        val (_, wrong) = firstOf(viewModel.locked) { viewModel.restore(uri, "correct horse".toCharArray()) }

        assertTrue(wrong)
        assertEquals(1, count())
    }

    @Test
    fun aTruncatedPlainFileIsReportedAndWritesNothing() {
        offer(encodeBackup(cards).let { it.copyOf(it.size / 2) })

        assertEquals(-1, firstOf(viewModel.restored) { viewModel.restore(uri) })
        assertEquals(1, count())
    }

    @Test
    fun aGoodFileMergesOnceAndASecondRestoreAddsNothing() {
        val plain = encodeBackup(cards)
        offer(plain)
        assertEquals(2, firstOf(viewModel.restored) { viewModel.restore(uri) })
        assertEquals("the backup's two people plus the one already there", 3, count())

        offer(plain)
        assertEquals(2, firstOf(viewModel.restored) { viewModel.restore(uri) })
        assertEquals("restoring the same file twice must not duplicate anyone", 3, count())
    }

    @Test
    fun theReadFileMatchesWhatTheCodecWillSee() {
        // Guards the fixture itself: if encodeBackup's format drifts, this test says so before the
        // assertions above start failing for the wrong reason.
        val plain = encodeBackup(cards)
        assertEquals(cards, decodeBackup(plain))
    }
}
