package io.mealie.mise.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.mealie.mise.data.local.CachedShoppingItemEntity
import io.mealie.mise.ui.MiseViewModel
import io.mealie.mise.ui.theme.MiseCard

@Composable
fun ListsScreen(
    viewModel: MiseViewModel,
    initialStore: String? = null,
    isExpanded: Boolean = false,
) {
    val shoppingLists by viewModel.shoppingLists.collectAsState()
    val shoppingItems by viewModel.shoppingItems.collectAsState()

    var selectedStore by remember(initialStore) { mutableStateOf(initialStore ?: "All") }
    var storeMode by remember { mutableStateOf(false) }
    var showChecked by remember { mutableStateOf(false) }
    var newItemText by remember { mutableStateOf("") }
    var movingItem by remember { mutableStateOf<CachedShoppingItemEntity?>(null) }

    val stores = remember(shoppingLists, shoppingItems) {
        val names = (shoppingLists.map { it.name } + shoppingItems.map { it.storeName }).distinct().sorted()
        listOf("All") + names
    }
    val pendingSyncCount = remember(shoppingItems) { shoppingItems.count { it.pendingSync } }
    val checkedCount = remember(shoppingItems) { shoppingItems.count { it.checked } }

    // Move item to another store dialog
    if (movingItem != null) {
        val item = movingItem!!
        AlertDialog(
            onDismissRequest = { movingItem = null },
            title = { Text("Move \"${item.display}\" to Store") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shoppingLists.forEach { list ->
                        FilledTonalButton(
                            onClick = {
                                viewModel.moveShoppingItemStore(item, list.id, list.name)
                                movingItem = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(list.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { movingItem = null }) { Text("Cancel") } },
        )
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Header: Store Mode toggle + Clear Checked
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = if (pendingSyncCount > 0) "Lists ($pendingSyncCount queued offline)" else "All Stores",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (checkedCount > 0 && !storeMode) {
                    TextButton(onClick = { viewModel.clearCheckedItems() }) {
                        Text("Clear ($checkedCount)")
                    }
                }
                Text("Store Mode", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.width(6.dp))
                Switch(checked = storeMode, onCheckedChange = { storeMode = it })
            }
        }

        // Store filter chips with unchecked counts
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            stores.forEach { st ->
                val count = if (st == "All") {
                    shoppingItems.count { !it.checked }
                } else {
                    shoppingItems.count { it.storeName == st && !it.checked }
                }
                FilterChip(
                    selected = selectedStore == st,
                    onClick = { selectedStore = st },
                    label = { Text("$st ($count)") },
                )
            }
        }

        // Quick-add item bar
        val targetList = remember(shoppingLists, selectedStore) {
            shoppingLists.firstOrNull { it.name == selectedStore } ?: shoppingLists.firstOrNull()
        }
        if (targetList != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newItemText,
                    onValueChange = { newItemText = it },
                    placeholder = { Text("Add to ${targetList.name}...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        viewModel.addShoppingItem(targetList.id, targetList.name, newItemText)
                        newItemText = ""
                    },
                    enabled = newItemText.isNotBlank(),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add", modifier = Modifier.size(18.dp))
                }
            }
        }

        val storeFiltered = shoppingItems.filter { item ->
            selectedStore == "All" || item.storeName == selectedStore
        }
        val uncheckedItems = storeFiltered.filter { !it.checked }
        val checkedItems = storeFiltered.filter { it.checked }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(uncheckedItems, key = { it.id }) { item ->
                MiseCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.toggleShoppingItem(item, !item.checked) },
                    padding = if (storeMode) 10.dp else 6.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.checked,
                            onCheckedChange = { checked -> viewModel.toggleShoppingItem(item, checked) },
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                            Text(
                                text = item.display,
                                style = if (storeMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            if (item.pendingSync) {
                                Text(
                                    text = "Pending offline sync",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (shoppingLists.size > 1) {
                            if (isExpanded && shoppingLists.size <= 4) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    shoppingLists.forEach { st ->
                                        FilterChip(
                                            selected = st.id == item.shoppingListId,
                                            onClick = {
                                                if (st.id != item.shoppingListId) {
                                                    viewModel.moveShoppingItemStore(item, st.id, st.name)
                                                }
                                            },
                                            label = { Text(st.name) },
                                        )
                                    }
                                }
                            } else {
                                AssistChip(
                                    onClick = { movingItem = item },
                                    label = { Text(item.storeName) },
                                )
                            }
                        }
                        if (!storeMode) {
                            IconButton(onClick = { viewModel.deleteShoppingItem(item.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete item")
                            }
                        }
                    }
                }
            }

            if (!storeMode && checkedItems.isNotEmpty()) {
                item(key = "checked-header") {
                    TextButton(
                        onClick = { showChecked = !showChecked },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (showChecked) "Hide Checked (${checkedItems.size}) ▴" else "Show Checked (${checkedItems.size}) ▾")
                    }
                }
                if (showChecked) {
                    items(checkedItems, key = { it.id }) { item ->
                        MiseCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleShoppingItem(item, !item.checked) },
                            padding = 6.dp,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = item.checked,
                                    onCheckedChange = { checked -> viewModel.toggleShoppingItem(item, checked) },
                                )
                                Text(
                                    text = item.display,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textDecoration = TextDecoration.LineThrough,
                                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                                )
                                IconButton(onClick = { viewModel.deleteShoppingItem(item.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete item")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
