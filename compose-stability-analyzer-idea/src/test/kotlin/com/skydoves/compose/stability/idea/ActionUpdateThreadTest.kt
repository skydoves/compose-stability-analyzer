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
package com.skydoves.compose.stability.idea

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * An action that overrides `update` without declaring its update thread updates on the EDT, and
 * since 2026.3 reading PSI data there is reported as an error (issue #221).
 */
class ActionUpdateThreadTest : BasePlatformTestCase() {

  fun testNoRegisteredActionUpdatesOnTheEdt() {
    val actionManager = ActionManager.getInstance()
    val ids = actionManager.getActionIdList("com.skydoves.compose.stability.idea.")

    // Positive control: an empty list would make the assertion below pass vacuously.
    assertTrue(
      "plugin actions are not registered in the test environment: $ids",
      AnalyzeStabilityAction::class.java.name in ids,
    )

    // Actions without a custom update already default to BGT, so every one of ours must be BGT.
    val notBackground = ids.filter { id ->
      actionManager.getAction(id)?.actionUpdateThread != ActionUpdateThread.BGT
    }
    assertEquals(
      "actions not updating in the background (of ${ids.size} examined)",
      emptyList<String>(),
      notBackground,
    )
  }
}
