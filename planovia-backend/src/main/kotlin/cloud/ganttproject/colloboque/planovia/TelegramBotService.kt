package cloud.ganttproject.colloboque.planovia

import org.springframework.core.env.Environment
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.web.client.RestTemplate
import org.springframework.web.util.UriComponentsBuilder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicLong

@Service
class TelegramBotService(
  private val service: PlanoviaService,
  private val restTemplate: RestTemplate,
  environment: Environment
) {
  private val botToken = environment.getProperty("TELEGRAM_BOT_TOKEN")?.trim()?.takeIf { it.isNotBlank() }
  private val apiBaseUrl = botToken?.let { "https://api.telegram.org/bot$it" }
  private val nextOffset = AtomicLong(0)

  @Scheduled(fixedDelayString = "\${planovia.telegram.poll-interval-ms:5000}")
  fun pollUpdates() {
    val baseUrl = apiBaseUrl ?: return
    try {
      val url = UriComponentsBuilder.fromHttpUrl("$baseUrl/getUpdates")
        .queryParam("timeout", 0)
        .queryParam("offset", nextOffset.get())
        .build()
        .encode()
        .toUriString()
      val response = restTemplate.getForObject(url, TelegramUpdateEnvelope::class.java) ?: return
      if (!response.ok) {
        return
      }
      response.result.forEach { update ->
        nextOffset.set(maxOf(nextOffset.get(), update.update_id + 1))
        update.message?.let { handleMessage(baseUrl, it) }
      }
    } catch (_: Exception) {
      // Keep polling even if Telegram temporarily fails.
    }
  }

  private fun handleMessage(baseUrl: String, message: TelegramMessage) {
    val text = message.text?.trim().orEmpty()
    if (text.isBlank()) {
      return
    }
    val chatId = message.chat.id
    when {
      text.startsWith("/start") -> {
        val args = text.removePrefix("/start").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (args.isEmpty()) {
          sendMessage(baseUrl, chatId, "Send /start <projectUid> to bind this chat to a project, then use /tasks, /done, /suspend, or /assign.")
          return
        }
        val projectUid = args.first()
        val binding = service.bindChatToProject(chatId, projectUid, message.from?.username)
        sendMessage(baseUrl, chatId, "Chat linked to project ${binding.projectUid}. Use /tasks to see the task list.")
      }

      text == "/tasks" -> {
        val tasks = service.getTelegramTasks(chatId)
        if (tasks == null) {
          sendMessage(baseUrl, chatId, "This chat is not linked yet. Use /start <projectUid> first.")
          return
        }
        val responseText = buildString {
          appendLine("Project: ${tasks.project.name}")
          if (tasks.tasks.isEmpty()) {
            append("No tasks found.")
          } else {
            tasks.tasks.take(20).forEach { task ->
              appendLine("- ${task.uid} | ${task.name} | ${task.status}")
            }
          }
        }.trimEnd()
        sendMessage(baseUrl, chatId, responseText)
      }

      text.startsWith("/done") -> {
        val args = parseArgs(text)
        val taskUid = args.firstOrNull()
        if (taskUid == null) {
          sendMessage(baseUrl, chatId, "Usage: /done <taskUid>")
          return
        }
        val updated = service.updateTelegramTaskStatus(chatId, taskUid, "DONE", changedBy = message.from?.username)
        sendMessage(baseUrl, chatId, "Task ${updated.uid} marked DONE.")
      }

      text.startsWith("/suspend") -> {
        val args = parseArgs(text)
        val taskUid = args.firstOrNull()
        if (taskUid == null) {
          sendMessage(baseUrl, chatId, "Usage: /suspend <taskUid>")
          return
        }
        val updated = service.updateTelegramTaskStatus(chatId, taskUid, "SUSPENDED", changedBy = message.from?.username)
        sendMessage(baseUrl, chatId, "Task ${updated.uid} marked SUSPENDED.")
      }

      text.startsWith("/assign") -> {
        val args = parseArgs(text)
        val taskUid = args.getOrNull(0)
        val assignee = args.getOrNull(1)
        if (taskUid == null || assignee == null) {
          sendMessage(baseUrl, chatId, "Usage: /assign <taskUid> <userHandle>")
          return
        }
        val updated = service.assignTelegramTask(chatId, taskUid, assignee)
        sendMessage(baseUrl, chatId, "Task ${updated.uid} assigned to ${assignee.removePrefix("@")}.")
      }

      else -> sendMessage(baseUrl, chatId, "Commands: /start <projectUid>, /tasks, /done <taskUid>, /suspend <taskUid>, /assign <taskUid> <userHandle>")
    }
  }

  private fun parseArgs(text: String): List<String> = text
    .split(Regex("\\s+"))
    .drop(1)
    .filter { it.isNotBlank() }

  private fun sendMessage(baseUrl: String, chatId: Long, text: String) {
    val url = UriComponentsBuilder.fromHttpUrl("$baseUrl/sendMessage")
      .queryParam("chat_id", chatId)
      .queryParam("text", text)
      .build()
      .encode()
      .toUriString()
    restTemplate.getForObject(url, String::class.java)
  }
}
