package cloud.ganttproject.colloboque.planovia

import org.springframework.core.env.Environment
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

@Service
class PlanoviaService(
  private val firebaseTokenService: FirebaseTokenService,
  private val repository: PlanoviaRepository,
  private val environment: Environment
) {
  private fun getCurrentUser(): AuthUserResponse {
    val authentication = SecurityContextHolder.getContext().authentication
    return authentication?.principal as? AuthUserResponse
      ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated")
  }

  @Transactional
  fun verifyToken(token: String): AuthUserResponse {
    val user = firebaseTokenService.verifyToken(token)
    repository.upsertVerifiedUser(user)
    return user
  }

  @Transactional
  fun signup(request: Map<String, String>): AuthUserResponse {
    val email = request["email"] ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Email required")
    val password = request["password"] ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Password required")
    
    // For local dev/mock if no Firebase key is present
    if (environment.getProperty("FIREBASE_API_KEY").isNullOrBlank()) {
       val user = AuthUserResponse(id = "mock-user-${email.hashCode()}", email = email, name = email.substringBefore("@"))
       repository.upsertVerifiedUser(user)
       return user
    }

    // Actual Firebase implementation would go here
    throw ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Real Firebase signup requires FIREBASE_API_KEY")
  }

  @Transactional
  fun login(request: Map<String, String>): Map<String, Any> {
    val email = request["email"] ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Email required")
    val password = request["password"] ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Password required")

    // For local dev/mock
    if (environment.getProperty("FIREBASE_API_KEY").isNullOrBlank()) {
       val user = AuthUserResponse(id = "mock-user-${email.hashCode()}", email = email, name = email.substringBefore("@"))
       repository.upsertVerifiedUser(user)
       return mapOf("token" to "mock-token-for-${user.id}", "user" to user)
    }

    throw ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "Real Firebase login requires FIREBASE_API_KEY")
  }

  @Transactional
  fun listProjects(): List<ProjectSummary> {
    val principal = getCurrentUser()
    return repository.listProjectsForUser(principal.id)
  }

  @Transactional
  fun getProject(projectUid: String): ProjectSummary {
    val principal = getCurrentUser()
    if (!repository.hasProjectAccess(projectUid, principal.id)) {
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "Project $projectUid not found or access denied")
    }
    return repository.getProjectSummary(projectUid) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found")
  }

  @Transactional
  fun joinProject(inviteCode: String): ProjectSummary {
    val principal = getCurrentUser()
    val project = repository.findProjectByInviteCode(inviteCode)
      ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Code d'invitation invalide")
    
    repository.upsertProjectMember(project.uid, principal.id, "MEMBER")
    return repository.getProjectSummary(project.uid)!!
  }

  @Transactional
  fun regenerateInviteCode(projectUid: String): String {
    val principal = getCurrentUser()
    if (!repository.isProjectChef(projectUid, principal.id)) {
       throw ResponseStatusException(HttpStatus.FORBIDDEN, "Seul le chef de projet peut régénérer le code")
    }
    val newCode = java.util.UUID.randomUUID().toString().take(8).uppercase()
    repository.updateInviteCode(projectUid, newCode)
    return newCode
  }

  @Transactional
  fun listMembers(projectUid: String): List<ProjectMember> {
    val principal = getCurrentUser()
    if (!repository.hasProjectAccess(projectUid, principal.id)) {
       throw ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé")
    }
    return repository.listMembers(projectUid)
  }

  @Transactional
  fun addMember(projectUid: String, request: AddMemberRequest): ProjectMember {
    val principal = getCurrentUser()
    if (!repository.isProjectChef(projectUid, principal.id)) {
       throw ResponseStatusException(HttpStatus.FORBIDDEN, "Seul le chef de projet peut ajouter des membres")
    }
    
    val targetUid = when {
      request.userId != null -> request.userId
      request.email != null -> repository.findUserByEmail(request.email)
        ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Utilisateur ${request.email} non trouvé")
      else -> throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Email ou userId requis")
    }

    repository.upsertProjectMember(projectUid, targetUid, request.role)
    return repository.listMembers(projectUid).first { it.id == targetUid }
  }

  @Transactional
  fun exportProject(payload: ProjectExportPayload): ProjectSummary {
    val principal = getCurrentUser()
    return repository.upsertProjectExport(principal, payload)
  }

  @Transactional
  fun getProjectTasks(projectUid: String): ProjectTasksResponse {
    val principal = getCurrentUser()
    if (!repository.hasProjectAccess(projectUid, principal.id)) {
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found")
    }
    return repository.getProjectTasks(projectUid) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found")
  }

  @Transactional
  fun updateTaskStatus(taskUid: String, request: TaskStatusUpdateRequest): TaskView {
    val principal = getCurrentUser()
    val task = repository.findTask(taskUid) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
    if (!repository.hasProjectAccess(task.projectUid, principal.id)) {
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
    }
    return repository.updateTaskStatus(taskUid, request.status, request.changedBy ?: principal.id)
      ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
  }

  @Transactional
  fun bindChatToProject(chatId: Long, projectUid: String, linkedBy: String? = null): ProjectBinding {
    return repository.bindChatToProject(chatId, projectUid, linkedBy)
      ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found")
  }

  @Transactional(readOnly = true)
  fun getBoundProject(chatId: Long): ProjectBinding? = repository.getBoundProject(chatId)

  @Transactional(readOnly = true)
  fun getTelegramTasks(chatId: Long): ProjectTasksResponse? {
    val binding = repository.getBoundProject(chatId) ?: return null
    return repository.getProjectTasks(binding.projectUid)
  }

  @Transactional
  fun updateTelegramTaskStatus(chatId: Long, taskUid: String, status: String, changedBy: String? = null): TaskView {
    val binding = repository.getBoundProject(chatId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Chat is not linked to a project")
    val task = repository.findTask(taskUid) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
    if (task.projectUid != binding.projectUid) {
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
    }
    return repository.updateTaskStatus(taskUid, status, changedBy)
      ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
  }

  @Transactional
  fun assignTelegramTask(chatId: Long, taskUid: String, assignee: String): TaskView {
    val binding = repository.getBoundProject(chatId) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Chat is not linked to a project")
    val task = repository.findTask(taskUid) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
    if (task.projectUid != binding.projectUid) {
      throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
    }
    val userUid = repository.findUserByHandle(assignee) ?: assignee.removePrefix("@").trim()
    return repository.assignTask(taskUid, userUid, changedBy = "telegram:$chatId")
      ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found")
  }
}
