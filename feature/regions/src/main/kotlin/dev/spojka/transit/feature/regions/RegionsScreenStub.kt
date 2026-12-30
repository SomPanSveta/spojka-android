package dev.spojka.transit.feature.regions

import androidx.compose.runtime.Composable
import org.koin.androidx.compose.koinViewModel

@Composable
fun RegionsScreenStub() {
    val viewModel: RegionsViewModel = koinViewModel()
    RegionsAndSettingsScreen(viewModel = viewModel)
}
