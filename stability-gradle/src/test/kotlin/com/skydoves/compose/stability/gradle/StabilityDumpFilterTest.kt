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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests for the `unstableOnly` baseline filter.
 */
class StabilityDumpFilterTest {

  @Test
  fun testFilter_keepsSkippableComposableWithUnstableParameter() {
    // The regression this filter exists to avoid: the compiler can still mark a composable
    // skippable while a parameter is unstable, and `compareStability` reports it as a new unstable
    // composable. Filtering by skippability alone dropped it from the baseline, so it was reported
    // on every run with no way to accept it.
    val entry = entry(
      "com.example.Skippable",
      skippable = true,
      params = listOf(ParameterInfo("value", "com.example.Mutable", "UNSTABLE")),
    )

    assertTrue(entry.isStabilityIssue(emptyList()))
  }

  @Test
  fun testFilter_keepsSkippableComposableWithRuntimeOrUnknownParameter() {
    val runtime = entry(
      "com.example.Runtime",
      skippable = true,
      params = listOf(ParameterInfo("node", "com.example.Node", "RUNTIME")),
    )
    val unknown = entry(
      "com.example.Unknown",
      skippable = true,
      params = listOf(ParameterInfo("scope", "com.example.Scope", "UNKNOWN")),
    )

    assertTrue(runtime.isStabilityIssue(emptyList()))
    assertTrue(unknown.isStabilityIssue(emptyList()))
  }

  @Test
  fun testFilter_keepsNonSkippableAndNonRestartableComposables() {
    val nonSkippable = entry("com.example.NonSkippable", skippable = false)
    val nonRestartable = entry("com.example.NonRestartable", restartable = false)

    assertTrue(nonSkippable.isStabilityIssue(emptyList()))
    assertTrue(nonRestartable.isStabilityIssue(emptyList()))
  }

  @Test
  fun testFilter_dropsFullyStableComposables() {
    val withStableParams = entry(
      "com.example.Stable",
      params = listOf(ParameterInfo("text", "kotlin.String", "STABLE")),
    )
    val parameterless = entry("com.example.Parameterless")

    assertFalse(withStableParams.isStabilityIssue(emptyList()))
    assertFalse(parameterless.isStabilityIssue(emptyList()))
  }

  @Test
  fun testFilter_dropsComposableRescuedByStabilityConfiguration() {
    val entry = entry(
      "com.example.Configured",
      params = listOf(ParameterInfo("model", "com.example.Model", "UNSTABLE")),
    )

    assertTrue(entry.isStabilityIssue(emptyList()))
    assertFalse(entry.isStabilityIssue(listOf(FqNameMatcher("com.example.Model"))))
  }

  @Test
  fun testFilter_baselineNeverReportsDroppedEntriesAsRegressions() {
    // The property that makes `unstableOnly` usable at all: a baseline filtered by this predicate
    // must not make `stabilityCheck` fail against the very code it was dumped from. Anything the
    // filter drops has to be something `compareStability` would not report under regression
    // filtering — otherwise the build fails permanently and no `stabilityDump` can fix it.
    val all = listOf(
      entry(
        "com.example.Stable",
        params = listOf(ParameterInfo("text", "kotlin.String", "STABLE")),
      ),
      entry("com.example.Parameterless"),
      entry(
        "com.example.SkippableButUnstable",
        skippable = true,
        params = listOf(ParameterInfo("value", "com.example.Mutable", "UNSTABLE")),
      ),
      entry("com.example.NonSkippable", skippable = false),
      entry("com.example.NonRestartable", skippable = false, restartable = false),
    )

    val current = all.associateBy { it.qualifiedName }
    val baseline = all.filter { it.isStabilityIssue(emptyList()) }.associateBy { it.qualifiedName }

    assertEquals(3, baseline.size)

    val differences = compareStability(current, baseline, ignoreNonRegressiveChanges = true)
    assertTrue(
      differences.isEmpty(),
      "an unstableOnly baseline must not report its own code: $differences",
    )
  }

  @Test
  fun testFilter_stillReportsANewlyUnstableComposable() {
    // The other half: reducing the baseline must not cost the gate its teeth. A composable that
    // gains an unstable parameter is absent from the reduced baseline, so it reads as new — and a
    // new composable with an unstable parameter is a regression.
    val baseline = listOf(
      entry(
        "com.example.Stable",
        params = listOf(ParameterInfo("text", "kotlin.String", "STABLE")),
      ),
    ).filter { it.isStabilityIssue(emptyList()) }.associateBy { it.qualifiedName }

    assertTrue(baseline.isEmpty())

    val current = mapOf(
      "com.example.Stable" to entry(
        "com.example.Stable",
        params = listOf(ParameterInfo("text", "com.example.Mutable", "UNSTABLE")),
      ),
    )

    val differences = compareStability(current, baseline, ignoreNonRegressiveChanges = true)

    assertEquals(1, differences.size)
    assertTrue(differences[0] is StabilityDifference.NewFunction)
  }

