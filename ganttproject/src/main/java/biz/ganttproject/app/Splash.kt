/*
Copyright 2019 BarD Software s.r.o

This file is part of GanttProject, an open-source project management tool.

GanttProject is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
 the Free Software Foundation, either version 3 of the License, or
 (at your option) any later version.

GanttProject is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with GanttProject.  If not, see <http://www.gnu.org/licenses/>.
*/
package biz.ganttproject.app

import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.geometry.Pos
import javafx.scene.Scene
import javafx.scene.control.Label
import javafx.scene.effect.DropShadow
import javafx.scene.image.ImageView
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.stage.Screen
import javafx.stage.Stage
import javafx.stage.StageStyle
import java.util.concurrent.CompletableFuture

const val SPLASH_WIDTH = 400
const val SPLASH_HEIGHT = 400

fun showAsync(): CompletableFuture<Runnable> {
  JFXPanel()
  val result = CompletableFuture<Runnable>()
  Platform.runLater {
    val mainSplash = VBox().apply {
      children.addAll(ImageView(PlanoviaBranding.loadLogo(320.0, 0.0)).apply {
        isPreserveRatio = true
      })
      effect = DropShadow()
      alignment = Pos.CENTER
      spacing = 8.0
      styleClass.add("main")
    }

    val subtitle = Label(PlanoviaBranding.SUBTITLE).also {
      it.styleClass.add("subtitle")
    }

    val textSplash = Label("3.4 Beta IV").also {
      it.styleClass.add("version")
    }
    val stackPane = StackPane().also {
      it.children.add(VBox(mainSplash, subtitle, textSplash).apply {
        alignment = Pos.CENTER
        spacing = 8.0
      })
      it.styleClass.add("root-pane")
    }
    val splashScene = Scene(stackPane)
    splashScene.stylesheets.add("/biz/ganttproject/app/Splash.css")
    splashScene.fill = javafx.scene.paint.Color.TRANSPARENT
    val stage = Stage(StageStyle.TRANSPARENT)
    stage.isAlwaysOnTop = true
    stage.scene = splashScene
    val bounds = Screen.getPrimary().bounds
    stage.x = bounds.minX + bounds.width / 2 - SPLASH_WIDTH / 2
    stage.y = bounds.minY + bounds.height / 2 - SPLASH_HEIGHT / 2
    stage.sizeToScene()
    stage.show()
    result.complete(Runnable {
      Platform.runLater {
        stage.hide()
      }
    })
  }
  return result
}
