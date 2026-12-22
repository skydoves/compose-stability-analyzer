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
  // Built with Kotlin 2.5.0 to match the main project. The K2 Analysis API helpers take
  // KaSession as an extension receiver; the context(KaSession) receivers they used before were
  // removed in Kotlin 2.3.20. This module is built separately from the main project.
  kotlin("jvm") version "2.5.0"
  id("org.jetbrains.intellij.platform") version "2.10.1"
  id("com.diffplug.spotless") version "6.21.0"
}

kotlin {
  explicitApi()
}

group = "com.github.skydoves"
version = "0.16.0"

repositories {
  mavenLocal()
  mavenCentral()

  intellijPlatform {
    defaultRepositories()
  }
}

dependencies {
  implementation("com.github.skydoves:compose-stability-runtime-jvm:0.16.0")

  intellijPlatform {
    intellijIdeaCommunity("2025.2")
    bundledPlugin("org.jetbrains.kotlin")
    testFramework(org.jetbrains.intellij.platform.gradle.TestFrameworkType.Platform)
    pluginVerifier()
  }

  testImplementation(kotlin("test"))
  testImplementation(kotlin("test-junit"))
}

intellijPlatform {
  buildSearchableOptions = false
  instrumentCode = true

  pluginConfiguration {
    ideaVersion {
      sinceBuild = "242"
      // No upper bound. The plugin reads the (experimental) Kotlin Analysis API defensively: every
      // K2 call is guarded and falls back to PSI on any linkage error (see StabilityAnalyzerK2),
      // and version-specific symbols are accessed reflectively, so it keeps working on newer IDEs.
      // A fixed until-build only lags each IDE release and blocks installs on otherwise-working
      // versions (e.g. 2026.2 was excluded by the previous "261.*", issue #191).
      untilBuild = provider { null }
    }

    description = """
            Developer: skydoves (Jaewoong Eum)<br/>
            Provides real-time stability analysis for Jetpack Compose functions directly in the IDE.
            <br/><br/>
            <b>Features:</b>
            <ul>
                <li>Hover Tooltips: See detailed stability information</li>
                <li>Gutter Icons: Visual indicators for skippable composables</li>
                <li>Inline Hints: Parameter-level stability annotations</li>
                <li>Code Highlighting: Unstable parameters highlighted</li>
            </ul>
        """.trimIndent()
    changeNotes = """
            <b>0.16.0</b>
            <ul>
                <li><b>No more "'psi.File' is requested on EDT" errors on 2026.3</b> - "Analyze Compose Stability" now updates its menu entry in the background.</li>
                <li><b>The Stability Explorer places composables declared inside classes, objects and functions correctly</b> - they no longer appear under a package named after their class, and member properties and local composables are no longer listed as Unknown.kt.</li>
                <li><b>Updated to Kotlin 2.5.0.</b></li>
            </ul>
            <b>0.15.0</b>
            <ul>
                <li><b>The plugin loads again on 2024.2, 2024.3 and 2025.1</b> - 0.14.0 bound directly to a KaSession.withNullability overload those IDEs do not bundle, so it failed to load. It is now resolved reflectively, and the build gained a gate that fails on new binary compatibility problems.</li>
                <li><b>Stability inference matches the Compose compiler, rule by rule</b> - a delegated var no longer makes a class unstable, @StabilityInferred is decoded as a bitmask rather than a boolean, object declarations are stable, vararg parameters are scored by their element type, and @StableMarker is resolved by walking supertypes.</li>
            </ul>
            <b>0.14.0</b>
            <ul>
                <li><b>Gutter icons and stabilityDump now agree on skippability</b> - the IDE already modelled Compose's strong skipping, which is on by default in the compiler, but the report side did not. Measured against the Compose compiler's own metrics, 38% of composables carried the wrong skippable verdict in the generated .stability file. Fixed in library 0.14.0.</li>
                <li><b>Restartability matches the compiler</b> - open members of non-final classes (including interface methods with a body), abstract declarations and local composables now show as non-restartable, and @ReadOnlyComposable no longer does: a Unit-returning read-only composable really is restartable.</li>
                <li><b>Heatmap durations no longer read as 0.00ms</b> on devices whose locale uses a comma decimal separator (de, fr, pt-BR, ru, tr, id). The Stability Doctor's measured waste was affected too.</li>
                <li><b>Generic type arguments are honoured</b> - Pair&lt;String, MutableUser&gt; and immutable collections with an unstable element type are no longer reported stable.</li>
                <li><b>Updated to Kotlin 2.4.20.</b></li>
            </ul>
            <b>0.13.0</b>
            <ul>
                <li><b>Editor verdicts and stabilityDump now agree on same-module types</b> - the compiler plugin used to mark a module's own types unstable whenever a sibling Gradle module's group happened to be a package prefix, and it honoured @StabilityInferred on source classes, where the annotation is only present depending on compiler-plugin ordering. Both are fixed in library 0.13.0, so gutter icons, tooltips and the Stability Explorer no longer disagree with the generated .stability report.</li>
                <li><b>Updated to Kotlin 2.4.10.</b> Stability inference is unchanged - the Compose compiler fix in 2.4.10 affects per-call-site argument metadata, not the declared-type inference this plugin shows.</li>
            </ul>
            <b>0.12.0</b>
            <ul>
                <li><b>Kotlin Multiplatform recomposition data</b> - @TraceRecomposition was a silent no-op outside Android and JVM, so the Heatmap, Reality Check and Doctor received nothing from iOS, macOS, Linux, Windows, JS and Wasm targets. Those targets now log recompositions with real durations (library 0.12.0).</li>
            </ul>
            <b>0.11.1</b>
            <ul>
                <li><b>Fixed: Compatibility with newer IDEs</b> - removed the until-build upper bound so the plugin installs on IntelliJ IDEA / Android Studio 2026.2 and later, and K2 Analysis API access falls back to PSI on any linkage error.</li>
            </ul>
            <b>0.11.0</b>
            <ul>
                <li><b>Fixed: Non-restartable composables</b> - @NonRestartableComposable, @ReadOnlyComposable, @ExplicitGroupsComposable, inline, and non-Unit-returning composables now show as not skippable/restartable in gutter icons, tooltips, the Stability Explorer, and Doctor, matching the compiler.</li>
                <li><b>Fixed: Computed getter-only properties</b> - a property with no backing field no longer makes its class unstable, keeping IDE inference in sync with the compiler.</li>
                <li><b>Fixed: Vararg parameters</b> - a vararg composable parameter is treated as an array instead of its element type.</li>
            </ul>
            <b>0.10.0</b>
            <ul>
                <li><b>New: Stability Doctor</b> - A ranked, quantified "what to fix first" list combining the static stability verdict, cascade blast radius, and measured runtime waste into prioritized prescriptions with one-click fixes (var &rarr; val, @Immutable/@Stable, stability-config entry, and guarded remember(...) hoisting for silent-waste parameters). Works without a device (ESTIMATED scores) and upgrades to MEASURED during a heatmap session. New Doctor tool-window tab and Code &rarr; Run Stability Doctor action.</li>
                <li><b>Trace-All support</b> - With the Gradle plugin's new traceAll mode (0.10.0), the Heatmap, Reality Check, and Doctor receive module-wide runtime data without manual @TraceRecomposition annotations; runtime data is matched by fully qualified name, so same-named composables across packages resolve precisely.</li>
                <li><b>Fixed: Android Studio freeze when starting the heatmap on large projects</b> - lookups now use stub indexes and the inlay refresh runs its analysis on a background thread.</li>
            </ul>
            <b>0.9.0</b>
            <ul>
                <li><b>Updated to Kotlin 2.4.0.</b></li>
                <li><b>New UNKNOWN stability</b> - interfaces and non-final (open/abstract) classes, including <code>Any?</code>, now report as Unknown instead of Runtime/Unstable, matching the Compose 2.4.0 compiler. Shown in gutter icons, tooltips, inline hints, and the Reality Check (skippability is unchanged).</li>
            </ul>
            <b>0.8.0</b>
            <ul>
                <li><b>New: Stability Reality Check</b> - Reconciles the compiler's static stability prediction with live runtime recomposition data and grades each parameter as confirmed / false alarm / silent waste / justified. Shown in editor inlays, hover tooltips (predicted vs. actual), and a new Reality tool-window tab with a wasted-recomposition tally.</li>
                <li><b>New: Recomposition Blame</b> - Right-click any @Composable and choose "Blame this Recomposition" to trace upstream callers and where each argument originates (new Blame tool-window tab). Internal-state write-sites appear inline as &larr; method (File.kt:line).</li>
            </ul>
            <b>0.7.0</b>
            <ul>
                <li><b>New: Recomposition Cascade Visualizer</b> - Right-click any @Composable function to trace downstream composables affected by recomposition. Shows a tree view with stability status, summary statistics, cycle detection, and source navigation.</li>
                <li><b>New: Live Recomposition Heatmap</b> - Real-time recomposition counts from a connected device overlaid directly above composable functions in the editor. Color-coded by severity (green/yellow/red). Click any count to view detailed event logs with parameter change history.</li>
                <li><b>New: Heatmap tab</b> in tool window - Shows recomposition event logs with parameter changes when clicking heatmap counts</li>
                <li><b>New: Cascade tab</b> in tool window - Dedicated panel for cascade analysis results</li>
                <li>Start/Stop Heatmap button moved to tool window title bar for easy access across all tabs</li>
                <li>Extended IDE compatibility to build 261 (IntelliJ IDEA 2026.1)</li>
                <li>Heatmap enabled by default in plugin settings</li>
            </ul>
            <b>0.6.7</b>
            <ul>
                <li><b>Android variant-specific stability tasks</b> (Issue #85) - Per-variant tasks like debugStabilityDump and releaseStabilityCheck</li>
                <li><b>Non-regressive change filtering</b> (Issue #82) - New ignoreNonRegressiveChanges and allowMissingBaseline options</li>
                <li><b>Stability config wildcard support</b> (Issue #108) - Support for * and ** wildcards matching the official Compose compiler format</li>
                <li><b>Fixed @StabilityInferred in Gradle plugin</b> (Issue #102) - Cross-module classes now correctly treated as stable</li>
                <li><b>Fixed @NonRestartableComposable/@NonSkippableComposable analysis</b> (Issue #103) - Now excluded from stability analysis</li>
                <li><b>Improved typealias handling</b> (Issue #16) - Typealias to function types now correctly recognized as stable</li>
            </ul>
            <b>0.6.2</b>
            <ul>
                <li><b>Fixed property source file location and navigation in tool window</b> (Issue #67) - Properties now show correct file name and double-click navigation works</li>
                <li><b>Improved ignored type pattern handling in tool window</b> (Issue #74) - Ignored parameters display as stable and composable skippability is recalculated accordingly</li>
            </ul>
            <b>0.6.1</b>
            <ul>
                <li><b>Added Settings icon in tool window toolbar</b> - Quick access to plugin settings via gear icon</li>
                <li><b>Fixed tool window ignore pattern filtering</b> (Issue #74) - Tool window now respects ignored type patterns</li>
                <li><b>Fixed WASM build failures</b> (Issue #70) - Excluded WASM infrastructure tasks from dependency matching</li>
                <li><b>Fixed property name display</b> (Issue #67) - Properties no longer show as <get-propertyName></li>
                <li>Updated tool window icon to monochrome style for better UI consistency</li>
                <li>Updated dependencies: Lint API, Nexus Plugin, AGP, Compose BOM, JetBrains Compose</li>
            </ul>
            <b>0.5.2</b>
            <ul>
                <li><b>CRITICAL FIX: Resolved APK size bloat in release builds</b> (Issue #39)</li>
                <li>ProGuard rules optimized - only keeps classes actually used by compiler-injected code</li>
                <li>Dramatically reduced release APK size when using the plugin</li>
            </ul>
            <b>0.5.1</b>
            <ul>
                <li><b>Added wasmJs target support</b> - Runtime module now supports WebAssembly JavaScript for Compose Multiplatform web apps (Issue #32)</li>
                <li><b>Fixed sealed class stability inheritance</b> - Sealed classes with @Immutable/@Stable annotations now properly propagate stability to subclasses (Issue #31)</li>
                <li>Abstract classes with stability annotations are now correctly analyzed</li>
                <li>Both IDE plugin and compiler plugin handle sealed class hierarchies consistently</li>
            </ul>
            <b>0.5.0</b>
            <ul>
                <li><b>Breaking: Minimum IDE version updated to 2024.2+ (build 242+)</b></li>
                <li><b>New Compose Stability Tool Window</b> - View all composables in your project at a glance (Issue #14)</li>
                <li>Tree view grouped by module → package → file with color-coded stability indicators</li>
                <li>Details pane with parameter stability, double-click navigation to source</li>
                <li>Filter buttons for All/Skippable/Unskippable composables</li>
                <li>Performance optimization - Tool window reads pre-computed JSON files instead of re-analyzing</li>
                <li>Fixed PluginException in IntelliJ IDEA 2025.2.4 (Issue #33)</li>
                <li>Fixed typealias detection for Composable function types (Issue #16)</li>
                <li>New setting: "Show in test source sets" for gutter icons (Issue #21)</li>
                <li>Improved cross-module stability detection with @StabilityInferred annotation (Issue #18)</li>
                <li>Extended compatibility to IntelliJ IDEA 2025.3 (build 253)</li>
            </ul>
            <b>0.4.0</b>
            <ul>
                <li>Added ProGuard consumer rules for automatic R8/ProGuard compatibility</li>
                <li>Enhanced @TraceRecomposition visualization with better gutter icons</li>
                <li>Added comprehensive compiler-tests module with FIR/IR dump testing</li>
                <li>Improved stability analysis for complex generic types</li>
                <li>Added support for Gradle plugin's includeTests and ignoredProjects configurations</li>
                <li>Fixed stability inference for nested data classes</li>
            </ul>
            <b>0.3.0</b>
            <ul>
                <li>Added @IgnoreStabilityReport annotation to exclude composables from reports</li>
                <li>Enhanced compiler plugin with better error messages and diagnostics</li>
                <li>Added runtime and Gradle module unit tests for improved reliability</li>
                <li>Improved RecompositionTracker performance and memory efficiency</li>
                <li>Fixed analysis of @Composable functions with default parameters</li>
                <li>Enhanced IDE quick fixes for adding @TraceRecomposition annotation</li>
            </ul>
            <b>0.2.3</b>
            <ul>
                <li>Version bump</li>
                <li>Fixed compiler test compatibility issues</li>
                <li>Code formatting improvements</li>
            </ul>
            <b>0.2.2</b>
            <ul>
                <li>Unified maven publishing configuration</li>
                <li>Updated build configuration to match landscapist project structure</li>
            </ul>
            <b>0.2.1</b>
            <ul>
                <li>Fixed K2 API compatibility for Android Studio AI-243 and older IDE versions</li>
                <li>Improved graceful fallback to PSI analyzer when K2 is unavailable</li>
            </ul>
            <b>0.2.0</b>
            <ul>
                <li>Added K2 Analysis API support for 2-3x faster and more accurate stability analysis</li>
                <li>Enhanced @Preview detection to support meta-annotations (custom preview annotations)</li>
                <li>Improved type parameter and superclass stability analysis</li>
                <li>Fixed @Composable function type detection for all lambda variations</li>
                <li>Added support for IntelliJ 2025.2</li>
            </ul>
            <b>0.1.0</b>
            <ul>
                <li>Initial release</li>
                <li>Hover documentation for composable functions</li>
                <li>Gutter icons for stability status</li>
                <li>Inline hints for unstable parameters</li>
                <li>Code annotations and highlighting</li>
                <li>Fixed nullable type stability analysis</li>
                <li>Fixed interface type detection</li>
            </ul>
        """.trimIndent()

  }

  pluginVerification {
    ides {
      recommended()
    }
    // COMPATIBILITY_PROBLEMS is deliberately absent: older supported IDEs report a handful of
    // reviewed, accepted problems (see checkNoNewCompatibilityProblems, which fails on anything
    // outside that allowlist). Enabling it here would fail on those too, and the verifier's own
    // ignored-problems file cannot express them because its grammar rejects a description
    // containing a colon, which every method signature has.
    failureLevel = listOf(
      org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask.FailureLevel.INVALID_PLUGIN,
      org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask.FailureLevel.NOT_DYNAMIC,
    )
  }
}

