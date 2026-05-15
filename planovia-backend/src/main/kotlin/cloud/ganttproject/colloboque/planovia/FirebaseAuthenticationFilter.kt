package cloud.ganttproject.colloboque.planovia

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

class FirebaseAuthenticationFilter(
  private val firebaseTokenService: FirebaseTokenService,
  private val repository: PlanoviaRepository
) : OncePerRequestFilter() {

  override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, filterChain: FilterChain) {
    val authHeader = request.getHeader("Authorization")
    if (authHeader != null && (authHeader.startsWith("Bearer ", ignoreCase = true) || authHeader.startsWith("Bearer", ignoreCase = true))) {
      val token = if (authHeader.startsWith("Bearer ", ignoreCase = true)) {
        authHeader.substring(7).trim()
      } else {
        authHeader.substring(6).trim()
      }

      if (token.isNotBlank()) {
        try {
          val user = firebaseTokenService.verifyToken(token)
          repository.upsertVerifiedUser(user)
          
          val authentication = UsernamePasswordAuthenticationToken(
            user,
            null,
            listOf(SimpleGrantedAuthority("ROLE_USER"))
          )
          SecurityContextHolder.getContext().authentication = authentication
        } catch (e: Exception) {
          // Log but continue filter chain without authentication
          logger.error("Firebase authentication failed", e)
        }
      }
    }

    filterChain.doFilter(request, response)
  }
}
