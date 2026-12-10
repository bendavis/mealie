package io.mealie.mise.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.mealie.mise.ui.theme.MisePersimmonLight

class TonightDinnerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(androidx.compose.ui.graphics.Color.White))
                    .padding(14.dp),
            ) {
                Text(
                    text = "TONIGHT'S DINNER",
                    style = TextStyle(
                        color = ColorProvider(MisePersimmonLight),
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                    text = "Open Mise to sync your meal plan",
                    modifier = GlanceModifier.padding(top = 6.dp),
                )
            }
        }
    }
}

class TonightDinnerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TonightDinnerWidget()
}
