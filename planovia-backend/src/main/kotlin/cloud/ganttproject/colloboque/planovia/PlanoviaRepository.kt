package cloud.ganttproject.colloboque.planovia

import org.springframework.dao.EmptyResultDataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant

@Repository
class PlanoviaRepository(private val jdbcTemplate: JdbcTemplate) {
  fun ensureSchema() {
    schemaStatements.forEach { jdbcTemplate.execute(it) }
    jdbcTemplate.execute("ALTER TABLE project_member ADD COLUMN IF NOT EXISTS role TEXT")
    jdbcTemplate.execute("ALTER TABLE project ADD COLUMN IF NOT EXISTS invite_code VARCHAR(32) UNIQUE")
  }

  fun upsertVerifiedUser(user: AuthUserResponse) {
    jdbcTemplate.update(
      """
      INSERT INTO user_account(uid, firebase_uid, display_name, email, telegram_username, telegram_chat_id, role, priority, created_at, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, 0, NOW(), NOW())
      ON CONFLICT (uid) DO UPDATE
      SET firebase_uid = EXCLUDED.firebase_uid,
          display_name = EXCLUDED.display_name,
          email = EXCLUDED.email,
          priority = user_account.priority,
          updated_at = NOW()
      """.trimIndent(),
      user.id,
      user.firebaseUid,
      user.name ?: user.email ?: user.id,
      user.email,
      null,
      null,
      null
    )
  }

  fun upsertProjectExport(principal: AuthUserResponse, payload: ProjectExportPayload): ProjectSummary {
    upsertVerifiedUser(principal)

    jdbcTemplate.update(
      """
      INSERT INTO project(uid, name, description, created_by, created_at, updated_at, last_export_at)
      VALUES (?, ?, ?, ?, NOW(), NOW(), NOW())
      ON CONFLICT (uid) DO UPDATE
      SET name = EXCLUDED.name,
          description = EXCLUDED.description,
          updated_at = NOW(),
          last_export_at = NOW()
      """.trimIndent(),
      payload.project.uid,
      payload.project.name,
      payload.project.description,
      principal.id
    )

    upsertProjectMember(payload.project.uid, principal.id)
    payload.members.forEach { member ->
      upsertUserAccount(
        uid = member.id,
        displayName = member.name,
        email = null,
        firebaseUid = null,
        telegramUsername = member.telegramNumber,
        telegramChatId = null,
        role = member.role,
        priority = member.priority
      )
      upsertProjectMember(payload.project.uid, member.id)
    }

    payload.tasks.forEach { task -> upsertTask(task) }
    payload.dependencies.forEach { dependency -> upsertDependency(payload.project.uid, dependency) }
    payload.customColumns.forEach { customColumn -> upsertCustomColumn(customColumn) }
    payload.assignments.forEach { assignment ->
      upsertAssignment(assignment)
    }

    recordChange(payload.project.uid, principal.id, "export", "Project exported with ${payload.tasks.size} tasks")
    return getProjectSummary(payload.project.uid) ?: error("Project summary not found after export")
  }

  fun listProjectsForUser(userUid: String): List<ProjectSummary> = jdbcTemplate.query(
    """
    SELECT p.uid, p.name, p.description, p.created_by, p.created_at, p.updated_at, p.invite_code,
           COALESCE(task_counts.task_count, 0) AS task_count,
           COALESCE(member_counts.member_count, 0) AS member_count
    FROM project p
    LEFT JOIN (
      SELECT project_uid, COUNT(*) AS task_count
      FROM task
      GROUP BY project_uid
    ) task_counts ON task_counts.project_uid = p.uid
    LEFT JOIN (
      SELECT project_uid, COUNT(*) AS member_count
      FROM project_member
      GROUP BY project_uid
    ) member_counts ON member_counts.project_uid = p.uid
    WHERE p.created_by = ?
       OR EXISTS (
         SELECT 1 FROM project_member pm WHERE pm.project_uid = p.uid AND pm.user_uid = ?
       )
    ORDER BY COALESCE(p.updated_at, p.created_at) DESC, p.uid ASC
    """.trimIndent(),
    projectSummaryRowMapper,
    userUid,
    userUid
  )

