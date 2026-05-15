package biz.ganttproject.app

import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.VBox
import net.sourceforge.ganttproject.GanttProject

object PlanoviaBranding {
  const val LOGO_RESOURCE = "/icons/planovia-logo.jpg"
  const val SUBTITLE = "From Gantt Project"

  @JvmStatic
  fun loadLogo(requestedWidth: Double = 0.0, requestedHeight: Double = 0.0): Image =
    Image(GanttProject::class.java.getResourceAsStream(LOGO_RESOURCE), requestedWidth, requestedHeight, true, true)

  @JvmStatic
  fun createToolbarBranding(): Node {
    val logo = ImageView(loadLogo(110.0, 0.0)).apply {
      isPreserveRatio = true
      styleClass.add("toolbar-branding-image")
    }
    val subtitle = Label(SUBTITLE).apply {
      styleClass.add("toolbar-branding-caption")
    }
    return VBox(logo, subtitle).apply {
      alignment = Pos.CENTER
      spacing = 4.0
      styleClass.add("toolbar-branding")
    }
  }
}
