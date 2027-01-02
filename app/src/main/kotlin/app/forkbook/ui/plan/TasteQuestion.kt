package app.forkbook.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.TasteRule

/** "You swapped out fish 3 times. Suggest it less?" (PLAN-19): nothing counts until the answer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TasteQuestion(rule: TasteRule, onAnswer: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val times = rule.evidence ?: 0
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.taste_question, times, tasteInSentence(rule), times),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(end = 8.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.taste_no)) }
            TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.taste_yes)) }
        }
    }
}