  fun getProjectSummary(projectUid: String): ProjectSummary? = try {
    jdbcTemplate.queryForObject(
      """
      SELECT p.uid, p.name, p.description, p.created_by, p.created_at, p.updated_at, p.invite_code,
             COALESCE(task_counts.task_count, 0) AS task_count,
             COALESCE(member_counts.member_count, 0) AS member_count
      FROM project p
      LEFT JOIN (
        SELECT project_uid, COUNT(*) AS task_count
        FROM task
        GROUP BY project_uid
      ) task_counts ON task_counts.project_uid = p.uid
      LEFT JOIN (
        SELECT project_uid, COUNT(*) AS member_count
        FROM project_member
        GROUP BY project_uid
      ) member_counts ON member_counts.project_uid = p.uid
      WHERE p.uid = ?
      """.trimIndent(),
      projectSummaryRowMapper,
      projectUid
    )
  } catch (_: EmptyResultDataAccessException) {
    null
  }

  fun isProjectChef(projectUid: String, userUid: String): Boolean = jdbcTemplate.queryForObject(
    "SELECT CASE WHEN EXISTS (SELECT 1 FROM project WHERE uid = ? AND created_by = ?) THEN TRUE ELSE FALSE END",
    Boolean::class.java, projectUid, userUid
  ) ?: false

  fun listMembers(projectUid: String): List<ProjectMember> = jdbcTemplate.query(
    """
    SELECT u.uid, u.display_name, u.email, pm.role, pm.created_at
    FROM project_member pm
    JOIN user_account u ON u.uid = pm.user_uid
    WHERE pm.project_uid = ?
    ORDER BY pm.created_at ASC
    """.trimIndent(),
    { rs, _ ->
      ProjectMember(
        id = rs.getString("uid"),
        name = rs.getString("display_name"),
        email = rs.getString("email"),
        role = rs.getString("role") ?: "MEMBER",
        joinedAt = rs.getTimestamp("created_at")?.toInstant()
      )
    },
    projectUid
  )

  fun findProjectByInviteCode(code: String): ProjectSummary? = try {
    jdbcTemplate.queryForObject(
      """
      SELECT p.uid, p.name, p.description, p.created_by, p.created_at, p.updated_at, p.invite_code,
             0 AS task_count, 0 AS member_count
      FROM project p
      WHERE p.invite_code = ?
      """.trimIndent(),
      projectSummaryRowMapper,
      code
    )
  } catch (_: EmptyResultDataAccessException) {
    null
  }

  fun updateInviteCode(projectUid: String, code: String) {
    jdbcTemplate.update("UPDATE project SET invite_code = ? WHERE uid = ?", code, projectUid)
  }

  fun findUserByEmail(email: String): String? = try {
    jdbcTemplate.queryForObject("SELECT uid FROM user_account WHERE lower(email) = lower(?)", String::class.java, email)
  } catch (_: EmptyResultDataAccessException) {
    null
  }

  fun hasProjectAccess(projectUid: String, userUid: String): Boolean = jdbcTemplate.queryForObject(
    """
    SELECT CASE WHEN EXISTS (
      SELECT 1 FROM project p
      WHERE p.uid = ?
        AND (p.created_by = ? OR EXISTS (
          SELECT 1 FROM project_member pm WHERE pm.project_uid = p.uid AND pm.user_uid = ?
        ))
    ) THEN TRUE ELSE FALSE END
    """.trimIndent(),
    Boolean::class.java,
    projectUid,
    userUid,
    userUid
  ) ?: false

  fun getProjectTasks(projectUid: String): ProjectTasksResponse? {
    val project = getProjectSummary(projectUid) ?: return null
    val tasks = jdbcTemplate.query(
      """
      SELECT t.uid, t.project_uid, t.num, t.name, t.color, t.shape, t.is_milestone, t.is_project_task,
             t.start_date, t.end_date, t.duration, t.completion, t.priority, t.web_link,
             t.cost_manual_value, t.is_cost_calculated, t.notes, t.cost, t.status
      FROM task t
      WHERE t.project_uid = ?
      ORDER BY t.num ASC, t.uid ASC
      """.trimIndent(),
      taskRowMapper,
      projectUid
    )
    return ProjectTasksResponse(
      project = project,
      tasks = tasks.map { task ->
        task.copy(
          assignments = loadAssignments(task.uid),
          customColumns = loadCustomColumns(task.uid)
        )
      },
      dependencies = loadProjectDependencies(projectUid),
      members = listMembers(projectUid)
    )
  }

