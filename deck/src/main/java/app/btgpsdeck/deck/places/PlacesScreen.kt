package app.btgpsdeck.deck.places

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.btgpsdeck.core.Fix
import app.btgpsdeck.deck.Place
import app.btgpsdeck.deck.R
import app.btgpsdeck.deck.ui.BigButton
import app.btgpsdeck.deck.ui.HANKEN
import app.btgpsdeck.deck.ui.Label
import app.btgpsdeck.deck.ui.LocalDeckColors

/**
 * Adds and removes places. [hasFix]: the map has a position now. [here] reads it when it is wanted, so that the screen is
 * not composed again with every position while somebody types.
 */
@Composable
internal fun PlacesScreen(
    places: List<Place>,
    hasFix: Boolean,
    here: () -> Fix?,
    save: (Place) -> Unit,
    remove: (String) -> Unit,
    back: () -> Unit,
) {
    val home = stringResource(R.string.home)
    val name = rememberTextFieldState(if (places.isEmpty()) home else "")
    val coordinates = rememberTextFieldState()
    var problem by rememberSaveable { mutableStateOf<Int?>(null) }

    BigButton(stringResource(R.string.back), onClick = back)
    Field(stringResource(R.string.place_name), name)
    Field(stringResource(R.string.place_coordinates), coordinates)
    if (!hasFix) {
        Label(stringResource(R.string.no_position))
    } else {
        BigButton(stringResource(R.string.use_position)) {
            here()?.let { coordinates.setTextAndPlaceCursorAtEnd(formatCoordinates(it.latitude, it.longitude)) }
        }
    }
    problem?.let { Label(stringResource(it), LocalDeckColors.current.alert) }
    BigButton(stringResource(R.string.save_place)) {
        val point = parseCoordinates(coordinates.text.toString())
        problem = when {
            name.text.isBlank() -> R.string.name_missing
            point == null -> R.string.coordinates_wrong
            else -> {
                save(Place(name.text.trim().toString(), point.first, point.second))
                name.clearText()
                coordinates.clearText()
                null
            }
        }
    }
    for (place in places) BigButton(stringResource(R.string.remove_place, place.name)) { remove(place.name) }
}

@Composable
private fun Field(label: String, state: TextFieldState) {
    val colors = LocalDeckColors.current
    Label(label)
    BasicTextField(
        state,
        Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = TextStyle(color = colors.ink, fontSize = 20.sp, fontFamily = HANKEN, fontWeight = FontWeight.SemiBold),
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.ink),
        decorator = { field ->
            Box(
                Modifier.background(colors.button).heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) { field() }
        },
    )
}
