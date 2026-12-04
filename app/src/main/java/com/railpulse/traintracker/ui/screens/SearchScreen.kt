package com.railpulse.traintracker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.ClassAvailability
import com.railpulse.traintracker.data.model.DateRecommendation
import com.railpulse.traintracker.data.model.Station
import com.railpulse.traintracker.data.model.StationCatalog
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.model.TrainClass
import com.railpulse.traintracker.ui.theme.AvailableGreen
import com.railpulse.traintracker.ui.theme.AvailableGreenContainer
import com.railpulse.traintracker.ui.theme.RacAmber
import com.railpulse.traintracker.ui.theme.RacAmberContainer
import com.railpulse.traintracker.ui.theme.WaitlistRed
import com.railpulse.traintracker.ui.theme.WaitlistRedContainer
import com.railpulse.traintracker.ui.viewmodel.SearchUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onSelectFrom: (Station) -> Unit,
    onSelectTo: (Station) -> Unit,
    onSwapStations: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onSelectClassFilter: (TrainClass?) -> Unit,
    onSearch: () -> Unit,
    onTrackRoute: () -> Unit,
    onJumpToRecommendedDate: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    var pickingFromStation by remember { mutableStateOf(false) }
    var pickingToStation by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, dd MMM yyyy") }
    val filteredTrains = remember(state.trains, state.selectedClassFilter) {
        val filter = state.selectedClassFilter
        if (filter == null) state.trains
        else state.trains.filter { train -> train.classes.any { it.trainClass == filter } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SearchHeaderCard(
                fromStation = state.fromStation,
                toStation = state.toStation,
                desiredDateText = state.desiredDate.format(dateFormatter),
                desiredDate = state.desiredDate,
                onPickFrom = { pickingFromStation = true },
                onPickTo = { pickingToStation = true },
                onSwap = onSwapStations,
                onPickDate = { showDatePicker = true },
                onQuickDate = onSelectDate,
                onSearch = onSearch,
                onTrackRoute = onTrackRoute
            )
        }

        item {
            AnimatedVisibility(visible = state.statusBanner != null) {
                state.statusBanner?.let { banner ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissBanner() }
                    ) {
                        Text(
                            text = banner,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        if (state.isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (state.errorMessage != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = WaitlistRedContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.errorMessage,
                        color = WaitlistRed,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else if (state.hasSearched) {
            item {
                AvailabilitySummaryBanner(
                    totalVacant = state.totalVacantSeats,
                    trainCount = state.trains.size,
                    sourceLabel = state.sourceLabel
                )
            }

            if (state.recommendations.isNotEmpty()) {
                item {
                    RecommendationsSection(
                        recommendations = state.recommendations,
                        desiredDate = state.desiredDate,
                        onJumpToDate = onJumpToRecommendedDate
                    )
                }
            }

            item {
                ClassFilterRow(
                    selected = state.selectedClassFilter,
                    onSelect = onSelectClassFilter
                )
            }

            items(filteredTrains, key = { it.trainNumber + it.travelDateIso }) { train ->
                TrainAvailabilityCard(train = train, selectedFilter = state.selectedClassFilter)
            }
        }
    }

    if (pickingFromStation) {
        StationPickerSheet(
            title = "Select Origin Station",
            onDismiss = { pickingFromStation = false },
            onSelect = {
                onSelectFrom(it)
                pickingFromStation = false
            }
        )
    }

    if (pickingToStation) {
        StationPickerSheet(
            title = "Select Destination Station",
            onDismiss = { pickingToStation = false },
            onSelect = {
                onSelectTo(it)
                pickingToStation = false
            }
        )
    }

    if (showDatePicker) {
        val todayMillis = remember {
            LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        val initialMillis = remember(state.desiredDate) {
            state.desiredDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis >= todayMillis - 86_400_000L
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                            onSelectDate(picked)
                        }
                        showDatePicker = false
                    }
                ) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun SearchHeaderCard(
    fromStation: Station,
    toStation: Station,
    desiredDateText: String,
    desiredDate: LocalDate,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit,
    onSwap: () -> Unit,
    onPickDate: () -> Unit,
    onQuickDate: (LocalDate) -> Unit,
    onSearch: () -> Unit,
    onTrackRoute: () -> Unit
) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StationFieldBox(label = "FROM", station = fromStation, onClick = onPickFrom)
                    StationFieldBox(label = "TO", station = toStation, onClick = onPickTo)
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onSwap,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapVert,
                        contentDescription = "Swap stations",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPickDate() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "DESIRED TRAVEL DATE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = desiredDateText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = LocalDate.now()
                val quickOffsets = listOf(0L to "Today", 1L to "Tomorrow", 2L to "+2 Days", 3L to "+3 Days")
                items(quickOffsets) { (offset, label) ->
                    val target = today.plusDays(offset)
                    FilterChip(
                        selected = desiredDate == target,
                        onClick = { onQuickDate(target) },
                        label = { Text(label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSearch,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Check Tickets")
                }
                OutlinedButton(
                    onClick = onTrackRoute,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Track Daily")
                }
            }
        }
    }
}

@Composable
private fun StationFieldBox(label: String, station: Station, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${station.code} • ${station.name}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AvailabilitySummaryBanner(
    totalVacant: Int,
    trainCount: Int,
    sourceLabel: String
) {
    val bgColor = if (totalVacant > 0) AvailableGreenContainer else RacAmberContainer
    val textColor = if (totalVacant > 0) AvailableGreen else RacAmber
    val headline = if (totalVacant > 0) {
        "$totalVacant vacant seats across $trainCount trains"
    } else {
        "No confirmed vacant seats on this date ($trainCount trains checked)"
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = headline,
                color = textColor,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (sourceLabel.isNotEmpty()) {
                Text(
                    text = "Source: $sourceLabel",
                    color = textColor.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun RecommendationsSection(
    recommendations: List<DateRecommendation>,
    desiredDate: LocalDate,
    onJumpToDate: (String) -> Unit
) {
    val fmt = remember { DateTimeFormatter.ofPattern("dd MMM") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.TipsAndUpdates,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Smart Nearby-Date Recommendations",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(recommendations, key = { it.dateIso }) { rec ->
                val dateLabel = runCatching { LocalDate.parse(rec.dateIso).format(fmt) }.getOrDefault(rec.dateIso)
                val offsetLabel = if (rec.dayOffset < 0) {
                    "${-rec.dayOffset} day(s) before"
                } else {
                    "${rec.dayOffset} day(s) after"
                }
                Card(
                    onClick = { onJumpToDate(rec.dateIso) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.width(235.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "$dateLabel ($offsetLabel)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${rec.totalVacantSeats} vacant seats in ${rec.availableTrainsCount} train(s)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AvailableGreen
                        )
                        Text(
                            text = "Classes: ${rec.bestClassesSummary} • Tap to view",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassFilterRow(
    selected: TrainClass?,
    onSelect: (TrainClass?) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("All Classes") }
            )
        }
        items(TrainClass.entries) { trainClass ->
            FilterChip(
                selected = selected == trainClass,
                onClick = { onSelect(if (selected == trainClass) null else trainClass) },
                label = { Text(trainClass.code) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainAvailabilityCard(
    train: TrainAvailability,
    selectedFilter: TrainClass?
) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.Train,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${train.trainNumber} • ${train.trainName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${train.departureTime} (${train.fromStation}) → ${train.arrivalTime} (${train.toStation}) • ${train.duration}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val classesToShow = if (selectedFilter == null) {
                train.classes
            } else {
                train.classes.filter { it.trainClass == selectedFilter }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                classesToShow.forEach { cls ->
                    ClassStatusChip(cls)
                }
            }
        }
    }
}

@Composable
private fun ClassStatusChip(cls: ClassAvailability) {
    val (bg, fg) = when (cls.status) {
        AvailabilityStatus.AVAILABLE -> AvailableGreenContainer to AvailableGreen
        AvailabilityStatus.RAC -> RacAmberContainer to RacAmber
        AvailabilityStatus.WAITLIST -> WaitlistRedContainer to WaitlistRed
        AvailabilityStatus.NOT_AVAILABLE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = "${cls.trainClass.code} • ${cls.rawStatusText}",
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            if (cls.fareInr > 0) {
                Text(
                    text = "₹${cls.fareInr}",
                    color = fg.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StationPickerSheet(
    title: String,
    onDismiss: () -> Unit,
    onSelect: (Station) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query) { StationCatalog.search(query) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "${StationCatalog.stations.size} Indian Railways stations available",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search code, station, or city") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(matches, key = { it.code }) { station ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(station) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "${station.code} — ${station.name}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = station.city,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
