package net.sourceforge.ganttproject.planovia.ui

import de.jensd.fx.glyphs.fontawesome.FontAwesomeIcon
import net.sourceforge.ganttproject.IGanttProject
import net.sourceforge.ganttproject.action.GPAction
import net.sourceforge.ganttproject.gui.UIFacade
import net.sourceforge.ganttproject.planovia.auth.PlanoviaPreferences
import java.awt.event.ActionEvent

class PlanoviaExportAction(private val project: IGanttProject, private val uiFacade: UIFacade) : GPAction("planovia.export") {
    companion object {
        val AUTHENTICATED = javafx.beans.property.SimpleBooleanProperty(
            PlanoviaPreferences.authToken.isNotBlank() && PlanoviaPreferences.userName.isNotBlank()
        )
    }

    init {
        putValue(javax.swing.Action.NAME, "Exporter vers Planovia")
        putValue(javax.swing.Action.SHORT_DESCRIPTION, "Synchronise le projet actuel sur le cloud Planovia")
        setFontAwesomeLabel(FontAwesomeIcon.CLOUD_UPLOAD.name)
        
        AUTHENTICATED.addListener { _, _, newValue ->
            isEnabled = newValue
        }
        isEnabled = AUTHENTICATED.value
    }

    override fun actionPerformed(e: ActionEvent?) {
        val provider = uiFacade.viewManager.getViewProvider("planoviaOnline") as? PlanoviaOnlineProjectsViewProvider
        provider?.exportCurrentProject() ?: uiFacade.showErrorDialog(Exception("Planovia non initialisé"))
    }
}

class PlanoviaCollaboratorsAction(private val project: IGanttProject, private val uiFacade: UIFacade) : GPAction("planovia.collaborators") {
    init {
        putValue(javax.swing.Action.NAME, "Collaborateurs")
        putValue(javax.swing.Action.SHORT_DESCRIPTION, "Gérer les invitations et membres du projet")
        setFontAwesomeLabel(FontAwesomeIcon.USER_PLUS.name)
        
        PlanoviaExportAction.AUTHENTICATED.addListener { _, _, newValue ->
            isEnabled = newValue
        }
        isEnabled = PlanoviaExportAction.AUTHENTICATED.value
    }

    override fun actionPerformed(e: ActionEvent?) {
        val provider = uiFacade.viewManager.getViewProvider("planoviaOnline") as? PlanoviaOnlineProjectsViewProvider
        provider?.openCollaboratorsDialog() ?: uiFacade.showErrorDialog(Exception("Planovia non initialisé"))
    }
}
