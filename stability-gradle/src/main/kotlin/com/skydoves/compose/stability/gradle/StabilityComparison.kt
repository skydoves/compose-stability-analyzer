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

/**
 * Keys both sides for [compareStability]. A composable is keyed by its qualified name. When that
 * name is overloaded on either side, its entries are keyed by name and parameter names instead,
 * and only overloads that differ in parameter types alone fall back to the full signature.
 *
 * Keyed by name alone, overloads overwrote each other: only the last one was ever compared, and an
 * `unstableOnly` baseline that kept a different overload than the last could not compare clean
 * against its own code. Parameter names come before types because rendered types are not stable
 * across toolchains (the plugin order alone rewrites `Modifier` as `Modifier?`), and a type change
 * would otherwise read as one overload removed and another added.
 */
internal fun keyForComparison(
  current: List<Pair<String, StabilityEntry>>,
  reference: List<Pair<String, StabilityEntry>>,
): Pair<Map<String, StabilityEntry>, Map<String, StabilityEntry>> {
  val overloaded = current.duplicateKeys { it.qualifiedName } +
    reference.duplicateKeys { it.qualifiedName }
  val sameParameterNames = current.duplicateKeys { it.parameterNames() } +
    reference.duplicateKeys { it.parameterNames() }
  fun List<Pair<String, StabilityEntry>>.keyed() = associate { (signature, entry) ->
    val key = when {
      entry.qualifiedName !in overloaded -> entry.qualifiedName
      entry.parameterNames() !in sameParameterNames -> entry.parameterNames()
      else -> signature
    }
    key to entry
  }
  return current.keyed() to reference.keyed()
}

private fun StabilityEntry.parameterNames(): String =
  "$qualifiedName(${parameters.joinToString(", ") { it.name }})"

private fun List<Pair<String, StabilityEntry>>.duplicateKeys(
  key: (StabilityEntry) -> String,
): Set<String> = groupingBy { key(it.second) }.eachCount().filterValues { it > 1 }.keys

internal fun compareStability(
  current: Map<String, StabilityEntry>,
  reference: Map<String, StabilityEntry>,
  ignoreNonRegressiveChanges: Boolean = false,
  forceStableTypes: List<FqNameMatcher> = emptyList(),
  unstableOnly: Boolean = false,
): List<StabilityDifference> {
  val differences = mutableListOf<StabilityDifference>()

  // An `unstableOnly` baseline never records a composable without a stability issue, so such a
  // composable being absent from it is not news. Without this, the check reported every one of them
  // as new and `stabilityDump` dropped them again, so the gate could never go green (issue #223).
  val newFunctions = current.keys.subtract(reference.keys).filter { functionName ->
    !unstableOnly || current.getValue(functionName).isStabilityIssue(forceStableTypes)
  }

  // Check for new functions. Under ignoreNonRegressiveChanges, a new composable is a regression
  // only if it introduces an unstable parameter. Being non-restartable or opting out of skipping
  // (@NonSkippableComposable) with all-stable parameters is not a regression, so it must not use the
  // skippability-oriented isStable() here, which would wrongly report those stable composables
  // (issue #192).
  newFunctions.forEach { functionName ->
    if (!ignoreNonRegressiveChanges ||
      current.getValue(functionName).hasUnstableParameter(forceStableTypes)
    ) {
      val parametersWithFixedStability = current.getValue(functionName).parameters
        .map { parameter ->
          parameter.copy(
            stability = if (parameter.isStable(forceStableTypes)) {
              "STABLE"
            } else {
              parameter.stability
            },
          )
        }

      differences.add(StabilityDifference.NewFunction(functionName, parametersWithFixedStability))
    }
  }

  // Check for removed functions
  if (!ignoreNonRegressiveChanges) {
    reference.keys.subtract(current.keys).forEach { functionName ->
      differences.add(StabilityDifference.RemovedFunction(functionName))
    }
  }

  // Check for changed stability
  current.keys.intersect(reference.keys).forEach { functionName ->
    val currentEntry = current[functionName]!!
    val referenceEntry = reference[functionName]!!

    // Check skippability change
    if (currentEntry.isStable(forceStableTypes) != referenceEntry.isStable(forceStableTypes) &&
      (!ignoreNonRegressiveChanges || !currentEntry.isStable(forceStableTypes))
    ) {
      differences.add(
        StabilityDifference.SkippabilityChanged(
          functionName,
          referenceEntry.isStable(forceStableTypes),
          currentEntry.isStable(forceStableTypes),
        ),
      )
    }

    // Check restartability change. A composable that loses its restart group (restartable
    // true -> false, e.g. by gaining @NonRestartableComposable / the `open` modifier /
    // @ExplicitGroupsComposable / inline / a non-Unit return type) can no longer be skipped and
    // re-runs whenever its parent recomposes, so it is a regression worth surfacing. Restartability
    // is structural, so the stability configuration cannot rescue it (issue #184).
    if (currentEntry.restartable != referenceEntry.restartable &&
      (!ignoreNonRegressiveChanges || !currentEntry.restartable)
    ) {
      differences.add(
        StabilityDifference.RestartabilityChanged(
          functionName,
          referenceEntry.restartable,
          currentEntry.restartable,
        ),
      )
    }

    // Check if parameter count changed
    if (currentEntry.parameters.size != referenceEntry.parameters.size) {
      if (
        !ignoreNonRegressiveChanges ||
        currentEntry.parameters.any { !it.isStable(forceStableTypes) }
      ) {
        differences.add(
          StabilityDifference.ParameterCountChanged(
            functionName,
            referenceEntry.parameters.size,
            currentEntry.parameters.size,
          ),
        )
      }
    } else {
      // Check parameter stability changes (only if count is the same)
      currentEntry.parameters.zip(referenceEntry.parameters).forEach { (current, ref) ->
        if (current.stability != ref.stability &&
          (!ignoreNonRegressiveChanges || !current.isStable(forceStableTypes))
        ) {
          differences.add(
            StabilityDifference.ParameterStabilityChanged(
              functionName,
              current.name,
              ref.stability,
              current.stability,
            ),
          )
        }
      }
    }
  }

  return differences
}

