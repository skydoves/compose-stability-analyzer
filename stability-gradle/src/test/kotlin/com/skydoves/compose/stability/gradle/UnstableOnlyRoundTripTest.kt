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

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Runs the registered `stabilityDump` and `stabilityCheck` tasks against the same compiler output,
 * so the registrar wiring and the baseline writer and parser are covered, not just
 * `compareStability`.
 */
class UnstableOnlyRoundTripTest {

  @Test
  fun checkPassesAgainstTheBaselineItWasDumpedFrom() {
    // The configuration from issue #223, without ignoreNonRegressiveChanges.
    val project = project()
    writeCompilerOutput(
      project,
      composable("com.example.Greeting", param("name", "kotlin.String", "STABLE")),
      composable("com.example.Card", param("user", "com.example.User", "UNSTABLE")),
    )

    dump(project)
    assertEquals(
      listOf("com.example.Card("),
      baselineSignatures(project),
      "the baseline should only record the composable with a stability issue",
    )

    check(project)
  }

  @Test
  fun overloadsWithMixedStabilityCompareClean() {
    // The baseline keeps only the unstable overload. Keyed by name, the check compared it with
    // whichever overload came last and reported a parameter count change it could never accept.
    val project = project()
    writeCompilerOutput(
      project,
      composable("com.example.Test", param("user", "com.example.User", "STABLE")),
      composable(
        "com.example.Test",
        param("holder", "com.example.Holder", "UNSTABLE"),
        param("name", "kotlin.String", "STABLE"),
      ),
      composable(
        "com.example.Test",
        param("name", "kotlin.String", "STABLE"),
        param("size", "kotlin.Float", "STABLE"),
      ),
    )

    dump(project)
    assertEquals(listOf("com.example.Test("), baselineSignatures(project))

    check(project)
  }

  @Test
  fun checkComparesEveryOverloadInAFullBaseline() {
    // Keyed by name, only the last overload was ever compared, so a regression in any other one
    // passed the check.
    val project = project(unstableOnly = false)
    writeCompilerOutput(
      project,
      composable("com.example.Test", param("user", "com.example.User", "STABLE")),
      composable("com.example.Test", param("name", "kotlin.String", "STABLE")),
    )
    dump(project)
    check(project)

    writeCompilerOutput(
      project,
      composable("com.example.Test", param("user", "com.example.User", "UNSTABLE")),
      composable("com.example.Test", param("name", "kotlin.String", "STABLE")),
    )

    val failure = assertFailsWith<GradleException> { check(project) }
    assertTrue(
      failure.message!!.contains("com.example.Test(user)"),
      failure.message,
    )
  }

  @Test
  fun aModuleWithoutStabilityIssuesKeepsItsGate() {
    // Nothing to record, but the check must still run: without a baseline file it skips the
    // module as never dumped, and the later regression below would pass unnoticed.
    val project = project(allowMissingBaseline = false)
    writeCompilerOutput(
      project,
      composable("com.example.Greeting", param("name", "kotlin.String", "STABLE")),
    )
    dump(project)
    assertEquals(emptyList(), baselineSignatures(project))
    check(project)

    writeCompilerOutput(
      project,
      composable("com.example.Greeting", param("name", "com.example.Mutable", "UNSTABLE")),
    )

    val failure = assertFailsWith<GradleException> { check(project) }
    assertTrue(failure.message!!.contains("+ com.example.Greeting"), failure.message)
  }

  @Test
  fun valueReturningComposableWithStableParametersStaysOutOfTheBaseline() {
    // The example from issue #205.
    val project = project()
    writeCompilerOutput(
      project,
      composable(
        "com.example.borderColor",
        param("enabled", "kotlin.Boolean", "STABLE"),
        returnType = "androidx.compose.ui.graphics.Color",
      ),
      composable("com.example.Card", param("user", "com.example.User", "UNSTABLE")),
    )

    dump(project)
    assertEquals(listOf("com.example.Card("), baselineSignatures(project))

    check(project)
  }

  @Test
  fun checkStillFailsWhenAStableComposableBecomesUnstable() {
    val project = project()
    writeCompilerOutput(
      project,
      composable("com.example.Greeting", param("name", "kotlin.String", "STABLE")),
      composable("com.example.Card", param("user", "com.example.User", "UNSTABLE")),
    )
    dump(project)

    writeCompilerOutput(
      project,
      composable("com.example.Greeting", param("name", "com.example.Mutable", "UNSTABLE")),
      composable("com.example.Card", param("user", "com.example.User", "UNSTABLE")),
    )

    val failure = assertFailsWith<GradleException> { check(project) }
    assertTrue(failure.message!!.contains("+ com.example.Greeting"), failure.message)
  }

  private fun project(unstableOnly: Boolean = true, allowMissingBaseline: Boolean = true): Project {
    val project = ProjectBuilder.builder().build()
    project.plugins.apply("org.jetbrains.kotlin.jvm")
    project.plugins.apply("com.github.skydoves.compose.stability.analyzer")
    project.extensions.getByType(StabilityAnalyzerExtension::class.java).stabilityValidation.apply {
      this.unstableOnly.set(unstableOnly)
      this.allowMissingBaseline.set(allowMissingBaseline)
    }
    (project as ProjectInternal).evaluate()
    return project
  }

  private fun dump(project: Project) {
    (project.tasks.getByName("stabilityDump") as StabilityDumpTask).dump()
  }

  private fun check(project: Project) {
    (project.tasks.getByName("stabilityCheck") as StabilityCheckTask).check()
  }

  private fun baselineSignatures(project: Project): List<String> =
    project.file("stability/${project.name}.stability").readLines()
      .filter { it.startsWith("public fun ") }
      .map { it.removePrefix("public fun ").substringBefore("(") + "(" }

  private fun writeCompilerOutput(project: Project, vararg composables: String) {
    val file = project.layout.buildDirectory
      .file("stability/compileKotlin/stability-info.json").get().asFile
    file.parentFile.mkdirs()
    file.writeText(
      """
      {
        "composables": [
          ${composables.joinToString(",\n")}
        ]
      }
      """.trimIndent(),
    )
  }

  private fun composable(
    qualifiedName: String,
    vararg params: String,
    returnType: String = "kotlin.Unit",
  ): String {
    // The compiler never gives a value-returning composable a restart group.
    val restartable = returnType == "kotlin.Unit"
    return """
      {
        "qualifiedName": "$qualifiedName",
        "simpleName": "${qualifiedName.substringAfterLast(".")}",
        "visibility": "public",
        "skippable": $restartable,
        "restartable": $restartable,
        "returnType": "$returnType",
        "parameters": [${params.joinToString(",")}]
      }
    """.trimIndent()
  }

  private fun param(name: String, type: String, stability: String): String =
    """{ "name": "$name", "type": "$type", "stability": "$stability", "reason": "test" }"""
}
