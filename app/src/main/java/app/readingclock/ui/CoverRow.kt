package app.readingclock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.readingclock.data.Book
import app.readingclock.ui.theme.Type

const val COVERS_ACROSS = 4

/**
 * Up to [across] covers side by side; a last row with fewer keeps their size. [label] is what a screen
 * reader says for a book. A title standing in for a cover is part of the picture and doesn't grow with
 * the text size, only by [titleScale].
 */
@Composable
fun <T> CoverRow(
    items: List<T>, book: (T) -> Book, label: (T) -> String, clickLabel: String,
    across: Int = COVERS_ACROSS, titleScale: Float = 1f, onClick: (T) -> Unit,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, titleScale)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                val b = book(item)
                Box(
                    Modifier.weight(1f).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))
                        .clickable(role = Role.Button, onClickLabel = clickLabel) { onClick(item) }
                        .semantics { contentDescription = label(item) },
                ) {
                    BookCover(
                        b.title, b.spineColor, b.coverUrl, Modifier.fillMaxSize().clearAndSetSemantics {},
                        titleStyle = Type.bookTitle.copy(fontSize = Type.caption.fontSize, lineHeight = Type.caption.lineHeight, hyphens = Hyphens.Auto),
                        fill = true,
                    )
                }
            }
            repeat(across - items.size) { Box(Modifier.weight(1f)) }
        }
    }
}
