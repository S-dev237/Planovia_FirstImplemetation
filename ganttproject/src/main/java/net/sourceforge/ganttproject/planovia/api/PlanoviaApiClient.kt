package net.sourceforge.ganttproject.planovia.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import net.sourceforge.ganttproject.planovia.auth.PlanoviaPreferences
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody

@Serializable
data class RemoteUser(
  val id: String,
  val email: String? = null,
  val name: String? = null,
  val photoUrl: String? = null
)

@Serializable
data class RemoteProjectSummary(
  val uid: String,
  val name: String,
  val description: String? = null,
  val inviteCode: String? = null
) {
  override fun toString(): String = name
}

@Serializable
data class RemoteProjectMember(
  val id: String,
  val name: String,
  val email: String? = null,
  val role: String,
  val joinedAt: String? = null
)

@Serializable
data class RemoteTaskSummary(
  val uid: String,
  val projectUid: String? = null,
  val num: Int? = null,
  val name: String,
  val status: String,
  val assignee: String? = null,
  val completion: Int? = null,
  val startDate: String? = null,
  val duration: Int? = null,
  val isMilestone: Boolean = false,
  val color: String? = null,
  val notes: String? = null
)

@Serializable
data class RemoteTaskAssignment(
  val taskUid: String,
  val userId: String,
  val displayName: String? = null
)

@Serializable
data class RemoteTaskDetail(
  val uid: String,
  val name: String,
  val num: Int,
  val color: String? = null,
  val isMilestone: Boolean = false,
  val startDate: String,
  val duration: Int = 0,
  val completion: Int = 0,
  val notes: String? = null,
  val priority: String = "",
  val status: String = "OPEN",
  val assignments: List<RemoteTaskAssignment> = emptyList()
)

@Serializable
data class RemoteDependency(
  val dependeeUid: String,
  val dependantUid: String,
  val type: String,
  val lag: Int,
  val hardness: String
)

@Serializable
data class FullProjectResponse(
  val project: RemoteProjectSummary,
  val tasks: List<RemoteTaskDetail>,
  val dependencies: List<RemoteDependency> = emptyList(),
  val members: List<RemoteProjectMember> = emptyList()
)

class PlanoviaApiClient {
  private val httpClient = OkHttpClient()
  private val json = Json { ignoreUnknownKeys = true }

