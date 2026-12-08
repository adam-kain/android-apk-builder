package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.web.BundleExtractionState

@Composable
fun ExtractionSplashScreen(
  state: BundleExtractionState,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .systemBarsPadding()
        .padding(horizontal = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Image(
        painter = painterResource(id = R.drawable.ic_five_tools_foreground_1796221058069),
        contentDescription = "5e Offline Logo",
        modifier = Modifier.size(96.dp).clip(MaterialTheme.shapes.large),
      )

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text = "5e Offline",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )

      Spacer(modifier = Modifier.height(8.dp))

      when (state) {
        is BundleExtractionState.Idle -> {
          Text(
            text = "Initialisiere lokalen Speicher...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(20.dp))
          LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small)
          )
        }

        is BundleExtractionState.Extracting -> {
          Text(
            text = "Lokales Archiv wird einmalig entpackt (${(state.progress * 100).toInt()} %)",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
          Spacer(modifier = Modifier.height(16.dp))
          LinearProgressIndicator(
            progress = { state.progress },
            modifier =
              Modifier.fillMaxWidth()
                .height(6.dp)
                .clip(MaterialTheme.shapes.small)
                .testTag("extraction_progress_bar"),
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = state.currentFile,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        is BundleExtractionState.Error -> {
          Text(
            text = state.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
          )
          Spacer(modifier = Modifier.height(20.dp))
          Button(
            onClick = onRetry,
            modifier = Modifier.testTag("retry_extraction_button"),
          ) {
            Text("Erneut versuchen")
          }
        }

        is BundleExtractionState.Ready -> Unit
      }
    }
  }
}
