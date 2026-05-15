package cloud.ganttproject.colloboque.planovia

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.web.client.RestTemplate
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import javax.sql.DataSource

@Configuration
class PlanoviaConfiguration(
  private val environment: Environment
) : WebMvcConfigurer {
  
  @Bean
  fun dataSource(): DataSource {
    val jdbcUrl = resolveJdbcUrl()
    val config = HikariConfig().apply {
      this.jdbcUrl = jdbcUrl
      username = environment.getProperty("PLANOVIA_DB_USER") ?: environment.getProperty("DB_USER") ?: environment.getProperty("PGUSER") ?: "postgres"
      password = environment.getProperty("PLANOVIA_DB_PASSWORD") ?: environment.getProperty("DB_PASSWORD") ?: environment.getProperty("PGPASSWORD") ?: ""
      driverClassName = if (jdbcUrl.contains(":h2:")) "org.h2.Driver" else "org.postgresql.Driver"
      maximumPoolSize = 8
      minimumIdle = 1
      poolName = "planovia"
    }
    return HikariDataSource(config)
  }

  @Bean
  fun jdbcTemplate(dataSource: DataSource): JdbcTemplate = JdbcTemplate(dataSource)

  @Bean
  fun restTemplate(): RestTemplate = RestTemplate()

  private fun resolveJdbcUrl(): String {
    environment.getProperty("PLANOVIA_JDBC_URL")?.takeIf { it.isNotBlank() }?.let { return it }
    environment.getProperty("DATABASE_URL")?.takeIf { it.isNotBlank() }?.let { return normalizeDatabaseUrl(it) }

    val host = environment.getProperty("PLANOVIA_DB_HOST") ?: environment.getProperty("DB_HOST") ?: environment.getProperty("PGHOST") ?: "dpg-d8334unavr4c73815eh0-a.virginia-postgres.render.com"
    val port = environment.getProperty("PLANOVIA_DB_PORT") ?: environment.getProperty("DB_PORT") ?: environment.getProperty("PGPORT") ?: "5432"
    val database = environment.getProperty("PLANOVIA_DB_NAME") ?: environment.getProperty("DB_NAME") ?: "planovia_base"
    
    // Check if we are using the Render host and provide credentials if they aren't in env
    if (host.contains("render.com") && environment.getProperty("PLANOVIA_DB_PASSWORD").isNullOrBlank() && environment.getProperty("PGPASSWORD").isNullOrBlank()) {
         return "jdbc:postgresql://$host:$port/$database?user=planovia_base_user&password=MyVArFsEshN2HTniSxWyzNq99gXD9dJU&ssl=true&sslmode=require&sslfactory=org.postgresql.ssl.NonValidatingFactory"
    }

    return "jdbc:postgresql://$host:$port/$database"
  }

  private fun normalizeDatabaseUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.startsWith("jdbc:postgresql:")) {
      return trimmed
    }
    if (!trimmed.startsWith("postgres://") && !trimmed.startsWith("postgresql://")) {
      return trimmed
    }
    val withoutScheme = trimmed.substringAfter("//")
    val credentialsAndHost = withoutScheme.substringBefore("?")
    val path = credentialsAndHost.substringAfter("@", credentialsAndHost).substringAfter("/", "")
    val hostPart = credentialsAndHost.substringAfter("@", credentialsAndHost).substringBefore("/")
    val credentials = credentialsAndHost.substringBefore("@", "")
    val userName = if (credentials.isBlank()) "" else credentials.substringBefore(":")
    val password = if (credentials.isBlank()) "" else credentials.substringAfter(":", "")
    val jdbcHost = hostPart
    val jdbcUrl = buildString {
      append("jdbc:postgresql://")
      append(jdbcHost)
      append("/")
      append(path)
      if (userName.isNotBlank()) {
        append("?user=")
        append(userName)
      }
      if (password.isNotBlank()) {
        append(if (userName.isNotBlank()) "&password=" else "?password=")
        append(password)
      }
    }
    return jdbcUrl
  }
}