  @Test
  fun testFilter_dropsComposableTheConfigurationMakesSkippable() {
    // The check sees the raw compiler entry (skippable = false), the dump sees it after the
    // configuration rescued it (skippable = true). Both must agree it is not an issue, or the dump
    // drops it and the check reports it as new.
    val raw = entry(
      "com.example.Rescued",
      skippable = false,
      params = listOf(ParameterInfo("model", "com.example.Model", "UNSTABLE")),
    )

    assertTrue(raw.isStabilityIssue(emptyList()))
    assertFalse(raw.isStabilityIssue(listOf(FqNameMatcher("com.example.Model"))))
  }

  @Test
  fun testFilter_dropsValueReturningComposableWithoutUnstableParameter() {
    // Issue #205: returning a value makes a composable non-restartable and non-skippable no matter
    // how stable its parameters are, so with none unstable it is not a stability issue.
    val borderColor = entry(
      "com.example.borderColor",
      skippable = false,
      restartable = false,
      params = listOf(ParameterInfo("enabled", "kotlin.Boolean", "STABLE")),
      returnType = "androidx.compose.ui.graphics.Color",
    )
    val parameterless = entry(
      "com.example.rememberState",
      skippable = false,
      restartable = false,
      returnType = "com.example.State",
    )
    val configured = entry(
      "com.example.rememberModel",
      skippable = false,
      restartable = false,
      params = listOf(ParameterInfo("model", "com.example.Model", "UNSTABLE")),
      returnType = "com.example.State",
    )

    assertFalse(borderColor.isStabilityIssue(emptyList()))
    assertFalse(parameterless.isStabilityIssue(emptyList()))
    assertFalse(configured.isStabilityIssue(listOf(FqNameMatcher("com.example.Model"))))
  }

  @Test
  fun testFilter_keepsValueReturningComposableWithUnstableParameter() {
    val entry = entry(
      "com.example.rememberModel",
      skippable = false,
      restartable = false,
      params = listOf(ParameterInfo("model", "com.example.Model", "UNSTABLE")),
      returnType = "com.example.State",
    )

    assertTrue(entry.isStabilityIssue(emptyList()))
  }

  @Test
  fun testFilter_treatsBothUnitSpellingsAsUnit() {
    // A Unit composable that is not restartable (inline, @NonRestartableComposable) stays an issue
    // whichever way the parser spelled its return type.
    listOf("kotlin.Unit", "Unit").forEach { returnType ->
      val entry = entry(
        "com.example.NonRestartable",
        skippable = false,
        restartable = false,
        returnType = returnType,
      )
      assertTrue(entry.isStabilityIssue(emptyList()), returnType)
    }
  }

  @Test
  fun testCheck_unstableOnlyBaselineComparesCleanWithoutIgnoreNonRegressiveChanges() {
    // Issue #223: `unstableOnly` alone. The check has to skip what the dump left out, otherwise
    // every stable composable reads as new and re-dumping drops it again.
    val all = listOf(
      entry(
        "com.example.Greeting",
        params = listOf(ParameterInfo("name", "kotlin.String", "STABLE")),
      ),
      entry("com.example.Parameterless"),
      entry(
        "com.example.SkippableButUnstable",
        params = listOf(ParameterInfo("value", "com.example.Mutable", "UNSTABLE")),
      ),
      entry("com.example.NonRestartable", skippable = false, restartable = false),
    )
    val current = all.associateBy { it.qualifiedName }
    val baseline = all.filter { it.isStabilityIssue(emptyList()) }.associateBy { it.qualifiedName }

    assertEquals(2, baseline.size)
    assertEquals(
      emptyList(),
      compareStability(current, baseline, ignoreNonRegressiveChanges = false, unstableOnly = true),
    )
    // Control: without the check-side filter the same baseline fails on the dropped entries.
    assertEquals(
      setOf("com.example.Greeting", "com.example.Parameterless"),
      compareStability(current, baseline, ignoreNonRegressiveChanges = false)
        .map { (it as StabilityDifference.NewFunction).name }
        .toSet(),
    )
  }

