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

import org.gradle.api.internal.project.ProjectInternal
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The analyzer must run before the Compose compiler on every Kotlin compilation, including test
 * compilations, or it reads IR that Compose has already lowered.
 */
class PluginOrderTest {

  @Test
  fun everyKotlinCompilationRunsTheAnalyzerBeforeCompose() {
    val project = ProjectBuilder.builder().build()
    project.plugins.apply("org.jetbrains.kotlin.jvm")
    project.plugins.apply("com.github.skydoves.compose.stability.analyzer")
    (project as ProjectInternal).evaluate()

    val compilations = project.tasks.withType(KotlinCompilationTask::class.java).toList()
    assertEquals(
      setOf("compileKotlin", "compileTestKotlin"),
      compilations.map { it.name }.toSet(),
    )
    compilations.forEach { task ->
      assertEquals(
        listOf(
          "-Xcompiler-plugin-order=com.skydoves.compose.stability.compiler>" +
            "androidx.compose.compiler.plugins.kotlin",
        ),
        task.compilerOptions.freeCompilerArgs.get().filter {
          it.startsWith("-Xcompiler-plugin-order")
        },
        task.name,
      )
    }
  }
}
