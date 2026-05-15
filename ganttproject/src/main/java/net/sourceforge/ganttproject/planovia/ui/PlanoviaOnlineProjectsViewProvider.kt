package net.sourceforge.ganttproject.planovia.ui

import biz.ganttproject.app.PlanoviaBranding
import biz.ganttproject.storage.cloud.GPCloudOptions
import biz.ganttproject.storage.cloud.CloudStatus
import biz.ganttproject.core.option.GPOption
import biz.ganttproject.storage.cloud.HttpServerImpl
import javafx.beans.property.SimpleBooleanProperty
import javafx.beans.property.SimpleStringProperty
import javafx.collections.FXCollections
import javafx.application.Platform
import javafx.geometry.Insets
import javafx.geometry.Orientation
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.*
import javafx.scene.image.ImageView
import javafx.scene.layout.*
import javafx.scene.Scene
import javafx.scene.web.WebView
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.StageStyle
import javafx.scene.control.Separator
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import de.jensd.fx.glyphs.fontawesome.FontAwesomeIcon
import de.jensd.fx.glyphs.fontawesome.FontAwesomeIconView
import net.sourceforge.ganttproject.IGanttProject
import net.sourceforge.ganttproject.action.GPAction
import net.sourceforge.ganttproject.chart.Chart
import net.sourceforge.ganttproject.chart.ChartSelection
import net.sourceforge.ganttproject.chart.ChartSelectionListener
import net.sourceforge.ganttproject.gui.UIFacade
import net.sourceforge.ganttproject.planovia.api.*
import net.sourceforge.ganttproject.planovia.auth.PlanoviaPreferences
import org.eclipse.core.runtime.IAdaptable
import java.awt.image.BufferedImage
import java.awt.Color
import biz.ganttproject.core.time.GanttCalendar
import java.util.*
import javax.swing.Action
import javax.swing.SwingUtilities