  fun verify(apiUrl: String, token: String): RemoteUser {
    val endpoint = endpoint(apiUrl, "/api/auth/verify")
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"token":${Json.encodeToString(JsonPrimitive(token))}}""")
    val request = Request.Builder()
      .url(endpoint)
      .post(body)
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) {
        error("HTTP ${response.code()}")
      }
      val text = response.body()?.string().orEmpty()
      parseUser(text)
    }
  }

  fun listProjects(apiUrl: String, token: String): List<RemoteProjectSummary> {
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects"))
      .get()
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("HTTP ${response.code()}")
      parseProjects(response.body()?.string().orEmpty())
    }
  }

  fun listTasks(apiUrl: String, token: String, projectUid: String): List<RemoteTaskSummary> {
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/$projectUid/tasks"))
      .get()
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("HTTP ${response.code()}")
      parseTasks(response.body()?.string().orEmpty())
    }
  }

  fun updateTaskStatus(apiUrl: String, token: String, taskUid: String, status: String) {
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"status":${Json.encodeToString(JsonPrimitive(status))}}""")
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/tasks/$taskUid/status"))
      .put(body)
      .header("Authorization", "Bearer $token")
      .build()
    execute(request).use { response ->
      if (!response.isSuccessful) error("HTTP ${response.code()}")
    }
  }

  fun joinProjectByCode(apiUrl: String, token: String, code: String): RemoteProjectSummary {
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"inviteCode":"$code"}""")
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/join"))
      .post(body)
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("Code invalide ou déjà membre")
      json.decodeFromString<RemoteProjectSummary>(response.body()?.string().orEmpty())
    }
  }

  fun getProject(apiUrl: String, token: String, projectUid: String): RemoteProjectSummary {
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/$projectUid"))
      .get()
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("HTTP ${response.code()}")
      json.decodeFromString<RemoteProjectSummary>(response.body()?.string().orEmpty())
    }
  }

  fun listMembers(apiUrl: String, token: String, projectUid: String): List<RemoteProjectMember> {
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/$projectUid/members"))
      .get()
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("HTTP ${response.code()}")
      json.decodeFromString<List<RemoteProjectMember>>(response.body()?.string().orEmpty())
    }
  }

  fun addMember(apiUrl: String, token: String, projectUid: String, email: String): RemoteProjectMember {
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"email":"$email"}""")
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/$projectUid/members"))
      .post(body)
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("Utilisateur non trouvé ou erreur : ${response.code()}")
      json.decodeFromString<RemoteProjectMember>(response.body()?.string().orEmpty())
    }
  }

  fun regenerateInviteCode(apiUrl: String, token: String, projectUid: String): String {
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/$projectUid/invite-code"))
      .post(RequestBody.create(null, ByteArray(0)))
      .header("Authorization", "Bearer $token")
      .build()
    return execute(request).use { response ->
      if (!response.isSuccessful) error("Action interdite ou erreur : ${response.code()}")
      val obj = json.parseToJsonElement(response.body()?.string().orEmpty()).jsonObject
      obj["inviteCode"]?.jsonPrimitive?.content ?: "ERROR"
    }
  }

  fun exportProject(apiUrl: String, token: String, payload: JsonObject) {
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, Json.encodeToString(payload))
    val request = Request.Builder()
      .url(endpoint(apiUrl, "/api/projects/export"))
      .post(body)
      .header("Authorization", "Bearer $token")
      .build()
    execute(request).use { response ->
      if (!response.isSuccessful) error("HTTP ${response.code()} : ${response.body()?.string()}")
    }
  }

  fun sendTelegramMessage(botToken: String, chatId: String, text: String) {
    val url = "https://api.telegram.org/bot$botToken/sendMessage"
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"chat_id":"$chatId", "text":${Json.encodeToString(JsonPrimitive(text))}, "parse_mode":"Markdown"}""")
    val request = Request.Builder()
      .url(url)
      .post(body)
      .build()
    execute(request).use { response ->
      if (!response.isSuccessful) println("Telegram fail: ${response.code()} ${response.body()?.string()}")
    }
  }

  fun login(apiUrl: String, email: String, pass: String): AuthResponse {
    val endpoint = endpoint(apiUrl, "/api/auth/login")
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"email":"$email", "password":"$pass"}""")
    val request = Request.Builder()
      .url(endpoint)
      .post(body)
      .build()
    execute(request).use { response ->
      if (!response.isSuccessful) error("Email ou mot de passe incorrect")
      val text = response.body()?.string().orEmpty()
      return json.decodeFromString<AuthResponse>(text)
    }
  }

  fun signup(apiUrl: String, email: String, pass: String) {
    val endpoint = endpoint(apiUrl, "/api/auth/signup")
    val mediaType = MediaType.parse("application/json; charset=utf-8")
    val body = RequestBody.create(mediaType, """{"email":"$email", "password":"$pass"}""")
    val request = Request.Builder()
      .url(endpoint)
      .post(body)
      .build()
    execute(request).use { response ->
      if (!response.isSuccessful) error("Erreur d'inscription : ${response.body()?.string()}")
    }
  }

  @Serializable
  data class AuthResponse(val token: String, val user: RemoteUser)

  private fun execute(request: Request) = run {
    println("[Planovia] API Request: ${request.method()} ${request.url()}")
    val response = httpClient.newCall(request).execute()
    println("[Planovia] API Response: ${response.code()}")
    response
  }

  fun getProjectFullData(apiUrl: String, token: String, projectUid: String): FullProjectResponse {
    val endpoint = endpoint(apiUrl, "/api/projects/$projectUid/tasks")
    val request = Request.Builder()
      .url(endpoint)
      .addHeader("Authorization", "Bearer $token")
      .get()
      .build()

    httpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) throw Exception("Failed to get project data: ${response.code()}")
      val body = response.body()?.string() ?: throw Exception("Empty response body")
      return json.decodeFromString(body)
    }
  }

  private fun endpoint(baseUrl: String, path: String): String {
    val base = baseUrl.trimEnd('/')
    return "$base$path"
  }

  private fun parseUser(payload: String): RemoteUser {
    if (payload.isBlank()) {
      return RemoteUser(id = PlanoviaPreferences.userId?.takeIf { it.isNotBlank() } ?: "planovia-user", name = PlanoviaPreferences.userName.ifBlank { "Planovia user" })
    }
    val root = json.parseToJsonElement(payload).jsonObject.let {
      (it["user"] ?: JsonObject(it)).jsonObject
    }
    return RemoteUser(
      id = root.string("id", "uid", "userId", "firebaseUid") ?: "planovia-user",
      name = root.string("name", "displayName", "username"),
      email = root.string("email")
    )
  }

  private fun parseProjects(payload: String): List<RemoteProjectSummary> =
    payload.toJsonArrayLike("projects", "items", "data").mapNotNull { element ->
      element.jsonObjectOrNull()?.let { obj ->
        obj.string("uid", "id")?.let { uid ->
          RemoteProjectSummary(
            uid = uid,
            name = obj.string("name", "title") ?: uid,
            description = obj.string("description")
          )
        }
      }
    }

  private fun parseTasks(payload: String): List<RemoteTaskSummary> =
    payload.toJsonArrayLike("tasks", "items", "data").mapNotNull { element ->
      element.jsonObjectOrNull()?.let { obj ->
        obj.string("uid", "id", "taskUid")?.let { uid ->
          val assigneeObj = obj["assignee"]?.jsonObjectOrNull()
          RemoteTaskSummary(
            uid = uid,
            projectUid = obj.string("projectUid", "project_uid"),
            num = obj.int("num"),
            name = obj.string("name", "title") ?: uid,
            status = obj.string("status", "state") ?: obj["completion"]?.jsonPrimitive?.contentOrNull?.let { if (it == "100") "DONE" else "IN_PROGRESS" } ?: "UNKNOWN",
            assignee = obj.string("assignedTo", "assigneeName", "owner")
              ?: assigneeObj?.string("name", "username", "displayName"),
            completion = obj.int("completion"),
            startDate = obj.string("startDate", "start_date", "start"),
            duration = obj.int("duration"),
            isMilestone = obj["isMilestone"]?.jsonPrimitive?.booleanOrNull ?: false,
            color = obj.string("color"),
            notes = obj.string("notes")
          )
        }
      }
    }
}

private fun String.toJsonArrayLike(vararg keys: String): JsonArray {
  if (isBlank()) return JsonArray(emptyList())
  val parsed = Json.parseToJsonElement(this)
  return when (parsed) {
    is JsonArray -> parsed
    is JsonObject -> keys.firstNotNullOfOrNull { parsed[it] as? JsonArray } ?: JsonArray(emptyList())
    else -> JsonArray(emptyList())
  }
}

private fun JsonElement.jsonObjectOrNull(): JsonObject? = this as? JsonObject

private fun JsonObject.string(vararg keys: String): String? =
  keys.firstNotNullOfOrNull { key ->
    when (val value = this[key]) {
      is JsonPrimitive -> value.contentOrNull
      is JsonObject -> value.string("name", "value", "id")
      else -> null
    }
  }?.takeIf { it.isNotBlank() }

private fun JsonObject.int(vararg keys: String): Int? =
  keys.firstNotNullOfOrNull { key ->
    this[key]?.jsonPrimitive?.intOrNull
  }
