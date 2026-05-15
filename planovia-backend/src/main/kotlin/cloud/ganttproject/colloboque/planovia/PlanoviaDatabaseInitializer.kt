package cloud.ganttproject.colloboque.planovia

import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import org.springframework.jdbc.core.JdbcTemplate

@Component
class PlanoviaDatabaseInitializer(private val repository: PlanoviaRepository, private val jdbcTemplate: JdbcTemplate) {
  @EventListener(ApplicationReadyEvent::class)
  fun initialize() {
    repository.ensureSchema()
    jdbcTemplate.execute("SELECT 1")
  }
}
