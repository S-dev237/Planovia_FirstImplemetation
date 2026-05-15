package cloud.ganttproject.colloboque.planovia

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Bean

@SpringBootApplication
@EnableScheduling
class PlanoviaBackendApplication {
  @Bean
  fun initDatabase(repository: PlanoviaRepository) = CommandLineRunner {
    repository.ensureSchema()
  }
}

fun main(args: Array<String>) {
  runApplication<PlanoviaBackendApplication>(*args)
}
