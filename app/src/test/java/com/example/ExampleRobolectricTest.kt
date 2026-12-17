package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("PixGram", appName)
  }

  @Test
  fun `list files recursively`() {
    val root = java.io.File("/").absoluteFile
    println("RECURSIVE_FILE_LIST_START")
    try {
      // Find files containing PixGram or .png in the entire container up to 3 levels deep
      findFile(root, 0)
    } catch (e: Exception) {
      e.printStackTrace()
    }
    println("RECURSIVE_FILE_LIST_END")
  }

  private fun findFile(file: java.io.File, depth: Int) {
    if (depth > 4) return
    val list = file.listFiles() ?: return
    for (f in list) {
      if (f.name.contains("PixGram", ignoreCase = true) || f.name.endsWith(".png")) {
        println("FOUND IMAGE AT: ${f.absolutePath} (size: ${f.length()})")
      }
      if (f.isDirectory) {
        findFile(f, depth + 1)
      }
    }
  }
}
