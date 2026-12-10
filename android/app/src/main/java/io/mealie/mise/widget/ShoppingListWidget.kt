package io.mealie.mise.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.room.Room
import io.mealie.mise.MainActivity
import io.mealie.mise.data.local.MiseDatabase
import io.mealie.mise.ui.theme.MisePersimmonDark
import kotlinx.coroutines.flow.first

class ShoppingListWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = Room.databaseBuilder(
            context.applicationContext,
            MiseDatabase::class.java,
            "mise_mealie.db",
        ).fallbackToDestructiveMigration().build()

        val items = runCatching {
            db.miseDao().observeShoppingItems().first().filter { !it.checked }
        }.getOrDefault(emptyList())
        db.close()

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(Color(0xFF13161C)))
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(14.dp),
            ) {
                Text(
                    text = "SHOPPING LIST (${items.size})",
                    style = TextStyle(
                        color = ColorProvider(MisePersimmonDark),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                if (items.isEmpty()) {
                    Text(
                        text = "All caught up! Nothing to buy.",
                        style = TextStyle(color = ColorProvider(Color(0xFF94A3B8)), fontSize = 13.sp),
                    )
                } else {
                    items.take(5).forEach { item ->
                        Text(
                            text = "☐ ${item.display} (${item.storeName})",
                            style = TextStyle(color = ColorProvider(Color(0xFFF1F5F9)), fontSize = 13.sp),
                            maxLines = 1,
                        )
                    }
                    if (items.size > 5) {
                        Spacer(modifier = GlanceModifier.height(4.dp))
                        Text(
                            text = "+${items.size - 5} more items",
                            style = TextStyle(color = ColorProvider(Color(0xFF94A3B8)), fontSize = 11.sp),
                        )
                    }
                }
            }
        }
    }
}

class ShoppingListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShoppingListWidget()
}
