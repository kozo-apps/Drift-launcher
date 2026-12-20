package com.madebykozo.driftlauncher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.domain.ChallengeGenerator
import com.madebykozo.driftlauncher.model.ChallengeQuestion
import com.madebykozo.driftlauncher.model.CodingMcqQuestion
import com.madebykozo.driftlauncher.model.MathQuestion

@Composable
fun ChallengeDialog(
    appLabel: String,
    question: ChallengeQuestion,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    var mathInput by remember(question) { mutableStateOf("") }
    var selectedOptionIndex by remember(question) { mutableIntStateOf(-1) }
    var errorMessage by remember(question) { mutableStateOf<String?>(null) }

    fun attemptUnlock() {
        when (question) {
            is MathQuestion -> {
                if (ChallengeGenerator.validateMathAnswer(question, mathInput)) {
                    errorMessage = null
                    onSuccess()
                } else {
                    errorMessage = "Not quite right — check your math and try again."
                }
            }

            is CodingMcqQuestion -> {
                if (selectedOptionIndex < 0) {
                    errorMessage = "Select an option to unlock."
                } else if (ChallengeGenerator.validateCodingAnswer(question, selectedOptionIndex)) {
                    errorMessage = null
                    onSuccess()
                } else {
                    errorMessage = "Incorrect answer — review the snippet and try again."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Text(
                text = "Pause before opening $appLabel",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (question) {
                    is MathQuestion -> {
                        MathChallengeContent(
                            question = question,
                            input = mathInput,
                            errorMessage = errorMessage,
                            onInputChange = { updated ->
                                mathInput = updated
                                errorMessage = null
                            },
                            onToggleSign = {
                                val trimmed = mathInput.trim()
                                mathInput = if (trimmed.startsWith("-")) {
                                    trimmed.removePrefix("-")
                                } else {
                                    "-$trimmed"
                                }
                                errorMessage = null
                            },
                            onSubmit = ::attemptUnlock
                        )
                    }

                    is CodingMcqQuestion -> {
                        CodingMcqChallengeContent(
                            question = question,
                            selectedIndex = selectedOptionIndex,
                            errorMessage = errorMessage,
                            onSelectOption = { index ->
                                selectedOptionIndex = index
                                errorMessage = null
                            }
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = ::attemptUnlock,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(text = "Unlock")
            }
        }
    )
}

@Composable
private fun MathChallengeContent(
    question: MathQuestion,
    input: String,
    errorMessage: String?,
    onInputChange: (String) -> Unit,
    onToggleSign: () -> Unit,
    onSubmit: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = question.prompt,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)
        )
    }

    OutlinedTextField(
        value = input,
        onValueChange = onInputChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("Your answer") },
        isError = errorMessage != null,
        shape = RoundedCornerShape(16.dp),
        trailingIcon = {
            TextButton(onClick = onToggleSign) {
                Text(
                    text = "±",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(
            onDone = { onSubmit() }
        )
    )

    if (errorMessage != null) {
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun CodingMcqChallengeContent(
    question: CodingMcqQuestion,
    selectedIndex: Int,
    errorMessage: String?,
    onSelectOption: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = question.snippet,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace
            ),
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = false,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(14.dp)
        )
    }

    Text(
        text = question.prompt,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        question.options.forEachIndexed { index, option ->
            val isSelected = selectedIndex == index
            val cardShape = RoundedCornerShape(16.dp)
            Surface(
                shape = cardShape,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                border = if (isSelected) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .selectable(
                        selected = isSelected,
                        onClick = { onSelectOption(index) },
                        role = Role.RadioButton
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = null
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = option,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }
    }

    if (errorMessage != null) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}
