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
plugins {
  id("compose-stability.conventions")
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.library)
  alias(libs.plugins.nexus.plugin)
}

kotlin {
  jvm()
  androidTarget {
    publishLibraryVariants("release")
  }

  iosX64()
  iosArm64()
  iosSimulatorArm64()

  // No macosX64: Kotlin 2.5.0 removed it (https://kotl.in/native-targets-tiers), so the build
  // fails if it is declared. A consumer must use this library's Kotlin version, so none can
  // target it either.
  macosArm64()

  linuxX64()
  linuxArm64()

  mingwX64()

  js {
    browser()
    nodejs()
  }

  wasmJs {
    browser()
  }

  // Every target belongs to a family that owns the platform-specific bits (tracker cache,
  // monotonic clock, logger, state-write capture). Adding a target means joining a family, so
  // it inherits working actuals instead of silently missing the `@TraceRecomposition` entry
  // point the compiler plugin looks up.
  @Suppress("OPT_IN_USAGE")
  applyHierarchyTemplate {
    common {
      group("jvmCommon") {
        withAndroidTarget()
        withJvm()
      }
      group("nonJvm") {
        group("web") {
          withJs()
          withWasmJs()
        }
        group("native") {
          group("apple") {
            group("ios") {
              withIosX64()
              withIosArm64()
              withIosSimulatorArm64()
            }
            group("macos") {
              withMacosArm64()
            }
          }

          group("linux") {
            withLinuxX64()
            withLinuxArm64()
          }

          group("mingw") {
            withMingwX64()
          }
        }
      }
    }
  }

  sourceSets {
    commonTest.dependencies {
      implementation(kotlin("test"))
    }

    // Compose Snapshot API for state-write-site capture (Recomposition Blame). compileOnly: the
    // consuming app already provides compose-runtime at runtime, so no transitive dependency is
    // added; other KMP targets stay Compose-free via no-op actuals. Uses the (versioned) Compose
    // Multiplatform runtime to avoid a BOM platform() dependency; the Snapshot API lives in the
    // same `androidx.compose.runtime` package either way.
    androidMain.dependencies {
      compileOnly(libs.jetbrains.compose.runtime)
    }
    jvmMain.dependencies {
      compileOnly(libs.jetbrains.compose.runtime)
    }
  }

  explicitApi()
}

dependencies {
  lintPublish(project(":stability-lint")) {
    isTransitive = false
  }
}

android {
  namespace = "com.skydoves.compose.stability.runtime"
  compileSdk = 36

  defaultConfig {
    minSdk = 21
    consumerProguardFiles("consumer-rules.pro")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}
