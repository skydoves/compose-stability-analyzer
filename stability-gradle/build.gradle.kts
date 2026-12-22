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
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("compose-stability.conventions")
    alias(libs.plugins.devkit.functional.test.publishing)
    alias(libs.plugins.devkit.gradle.plugin)
    `kotlin-dsl`
    alias(libs.plugins.nexus.plugin)
}

group = project.property("GROUP") as String
version = project.property("VERSION_NAME") as String

kotlin {
  explicitApi()
  // Compiled by Kotlin 2.4.20, not the 2.5.0 the rest of the build uses. 2.5.0 dropped language
  // version 2.0, and the 2.2 metadata it writes cannot be read by the Kotlin 2.0.21 that Gradle
  // 8.14 embeds, so a buildSrc or build-logic plugin referencing these types would stop compiling
  // there. 2.4.20 still targets 2.0 and reads the 2.5.0 Kotlin Gradle Plugin API it compiles
  // against. Remove once Gradle 9 is the minimum.
  @OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalBuildToolsApi::class)
  compilerVersion.set(libs.versions.kotlinGradlePluginCompiler)
}

pluginDevKit {
  // Coordinates, not project(":..."): DevKit names a project dependency after the Gradle project
  // (stability-compiler), but the modules publish under their POM_ARTIFACT_ID
  // (compose-stability-compiler), so consumers could not resolve what the plugin requested. The
  // project overload of companionLibrary also wires :stability-runtime:installForFunctionalTest,
  // which does not exist. PluginCoordinatesTest keeps these in sync with gradle.properties.
  compilerPlugin("$group:compose-stability-compiler:$version")
  companionLibrary("$group:compose-stability-runtime:$version")
  pluginPackage = "com.skydoves.compose.stability.compiler"
}

dependencies {
  compileOnly(kotlin("gradle-plugin", version = libs.versions.kotlin.get()))
  compileOnly(libs.android.gradleApi)

  // KGP is compileOnly above, but the cache-key guard in StabilityOutputDirCacheKeyTest needs it at
  // test runtime: it uses KGP's own CompilerPluginConfig to decide what becomes a task input,
  // rather than reimplementing that rule and risking the two drifting apart (issue #212).
  testImplementation(kotlin("gradle-plugin", version = libs.versions.kotlin.get()))
  // ProjectBuilder, for the guard that resolving stability task dependencies does not realize
  // unrelated tasks (issue #217). In-process, so it needs no network and no fixture build.
  testImplementation(gradleTestKit())
  testImplementation(kotlin("test"))
  testImplementation(kotlin("test-junit"))
}

tasks.withType<KotlinCompile> {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_0)
    languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_0)
  }
}

gradlePlugin {
  plugins {
    create("stabilityAnalyzer") {
      id = "com.github.skydoves.compose.stability.analyzer"
      displayName = "Compose Stability Analyzer"
      description = "Analyzes stability of Compose functions during compilation"
      implementationClass = "com.skydoves.compose.stability.gradle.StabilityAnalyzerGradlePlugin"
    }
  }
}

java {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
}
