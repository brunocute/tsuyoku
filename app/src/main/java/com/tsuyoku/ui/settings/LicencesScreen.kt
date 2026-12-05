package com.tsuyoku.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.theme.TsuyokuColors

/** One line of the licences file, as the screen shows it. */
sealed interface LicenceLine {
    data class Title(val text: String) : LicenceLine
    data class Heading(val text: String) : LicenceLine
    data class Item(val text: String) : LicenceLine
    data class Body(val text: String) : LicenceLine
}

object Licences {
    const val FILE = "licenses/THIRD_PARTY_LICENSES.md"
    const val FONT = "licenses/SpaceGrotesk-OFL.txt"
    const val INTER = "licenses/Inter-OFL.txt"

    /** The small bit of Markdown the file uses: #, ##, ###, "- " items and **bold**. */
    fun parse(md: String): List<LicenceLine> = md.lines().filter { it.isNotBlank() }.map { l ->
        when {
            l.startsWith("### ") -> LicenceLine.Heading(l.removePrefix("### "))
            l.startsWith("## ") -> LicenceLine.Title(l.removePrefix("## "))
            l.startsWith("# ") -> LicenceLine.Title(l.removePrefix("# "))
            l.startsWith("- ") -> LicenceLine.Item(l.removePrefix("- "))
            else -> LicenceLine.Body(l)
        }
    }
}

/** Settings > Licences: every library, model, map and font the app uses, and their terms. */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lines = remember {
        val main = runCatching { context.assets.open(Licences.FILE).bufferedReader().use { it.readText() } }.getOrDefault("")
        val font = runCatching { context.assets.open(Licences.FONT).bufferedReader().use { it.readText() } }.getOrDefault("")
        val inter = runCatching { context.assets.open(Licences.INTER).bufferedReader().use { it.readText() } }.getOrDefault("")
        Licences.parse(main) +
            LicenceLine.Title("SIL Open Font License 1.1 (Inter)") + inter.lines().filter { it.isNotBlank() }.map { LicenceLine.Body(it) } +
            LicenceLine.Title("SIL Open Font License 1.1 (Space Grotesk)") + font.lines().filter { it.isNotBlank() }.map { LicenceLine.Body(it) }
    }
    ScreenScaffold(title = "Licences", onBack = onBack) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(lines) { l ->
                when (l) {
                    is LicenceLine.Title -> Text(l.text, style = MaterialTheme.typography.titleLarge, color = TsuyokuColors.White,
                        modifier = Modifier.padding(top = 14.dp).semantics { heading() })
                    is LicenceLine.Heading -> Text(l.text, style = MaterialTheme.typography.titleSmall, color = TsuyokuColors.Lime,
                        modifier = Modifier.padding(top = 10.dp).semantics { heading() })
                    is LicenceLine.Item -> Text(bold("• " + l.text), style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.White)
                    is LicenceLine.Body -> Text(bold(l.text), style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted)
                }
            }
        }
    }
}

private fun bold(s: String) = buildAnnotatedString {
    s.split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part) }
}
