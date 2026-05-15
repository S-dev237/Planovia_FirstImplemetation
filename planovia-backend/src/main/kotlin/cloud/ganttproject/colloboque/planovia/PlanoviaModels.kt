package cloud.ganttproject.colloboque.planovia

import java.time.Instant

data class FirebaseTokenRequest(
  val token: String
)

data class AuthUserResponse(
  val id: String,
  val email: String? = null,
  val name: String? = null,
  val pictureUrl: String? = null,
  val firebaseUid: String? = null,
  val claims: Map<String, Any?> = emptyMap()
)

data class ProjectExportPayload(
  val project: ProjectExportProject,
  val tasks: List<ProjectExportTask> = emptyList(),
  val dependencies: List<ProjectExportDependency> = emptyList(),
  val customColumns: List<ProjectExportCustomColumnValue> = emptyList(),
  val assignments: List<ProjectExportAssignment> = emptyList(),
  val members: List<ProjectExportMember> = emptyList()
)

data class ProjectExportProject(
  val uid: String,
  val name: String,
  val description: String? = null
)

data class ProjectExportTask(
  val uid: String,
  val projectUid: String,
  val num: Int,
  val name: String,
  val color: String? = null,
  val shape: List<Int>? = null,
  val isMilestone: Boolean = false,
  val isProjectTask: Boolean = false,
  val startDate: String,
  val endDate: String? = null,
  val duration: Int = 0,
  val completion: Int = 0,
  val priority: String = "",
  val webLink: String? = null,
  val costManualValue: String? = null,
  val isCostCalculated: Boolean? = null,
  val notes: String? = null,
  val cost: String? = null,
  val status: String? = null
)

data class ProjectExportDependency(
  val dependeeUid: String,
  val dependantUid: String,
  val type: String,
  val lag: Int,
  val hardness: String
)

data class ProjectExportCustomColumnValue(
  val taskUid: String,
  val columnId: String,
  val columnValue: String? = null
)

data class ProjectExportAssignment(
  val taskUid: String,
  val userId: String
)

data class ProjectExportMember(
  val id: String,
  val name: String,
  val telegramNumber: String? = null,
  val priority: Int = 0,
  val role: String? = null
)

data class ProjectSummary(
  val uid: String,
  val name: String,
  val description: String? = null,
  val createdBy: String? = null,
  val createdAt: Instant? = null,
  val updatedAt: Instant? = null,
  val taskCount: Int = 0,
  val memberCount: Int = 0,
  val inviteCode: String? = null
)

data class ProjectMember(
  val id: String,
  val name: String,
  val email: String? = null,
  val role: String,
  val joinedAt: Instant? = null
)

data class JoinProjectRequest(
  val inviteCode: String
)

data class AddMemberRequest(
  val email: String? = null,
  val userId: String? = null,
  val role: String = "MEMBER"
)

data class TaskView(
  val uid: String,
  val projectUid: String,
  val num: Int,
  val name: String,
  val color: String? = null,
  val shape: List<Int>? = null,
  val isMilestone: Boolean = false,
  val isProjectTask: Boolean = false,
  val startDate: String,
  val endDate: String? = null,
  val duration: Int = 0,
  val completion: Int = 0,
  val priority: String = "",
  val webLink: String? = null,
  val costManualValue: String? = null,
  val isCostCalculated: Boolean? = null,
  val notes: String? = null,
  val cost: String? = null,
  val status: String = "OPEN",
  val assignments: List<TaskAssignment> = emptyList(),
  val customColumns: Map<String, String?> = emptyMap()
)

data class TaskAssignment(
  val taskUid: String,
  val userId: String,
  val displayName: String? = null,
  val telegramUsername: String? = null
)

data class ProjectDependency(
  val dependeeUid: String,
  val dependantUid: String,
  val type: String,
  val lag: Int,
  val hardness: String
)

data class ProjectTasksResponse(
  val project: ProjectSummary,
  val tasks: List<TaskView>,
  val dependencies: List<ProjectDependency> = emptyList(),
  val members: List<ProjectMember> = emptyList()
)

data class TaskStatusUpdateRequest(
  val status: String,
  val changedBy: String? = null
)

data class ProjectBinding(
  val chatId: Long,
  val projectUid: String,
  val linkedAt: Instant? = null
)

data class TelegramUpdateEnvelope(
  val ok: Boolean,
  val result: List<TelegramUpdate> = emptyList()
)

data class TelegramUpdate(
  val update_id: Long,
  val message: TelegramMessage? = null
)

data class TelegramMessage(
  val message_id: Long,
  val chat: TelegramChat,
  val from: TelegramUser? = null,
  val text: String? = null
)

data class TelegramChat(
  val id: Long
)

data class TelegramUser(
  val id: Long,
  val username: String? = null,
  val first_name: String? = null,
  val last_name: String? = null
)
