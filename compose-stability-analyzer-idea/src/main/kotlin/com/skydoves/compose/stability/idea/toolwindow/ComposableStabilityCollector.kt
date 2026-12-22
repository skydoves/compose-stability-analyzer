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

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.IndexNotReadyException
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.PsiTreeUtil
import com.skydoves.compose.stability.idea.settings.StabilitySettingsState
import org.jetbrains.kotlin.idea.stubindex.KotlinFunctionShortNameIndex
import org.jetbrains.kotlin.idea.stubindex.KotlinPropertyShortNameIndex
import org.jetbrains.kotlin.idea.stubindex.KotlinTopLevelFunctionFqnNameIndex
import org.jetbrains.kotlin.idea.stubindex.KotlinTopLevelPropertyFqnNameIndex
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtProperty
import java.io.File

/**
 * Collects all composable functions in the project and analyzes their stability.
 */
public class ComposableStabilityCollector(private val project: Project) {

  private val log = Logger.getInstance(ComposableStabilityCollector::class.java)

  private val settings: StabilitySettingsState
    get() = StabilitySettingsState.getInstance()

  /**
   * Scans the entire project for composable functions by reading from pre-generated
   * stability-info.json files.
   */
  public fun collectAll(): ComposableStabilityResults {
    if (!settings.isStabilityCheckEnabled) {
      return ComposableStabilityResults(emptyList(), StabilityStats())
    }

    val composables = mutableListOf<ComposableInfo>()
    val gson = Gson()

    // Find all modules and their build directories
    val modules = ModuleManager.getInstance(project).modules
    for (module in modules) {
      val moduleRootManager = ModuleRootManager.getInstance(module)
      val contentRoots = moduleRootManager.contentRoots

      for (contentRoot in contentRoots) {
        // Look for stability-info.json in build/stability/ (supports both old and new layouts)
        val stabilityDir = File(contentRoot.path, "build/stability")
        val legacyFile = File(stabilityDir, "stability-info.json")
        val jsonFile = if (legacyFile.exists()) {
          legacyFile
        } else {
          stabilityDir.listFiles { file -> file.isDirectory }
            ?.map { File(it, "stability-info.json") }
            ?.firstOrNull { it.exists() }
        } ?: continue

        try {
          val jsonContent = jsonFile.readText()
          val jsonObject = JsonParser.parseString(jsonContent).asJsonObject
          val composablesArray = jsonObject.getAsJsonArray("composables")

          for (composableElement in composablesArray) {
            val composableJson = composableElement.asJsonObject

            // Skip anonymous composables
            val simpleName = composableJson.get("simpleName").asString
            if (simpleName == "<anonymous>") {
              continue
            }

            val qualifiedName = composableJson.get("qualifiedName").asString
            val skippable = composableJson.get("skippable").asBoolean
            val restartable = composableJson.get("restartable").asBoolean

            // Parse parameters
            val parametersArray = composableJson.getAsJsonArray("parameters")
            val parameters = parametersArray.map { paramElement ->
              val paramJson = paramElement.asJsonObject
              val stability = paramJson.get("stability").asString
              ParameterInfo(
                name = paramJson.get("name").asString,
                type = paramJson.get("type").asString,
                isStable = stability == "STABLE",
                isRuntime = stability == "RUNTIME" || stability == "UNKNOWN",
              )
            }

            val location = ReadAction.compute<SourceLocation?, Exception> {
              try {
                findSourceLocation(project, qualifiedName, simpleName)
              } catch (e: IndexNotReadyException) {
                // Still indexing: shown as Unknown.kt until the next refresh.
                null
              } catch (e: Exception) {
                if (e is ControlFlowException) throw e
                log.warn("Cannot locate the declaration of $qualifiedName", e)
                null
              }
            }

            // For a member composable the FQ name also carries the class, so it is only a fallback
            // for the package when the declaration cannot be found (issue #67).
            val packageName = location?.packageName
              ?: qualifiedName.substringBeforeLast(".$simpleName", "")

            composables.add(
              ComposableInfo(
                functionName = simpleName,
                moduleName = module.name,
                packageName = packageName.ifEmpty { "<default>" },
                fileName = location?.fileName ?: "Unknown.kt",
                filePath = location?.filePath ?: "Unknown",
                line = location?.line ?: 0,
                isSkippable = skippable,
                isRestartable = restartable,
                isRuntime = !skippable && restartable,
                parameters = parameters,
              ),
            )
          }
        } catch (e: Exception) {
          if (e is ControlFlowException) throw e
          log.warn("Skipping ${module.name}: cannot read ${jsonFile.path}", e)
        }
      }
    }

    // Calculate statistics
    val stats = StabilityStats(
      totalCount = composables.size,
      skippableCount = composables.count { it.isSkippable },
      unskippableCount = composables.count { !it.isSkippable },
    )

    return ComposableStabilityResults(composables, stats)
  }
}