  @Test
  fun testCheck_unstableOnlyStillReportsANewlyUnstableComposable() {
    val current = mapOf(
      "com.example.Greeting" to entry(
        "com.example.Greeting",
        params = listOf(ParameterInfo("name", "com.example.Mutable", "UNSTABLE")),
      ),
    )

    listOf(false, true).forEach { ignoreNonRegressiveChanges ->
      val differences = compareStability(
        current,
        reference = emptyMap(),
        ignoreNonRegressiveChanges = ignoreNonRegressiveChanges,
        unstableOnly = true,
      )
      assertEquals(1, differences.size, "ignoreNonRegressiveChanges=$ignoreNonRegressiveChanges")
      assertTrue(differences[0] is StabilityDifference.NewFunction)
    }
  }

  @Test
  fun testCheck_unstableOnlyReportsABaselinedComposableThatBecameStable() {
    // An entry the baseline recorded is still compared, so fixing it is reported as an improvement
    // (and accepted by re-dumping) instead of silently going stale.
    val before = entry(
      "com.example.Card",
      params = listOf(ParameterInfo("user", "com.example.User", "UNSTABLE")),
    )
    val after = before.copy(
      parameters = listOf(ParameterInfo("user", "com.example.User", "STABLE")),
    )

    val differences = compareStability(
      current = mapOf(after.qualifiedName to after),
      reference = mapOf(before.qualifiedName to before),
      unstableOnly = true,
    )

    assertEquals(1, differences.size)
    assertTrue(differences[0] is StabilityDifference.ParameterStabilityChanged)
  }

  @Test
  fun testKeys_overloadsByParameterNamesAndEverythingElseByName() {
    val first =
      entry("com.example.Test", params = listOf(ParameterInfo("a", "kotlin.Int", "STABLE")))
    val second = entry(
      "com.example.Test",
      params = listOf(ParameterInfo("b", "kotlin.String", "STABLE")),
    )
    val single = entry("com.example.Single")

    // Overloaded only on the current side, as when an unstableOnly baseline kept one of them.
    val (current, reference) = keyForComparison(
      current = listOf(first, second, single).map { it.signature() to it },
      reference = listOf(second, single).map { it.signature() to it },
    )

    assertEquals(
      setOf("com.example.Test(a)", "com.example.Test(b)", "com.example.Single"),
      current.keys,
    )
    assertEquals(setOf("com.example.Test(b)", "com.example.Single"), reference.keys)
  }

  @Test
  fun testKeys_overloadsThatDifferOnlyInTypesUseTheSignature() {
    val string = entry(
      "com.example.Text",
      params = listOf(ParameterInfo("text", "kotlin.String", "STABLE")),
    )
    val annotated = entry(
      "com.example.Text",
      params = listOf(ParameterInfo("text", "com.example.AnnotatedString", "STABLE")),
    )

    val (current, _) = keyForComparison(
      current = listOf(string, annotated).map { it.signature() to it },
      reference = emptyList(),
    )

    assertEquals(
      setOf(
        "com.example.Text(text: kotlin.String)",
        "com.example.Text(text: com.example.AnnotatedString)",
      ),
      current.keys,
    )
  }

  @Test
  fun testKeys_overloadsSurviveATypeRenderingChange() {
    // The same overloads compiled with Compose lowering first render Modifier as Modifier?.
    val before = listOf(
      entry("com.example.Row", params = listOf(ParameterInfo("modifier", "Modifier", "STABLE"))),
      entry("com.example.Row", params = listOf(ParameterInfo("text", "kotlin.String", "STABLE"))),
    )
    val after = listOf(
      entry("com.example.Row", params = listOf(ParameterInfo("modifier", "Modifier?", "STABLE"))),
      entry("com.example.Row", params = listOf(ParameterInfo("text", "kotlin.String", "STABLE"))),
    )

    val (current, reference) = keyForComparison(
      current = after.map { it.signature() to it },
      reference = before.map { it.signature() to it },
    )

    assertEquals(emptyList(), compareStability(current, reference))
  }

  private fun entry(
    qualifiedName: String,
    skippable: Boolean = true,
    restartable: Boolean = true,
    params: List<ParameterInfo> = emptyList(),
    returnType: String = "kotlin.Unit",
  ): StabilityEntry = StabilityEntry(
    qualifiedName = qualifiedName,
    simpleName = qualifiedName.substringAfterLast("."),
    visibility = "public",
    parameters = params,
    returnType = returnType,
    skippable = skippable,
    restartable = restartable,
  )
}
