import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
private fun MaybeField(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    if (value.isNotBlank()) {
        OutlinedTextField(
            value = value,
            onValueChange = {}, // read-only
            label = { Text(label) },
            singleLine = true,
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
    }
}