  private fun loadProjectDependencies(projectUid: String): List<ProjectDependency> {
    return jdbcTemplate.query(
      "SELECT dependee_uid, dependant_uid, type, lag, hardness FROM task_dependency WHERE project_uid = ?",
      { rs, _ ->
        ProjectDependency(
          dependeeUid = rs.getString("dependee_uid"),
          dependantUid = rs.getString("dependant_uid"),
          type = rs.getString("type"),
          lag = rs.getInt("lag"),
          hardness = rs.getString("hardness")
        )
      },
      projectUid
    )
  }

  fun updateTaskStatus(taskUid: String, status: String, changedBy: String?): TaskView? {
    val task = findTask(taskUid) ?: return null
    jdbcTemplate.update(
      """
      UPDATE task
      SET status = ?, updated_at = NOW()
      WHERE uid = ?
      """.trimIndent(),
      status,
      taskUid
    )
    recordChange(task.projectUid, changedBy, "status", "Task $taskUid changed to $status")
    return findTask(taskUid)
  }

  fun assignTask(taskUid: String, assigneeUserId: String, changedBy: String? = null): TaskView? {
    val task = findTask(taskUid) ?: return null
    upsertUserAccount(
      uid = assigneeUserId,
      displayName = assigneeUserId,
      email = null,
      firebaseUid = null,
      telegramUsername = null,
      telegramChatId = null,
      role = null,
      priority = 0
    )
    upsertProjectMember(task.projectUid, assigneeUserId)
    jdbcTemplate.update(
      """
      INSERT INTO task_assignment(task_uid, user_uid, created_at)
      VALUES (?, ?, NOW())
      ON CONFLICT (task_uid, user_uid) DO NOTHING
      """.trimIndent(),
      taskUid,
      assigneeUserId
    )
    recordChange(task.projectUid, changedBy, "assign", "Task $taskUid assigned to $assigneeUserId")
    return findTask(taskUid)
  }

  fun bindChatToProject(chatId: Long, projectUid: String, linkedBy: String? = null): ProjectBinding? {
    val project = getProjectSummary(projectUid) ?: return null
    jdbcTemplate.update(
      """
      INSERT INTO telegram_chat_binding(chat_id, project_uid, linked_by, linked_at, updated_at)
      VALUES (?, ?, ?, NOW(), NOW())
      ON CONFLICT (chat_id) DO UPDATE
      SET project_uid = EXCLUDED.project_uid,
          linked_by = EXCLUDED.linked_by,
          updated_at = NOW()
      """.trimIndent(),
      chatId,
      projectUid,
      linkedBy
    )
    return ProjectBinding(chatId = chatId, projectUid = project.uid, linkedAt = Instant.now())
  }

  fun getBoundProject(chatId: Long): ProjectBinding? = try {
    jdbcTemplate.queryForObject(
      """
      SELECT chat_id, project_uid, linked_at
      FROM telegram_chat_binding
      WHERE chat_id = ?
      """.trimIndent(),
      { rs, _ ->
        ProjectBinding(
          chatId = rs.getLong("chat_id"),
          projectUid = rs.getString("project_uid"),
          linkedAt = rs.getTimestamp("linked_at")?.toInstant()
        )
      },
      chatId
    )
  } catch (_: EmptyResultDataAccessException) {
    null
  }

  fun findTask(taskUid: String): TaskView? = try {
    jdbcTemplate.queryForObject(
      """
      SELECT t.uid, t.project_uid, t.num, t.name, t.color, t.shape, t.is_milestone, t.is_project_task,
             t.start_date, t.end_date, t.duration, t.completion, t.priority, t.web_link,
             t.cost_manual_value, t.is_cost_calculated, t.notes, t.cost, t.status
      FROM task t
      WHERE t.uid = ?
      """.trimIndent(),
      taskRowMapper,
      taskUid
    )?.copy(
      assignments = loadAssignments(taskUid),
      customColumns = loadCustomColumns(taskUid)
    )
  } catch (_: EmptyResultDataAccessException) {
    null
  }

