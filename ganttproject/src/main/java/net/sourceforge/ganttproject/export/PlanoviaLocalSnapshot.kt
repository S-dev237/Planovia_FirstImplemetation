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

import net.sourceforge.ganttproject.IGanttProject
import net.sourceforge.ganttproject.storage.LazyProjectDatabaseProxy
import java.sql.Timestamp
import java.time.Instant

internal object PlanoviaLocalSnapshot {
  fun sync(project: IGanttProject, projectUid: String) {
    val database = project.projectDatabase as? LazyProjectDatabaseProxy ?: return
    val createdBy = System.getenv("PLANOVIA_USER_ID")?.trim()?.ifBlank { null }

    database.createConnection().use { connection ->
      connection.autoCommit = false
      try {
        connection.prepareStatement(
          """
            merge into Project (uid, name, description, last_export, created_by)
            key(uid)
            values (?, ?, ?, ?, ?)
          """.trimIndent()
        ).use { statement ->
          statement.setString(1, projectUid)
          statement.setString(2, project.projectName)
          statement.setString(3, project.description.ifBlank { null })
          statement.setTimestamp(4, Timestamp.from(Instant.now()))
          statement.setString(5, createdBy)
          statement.executeUpdate()
        }

        connection.prepareStatement("update Task set project_uid = ?").use { statement ->
          statement.setString(1, projectUid)
          statement.executeUpdate()
        }

        connection.prepareStatement("delete from TaskAssignment").use { it.executeUpdate() }
        connection.prepareStatement("delete from UserAccount").use { it.executeUpdate() }

        connection.prepareStatement(
          """
            insert into UserAccount (id, name, telegram_number, priority, role)
            values (?, ?, ?, ?, ?)
          """.trimIndent()
        ).use { statement ->
          project.humanResourceManager.resources.forEach { resource ->
            statement.setString(1, resource.id.toString())
            statement.setString(2, resource.name)
            statement.setString(3, resource.phone.ifBlank { null })
            statement.setInt(4, 0)
            statement.setString(5, resource.role?.name ?: "MEMBER")
            statement.addBatch()
          }
          statement.executeBatch()
        }

        connection.prepareStatement(
          """
            insert into TaskAssignment (task_uid, user_id)
            values (?, ?)
          """.trimIndent()
        ).use { statement ->
          project.taskManager.tasks.forEach { task ->
            task.assignments.forEach { assignment ->
              statement.setString(1, task.uid)
              statement.setString(2, assignment.resource.id.toString())
              statement.addBatch()
            }
          }
          statement.executeBatch()
        }

        connection.commit()
      } catch (e: Exception) {
        connection.rollback()
        throw e
      } finally {
        connection.autoCommit = true
      }
    }
  }
}
