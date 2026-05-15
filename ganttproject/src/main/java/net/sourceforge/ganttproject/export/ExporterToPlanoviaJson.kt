/*
GanttProject is an opensource project management tool.
Copyright (C) 2026 GanttProject Team

This program is free software; you can redistribute it and/or
modify it under the terms of the GNU General Public License
as published by the Free Software Foundation; either version 3
of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program; if not, write to the Free Software
Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package net.sourceforge.ganttproject.export

import biz.ganttproject.core.option.GPOptionGroup
import biz.ganttproject.customproperty.CustomProperty
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.sourceforge.ganttproject.GPLogger
import net.sourceforge.ganttproject.IGanttProject
import net.sourceforge.ganttproject.language.GanttLanguage
import net.sourceforge.ganttproject.resource.HumanResource
import net.sourceforge.ganttproject.task.ResourceAssignment
import net.sourceforge.ganttproject.task.Task
import net.sourceforge.ganttproject.task.dependency.TaskDependency
import net.sourceforge.ganttproject.util.ColorConvertion
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.eclipse.core.runtime.Status
import java.awt.Component
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID

class ExporterToPlanoviaJson : ExporterBase() {
  private val optionGroup = GPOptionGroup("planovia.export")
  private val json = Json {
    prettyPrint = true
    encodeDefaults = false
    explicitNulls = false
  }
  private val httpClient = OkHttpClient()

  init {
    optionGroup.setTitled(false)
  }

  override val fileTypeDescription: String
    get() = GanttLanguage.getInstance().getText("planovia.export.description")

  override val options: GPOptionGroup
    get() = optionGroup

  override val secondaryOptions: MutableList<GPOptionGroup>?
    get() = null

  override val fileNamePattern: String
    get() = proposeFileExtension()

  override val fileExtensions: Array<String>
    get() = arrayOf("planovia.json")

  override val customOptionsUI: Component?
    get() = null

  override fun proposeFileExtension(): String = "planovia.json"

  override fun createJobs(outputFile: File, resultFiles: MutableList<File>): Array<ExporterJob> {
    val job = JavaExporterJob("Export Planovia JSON") {
      try {
        outputFile.parentFile?.mkdirs()
        val payload = buildPayload(getProject())
        val jsonText = json.encodeToString(payload)
        Files.writeString(outputFile.toPath(), jsonText, StandardCharsets.UTF_8)
        val uploadResult = uploadIfConfigured(jsonText)
        if (uploadResult == false) {
          return@JavaExporterJob Status.CANCEL_STATUS
        }
        resultFiles.add(outputFile)
        Status.OK_STATUS
      } catch (e: Exception) {
        getUIFacade().showErrorDialog(e)
        Status.CANCEL_STATUS
      }
    }
    return arrayOf(job)
  }

  private fun buildPayload(project: IGanttProject): PlanoviaExportPayload {
    val projectUid = computeProjectUid(project)
    PlanoviaLocalSnapshot.sync(project, projectUid)
    val tasks = project.taskManager.tasks.toList()
    val dependencies = project.taskManager.dependencyCollection.dependencies.toList()
    return PlanoviaExportPayload(
      project = PlanoviaProject(
        uid = projectUid,
        name = project.projectName,
        description = project.description.ifBlank { null }
      ),
      tasks = tasks.map { task -> task.toPlanoviaTask(projectUid) },
      dependencies = dependencies.map { it.toPlanoviaDependency() },
      customColumns = tasks.flatMap { task -> task.customValues.customProperties.map { it.toCustomColumnValue(task.uid) } },
      assignments = tasks.flatMap { task -> task.assignments.map { it.toPlanoviaAssignment(task.uid) } },
      members = project.humanResourceManager.resources.map { it.toPlanoviaMember() }
    )
  }

  private fun computeProjectUid(project: IGanttProject): String {
    val source = project.document.uri?.toString()?.ifBlank { null } ?: project.projectName
    return UUID.nameUUIDFromBytes(source.toByteArray(StandardCharsets.UTF_8)).toString()
  }

  private fun uploadIfConfigured(jsonText: String): Boolean? {
    val baseUrl = System.getenv("PLANOVIA_API_URL")?.trim()?.ifBlank { null } ?: return null
    val token = System.getenv("PLANOVIA_TOKEN")?.trim()?.ifBlank { null }
    val endpoint = buildExportEndpoint(baseUrl)
    val mediaType = okhttp3.MediaType.parse("application/json; charset=utf-8")
    val requestBody = RequestBody.create(mediaType, jsonText)
    val requestBuilder = Request.Builder()
      .url(endpoint)
      .post(requestBody)
    if (token != null) {
      requestBuilder.addHeader("Authorization", "Bearer $token")
    }
    return try {
      httpClient.newCall(requestBuilder.build()).execute().use { response ->
        if (!response.isSuccessful) {
          val msg = "Planovia export upload failed: HTTP ${response.code()}"
          GPLogger.logToLogger(msg)
          getUIFacade().showErrorDialog(RuntimeException(msg))
          false
        } else {
          true
        }
      }
    } catch (e: Exception) {
      GPLogger.logToLogger(e)
      getUIFacade().showErrorDialog(e)
      false
    }
  }

  private fun buildExportEndpoint(baseUrl: String): String {
    val trimmed = baseUrl.trimEnd('/')
    return if (trimmed.endsWith("/api/projects/export")) trimmed else "$trimmed/api/projects/export"
  }
}

@Serializable
private data class PlanoviaExportPayload(
  val project: PlanoviaProject,
  val tasks: List<PlanoviaTask>,
  val dependencies: List<PlanoviaDependency>,
  val customColumns: List<PlanoviaCustomColumnValue>,
  val assignments: List<PlanoviaAssignment>,
  val members: List<PlanoviaMember>
)

@Serializable
private data class PlanoviaProject(
  val uid: String,
  val name: String,
  val description: String? = null
)

@Serializable
private data class PlanoviaTask(
  val uid: String,
  val projectUid: String,
  val num: Int,
  val name: String,
  val color: String? = null,
  val shape: String? = null,
  val isMilestone: Boolean,
  val isProjectTask: Boolean,
  val startDate: String,
  val endDate: String? = null,
  val duration: Int,
  val completion: Int,
  val priority: String,
  val webLink: String? = null,
  val costManualValue: String? = null,
  val isCostCalculated: Boolean? = null,
  val notes: String? = null,
  val cost: String? = null
)

@Serializable
private data class PlanoviaDependency(
  val dependeeUid: String,
  val dependantUid: String,
  val type: String,
  val lag: Int,
  val hardness: String
)

@Serializable
private data class PlanoviaCustomColumnValue(
  val taskUid: String,
  val columnId: String,
  val columnValue: String? = null
)

@Serializable
private data class PlanoviaAssignment(
  val taskUid: String,
  val userId: String
)

@Serializable
private data class PlanoviaMember(
  val id: String,
  val name: String,
  val telegramNumber: String? = null,
  val priority: Int = 0,
  val role: String? = null
)

private fun Task.toPlanoviaTask(projectUid: String): PlanoviaTask {
  val cost = cost
  return PlanoviaTask(
    uid = uid,
    projectUid = projectUid,
    num = taskID,
    name = name,
    color = color?.let { ColorConvertion.getColor(it) },
    shape = shape?.array,
    isMilestone = isMilestone,
    isProjectTask = isProjectTask,
    startDate = start.toXMLString(),
    endDate = end?.toXMLString(),
    duration = duration.length,
    completion = completionPercentage,
    priority = priority.persistentValue,
    webLink = webLink?.ifBlank { null },
    costManualValue = cost?.manualValue?.toPlainString(),
    isCostCalculated = cost?.isCalculated,
    notes = notes?.ifBlank { null },
    cost = cost?.value?.toPlainString()
  )
}

private fun TaskDependency.toPlanoviaDependency(): PlanoviaDependency = PlanoviaDependency(
  dependeeUid = dependee.uid,
  dependantUid = dependant.uid,
  type = constraint.type.readablePersistentValue,
  lag = difference,
  hardness = hardness.identifier
)

private fun CustomProperty.toCustomColumnValue(taskUid: String): PlanoviaCustomColumnValue = PlanoviaCustomColumnValue(
  taskUid = taskUid,
  columnId = definition.id,
  columnValue = valueAsString.ifBlank { null }
)

private fun ResourceAssignment.toPlanoviaAssignment(taskUid: String): PlanoviaAssignment = PlanoviaAssignment(
  taskUid = taskUid,
  userId = resource.id.toString()
)

private fun HumanResource.toPlanoviaMember(): PlanoviaMember = PlanoviaMember(
  id = id.toString(),
  name = name,
  telegramNumber = phone.ifBlank { null },
  role = role?.name
)
