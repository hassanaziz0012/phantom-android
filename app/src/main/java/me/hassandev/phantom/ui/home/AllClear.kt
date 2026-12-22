package me.hassandev.phantom.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.launch

/** The app's second hero moment: everything is reviewed. A small circle springs open into a sun, once per visit. */
@Composable
fun AllClear(notify: NotifyChoice) {
    val c = MaterialTheme.colorScheme
    var played by rememberSaveable { mutableStateOf(false) }
    val open = remember { Animatable(if (played) 1f else 0f) }
    val check = remember { Animatable(if (played) 1f else 0f) }
    val slow = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val fast = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (played) return@LaunchedEffect
        launch { open.animateTo(1f, slow) }
        check.animateTo(1f, fast)
        played = true
    }
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.VerySunny) }
    val path = remember { Path() }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(208.dp).drawBehind {
                val p = open.value
                // The spring overshoots: fine for the size, not for a morph.
                morph.toPath(p.coerceIn(0f, 1f), path)
                rotate((p - 1f) * 90f) {
                    scale(size.width * (0.4f + 0.6f * p), size.height * (0.4f + 0.6f * p), pivot = Offset.Zero) { drawPath(path, c.primary) }
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, null, Modifier.size(88.dp).graphicsLayer { scaleX = check.value; scaleY = check.value }, tint = c.onPrimary)
        }
        Text("All clear", style = MaterialTheme.typography.displayMediumEmphasized, textAlign = TextAlign.Center)
        if (notify.offer) FilledTonalButton({ notify.set(true) }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            Icon(Icons.Outlined.NotificationsActive, null, Modifier.padding(end = 8.dp).size(18.dp))
            Text("Tell me when there's more")
        }
    }
}