  fun findUserByHandle(handle: String): String? {
    val normalized = handle.trim().removePrefix("@").lowercase()
    return try {
      jdbcTemplate.queryForObject(
        """
        SELECT uid
        FROM user_account
        WHERE lower(uid) = ?
           OR lower(COALESCE(telegram_username, '')) = ?
           OR lower(display_name) = ?
        ORDER BY uid ASC
        LIMIT 1
        """.trimIndent(),
        String::class.java,
        normalized,
        normalized,
        normalized
      )
    } catch (_: EmptyResultDataAccessException) {
      null
    }
  }

  fun upsertUserAccount(
    uid: String,
    displayName: String,
    email: String?,
    firebaseUid: String?,
    telegramUsername: String?,
    telegramChatId: Long?,
    role: String?,
    priority: Int
  ) {
    jdbcTemplate.update(
      """
      INSERT INTO user_account(uid, firebase_uid, display_name, email, telegram_username, telegram_chat_id, role, priority, created_at, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())
      ON CONFLICT (uid) DO UPDATE
      SET firebase_uid = COALESCE(EXCLUDED.firebase_uid, user_account.firebase_uid),
          display_name = EXCLUDED.display_name,
          email = COALESCE(EXCLUDED.email, user_account.email),
          telegram_username = COALESCE(EXCLUDED.telegram_username, user_account.telegram_username),
          telegram_chat_id = COALESCE(EXCLUDED.telegram_chat_id, user_account.telegram_chat_id),
          role = COALESCE(EXCLUDED.role, user_account.role),
          priority = EXCLUDED.priority,
          updated_at = NOW()
      """.trimIndent(),
      uid,
      firebaseUid,
      displayName,
      email,
      telegramUsername,
      telegramChatId,
      role,
      priority
    )
  }

  fun upsertProjectMember(projectUid: String, userUid: String, role: String = "MEMBER") {
    jdbcTemplate.update(
      """
      INSERT INTO project_member(project_uid, user_uid, role, created_at)
      VALUES (?, ?, ?, NOW())
      ON CONFLICT (project_uid, user_uid) DO UPDATE
      SET role = EXCLUDED.role
      """.trimIndent(),
      projectUid,
      userUid,
      role
    )
  }

  private fun upsertTask(task: ProjectExportTask) {
    jdbcTemplate.update(
      """
      INSERT INTO task(uid, project_uid, num, name, color, shape, is_milestone, is_project_task,
                       start_date, end_date, duration, completion, priority, web_link,
                       cost_manual_value, is_cost_calculated, notes, cost, status, created_at, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?, 'OPEN'), NOW(), NOW())
      ON CONFLICT (uid) DO UPDATE
      SET project_uid = EXCLUDED.project_uid,
          num = EXCLUDED.num,
          name = EXCLUDED.name,
          color = EXCLUDED.color,
          shape = EXCLUDED.shape,
          is_milestone = EXCLUDED.is_milestone,
          is_project_task = EXCLUDED.is_project_task,
          start_date = EXCLUDED.start_date,
          end_date = EXCLUDED.end_date,
          duration = EXCLUDED.duration,
          completion = EXCLUDED.completion,
          priority = EXCLUDED.priority,
          web_link = EXCLUDED.web_link,
          cost_manual_value = EXCLUDED.cost_manual_value,
          is_cost_calculated = EXCLUDED.is_cost_calculated,
          notes = EXCLUDED.notes,
          cost = EXCLUDED.cost,
          status = COALESCE(EXCLUDED.status, task.status),
          updated_at = NOW()
      """.trimIndent(),
      task.uid,
      task.projectUid,
      task.num,
      task.name,
      task.color,
      encodeShape(task.shape),
      task.isMilestone,
      task.isProjectTask,
      task.startDate,
      task.endDate,
      task.duration,
      task.completion,
      task.priority,
      task.webLink,
      task.costManualValue,
      task.isCostCalculated,
      task.notes,
      task.cost,
      task.status
    )
  }

  private fun upsertDependency(projectUid: String, dependency: ProjectExportDependency) {
    jdbcTemplate.update(
      """
      INSERT INTO task_dependency(project_uid, dependee_uid, dependant_uid, type, lag, hardness, created_at, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, NOW(), NOW())
      ON CONFLICT (project_uid, dependee_uid, dependant_uid, type) DO UPDATE
      SET lag = EXCLUDED.lag,
          hardness = EXCLUDED.hardness,
          updated_at = NOW()
      """.trimIndent(),
      projectUid,
      dependency.dependeeUid,
      dependency.dependantUid,
      dependency.type,
      dependency.lag,
      dependency.hardness
    )
  }