/** Where a composable is declared. [packageName] is the package of its file. */
internal data class SourceLocation(
  val filePath: String,
  val fileName: String,
  val line: Int,
  val packageName: String,
)

/**
 * Finds the declaration of a composable recorded by the compiler via stub indexes, never by
 * iterating or parsing project files (issue #168). Must be called in a read action.
 */
internal fun findSourceLocation(
  project: Project,
  qualifiedName: String,
  simpleName: String,
): SourceLocation? {
  val declaration = findDeclaration(project, qualifiedName, simpleName) ?: return null
  val file = declaration.containingKtFile
  val virtualFile = file.virtualFile ?: return null
  val line = PsiDocumentManager.getInstance(project).getDocument(file)
    ?.getLineNumber(declaration.textOffset)?.plus(1) ?: 0
  return SourceLocation(virtualFile.path, virtualFile.name, line, file.packageFqName.asString())
}

private fun findDeclaration(
  project: Project,
  qualifiedName: String,
  simpleName: String,
): KtNamedDeclaration? = findDeclarations(project, qualifiedName, simpleName).firstOrNull()

private fun findDeclarations(
  project: Project,
  qualifiedName: String,
  simpleName: String,
): Sequence<KtNamedDeclaration> {
  val scope = GlobalSearchScope.projectScope(project)
  return sequence {
    yieldAll(KotlinTopLevelFunctionFqnNameIndex.get(qualifiedName, project, scope))
    yieldAll(KotlinTopLevelPropertyFqnNameIndex.get(qualifiedName, project, scope))
    // Members of a class or object, such as a composable declared inside an Activity.
    yieldAll(
      KotlinFunctionShortNameIndex.get(simpleName, project, scope)
        .filter { it.fqName?.asString() == qualifiedName },
    )
    yieldAll(
      KotlinPropertyShortNameIndex.get(simpleName, project, scope)
        .filter { it.fqName?.asString() == qualifiedName },
    )
    yieldAll(findLocalFunctions(project, qualifiedName, simpleName))
  }
}

/**
 * Local functions are not indexed. The compiler names one after its enclosing declaration, so
 * look inside every declaration with that name (it may be overloaded) for a function declared
 * directly in it, not in a nested function, class or lambda.
 */
private fun findLocalFunctions(
  project: Project,
  qualifiedName: String,
  simpleName: String,
): Sequence<KtNamedFunction> {
  // A property getter is recorded as <get-name>.
  val containerName = qualifiedName.substringBeforeLast(".$simpleName", "")
    .replace(getterName, "$1")
  if (containerName.isEmpty()) return emptySequence()
  return findDeclarations(project, containerName, containerName.substringAfterLast("."))
    .flatMap { container ->
      PsiTreeUtil.findChildrenOfType(container, KtNamedFunction::class.java)
        .filter { it.isLocal && it.name == simpleName && it.enclosingDeclaration() == container }
    }
}

private val getterName = Regex("<get-([^>]+)>")

private fun KtNamedFunction.enclosingDeclaration(): KtElement? = PsiTreeUtil.getParentOfType(
  this,
  KtNamedFunction::class.java,
  KtProperty::class.java,
  KtClassOrObject::class.java,
  KtFunctionLiteral::class.java,
)
