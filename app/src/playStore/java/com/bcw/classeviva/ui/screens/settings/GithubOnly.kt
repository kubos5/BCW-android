package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable

// Le pagine che esistono solo nella build GitHub (`src/github`): in quella del Play Store non ci si arriva.

/** Impostazioni › Debug. */
@Suppress("UnusedReceiverParameter")
fun LazyListScope.debugPane() = Unit

/** Impostazioni › Debug › Galleria dei widget. */
@Composable
fun WidgetGalleryScreen() = Unit

/** Impostazioni › Debug › Modello. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DebugModelScreen(part: String?) = Unit

/** Impostazioni › Debug › Nightly. */
@Composable
fun NightlyScreen() = Unit

/** Impostazioni › Generale › Build GitHub. */
@Composable
internal fun GithubBuildSection() = Unit
