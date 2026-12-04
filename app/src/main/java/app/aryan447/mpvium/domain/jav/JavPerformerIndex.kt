package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.entities.JavPerformerAliasEntity
import app.aryan447.mpvium.database.entities.JavPerformerEntity
import java.util.Locale

/** A performer reference that is safe to navigate to and display. */
data class JavPerformerDisplay(
  val key: String,
  val name: String,
)

/**
 * Resolves the names found in scraped metadata to one performer profile.
 *
 * Resolution has two steps: an alias row maps a normalized name to a profile,
 * then `mergedIntoKey` links a profile that was merged into another one. Both
 * steps are bounded so a bad alias or merge can never loop forever.
 */
class JavPerformerIndex(
  performers: List<JavPerformerEntity> = emptyList(),
  aliases: List<JavPerformerAliasEntity> = emptyList(),
) {
  private val byKey = performers.associateBy { it.key }
  private val aliasTargets = aliases.associate { it.aliasKey to it.performerKey }
  private val aliasesByPerformer = aliases.groupBy { it.performerKey }

  fun resolveKey(rawName: String): String {
    var key = keyOf(rawName)
    var hops = 0
    while (hops < MAX_HOPS) {
      val aliasTarget = aliasTargets[key]?.takeIf { byKey.containsKey(it) }
      val next = aliasTarget ?: byKey[key]?.mergedIntoKey
      if (next.isNullOrBlank() || next == key) break
      key = next
      hops++
    }
    return key
  }

  fun resolve(rawName: String): JavPerformerDisplay {
    val trimmed = rawName.trim()
    val key = resolveKey(trimmed)
    val profileName = byKey[key]?.let { displayName(key) }
    return JavPerformerDisplay(key, profileName?.takeIf { it.isNotBlank() } ?: trimmed)
  }

  fun resolveAll(names: List<String>): List<JavPerformerDisplay> =
    names
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .map(::resolve)
      .distinctBy { it.key }
      .sortedBy { it.name.lowercase(Locale.ROOT) }

  fun displayName(key: String): String {
    var current = key
    var hops = 0
    while (hops < MAX_HOPS) {
      val performer = byKey[current] ?: break
      val next = performer.mergedIntoKey
      if (next.isNullOrBlank() || next == current) {
        return performer.name.ifBlank { current }
      }
      current = next
      hops++
    }
    return byKey[key]?.name?.takeIf { it.isNotBlank() } ?: key
  }

  fun active(): List<JavPerformerEntity> =
    byKey.values
      .filter { it.mergedIntoKey.isNullOrBlank() }
      .sortedBy { it.name.lowercase(Locale.ROOT) }

  fun mergedInto(key: String): List<JavPerformerEntity> =
    byKey.values
      .filter { it.mergedIntoKey == key }
      .sortedBy { it.name.lowercase(Locale.ROOT) }

  fun aliasesFor(key: String): List<JavPerformerAliasEntity> =
    aliasesByPerformer[key].orEmpty().sortedBy { it.aliasName.lowercase(Locale.ROOT) }

  fun aliasNamesFor(key: String): List<String> = aliasesFor(key).map { it.aliasName }

  companion object {
    private const val MAX_HOPS = 8

    fun keyOf(name: String): String = name.trim().lowercase(Locale.ROOT)
  }
}
