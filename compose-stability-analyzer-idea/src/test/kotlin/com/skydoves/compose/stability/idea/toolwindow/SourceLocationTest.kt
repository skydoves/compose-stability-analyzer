/*
 * Designed and developed by 2025 skydoves (Jaewoong Eum)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.skydoves.compose.stability.idea.toolwindow

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The Stability Explorer places a composable by the FQ name the compiler records. For anything but
 * a top-level declaration that name also carries the enclosing class or function, so the file and
 * package have to come from the declaration itself (issue #67).
 */
class SourceLocationTest : BasePlatformTestCase() {

  override fun setUp() {
    super.setUp()
    myFixture.addFileToProject(
      "ru/example/SingleActivity.kt",
      """
      package ru.example

      class SingleActivity {
        fun AppContent() {}

        val memberContent: Int
          get() = 0
      }

      object Screens {
        fun Home() {}
      }

      val topLevelContent: Int
        get() = 0

      fun TopLevel() {}

      fun Host() {
        fun LocalContent() {}
      }

      fun Card(a: Int) {}

      fun Card(a: String) {
        fun Body() {}
      }

      fun Screen() {
        fun Helper() {
          fun Row() {}
        }
        fun Row() {}
      }

      val content: Int
        get() {
          fun Inner() {}
          return 0
        }
      """.trimIndent(),
    )
  }

  fun testTopLevelFunction() = assertLocation("ru.example.TopLevel", "TopLevel", line = 17)

  fun testTopLevelProperty() =
    assertLocation("ru.example.topLevelContent", "topLevelContent", line = 14)

  fun testClassMemberFunction() =
    assertLocation("ru.example.SingleActivity.AppContent", "AppContent", line = 4)

  fun testClassMemberProperty() =
    assertLocation("ru.example.SingleActivity.memberContent", "memberContent", line = 6)

  fun testObjectMemberFunction() = assertLocation("ru.example.Screens.Home", "Home", line = 11)

  fun testLocalFunction() =
    assertLocation("ru.example.Host.LocalContent", "LocalContent", line = 20)

  fun testLocalFunctionInAnOverloadedHost() =
    assertLocation("ru.example.Card.Body", "Body", line = 26)

  fun testLocalFunctionSkipsNestedScopes() =
    assertLocation("ru.example.Screen.Row", "Row", line = 33)

  fun testLocalFunctionOfALocalFunction() =
    assertLocation("ru.example.Screen.Helper.Row", "Row", line = 31)

  fun testLocalFunctionInAGetter() =
    assertLocation("ru.example.<get-content>.Inner", "Inner", line = 38)

  fun testUnknownDeclaration() {
    assertNull(findSourceLocation(project, "ru.example.SingleActivity.Missing", "Missing"))
  }

  private fun assertLocation(qualifiedName: String, simpleName: String, line: Int) {
    val location = findSourceLocation(project, qualifiedName, simpleName)
    assertNotNull("no declaration found for $qualifiedName", location)
    assertEquals("SingleActivity.kt", location!!.fileName)
    assertEquals("ru.example", location.packageName)
    assertEquals(line, location.line)
  }
}
