package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.entities.JavPerformerAliasEntity
import app.aryan447.mpvium.database.entities.JavPerformerEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JavPerformerIndexTest {
  @Test
  fun aliasAndMergeResolveToTheFinalProfile() {
    val index = JavPerformerIndex(
      performers = listOf(
        JavPerformerEntity(key = "alice", name = "Alice"),
        JavPerformerEntity(key = "alice_old", name = "Alice Old", mergedIntoKey = "alice"),
      ),
      aliases = listOf(
        JavPerformerAliasEntity(
          aliasKey = "arisa",
          aliasName = "Arisa",
          performerKey = "alice_old",
        ),
      ),
    )

    assertEquals("alice", index.resolveKey("Arisa"))
    assertEquals("Alice", index.resolve("Arisa").name)
    assertEquals("alice", index.resolveKey("Alice"))
    assertEquals(listOf("alice"), index.active().map { it.key })
  }

  @Test
  fun resolveAllDeduplicatesAliasesOfTheSamePerformer() {
    val index = JavPerformerIndex(
      performers = listOf(JavPerformerEntity(key = "alice", name = "Alice")),
      aliases = listOf(
        JavPerformerAliasEntity(aliasKey = "arisa", aliasName = "Arisa", performerKey = "alice"),
        JavPerformerAliasEntity(aliasKey = "arisu", aliasName = "Arisu", performerKey = "alice"),
      ),
    )

    val resolved = index.resolveAll(listOf("Arisa", "Alice", "Arisu"))

    assertEquals(1, resolved.size)
    assertEquals("alice", resolved.single().key)
    assertEquals("Alice", resolved.single().name)
  }

  @Test
  fun missingAliasTargetFallsBackToTheRawName() {
    val index = JavPerformerIndex(
      performers = emptyList(),
      aliases = listOf(
        JavPerformerAliasEntity(aliasKey = "ghost", aliasName = "Ghost", performerKey = "missing"),
      ),
    )

    assertEquals("ghost", index.resolveKey("Ghost"))
    assertEquals("Ghost", index.resolve("Ghost").name)
  }

  @Test
  fun mergeCycleDoesNotLoopForever() {
    val index = JavPerformerIndex(
      performers = listOf(
        JavPerformerEntity(key = "a", name = "A", mergedIntoKey = "b"),
        JavPerformerEntity(key = "b", name = "B", mergedIntoKey = "a"),
      ),
    )

    assertTrue(index.resolveKey("A") in setOf("a", "b"))
  }
}