/**
 * Whether a composable is effectively skippable for comparison purposes. The compiler's [skippable]
 * verdict is authoritative; the only reason to override it is that a stability configuration can
 * mark a previously-unstable parameter type as stable at check time (without recompiling), which
 * would make an otherwise-unstable composable skippable.
 *
 * That override only applies when the composable is [restartable] (a non-restartable composable is
 * never skippable) and the configuration actually rescues a parameter the compiler saw as unstable.
 * If every parameter was already stable yet the compiler still reported `skippable = false`, the
 * composable opted out of skipping (`@NonSkippableComposable`), so it must not be treated as
 * skippable (issue #184).
 */
private fun StabilityEntry.isStable(forceStableTypes: List<FqNameMatcher>): Boolean = skippable ||
  (
    restartable &&
      parameters.isNotEmpty() &&
      parameters.all { it.isStable(forceStableTypes) } &&
      parameters.any { it.stability != "STABLE" }
    )

/**
 * Whether the entry is a stability issue worth recording in an `unstableOnly` baseline: it either
 * introduces an unstable parameter, or the compiler could not make it skippable or restartable
 * (issue #128). A composable that returns a value is the exception to the second half: it never
 * gets a restart group, so it is neither restartable nor skippable however stable its parameters
 * are, and with none unstable there is nothing to fix (issue #205).
 *
 * `stabilityDump` applies it to entries the stability configuration already resolved, and
 * `compareStability` applies it to the raw compiler entries. Skippability goes through [isStable]
 * rather than the raw `skippable` flag so both sides agree on a composable the configuration
 * rescues: otherwise the dump drops it and the check reports it as new.
 */
internal fun StabilityEntry.isStabilityIssue(forceStableTypes: List<FqNameMatcher>): Boolean =
  hasUnstableParameter(forceStableTypes) ||
    (!returnsValue() && (!isStable(forceStableTypes) || !restartable))

// The JSON parsers fall back to "Unit" when the compiler output has no return type.
private fun StabilityEntry.returnsValue(): Boolean =
  returnType != "kotlin.Unit" && returnType != "Unit"

/**
 * Whether the composable has at least one unstable parameter, i.e. it introduces instability. This
 * is the signal used to decide whether a *new* composable is a regression under
 * `ignoreNonRegressiveChanges`, independently of skippability/restartability: a composable whose
 * parameters are all stable is not a regression even when it is non-restartable or opts out of
 * skipping (issue #192). A parameterless composable introduces no instability.
 */
private fun StabilityEntry.hasUnstableParameter(forceStableTypes: List<FqNameMatcher>): Boolean =
  parameters.any { !it.isStable(forceStableTypes) }

private fun ParameterInfo.isStable(forceStableTypes: List<FqNameMatcher>): Boolean =
  stability == "STABLE" ||
    forceStableTypes.any {
      it.matches(type)
    }
