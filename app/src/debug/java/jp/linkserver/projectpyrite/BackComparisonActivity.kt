package jp.linkserver.projectpyrite

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import jp.linkserver.pyrite.screen.PyriteNavigationDirection
import jp.linkserver.pyrite.screen.PyriteScreenTransition

/** Debug-only. Launch with --ez system true for the two-Activity control. */
class BackComparisonActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val windowColor = obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground)).let {
            try { Color(it.getColor(0, android.graphics.Color.WHITE)) } finally { it.recycle() }
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(surface = windowColor)) {
                if (intent.getBooleanExtra("system", false)) {
                    ComparisonPage(false) {
                        startActivity(Intent(this, ReferenceDetailActivity::class.java))
                    }
                } else {
                    var detail by rememberSaveable { mutableStateOf(false) }
                    PyriteScreenTransition(
                        targetState = detail,
                        direction = { _, to -> if (to) PyriteNavigationDirection.Forward else PyriteNavigationDirection.Backward },
                        backTarget = if (detail) false else null,
                        onBack = { detail = false }
                    ) { shown -> ComparisonPage(shown) { detail = true } }
                }
            }
        }
    }
}

class ReferenceDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme { ComparisonPage(true) {} } }
    }
}

@Composable
private fun ComparisonPage(detail: Boolean, open: () -> Unit) {
    val color = if (detail) Color(0xFF0053BB) else Color(0xFF009750)
    Box(Modifier.fillMaxSize().background(color).clickable(enabled = !detail, onClick = open)) {
        Box(Modifier.align(Alignment.Center).fillMaxSize(.8f).background(Color.White))
        Box(Modifier.align(Alignment.Center).fillMaxSize(.77f).background(color))
        Text(if (detail) "2" else "1", Modifier.align(Alignment.Center).padding(16.dp), color = Color.White)
    }
}
