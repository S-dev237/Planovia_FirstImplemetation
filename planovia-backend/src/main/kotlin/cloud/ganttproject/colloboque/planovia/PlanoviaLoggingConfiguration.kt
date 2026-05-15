package cloud.ganttproject.colloboque.planovia

import jakarta.servlet.Filter
import jakarta.servlet.FilterChain
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletResponse
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component

@Configuration
class PlanoviaLoggingConfiguration {
    private val logger = LoggerFactory.getLogger(PlanoviaLoggingConfiguration::class.java)

    @Bean
    fun requestLoggingFilter(): Filter = Filter { request, response, chain ->
        val req = request as HttpServletRequest
        logger.info(">>> Incoming Request: ${req.method} ${req.requestURI}")
        chain.doFilter(request, response)
    }

    @Bean
    fun startupLogger(): CommandLineRunner = CommandLineRunner {
        logger.info("========================================")
        logger.info("PLANOWIA BACKEND IS UP AND READY")
        logger.info("Listening on port 8080")
        logger.info("========================================")
    }
}
