package biz.ganttproject.lib.fx

import biz.ganttproject.app.PlanoviaBranding
import javafx.scene.image.Image
import javafx.stage.Stage
import net.sourceforge.ganttproject.GPLogger
import java.awt.Desktop
import java.awt.Taskbar
import java.awt.Toolkit
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import javax.swing.SwingUtilities

/**
 * @author dbarashev@bardsoftware.com
 */
fun openInBrowser(url: String) {
  val os = System.getProperty("os.name").lowercase(Locale.ROOT)
  if (os.contains("linux")) {
    try {
      Runtime.getRuntime().exec(arrayOf("xdg-open", url))
      return
    } catch (e: Exception) {
      GPLogger.log(e)
    }
  }

  SwingUtilities.invokeLater {
    try {
      val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
      if (desktop != null && desktop.isSupported(Desktop.Action.BROWSE)) {
        desktop.browse(URI(url))
      } else {
        // Fallback for some Linux environments where Desktop is not supported but browse might be
        Runtime.getRuntime().exec(arrayOf("xdg-open", url))
      }
    } catch (e: Exception) {
      GPLogger.log(e)
      // Final attempt with xdg-open if everything else fails and we haven't tried it yet
      if (!os.contains("linux")) {
        try {
          Runtime.getRuntime().exec(arrayOf("xdg-open", url))
        } catch (ignored: Exception) {}
      }
    }
  }
}

fun openFile(file: File) {
  SwingUtilities.invokeLater {
    try {
      Desktop.getDesktop().open(file)
    } catch (e: IOException) {}
  }
}

fun isBrowseSupported(): Boolean = Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)

fun Stage.installDockIcon() {
  val iconUrl = PlanoviaBranding::class.java.getResource(PlanoviaBranding.LOGO_RESOURCE)
  if (iconUrl != null) {
      if (Taskbar.isTaskbarSupported()) {
        val taskbar = Taskbar.getTaskbar();
        if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
          val defaultToolkit = Toolkit.getDefaultToolkit();
          val dockIcon = defaultToolkit.getImage(iconUrl);
          taskbar.setIconImage(dockIcon);
        }
      }
      val iconImage = Image(iconUrl.openStream())
      this.icons.add(iconImage)
  }
}