  private fun upsertCustomColumn(customColumn: ProjectExportCustomColumnValue) {
    jdbcTemplate.update(
      """
      INSERT INTO task_custom_column(task_uid, column_id, column_value, created_at, updated_at)
      VALUES (?, ?, ?, NOW(), NOW())
      ON CONFLICT (task_uid, column_id) DO UPDATE
      SET column_value = EXCLUDED.column_value,
          updated_at = NOW()
      """.trimIndent(),
      customColumn.taskUid,
      customColumn.columnId,
      customColumn.columnValue
    )
  }

  private fun upsertAssignment(assignment: ProjectExportAssignment) {
    jdbcTemplate.update(
      """
      INSERT INTO task_assignment(task_uid, user_uid, created_at)
      VALUES (?, ?, NOW())
      ON CONFLICT (task_uid, user_uid) DO NOTHING
      """.trimIndent(),
      assignment.taskUid,
      assignment.userId
    )
  }

  private fun loadAssignments(taskUid: String): List<TaskAssignment> = jdbcTemplate.query(
    """
    SELECT ta.task_uid, ta.user_uid, u.display_name, u.telegram_username
    FROM task_assignment ta
    LEFT JOIN user_account u ON u.uid = ta.user_uid
    WHERE ta.task_uid = ?
    ORDER BY COALESCE(u.display_name, ta.user_uid) ASC
    """.trimIndent(),
    { rs, _ ->
      TaskAssignment(
        taskUid = rs.getString("task_uid"),
        userId = rs.getString("user_uid"),
        displayName = rs.getString("display_name"),
        telegramUsername = rs.getString("telegram_username")
      )
    },
    taskUid
  )

  private fun loadCustomColumns(taskUid: String): Map<String, String?> = jdbcTemplate.query(
    """
    SELECT column_id, column_value
    FROM task_custom_column
    WHERE task_uid = ?
    ORDER BY column_id ASC
    """.trimIndent(),
    { rs, _ -> rs.getString("column_id") to rs.getString("column_value") },
    taskUid
  ).toMap()

  private fun recordChange(projectUid: String, actorUid: String?, action: String, detail: String) {
    jdbcTemplate.update(
      """
      INSERT INTO change_log(project_uid, actor_uid, action, detail, created_at)
      VALUES (?, ?, ?, ?, NOW())
      """.trimIndent(),
      projectUid,
      actorUid,
      action,
      detail
    )
  }

  private fun encodeShape(shape: List<Int>?): String? = shape?.joinToString(prefix = "[", postfix = "]")

  private val projectSummaryRowMapper = { rs: ResultSet, _: Int ->
    ProjectSummary(
      uid = rs.getString("uid"),
      name = rs.getString("name"),
      description = rs.getString("description"),
      createdBy = rs.getString("created_by"),
      createdAt = rs.getTimestamp("created_at")?.toInstant(),
      updatedAt = rs.getTimestamp("updated_at")?.toInstant(),
      taskCount = rs.getInt("task_count"),
      memberCount = rs.getInt("member_count"),
      inviteCode = rs.getString("invite_code")
    )
  }

  private val taskRowMapper = { rs: ResultSet, _: Int ->
    TaskView(
      uid = rs.getString("uid"),
      projectUid = rs.getString("project_uid"),
      num = rs.getInt("num"),
      name = rs.getString("name"),
      color = rs.getString("color"),
      shape = decodeShape(rs.getString("shape")),
      isMilestone = rs.getBoolean("is_milestone"),
      isProjectTask = rs.getBoolean("is_project_task"),
      startDate = rs.getString("start_date"),
      endDate = rs.getString("end_date"),
      duration = rs.getInt("duration"),
      completion = rs.getInt("completion"),
      priority = rs.getString("priority"),
      webLink = rs.getString("web_link"),
      costManualValue = rs.getString("cost_manual_value"),
      isCostCalculated = rs.getObject("is_cost_calculated") as Boolean?,
      notes = rs.getString("notes"),
      cost = rs.getString("cost"),
      status = rs.getString("status") ?: "OPEN"
    )
  }

