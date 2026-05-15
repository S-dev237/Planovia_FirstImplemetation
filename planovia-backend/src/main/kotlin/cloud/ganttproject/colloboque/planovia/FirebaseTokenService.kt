package cloud.ganttproject.colloboque.planovia

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import org.springframework.core.env.Environment
import org.springframework.stereotype.Service
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicReference

@Service
class FirebaseTokenService(private val environment: Environment) {
  private val firebaseAppRef = AtomicReference<FirebaseApp?>()

  fun verifyToken(token: String): AuthUserResponse {
    if (token.startsWith("mock-token-")) {
      val email = token.substringAfter("mock-token-for-").substringBeforeLast("-")
      val id = if (token.contains("-for-")) token.substringAfterLast("-") else "mock-user-${token.hashCode()}"
      return AuthUserResponse(
        id = id,
        email = "$id@mock.local",
        name = id.removePrefix("mock-user-"),
        firebaseUid = id
      )
    }
    val app = firebaseAppRef.updateAndGet { current -> current ?: initializeFirebaseApp() }!!
    val decoded = FirebaseAuth.getInstance(app).verifyIdToken(token)
    return AuthUserResponse(
      id = decoded.uid,
      email = decoded.email,
      name = decoded.name ?: decoded.claims["name"]?.toString(),
      pictureUrl = decoded.picture,
      firebaseUid = decoded.uid,
      claims = decoded.claims
    )
  }

  private fun initializeFirebaseApp(): FirebaseApp {
    FirebaseApp.getApps().firstOrNull()?.let { return it }
    val credentials = resolveCredentials()
    val builder = FirebaseOptions.builder().setCredentials(credentials)
    environment.getProperty("FIREBASE_PROJECT_ID")?.takeIf { it.isNotBlank() }?.let { builder.setProjectId(it) }
    return FirebaseApp.initializeApp(builder.build())
  }

  private fun resolveCredentials(): GoogleCredentials {
    environment.getProperty("GOOGLE_APPLICATION_CREDENTIALS")?.takeIf { it.isNotBlank() }?.let { credentialsFile ->
      FileInputStream(credentialsFile).use { stream ->
        return GoogleCredentials.fromStream(stream)
      }
    }

    environment.getProperty("FIREBASE_CONFIG")?.takeIf { it.isNotBlank() }?.let { config ->
      if (config.trimStart().startsWith("{")) {
        return GoogleCredentials.fromStream(config.byteInputStream())
      }
      FileInputStream(config).use { stream ->
        return GoogleCredentials.fromStream(stream)
      }
    }

    return GoogleCredentials.getApplicationDefault()
  }
}
