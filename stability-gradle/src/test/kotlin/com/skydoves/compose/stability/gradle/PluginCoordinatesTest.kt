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
package com.skydoves.compose.stability.gradle

import com.skydoves.compose.stability.compiler.PluginInfo
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The coordinates the plugin hands to Gradle must be the ones the modules are published under.
 *
 * Nothing else in the build catches a mismatch: the sample app is excluded from CI assembly, so a
 * plugin requesting an artifact that is never published only fails in a consumer's build.
 */
class PluginCoordinatesTest {

  private val root = File("..").canonicalFile
  private val group = properties("gradle.properties").getProperty("GROUP")
  private val version = properties("gradle.properties").getProperty("VERSION_NAME")

  @Test
  fun compilerPluginArtifactIsThePublishedCompiler() {
    val artifact = PluginInfo.PLUGIN_ARTIFACT
    assertEquals(
      "$group:${artifactId("stability-compiler")}:$version",
      "${artifact.groupId}:${artifact.artifactId}:${artifact.version}",
    )
  }

  @Test
  fun companionLibraryIsThePublishedRuntime() {
    assertEquals(
      listOf("$group:${artifactId("stability-runtime")}:$version"),
      PluginInfo.COMPANION_LIBRARY_COORDINATES,
    )
  }

  private fun artifactId(module: String): String =
    properties("$module/gradle.properties").getProperty("POM_ARTIFACT_ID")

  private fun properties(path: String): Properties =
    Properties().apply { File(root, path).inputStream().use(::load) }
}
