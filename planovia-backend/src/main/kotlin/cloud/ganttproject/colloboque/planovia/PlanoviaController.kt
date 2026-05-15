package cloud.ganttproject.colloboque.planovia

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class PlanoviaController(private val service: PlanoviaService) {
  @PostMapping("/auth/verify")
  fun verifyToken(@RequestBody request: FirebaseTokenRequest): AuthUserResponse = service.verifyToken(request.token)
  
  @PostMapping("/auth/login")
  fun login(@RequestBody request: Map<String, String>): Map<String, Any> = service.login(request)
  
  @PostMapping("/auth/signup")
  fun signup(@RequestBody request: Map<String, String>): AuthUserResponse = service.signup(request)

  @GetMapping("/projects")
  fun listProjects(): List<ProjectSummary> = service.listProjects()

  @PostMapping("/projects/export")
  fun exportProject(@RequestBody payload: ProjectExportPayload): ProjectSummary = service.exportProject(payload)

  @GetMapping("/projects/{projectUid}")
  fun getProject(@PathVariable projectUid: String): ProjectSummary = service.getProject(projectUid)

  @PostMapping("/projects/join")
  fun joinProject(@RequestBody request: JoinProjectRequest): ProjectSummary = service.joinProject(request.inviteCode)

  @PostMapping("/projects/{projectUid}/invite-code")
  fun regenerateInviteCode(@PathVariable projectUid: String): Map<String, String> =
    mapOf("inviteCode" to service.regenerateInviteCode(projectUid))

  @GetMapping("/projects/{projectUid}/members")
  fun listMembers(@PathVariable projectUid: String): List<ProjectMember> = service.listMembers(projectUid)

  @PostMapping("/projects/{projectUid}/members")
  fun addMember(@PathVariable projectUid: String, @RequestBody request: AddMemberRequest): ProjectMember =
    service.addMember(projectUid, request)

  @GetMapping("/projects/{projectUid}/tasks")
  fun getTasks(@PathVariable projectUid: String): ProjectTasksResponse = service.getProjectTasks(projectUid)

  @PutMapping("/tasks/{taskUid}/status")
  fun updateTaskStatus(
    @PathVariable taskUid: String,
    @RequestBody request: TaskStatusUpdateRequest
  ): TaskView = service.updateTaskStatus(taskUid, request)

  @GetMapping("/health")
  fun health(): Map<String, String> = mapOf("status" to "ok")
}