tasks {
  /**
   * Fails on any compatibility problem the Plugin Verifier reports that is not in the allowlist.
   *
   * 0.14.0 shipped a real one: a direct call to `KaSession.withNullability(KaType, Boolean)`, an
   * overload absent from the Kotlin plugin bundled with IDEs 242, 243 and 251. The verifier caught
   * it, but `failureLevel` excluded COMPATIBILITY_PROBLEMS wholesale, so CI stayed green and the
   * problem only surfaced on the Marketplace. Every K2 symbol that legitimately varies across the
   * supported range is accessed reflectively instead, so the allowlist should shrink, never grow.
   *
   * Problems are matched as whole entries rather than by extracting a symbol from a known phrasing:
   * the verifier emits several categories ("unresolved method", "attempt to invoke an abstract
   * method", "illegal access", ...) and keying off one of them would let the others through
   * silently. The entry count is cross-checked against the verdict line so a parsing drift fails
   * loudly instead of quietly passing.
   */
  val checkNoNewCompatibilityProblems by registering {
    val reports = layout.buildDirectory.dir("reports/pluginVerifier")
    inputs.dir(reports).optional(true)
    doLast {
      val acceptedProblems = listOf(
        // Falls back to the PSI analyzer on a linkage error.
        "KaSessionProvider.handleAnalysisException",
        "KaReceiverParameterSymbol.getReturnType",
        // Settings UI helper added after 2024.2; only reached when a user opens the settings panel.
        "Row.textFieldWithBrowseButton",
      )
      val failures = mutableListOf<String>()

      reports.get().asFile.walkTopDown()
        .filter { it.name == "verification-verdict.txt" }
        .forEach { verdict ->
          val ide = verdict.toPath().toString()
            .substringAfter("pluginVerifier/").substringBefore("/")
          val reported = Regex("""(\d+) compatibility problems?""")
            .find(verdict.readText())?.groupValues?.get(1)?.toInt() ?: 0

          val problemsFile = verdict.resolveSibling("compatibility-problems.txt")
          // A problem starts at column 0; indented lines and the "The method might have been
          // declared ..." tail belong to the entry above it.
          val entries = problemsFile.takeIf { it.exists() }?.readLines().orEmpty()
            .filter { it.isNotBlank() && !it.startsWith(" ") }
            .filterNot { it.startsWith("The method might have been declared") }

          if (entries.size != reported) {
            failures += "$ide: parsed ${entries.size} problems but the verdict reports $reported; " +
              "the report format changed and this check can no longer be trusted"
          }
          entries.filterNot { entry -> acceptedProblems.any { entry.contains(it) } }
            .forEach { failures += "$ide: ${it.take(200)}" }
        }

      if (failures.isNotEmpty()) {
        error(
          "New binary incompatibilities reported by the Plugin Verifier:\n" +
            failures.joinToString("\n") { "  $it" } +
            "\n\nAccess the symbol reflectively (see withoutNullabilityReflective) or, if the " +
            "problem is genuinely acceptable, add it to acceptedProblems with a justification.",
        )
      }
    }
  }

  named("verifyPlugin") { finalizedBy(checkNoNewCompatibilityProblems) }

  withType<JavaCompile> {
    sourceCompatibility = "17"
    targetCompatibility = "17"
  }

  withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions {
      jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
      freeCompilerArgs.addAll(
        listOf(
          "-opt-in=org.jetbrains.kotlin.analysis.api.KaExperimentalApi",
          "-opt-in=org.jetbrains.kotlin.analysis.api.KaImplementationDetail",
        ),
      )
    }
  }
}

java {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
}
