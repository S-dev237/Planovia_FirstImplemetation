package cloud.ganttproject.colloboque.planovia

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

@Configuration
@EnableWebSecurity
class PlanoviaSecurityConfiguration(
  private val firebaseTokenService: FirebaseTokenService,
  private val repository: PlanoviaRepository
) {

  @Bean
  fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
    http
      .csrf { it.disable() }
      .cors { it.configurationSource(corsConfigurationSource()) }
      .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
      .authorizeHttpRequests {
        it.requestMatchers("/api/health", "/api/auth/verify", "/api/auth/login", "/api/auth/signup").permitAll()
        it.requestMatchers("/api/**").authenticated()
        it.anyRequest().permitAll()
      }
      .addFilterBefore(
        FirebaseAuthenticationFilter(firebaseTokenService, repository),
        UsernamePasswordAuthenticationFilter::class.java
      )

    return http.build()
  }

  @Bean
  fun corsConfigurationSource(): UrlBasedCorsConfigurationSource {
    val configuration = CorsConfiguration()
    configuration.allowedOrigins = listOf("*") // Native app, generic allow
    configuration.allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "OPTIONS")
    configuration.allowedHeaders = listOf("Authorization", "Content-Type", "X-Requested-With")
    val source = UrlBasedCorsConfigurationSource()
    source.registerCorsConfiguration("/**", configuration)
    return source
  }
}