  private fun decodeShape(value: String?): List<Int>? {
    if (value.isNullOrBlank()) {
      return null
    }
    return value.trim()
      .removePrefix("[")
      .removeSuffix("]")
      .split(',')
      .mapNotNull { it.trim().takeIf(String::isNotBlank)?.toIntOrNull() }
      .takeIf { it.isNotEmpty() }
  }

  private val schemaStatements = listOf(
    """
    CREATE TABLE IF NOT EXISTS user_account(
      uid VARCHAR(128) PRIMARY KEY,
      firebase_uid VARCHAR(128) UNIQUE,
      display_name TEXT NOT NULL,
      email TEXT,
      telegram_username TEXT,
      telegram_chat_id BIGINT,
      role TEXT,
      priority INTEGER NOT NULL DEFAULT 0,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS project(
      uid VARCHAR(128) PRIMARY KEY,
      name TEXT NOT NULL,
      description TEXT,
      invite_code VARCHAR(32) UNIQUE,
      created_by VARCHAR(128) REFERENCES user_account(uid),
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      last_export_at TIMESTAMP WITH TIME ZONE
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS project_member(
      project_uid VARCHAR(128) NOT NULL REFERENCES project(uid) ON DELETE CASCADE,
      user_uid VARCHAR(128) NOT NULL REFERENCES user_account(uid) ON DELETE CASCADE,
      role TEXT,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      PRIMARY KEY(project_uid, user_uid)
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS task(
      uid VARCHAR(128) PRIMARY KEY,
      project_uid VARCHAR(128) NOT NULL REFERENCES project(uid) ON DELETE CASCADE,
      num INTEGER NOT NULL,
      name TEXT NOT NULL,
      color TEXT,
      shape TEXT,
      is_milestone BOOLEAN NOT NULL DEFAULT FALSE,
      is_project_task BOOLEAN NOT NULL DEFAULT FALSE,
      start_date TEXT NOT NULL,
      end_date TEXT,
      duration INTEGER NOT NULL DEFAULT 0,
      completion INTEGER NOT NULL DEFAULT 0,
      priority TEXT NOT NULL DEFAULT '',
      web_link TEXT,
      cost_manual_value TEXT,
      is_cost_calculated BOOLEAN,
      notes TEXT,
      cost TEXT,
      status TEXT NOT NULL DEFAULT 'OPEN',
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      UNIQUE(project_uid, num)
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS task_dependency(
      id BIGSERIAL PRIMARY KEY,
      project_uid VARCHAR(128) NOT NULL REFERENCES project(uid) ON DELETE CASCADE,
      dependee_uid VARCHAR(128) NOT NULL REFERENCES task(uid) ON DELETE CASCADE,
      dependant_uid VARCHAR(128) NOT NULL REFERENCES task(uid) ON DELETE CASCADE,
      type TEXT NOT NULL,
      lag INTEGER NOT NULL DEFAULT 0,
      hardness TEXT NOT NULL,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      UNIQUE(project_uid, dependee_uid, dependant_uid, type)
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS task_custom_column(
      id BIGSERIAL PRIMARY KEY,
      task_uid VARCHAR(128) NOT NULL REFERENCES task(uid) ON DELETE CASCADE,
      column_id TEXT NOT NULL,
      column_value TEXT,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      UNIQUE(task_uid, column_id)
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS task_assignment(
      task_uid VARCHAR(128) NOT NULL REFERENCES task(uid) ON DELETE CASCADE,
      user_uid VARCHAR(128) NOT NULL REFERENCES user_account(uid) ON DELETE CASCADE,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      PRIMARY KEY(task_uid, user_uid)
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS change_log(
      id BIGSERIAL PRIMARY KEY,
      project_uid VARCHAR(128) NOT NULL REFERENCES project(uid) ON DELETE CASCADE,
      actor_uid VARCHAR(128) REFERENCES user_account(uid),
      action TEXT NOT NULL,
      detail TEXT NOT NULL,
      created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
    )
    """.trimIndent(),
    """
    CREATE TABLE IF NOT EXISTS telegram_chat_binding(
      chat_id BIGINT PRIMARY KEY,
      project_uid VARCHAR(128) NOT NULL REFERENCES project(uid) ON DELETE CASCADE,
      linked_by VARCHAR(128) REFERENCES user_account(uid),
      linked_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
      updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
    )
    """.trimIndent()
  )
}
