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
import java.time.LocalDate

class TonightDinnerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = Room.databaseBuilder(
            context.applicationContext,
            MiseDatabase::class.java,
            "mise_mealie.db",
        ).fallbackToDestructiveMigration().build()

        val todayIso = LocalDate.now().toString()
        val plans = runCatching { db.miseDao().observeMealPlans().first() }.getOrDefault(emptyList())
        val tonight = plans.firstOrNull { it.date == todayIso && it.entryType == "dinner" }
            ?: plans.firstOrNull { it.date == todayIso }
            ?: plans.firstOrNull { it.date >= todayIso }
        val recipesCount = runCatching { db.miseDao().observeRecipes().first().size }.getOrDefault(0)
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
                    text = if (tonight?.date == todayIso) "● TONIGHT'S DINNER" else "● UP NEXT",
                    style = TextStyle(
                        color = ColorProvider(MisePersimmonDark),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Text(
                    text = tonight?.title ?: "Nothing planned yet — tap to pick",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFFF1F5F9)),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 2,
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Text(
                    text = if (recipesCount > 0) "$recipesCount recipes cached offline" else "Open Mise to connect",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF94A3B8)),
                        fontSize = 11.sp,
                    ),
                )
            }
        }
    }
}

class TonightDinnerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TonightDinnerWidget()
}