class PlanoviaOnlineProjectsViewProvider(
  private val project: IGanttProject,
  private val uiFacade: UIFacade
) : net.sourceforge.ganttproject.gui.view.ViewProvider {
  override val id: String = "planoviaOnline"
  override val options: List<GPOption<*>> = emptyList()
  override val selection: ChartSelection = ChartSelection.EMPTY
  override val chart: Chart = PlanoviaChartStub()
  override val createAction: GPAction = NoopAction()
  override val deleteAction: GPAction = NoopAction()
  override val propertiesAction: GPAction = NoopAction()
  override val refresh: () -> Unit = { refreshProjects() }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val apiClient = PlanoviaApiClient()
  private val authHttpd = HttpServerImpl().apply {
    onTokenReceived = { token, _, userId, _ ->
      Platform.runLater {
        if (!token.isNullOrBlank()) {
          verifyAndPersistToken(token, userId)
        }
        authStage?.close()
      }
    }
    start()
  }

  private val root = BorderPane()
  private val busy = SimpleBooleanProperty(false)
  private val statusMessage = SimpleStringProperty("")
  private val authenticated = SimpleBooleanProperty(false)
  private val currentUser = SimpleStringProperty("")

  init {
      javafx.application.Platform.runLater {
          refreshAuthUi()
      }
  }

  private val projects = FXCollections.observableArrayList<RemoteProjectSummary>()
  private val tasks = FXCollections.observableArrayList<RemoteTaskSummary>()
  private val members = FXCollections.observableArrayList<RemoteProjectMember>()
  private val projectList = ListView(projects)
  private val taskTable = TableView(tasks)
  private val memberTable = TableView(members)
  private val taskTitle = Label("Aucun projet en ligne sélectionné")
  private val authStateLabel = Label()
  private val statusLabel = Label().apply {
    textProperty().bind(statusMessage)
    styleClass.add("status-label")
  }
  private val contentPane = SplitPane()
  private val authenticatedPane = BorderPane()
  private val unauthenticatedPane = VBox(12.0)
  private companion object {
    @Volatile
    private var authStage: Stage? = null
    @Volatile
    private var lastAuthOpened: Long = 0
    @Volatile
    private var lastErrorMessage: String = ""
    @Volatile
    private var lastErrorTime: Long = 0
    private val authOpening = java.util.concurrent.atomic.AtomicBoolean(false)
  }

  private var uiBuilt = false

  override val node: Node
    get() {
      if (!uiBuilt) {
        buildUi()
      }
      return root
    }

  private fun buildUi() {
    if (uiBuilt) return
    uiBuilt = true
    root.stylesheets.addAll(
      "/biz/ganttproject/app/buttons.css",
      "/biz/ganttproject/app/PlanoviaOnlineProjects.css"
    )
    root.styleClass.add("planovia-online-root")
    root.top = createHeader()
    root.bottom = statusLabel
    configureProjectList()
    configureTaskTable()
    configureMemberTable()
    
    val rightPane = VBox(10.0, 
      taskTitle.apply { styleClass.add("section-title") },
      SplitPane(taskTable, memberTable).apply { orientation = Orientation.VERTICAL; setDividerPosition(0, 0.7) }
    ).apply { padding = Insets(0.0, 0.0, 0.0, 10.0) }
    
    contentPane.items.setAll(projectList, rightPane)
    contentPane.setDividerPosition(0, 0.25)

    root.center = VBox(20.0, createConnectionCard(), authenticatedPane, unauthenticatedPane).apply {
      padding = Insets(24.0)
      isFillWidth = true
    }
    refreshAuthUi()
    if (PlanoviaPreferences.authToken.isNotBlank()) {
      refreshProjects()
    } else {
      setStatus("Configurez Planovia puis authentifiez-vous pour charger les projets en ligne.")
    }
  }

  private fun createHeader(): Node {
    val title = Label("Planovia").apply { styleClass.add("view-title") }
    val subtitle = Label("Espace de collaboration en ligne").apply { styleClass.add("view-subtitle") }
    val userPill = Label().apply {
      textProperty().bind(currentUser)
      styleClass.add("user-pill")
      visibleProperty().bind(currentUser.isNotEmpty)
      managedProperty().bind(currentUser.isNotEmpty)
    }

    val refreshButton = actionButton("Actualiser", "Recharge les projets et les tâches depuis l'API Planovia.", attention = false) {
      refreshProjects()
    }.apply {
      disableProperty().bind(busy)
      visibleProperty().bind(authenticated)
      managedProperty().bind(authenticated)
    }

    val exportButton = actionButton("Exporter ce projet", "Synchronise le projet local actuel vers Planovia et notifie sur Telegram.", attention = true) {
      exportCurrentProject()
    }.apply {
      disableProperty().bind(busy)
      visibleProperty().bind(authenticated)
      managedProperty().bind(authenticated)
    }

    val signOutButton = actionButton("Déconnexion", "Supprime votre session locale.") {
      clearAuthentication()
    }.apply {
      visibleProperty().bind(authenticated)
      managedProperty().bind(authenticated)
    }

    val cloudToggle = ToggleButton("Mode Cloud").apply {
      styleClass.add("cloud-toggle")
      tooltip = Tooltip("Activer la synchronisation automatique vers le cloud Planovia.")
      visibleProperty().bind(authenticated)
      managedProperty().bind(authenticated)
      isSelected = PlanoviaPreferences.cloudSyncEnabled
      selectedProperty().addListener { _, _, selected ->
          PlanoviaPreferences.cloudSyncEnabled = selected
          if (selected) {
              setStatus("Synchronisation Cloud activée.")
          } else {
              setStatus("Synchronisation Cloud désactivée.")
          }
      }
    }

    val collaboratorsButton = Button().apply {
      graphic = FontAwesomeIconView(FontAwesomeIcon.USER_PLUS, "16")
      tooltip = Tooltip("Gérer les collaborateurs et les invitations")
      styleClass.add("btn-regular")
      disableProperty().bind(projectList.selectionModel.selectedItemProperty().isNull)
      visibleProperty().bind(authenticated)
      managedProperty().bind(authenticated)
      setOnAction { openCollaboratorsDialog() }
    }

    val joinByCodeButton = actionButton("Rejoindre par code", "Saisir un code d'invitation (ABCD-1234)", attention = false) {
      showJoinByCodeDialog()
    }.apply {
      disableProperty().bind(busy)
      visibleProperty().bind(authenticated)
      managedProperty().bind(authenticated)
    }

    return HBox(
      18.0,
      VBox(2.0, title, subtitle).apply { alignment = Pos.CENTER_LEFT },
      Region().apply { HBox.setHgrow(this, Priority.ALWAYS) },
      HBox(10.0, cloudToggle, joinByCodeButton, collaboratorsButton, userPill, refreshButton, exportButton, signOutButton).apply { alignment = Pos.CENTER_RIGHT }
    ).apply {
      alignment = Pos.CENTER_LEFT
      padding = Insets(16.0, 24.0, 16.0, 24.0)
      styleClass.add("view-header")
    }
  }

  private val authContainer = StackPane()

  private fun createConnectionCard(): Node {
    refreshAuthUi()
    return authContainer
  }

  private fun configureProjectList() {
    projectList.placeholder = Label("Aucun projet en ligne")
    projectList.selectionModel.selectedItemProperty().addListener { _, _, project ->
      if (project == null) {
        tasks.clear()
        members.clear()
        taskTitle.text = "Aucun projet en ligne sélectionné"
      } else {
        PlanoviaPreferences.lastProjectUid = project.uid
        taskTitle.text = "${project.name} (Code d'invitation : ${project.inviteCode ?: "N/A"})"
        refreshTasks(project.uid)
        refreshMembers(project.uid)
      }
    }
    projectList.setOnMouseClicked { event ->
      if (event.clickCount == 2) {
        val selected = projectList.selectionModel.selectedItem
        if (selected != null) {
           loadOnlineProject(selected.uid)
        }
      }
    }
    projectList.setCellFactory {
      object : ListCell<RemoteProjectSummary>() {
        override fun updateItem(item: RemoteProjectSummary?, empty: Boolean) {
          super.updateItem(item, empty)
          text = if (empty || item == null) null else item.name
          contextMenu = if (empty || item == null) null else ContextMenu(
            MenuItem("Quitter le projet").apply {
              setOnAction {
                hideProject(item)
              }
            }
          )
        }
      }
    }
  }

  private fun configureTaskTable() {
    taskTable.columnResizePolicy = TableView.CONSTRAINED_RESIZE_POLICY_SUBSEQUENT_COLUMNS
    taskTable.placeholder = Label("Sélectionnez un projet pour voir ses tâches.")

    taskTable.columns.add(createColumn<RemoteTaskSummary>("Tâche") { it.name })
    taskTable.columns.add(createColumn<RemoteTaskSummary>("Statut") { it.status })
    taskTable.columns.add(createColumn<RemoteTaskSummary>("Assigné à") { it.assignee ?: "—" })
    taskTable.columns.add(createColumn<RemoteTaskSummary>("Avancement") { it.completion?.let { value -> "$value%" } ?: "—" })
  }

  private fun configureMemberTable() {
    memberTable.columnResizePolicy = TableView.CONSTRAINED_RESIZE_POLICY_SUBSEQUENT_COLUMNS
    memberTable.placeholder = Label("Aucun membre visible.")
    memberTable.columns.add(createColumn<RemoteProjectMember>("Membre") { it.name })
    memberTable.columns.add(createColumn<RemoteProjectMember>("Rôle") { it.role })
    memberTable.columns.add(createColumn<RemoteProjectMember>("ID") { it.id })
    memberTable.columns.add(createColumn<RemoteProjectMember>("Email") { it.email ?: "—" })
  }

  private fun <T> createColumn(title: String, value: (T) -> String): TableColumn<T, String> =
    TableColumn<T, String>(title).apply {
      cellValueFactory = javafx.util.Callback { cell ->
        SimpleStringProperty(value(cell.value))
      }
    }

  private var refreshing = false
  private fun refreshAuthUi() {
    if (refreshing) return
    refreshing = true
    try {
        val token = PlanoviaPreferences.authToken
        val name = PlanoviaPreferences.userName
        val userId = PlanoviaPreferences.userId ?: "unknown"
        
        println("[Planovia] refreshAuthUi: token.length=${token.length}, name='$name', userId='$userId'")
        
        authenticated.value = token.isNotBlank() && name.isNotBlank()
        currentUser.value = if (authenticated.value) name else ""
        PlanoviaExportAction.AUTHENTICATED.value = authenticated.value
        
        println("[Planovia] authenticated.value=${authenticated.value}")

    val gpOptions = biz.ganttproject.storage.cloud.GPCloudOptions
    if (authenticated.value) {
        if (gpOptions.authToken.value != token) gpOptions.authToken.value = token
        if (gpOptions.userId.value != userId) gpOptions.userId.value = userId
        if (gpOptions.validity.value.isBlank()) {
          gpOptions.validity.value = (System.currentTimeMillis() / 1000 + 3600 * 24 * 365).toString()
        }
        if (gpOptions.cloudStatus.value != biz.ganttproject.storage.cloud.CloudStatus.CONNECTED) {
            println("[Planovia] Transitioning cloudStatus to CONNECTED")
            gpOptions.cloudStatus.value = biz.ganttproject.storage.cloud.CloudStatus.CONNECTED
        }
    } else {
        if (gpOptions.cloudStatus.value != biz.ganttproject.storage.cloud.CloudStatus.DISCONNECTED) {
            println("[Planovia] Transitioning cloudStatus to DISCONNECTED")
            biz.ganttproject.storage.cloud.GPCloudOptions.cloudStatus.value = biz.ganttproject.storage.cloud.CloudStatus.DISCONNECTED
        }
    }

    if (authenticated.value) {
        authContainer.children.setAll(createAuthenticatedInfoCard())
    } else {
        authContainer.children.setAll(createLoginPage())
    }

    authenticatedPane.center = contentPane
    authenticatedPane.isVisible = authenticated.value
    authenticatedPane.isManaged = authenticated.value
    unauthenticatedPane.isVisible = !authenticated.value
    unauthenticatedPane.isManaged = !authenticated.value
    } finally {
        refreshing = false
    }
  }

  private fun createAuthenticatedInfoCard(): Node {
      return VBox(10.0,
          Label("Session active").apply { styleClass.add("section-title") },
          Label("Vous avez accès à vos projets distants. La synchronisation manuelle et le mode Cloud sont disponibles.")
              .apply { isWrapText = true; styleClass.add("section-help") }
      ).apply {
          styleClass.addAll("card", "auth-info-card")
          padding = Insets(16.0)
      }
  }

  private fun createLoginPage(): Node {
      val emailField = TextField().apply { promptText = "Email" }
      val passField = PasswordField().apply { promptText = "Mot de passe" }
      val loginBtn = actionButton("Connexion", "Se connecter à votre compte Planovia", attention = true) {
          performLogin(emailField.text, passField.text)
      }
      val registerBtn = actionButton("S'inscrire", "Créer un compte sur le site Planovia") {
          val authUrl = PlanoviaPreferences.authUrl
          if (authUrl.isNotBlank()) {
            openAuthenticationWindow(authUrl)
          } else {
              showError("L'URL d'authentification n'est pas configurée.")
          }
      }
      val signupLink = Hyperlink("Test: Inscription via l'app").apply {
          setOnAction { authContainer.children.setAll(createSignupPage()) }
      }

      return VBox(15.0,
          Label("Connexion Planovia").apply { styleClass.add("section-title") },
          VBox(8.0, Label("Email"), emailField, Label("Mot de passe"), passField),
          HBox(10.0, loginBtn, registerBtn, signupLink).apply { alignment = Pos.CENTER_LEFT }
      ).apply {
          styleClass.add("card")
          padding = Insets(24.0)
          minWidth = 500.0
          maxWidth = 600.0
      }
  }

  private fun createSignupPage(): Node {
      val emailField = TextField().apply { promptText = "Email" }
      val passField = PasswordField().apply { promptText = "Mot de passe" }
      val confirmPassField = PasswordField().apply { promptText = "Confirmer le mot de passe" }
      val signupBtn = actionButton("Créer un compte", "S'inscrire sur Planovia", attention = true) {
          if (passField.text != confirmPassField.text) {
              showError("Les mots de passe ne correspondent pas.")
          } else {
              performSignup(emailField.text, passField.text)
          }
      }
      val loginLink = Hyperlink("Déjà un compte ? Se connecter").apply {
          setOnAction { authContainer.children.setAll(createLoginPage()) }
      }

      return VBox(15.0,
          Label("Inscription Planovia").apply { styleClass.add("section-title") },
          VBox(8.0, Label("Email"), emailField, Label("Mot de passe"), passField, Label("Confirmer"), confirmPassField),
          HBox(10.0, signupBtn, loginLink).apply { alignment = Pos.CENTER_LEFT }
      ).apply {
          styleClass.add("card")
          padding = Insets(24.0)
          minWidth = 500.0
          maxWidth = 600.0
      }
  }

  private fun performLogin(email: String, pass: String) {
      if (email.isBlank() || pass.isBlank()) return
      busy.value = true
      setStatus("Connexion Planovia en cours…")
      scope.launch {
          runCatching {
              withContext(Dispatchers.IO) {
                  apiClient.login(PlanoviaPreferences.apiUrl, email, pass)
              }
          }.onSuccess { resp ->
              PlanoviaPreferences.authToken = resp.token
              PlanoviaPreferences.userName = resp.user.name ?: resp.user.email ?: email
              javafx.application.Platform.runLater {
                  currentUser.set(PlanoviaPreferences.userName)
                  setStatus("Bienvenue, ${PlanoviaPreferences.userName} !")
                  val alert = Alert(Alert.AlertType.INFORMATION, "Connexion réussie ! Vos projets Planovia sont maintenant synchronisés.", ButtonType.OK)
                  alert.headerText = "Succès Planovia"
                  alert.show()
                  refreshAuthUi()
                  refreshProjects()
              }
          }.onFailure {
              showError("Erreur de connexion : ${it.message}")
          }
          busy.value = false
      }
  }

  private fun performSignup(email: String, pass: String) {
      if (email.isBlank() || pass.isBlank()) return
      busy.value = true
      setStatus("Création de votre compte Planovia…")
      scope.launch {
          runCatching {
              withContext(Dispatchers.IO) {
                  apiClient.signup(PlanoviaPreferences.apiUrl, email, pass)
              }
          }.onSuccess {
              setStatus("Compte créé ! Connexion en cours…")
              performLogin(email, pass)
          }.onFailure {
              showError("Erreur d'inscription : ${it.message}")
          }
          busy.value = false
      }
  }

  private fun openAuthenticationWindow(authUrl: String) {
    val authWithCallback = appendCallbackPort(authUrl, authHttpd.listeningPort)
    // Prevent rapid repeated openings across multiple provider instances
    val now = System.currentTimeMillis()
    if (now - lastAuthOpened < 1000) {
      // recently opened, bring to front if exists
      authStage?.toFront()
      return
    }

    synchronized(PlanoviaOnlineProjectsViewProvider::class.java) {
      if (authStage?.isShowing == true) {
        authStage?.toFront()
        lastAuthOpened = System.currentTimeMillis()
        return
      }
      // ensure only one thread proceeds to open the window
      if (!authOpening.compareAndSet(false, true)) {
        authStage?.toFront()
        lastAuthOpened = System.currentTimeMillis()
        return
      }

      // Log caller to help diagnose who triggers repeated opens
      try {
        val trace = Exception("auth-open-trace").stackTrace
        println("[Planovia] openAuthenticationWindow called (thread=${Thread.currentThread().name}) by ${trace.getOrNull(2)}")
      } catch (e: Exception) {
        // ignore
      }

      val webView = WebView().apply {
        engine.load(authWithCallback)
      }

      authStage = Stage().apply {
        initModality(Modality.NONE)
        title = "Planovia"
        scene = Scene(StackPane(webView), 980.0, 760.0)
        setOnCloseRequest {
          authStage = null
          authOpening.set(false)
        }
        show()
      }
      // in case the stage is closed via other means, ensure flag cleared
      lastAuthOpened = System.currentTimeMillis()
      // schedule a safety reset after 10s
      scope.launch {
        delay(10000)
        authOpening.set(false)
      }
    }
  }

  private fun appendCallbackPort(authUrl: String, callbackPort: Int): String {
    val separator = if (authUrl.contains('?')) "&" else "?"
    return "$authUrl${separator}callback=$callbackPort"
  }

  internal fun exportCurrentProject() {
    val apiUrl = PlanoviaPreferences.apiUrl
    val token = PlanoviaPreferences.authToken
    if (apiUrl.isBlank() || token.isBlank()) {
      showError("Authentifiez-vous d'abord à Planovia pour exporter.")
      return
    }
    busy.value = true
    setStatus("Préparation de l'export du projet local…")
    scope.launch {
      runCatching {
        val payload = collectProjectData()
        withContext(Dispatchers.IO) {
          apiClient.exportProject(apiUrl, token, payload)
        }
      }.onSuccess {
        setStatus("Projet exporté avec succès vers Planovia !")
        refreshProjects()
        
        val assignedNames = project.taskManager.tasks
            .flatMap { it.assignments.toList() }
            .map { it.resource.name }
            .distinct()
            .joinToString(", ")
            
        val notificationText = StringBuilder()
            .append("🚀 *Mise à jour Planovia* : Le projet `${project.projectName}` a été synchronisé par `${PlanoviaPreferences.userName}`.")
        
        if (assignedNames.isNotBlank()) {
            notificationText.append("\n👥 *Membres concernés* : $assignedNames")
        }
        
        notifyTelegram(notificationText.toString())
      }.onFailure {
        showError("Échec de l'export : ${it.message ?: "erreur inconnue"}")
      }
      busy.value = false
    }
  }

  private fun notifyTelegram(message: String) {
    scope.launch(Dispatchers.IO) {
        val botToken = "8622139031:AAFvdMSowwjmAsIVmWcRrmFh-fA0WTYukS8"
        val chatId = "-1002399956950"
        try {
            apiClient.sendTelegramMessage(botToken, chatId, message)
        } catch (e: Exception) {
            println("Telegram notification failed: ${e.message}")
        }
    }
  }

  private fun collectProjectData(): JsonObject {
    val projectUid = PlanoviaPreferences.lastProjectUid ?: project.projectName.hashCode().toString()
    return buildJsonObject {
      put("project", buildJsonObject {
        put("uid", projectUid)
        put("name", project.projectName)
        put("description", project.description ?: "")
      })
      put("tasks", buildJsonArray {
        project.taskManager.tasks.forEach { task ->
          add(buildJsonObject {
            put("uid", task.uid)
            put("projectUid", projectUid)
            put("num", task.taskID)
            put("name", task.name)
            put("startDate", task.start?.toXMLString() ?: "")
            put("completion", task.completionPercentage)
            put("status", if (task.completionPercentage == 100) "DONE" else "IN_PROGRESS")
            task.duration?.let { put("duration", it.length) }
            put("isMilestone", task.isMilestone)
            put("notes", task.notes ?: "")
          })
        }
      })
      put("dependencies", buildJsonArray {
          project.taskManager.tasks.forEach { task ->
              val slice = task.dependenciesAsDependant
              slice.toArray().forEach { dep ->
                   add(buildJsonObject {
                       put("dependeeUid", dep.dependee.uid)
                       put("dependantUid", dep.dependant.uid)
                       put("type", dep.constraint.toString())
                       put("lag", dep.difference)
                       put("hardness", dep.hardness.toString())
                   })
              }
          }
      })
    }
  }

  private fun loadOnlineProject(projectUid: String) {
    scope.launch(Dispatchers.IO) {
      try {
        busy.set(true)
        val data = apiClient.getProjectFullData(PlanoviaPreferences.apiUrl, PlanoviaPreferences.authToken, projectUid)
        
        Platform.runLater {
          doLoadProject(data)
        }
      } catch (e: Exception) {
        Platform.runLater {
            uiFacade.showErrorDialog(e)
        }
      } finally {
        busy.set(false)
      }
    }
  }

  private fun doLoadProject(data: FullProjectResponse) {
      SwingUtilities.invokeLater {
          try {
              println("Planovia: Début du chargement du projet ${data.project.name}")
              
              // 1. Clear existing project
              project.humanResourceManager.clear()
              val tasksToDelete = project.taskManager.getTasks().toList()
              tasksToDelete.forEach { project.taskManager.deleteTask(it) }
              
              project.projectName = data.project.name
              project.description = data.project.description ?: ""
              
              // 2. Map for dependencies
              val uidToTask = mutableMapOf<String, net.sourceforge.ganttproject.task.Task>()
              
              // 3. Create resources
              val userIdToResource = mutableMapOf<String, net.sourceforge.ganttproject.resource.HumanResource>()
              data.members.forEach { member ->
                  val res = project.humanResourceManager.newHumanResource()
                  res.name = member.name
                  res.mail = member.email ?: ""
                  project.humanResourceManager.add(res)
                  userIdToResource[member.id] = res
              }

              // 4. Create tasks
              data.tasks.sortedBy { it.num }.forEach { remote ->
                  val task = project.taskManager.createTask()
                  task.name = remote.name
                  task.notes = remote.notes ?: ""
                  task.completionPercentage = remote.completion
                  task.isMilestone = remote.isMilestone
                  
                  if (remote.startDate.isNotBlank()) {
                      try {
                          task.start = GanttCalendar.parseXMLDate(remote.startDate)
                      } catch (e: Exception) {
                          println("Planovia: Erreur date pour tâche ${remote.uid}: ${e.message}")
                      }
                  }
                  if (remote.duration > 0) {
                      task.duration = project.taskManager.createLength(remote.duration.toLong())
                  }
                  if (remote.color != null && remote.color.startsWith("#")) {
                      try {
                          task.color = Color.decode(remote.color)
                      } catch (e: Exception) {}
                  }
                  
                  // Restore assignments
                  remote.assignments.forEach { ass ->
                      val res = userIdToResource[ass.userId]
                      if (res != null) {
                          task.assignmentCollection.addAssignment(res)
                      }
                  }
                  
                  uidToTask[remote.uid] = task
              }
              
              // 5. Create dependencies
              data.dependencies.forEach { dep ->
                  val dependee = uidToTask[dep.dependeeUid]
                  val dependant = uidToTask[dep.dependantUid]
                  if (dependee != null && dependant != null) {
                      try {
                         project.taskManager.dependencyCollection.createDependency(dependee, dependant)
                      } catch (e: Exception) {
                          println("Planovia: Erreur dépendance ${dep.dependeeUid} -> ${dep.dependantUid}: ${e.message}")
                      }
                  }
              }
              
              PlanoviaPreferences.lastProjectUid = data.project.uid
              project.isModified = false
              project.setModified()
              
              println("Planovia: Projet '${data.project.name}' chargé avec succès")
              setStatus("Projet '${data.project.name}' chargé depuis Planovia.")
              uiFacade.showOptionDialog(javax.swing.JOptionPane.INFORMATION_MESSAGE, "Projet '${data.project.name}' chargé depuis Planovia.", arrayOf(
                  object : javax.swing.AbstractAction("OK") {
                      override fun actionPerformed(e: java.awt.event.ActionEvent?) {}
                  }
              ))
  } catch (e: Exception) {
              e.printStackTrace()
              uiFacade.showErrorDialog(e)
          }
      }
  }

  private fun refreshProjects() {
    if (!uiBuilt) return
    val apiUrl = PlanoviaPreferences.apiUrl
    val token = PlanoviaPreferences.authToken
    currentUser.set(PlanoviaPreferences.userName)
    refreshAuthUi()
    if (apiUrl.isBlank() || token.isBlank()) {
      return
    }
    busy.value = true
    setStatus("Chargement des projets en ligne…")
    scope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          apiClient.listProjects(apiUrl, token)
        }
      }.onSuccess { fetchedProjects ->
        val visibleProjects = fetchedProjects.filterNot { it.uid in PlanoviaPreferences.hiddenProjectIds }
        projects.setAll(visibleProjects)
        selectRememberedProject()
        setStatus("${visibleProjects.size} projet(s) en ligne chargé(s).")
      }.onFailure {
        projects.clear()
        tasks.clear()
        showError("Impossible de charger les projets en ligne : ${it.message ?: "erreur inconnue"}")
      }
      busy.value = false
    }
  }

  private fun refreshTasks(projectUid: String) {
    val apiUrl = PlanoviaPreferences.apiUrl
    val token = PlanoviaPreferences.authToken
    if (apiUrl.isBlank() || token.isBlank()) return
    busy.value = true
    setStatus("Chargement des tâches distantes…")
    scope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          apiClient.listTasks(apiUrl, token, projectUid)
        }
      }.onSuccess { fetchedTasks ->
        tasks.setAll(fetchedTasks)
        setStatus("${fetchedTasks.size} tâche(s) chargée(s) pour $projectUid.")
      }.onFailure {
        tasks.clear()
        showError("Impossible de charger les tâches du projet : ${it.message ?: "erreur inconnue"}")
      }
      busy.value = false
    }
  }

  private fun refreshMembers(projectUid: String) {
    val apiUrl = PlanoviaPreferences.apiUrl
    val token = PlanoviaPreferences.authToken
    if (apiUrl.isBlank() || token.isBlank()) return
    scope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          apiClient.listMembers(apiUrl, token, projectUid)
        }
      }.onSuccess { fetchedMembers ->
        members.setAll(fetchedMembers)
      }.onFailure {
        members.clear()
        println("Failed to load members: ${it.message}")
      }
    }
  }

  private fun hideProject(project: RemoteProjectSummary) {
    val confirmation = Alert(
      Alert.AlertType.CONFIRMATION,
      "Retirer ${project.name} de cette vue locale ?",
      ButtonType.OK,
      ButtonType.CANCEL
    )
    confirmation.headerText = "Quitter le projet"
    confirmation.showAndWait().ifPresent {
      if (it == ButtonType.OK) {
        val updatedHidden = PlanoviaPreferences.hiddenProjectIds.toMutableSet().apply { add(project.uid) }
        PlanoviaPreferences.hiddenProjectIds = updatedHidden
        projects.remove(project)
        if (projectList.selectionModel.selectedItem == project) {
          tasks.clear()
          taskTitle.text = "Aucun projet en ligne sélectionné"
        }
        setStatus("${project.name} a été retiré de cette vue.")
      }
    }
  }

  private fun selectRememberedProject() {
    if (projects.isEmpty()) {
      tasks.clear()
      return
    }
    val remembered = projects.firstOrNull { it.uid == PlanoviaPreferences.lastProjectUid }
    projectList.selectionModel.select(remembered ?: projects.first())
  }

  private fun clearAuthentication() {
    PlanoviaPreferences.authToken = ""
    PlanoviaPreferences.userId = ""
    PlanoviaPreferences.userName = ""
    currentUser.set("")
    projects.clear()
    tasks.clear()
    taskTitle.text = "Aucun projet en ligne sélectionné"
    setStatus("Déconnexion Planovia effectuée.")
    refreshAuthUi()
  }

  private fun showJoinByCodeDialog() {
    val input = TextInputDialog()
    input.title = "Rejoindre un projet"
    input.headerText = "Code d'invitation Planovia"
    input.contentText = "Saisissez le code (ex: ABCD-1234) :"
    input.showAndWait().ifPresent { code ->
      if (code.isNotBlank()) {
          performJoinByCode(code.trim())
      }
    }
  }

  private fun performJoinByCode(code: String) {
    busy.value = true
    setStatus("Validation du code d'invitation…")
    scope.launch {
        runCatching {
            withContext(Dispatchers.IO) {
                apiClient.joinProjectByCode(PlanoviaPreferences.apiUrl, PlanoviaPreferences.authToken, code)
            }
        }.onSuccess {
            setStatus("Vous avez rejoint le projet avec succès !")
            refreshProjects()
        }.onFailure {
            showError("Échec de l'adhésion : ${it.message}")
        }
        busy.value = false
    }
  }

  internal fun openCollaboratorsDialog() {
    val project = projectList.selectionModel.selectedItem ?: return
    val apiUrl = PlanoviaPreferences.apiUrl
    val token = PlanoviaPreferences.authToken
    
    val dialog = Stage(StageStyle.UTILITY).apply {
        initModality(Modality.APPLICATION_MODAL)
        title = "Collaborateurs - ${project.name}"
    }

    val inviteCodeLabel = Label("Code d'invitation : ${project.inviteCode ?: "N/A"}").apply { style = "-fx-font-weight: bold; -fx-font-size: 1.1em;" }
    
    val regenerateBtn = Button("Régénérer le code").apply {
        setOnAction {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { apiClient.regenerateInviteCode(apiUrl, token, project.uid) }
                }.onSuccess { newCode ->
                   setStatus("Nouveau code généré : $newCode")
                   refreshProjects()
                   Platform.runLater { inviteCodeLabel.text = "Code d'invitation : $newCode" }
                }.onFailure { showError("Erreur régénération : ${it.message}") }
            }
        }
    }

    val emailField = TextField().apply { promptText = "Email de l'utilisateur à ajouter" }
    val addBtn = Button("Ajouter").apply {
        setOnAction {
            val email = emailField.text
            if (email.isNotBlank()) {
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) { apiClient.addMember(apiUrl, token, project.uid, email) }
                    }.onSuccess {
                        setStatus("${it.name} ajouté au projet !")
                        refreshMembers(project.uid)
                        Platform.runLater { emailField.clear() }
                    }.onFailure { showError("Erreur lors de l'ajout : ${it.message}") }
                }
            }
        }
    }

    val box = VBox(15.0, 
        Label("Gestion du projet : ${project.name}").apply { styleClass.add("section-title") },
        HBox(10.0, inviteCodeLabel, regenerateBtn).apply { alignment = Pos.CENTER_LEFT },
        Separator(),
        Label("Ajouter un membre par email"),
        HBox(10.0, emailField.apply { HBox.setHgrow(this, Priority.ALWAYS) }, addBtn).apply { alignment = Pos.CENTER_LEFT },
        Label("Astuce: Les utilisateurs ajoutés recevront une notification sur leur interface Planovia.").apply { isWrapText = true; style = "-fx-font-style: italic;" }
    ).apply { 
        padding = Insets(20.0)
        prefWidth = 450.0
    }

    dialog.scene = Scene(box)
    dialog.show()
  }

  private fun setStatus(message: String) {
    statusMessage.set(message)
  }

  private fun showError(message: String) {
    statusMessage.set(message)
    val now = System.currentTimeMillis()
    var doShow = true
    synchronized(PlanoviaOnlineProjectsViewProvider::class.java) {
      if (message == lastErrorMessage && now - lastErrorTime < 2000) {
        doShow = false
      } else {
        lastErrorMessage = message
        lastErrorTime = now
      }
    }
    if (!doShow) return
    Platform.runLater {
      Alert(Alert.AlertType.ERROR, message, ButtonType.OK).show()
    }
  }

  private fun verifyAndPersistToken(token: String, userId: String?) {
    busy.value = true
    setStatus("Vérification du profil Planovia…")
    scope.launch {
      runCatching {
        withContext(Dispatchers.IO) {
          apiClient.verify(PlanoviaPreferences.apiUrl, token)
        }
      }.onSuccess { user ->
        PlanoviaPreferences.authToken = token
        PlanoviaPreferences.userId = userId ?: user.id
        PlanoviaPreferences.userName = (user.name ?: user.email ?: user.id).ifBlank { "Utilisateur Planovia" }
        Platform.runLater {
          refreshAuthUi()
          refreshProjects()
          setStatus("Authentification réussie. Bienvenue ${PlanoviaPreferences.userName} !")
        }
      }.onFailure {
        PlanoviaPreferences.authToken = token // Still save the token
        PlanoviaPreferences.userId = userId
        Platform.runLater {
          refreshAuthUi()
          refreshProjects()
          setStatus("Session active (profil non vérifié).")
        }
      }
      busy.value = false
    }
  }

  private fun actionButton(text: String, tooltipText: String, attention: Boolean = false, action: () -> Unit): Button =
    Button(text).apply {
      tooltip = Tooltip(tooltipText)
      styleClass.add(if (attention) "btn-attention" else "btn-regular")
      setOnAction { action() }
    }
}

