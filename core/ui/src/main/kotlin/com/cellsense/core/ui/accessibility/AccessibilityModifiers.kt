package com.cellsense.core.ui.accessibility

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

fun Modifier.sectionHeading(): Modifier = this.semantics { heading() }

fun Modifier.selectionStateDescription(description: String): Modifier =
    this.semantics { stateDescription = description }
