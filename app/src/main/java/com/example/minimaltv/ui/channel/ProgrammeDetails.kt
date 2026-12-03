package com.example.minimaltv.ui.channel

import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.minimaltv.R
import com.example.minimaltv.data.ChannelGuide
import java.util.Date

@Composable
fun ProgrammeDetails(guide: ChannelGuide, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val time = android.text.format.DateFormat.getTimeFormat(LocalContext.current)
    guide.current?.let { current ->
        Text(current.title, color = color, style = MaterialTheme.typography.bodySmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            stringResource(R.string.epg_time_range, time.format(Date(current.startTime)), time.format(Date(current.endTime))),
            color = color, style = MaterialTheme.typography.labelSmall
        )
        LinearProgressIndicator(progress = { guide.progress }, modifier = Modifier.height(2.dp))
    }
    guide.next?.let { next ->
        Text(stringResource(R.string.epg_next, time.format(Date(next.startTime)), next.title),
            color = color, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
