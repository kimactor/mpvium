package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.entities.JavFileEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class JavLibraryPruneTest {
  private fun file(path: String) =
    JavFileEntity(
      path = path,
      code = "TEST-001",
      kind = "JAV",
      confidence = 1f,
      displayName = "TEST-001.mp4",
      size = 1L,
      mtimeMs = 1L,
    )

  @Test
  fun missingLocalFile_isPruned() {
    assertTrue(file("/storage/emulated/0/Movies/FUN/TEST-001.mp4").isMissingLocalSource())
  }

  @Test
  fun existingLocalFile_isKept() {
    // Android source paths start with "/"; Windows temp paths do not.
    Assume.assumeTrue(File.separatorChar == '/')
    val temp = File.createTempFile("jav-prune", ".mp4")
    try {
      assertFalse(file(temp.absolutePath).isMissingLocalSource())
    } finally {
      temp.delete()
    }
  }

  @Test
  fun networkAndContentPaths_areSkipped() {
    assertFalse(file("smb://nas/Movies/TEST-001.mp4").isMissingLocalSource())
    assertFalse(file("http://example.com/TEST-001.mp4").isMissingLocalSource())
    assertFalse(file("content://media/external/video/media/42").isMissingLocalSource())
  }
}
