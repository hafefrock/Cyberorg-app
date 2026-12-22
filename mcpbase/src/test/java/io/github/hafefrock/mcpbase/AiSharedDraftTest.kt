package io.github.hafefrock.mcpbase

import io.github.hafefrock.mcpbase.ai.AiSharedDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiSharedDraftTest {

  @Before
  fun drain() {
    AiSharedDraft.take()
  }

  @Test
  fun `blank shares are rejected`() {
    assertFalse(AiSharedDraft.offer(null))
    assertFalse(AiSharedDraft.offer("  \n\t "))
    assertNull(AiSharedDraft.take())
  }

  @Test
  fun `shared text is trimmed and can only be taken once`() {
    assertTrue(AiSharedDraft.offer("  satu\r\ndua  \n"))
    assertEquals("satu\ndua", AiSharedDraft.take())
    assertNull(AiSharedDraft.take())
  }

  @Test
  fun `two shares before the screen opens are both kept`() {
    AiSharedDraft.offer("pertama")
    AiSharedDraft.offer("kedua")
    assertEquals("pertama\n\nkedua", AiSharedDraft.take())
  }

  @Test
  fun `merging keeps what the user already typed`() {
    assertEquals("baru", AiSharedDraft.merge("   ", "baru"))
    assertEquals("ketikan\n\nbaru", AiSharedDraft.merge("ketikan\n", "baru"))
  }

  @Test
  fun `very long text is cut without splitting an emoji`() {
    assertEquals(AiSharedDraft.MAX_CHARS, AiSharedDraft.clean("a".repeat(AiSharedDraft.MAX_CHARS + 50))!!.length)
    val emoji = "a".repeat(AiSharedDraft.MAX_CHARS - 1) + "\uD83D\uDE00"
    assertEquals("a".repeat(AiSharedDraft.MAX_CHARS - 1), AiSharedDraft.clean(emoji))
  }
}