private class NoopAction : GPAction(null as String?) {
  init {
    isEnabled = false
    putValue(Action.SHORT_DESCRIPTION, "Not available in the Planovia online projects view.")
  }

  override fun actionPerformed(e: java.awt.event.ActionEvent?) = Unit
}

private class PlanoviaChartStub : Chart {
  override fun getProject(): IGanttProject? = null
  override fun init(project: IGanttProject?, dpiOption: biz.ganttproject.core.option.IntegerOption?, chartFontOption: biz.ganttproject.core.option.FontOption?) = Unit
  override fun getStartDate(): Date = Date()
  override fun setStartDate(startDate: Date?) = Unit
  override fun getEndDate(): Date = Date()
  override fun setDimensions(height: Int, width: Int) = Unit
  override fun getName(): String = "Planovia"
  override fun reset() = Unit
  override fun getOptionGroups(): Array<biz.ganttproject.core.option.GPOptionGroup> = emptyArray()
  override fun addSelectionListener(listener: ChartSelectionListener?) = Unit
  override fun removeSelectionListener(listener: ChartSelectionListener?) = Unit
  override fun focus() = Unit
  override fun asPrintChartApi(): biz.ganttproject.print.PrintChartApi = object : biz.ganttproject.print.PrintChartApi {
    override fun exportChart(startDate: Date, endDate: Date, zoomLevel: Int, isHeadless: Boolean): BufferedImage =
      BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
  }

  override fun getAdapter(adapter: Class<*>?): Any? = null
}
