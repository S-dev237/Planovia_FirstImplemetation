package net.sourceforge.ganttproject.planovia.auth

import java.util.prefs.Preferences

object PlanoviaPreferences {
  private val prefs: Preferences = Preferences.userRoot().node("planovia")

  var apiUrl: String
    get() = prefs.get("apiUrl", System.getenv("PLANOVIA_API_URL") ?: "http://127.0.0.1:8080")
    set(value) = prefs.put("apiUrl", value)

  var authUrl: String
    get() = prefs.get("authUrl", System.getenv("PLANOVIA_AUTH_URL") ?: "https://planovia-5f1e3.firebaseapp.com/")
    set(value) = prefs.put("authUrl", value)

  var authToken: String
    get() = prefs.get("authToken", System.getenv("PLANOVIA_TOKEN") ?: "")
    set(value) = prefs.put("authToken", value)

  var userId: String?
    get() = prefs.get("auth.userId", null)
    set(v) = if (v == null) prefs.remove("auth.userId") else prefs.put("auth.userId", v)

  var cloudSyncEnabled: Boolean
    get() = prefs.getBoolean("cloud.sync.enabled", false)
    set(value) = prefs.putBoolean("cloud.sync.enabled", value)

  var userName: String
    get() = prefs.get("userName", "")
    set(value) = prefs.put("userName", value)

  var lastProjectUid: String
    get() = prefs.get("lastProjectUid", "")
    set(value) = prefs.put("lastProjectUid", value)

  var hiddenProjectIds: Set<String>
    get() = prefs.get("hiddenProjectIds", "")
      .split(',')
      .map(String::trim)
      .filter(String::isNotBlank)
      .toSet()
    set(value) = prefs.put("hiddenProjectIds", value.joinToString(","))
}
